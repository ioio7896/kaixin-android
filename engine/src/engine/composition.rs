//! Beam search and contextual scoring for multi-word sentences.

use super::*;

impl Engine {
    /// Bounded, distinct complete paths from a single beam search, including static and user context.
    pub(super) fn compose(
        &self, g: &Graph<'_>, hits: &[RangeHit], user: &UserModel, ctx: &Context, basic_ctx: bool,
        cancel: &QueryCancellation<'_>,
    ) -> Result<Vec<Candidate>, QueryCancelled> {
        let n = g.len;
        let mut hits_by_start = vec![Vec::new(); n + 1];
        for hit in hits {
            cancel.step()?;
            // Single words covering the whole input already enter the direct candidate list.
            if hit.start == g.start && hit.end == n {
                continue;
            }
            if hit.completion || hit.info.abbr > 0 || hit.info.fuzzy > 0 || (hit.info.prefix > 0 && hit.end != n) {
                continue;
            }
            hits_by_start[hit.start].push(hit);
        }

        // Reject spans that cannot lead to a complete sentence. Direct prefix
        // candidates remain available even if no sentence covers the suffix.
        let mut viable = vec![false; n + 1];
        viable[n] = true;
        for node in (g.start..n).rev() {
            cancel.step()?;
            hits_by_start[node].retain(|h| viable[h.end]);
            viable[node] = !hits_by_start[node].is_empty();
        }
        if !viable[g.start] { return Ok(Vec::new()); }

        struct SpanWord<'a> {
            score: u16,
            word: &'a str,
            seq: SylBuf,
            cost: i32,
        }

        struct BeamState<'a> {
            score: u16,
            cost: i32,
            prev_node: usize,
            prev_beam: usize,
            word: &'a str,
            seq: SylBuf,
        }
        let mut beam: Vec<Vec<BeamState>> = (0..=n).map(|_| Vec::new()).collect();
        beam[g.start].push(BeamState {
            score: 0,
            cost: 0,
            prev_node: usize::MAX,
            prev_beam: usize::MAX,
            word: "",
            seq: SylBuf::empty(),
        });

        for (node, node_hits) in hits_by_start.iter_mut().enumerate().take(n).skip(g.start) {
            let (current, future) = beam.split_at_mut(node + 1);
            let states = &current[node];
            if states.is_empty() || node_hits.is_empty() {
                continue;
            }

            node_hits.sort_unstable_by_key(|hit| hit.end);
            let mut ranges = Vec::with_capacity(node_hits.len());
            let mut truncated = FxHashSet::default();
            let mut personal = FxHashSet::default();
            for &hit in node_hits.iter() {
                cancel.step()?;
                let take = self.frequency_take(hit, COMPOSE_SPAN_LIMIT, cancel)?;
                ranges.push((hit, take));
                if take < hit.hi - hit.lo && truncated.insert(hit.lo) {
                    // The user walk has its own budget. Find learned rows for this exact dictionary reading.
                    let seq = self.dict.entry_syllables_buf(&self.dict.entry(hit.lo));
                    for word in user.words_with_reading(seq.as_slice()) {
                        cancel.step()?;
                        personal.insert(word);
                    }
                }
            }

            // Precompute personal rows once per node instead of repeating dict lookups for every beam state.
            let personal_rows = if truncated.is_empty() || personal.is_empty() {
                Vec::new()
            } else {
                self.rows_for_words(personal.iter().copied(), cancel)?
            };

            let mut top: Vec<SpanWord> = Vec::with_capacity(COMPOSE_SPAN_LIMIT + 1);
            let mut merged_bonus: Vec<usize> = Vec::new();
            for (si, state) in states.iter().enumerate() {
                let following;
                let rank_ctx = if node == g.start {
                    ctx
                } else {
                    following = Context::for_previous("", state.word, ctx.query_time, &self.dict, basic_ctx);
                    &following
                };
                let bonus_rows: &[usize] = if truncated.is_empty() {
                    &[]
                } else {
                    let ctx_rows = self.rows_for_words(
                        rank_ctx.collocations.keys().copied().chain(user.context_words(rank_ctx.prev2, rank_ctx.prev)),
                        cancel,
                    )?;
                    if ctx_rows.is_empty() {
                        &personal_rows
                    } else if personal_rows.is_empty() {
                        merged_bonus = ctx_rows;
                        &merged_bonus
                    } else {
                        merged_bonus.clear();
                        merged_bonus.reserve(personal_rows.len() + ctx_rows.len());
                        merged_bonus.extend_from_slice(&personal_rows);
                        merged_bonus.extend_from_slice(&ctx_rows);
                        merged_bonus.sort_unstable();
                        merged_bonus.dedup();
                        &merged_bonus
                    }
                };

                for span in ranges.chunk_by(|a, b| a.0.end == b.0.end) {
                    top.clear();
                    for &(hit, take) in span {
                        // A lower-frequency row can compete if it receives a personal or contextual bonus.
                        self.for_each_expanded(hit, user, take, rank_ctx, bonus_rows, cancel, |word, seq, cost, score, _| {
                            let cost = if hit.src == Src::Names { cost - rank_ctx.bonus(user, word) } else { cost };
                            if let Some(slot) = top.iter_mut().find(|slot| slot.word == word) {
                                if (cost, seq.as_slice()) >= (slot.cost, slot.seq.as_slice()) {
                                    return;
                                }
                                *slot = SpanWord { word, seq, cost, score };
                            } else {
                                if top.len() == COMPOSE_SPAN_LIMIT {
                                    let last = &top[COMPOSE_SPAN_LIMIT - 1];
                                    if (cost, Reverse(score), word) >= (last.cost, Reverse(last.score), last.word) {
                                        return;
                                    }
                                }
                                top.push(SpanWord { word, seq, cost, score });
                            }
                            top.sort_unstable_by_key(|slot| (slot.cost, Reverse(slot.score), slot.word));
                            top.truncate(COMPOSE_SPAN_LIMIT);
                        })?;
                    }

                    let end_node = span[0].0.end;
                    let target = &mut future[end_node - node - 1];
                    for choice in &top {
                        let next = BeamState {
                            score: choice.score,
                            cost: state.cost + choice.cost,
                            prev_node: node,
                            prev_beam: si,
                            word: choice.word,
                            seq: choice.seq,
                        };
                        // Intermediate paths with the same last word share future context.
                        // At the end, retain different prefixes even with the same suffix.
                        if let Some(slot) = target.iter_mut().find(|slot| {
                            slot.word == next.word && (end_node != n
                                || (slot.prev_node, slot.prev_beam) == (node, si))
                        }) {
                            if next.cost >= slot.cost {
                                continue;
                            }
                            *slot = next;
                        } else {
                            if target.len() == COMPOSE_BEAM_WIDTH {
                                let last = &target[COMPOSE_BEAM_WIDTH - 1];
                                if (next.cost, Reverse(next.score), next.word) >= (last.cost, Reverse(last.score), last.word) {
                                    continue;
                                }
                            }
                            target.push(next);
                        }
                        target.sort_unstable_by_key(|slot| (slot.cost, Reverse(slot.score), slot.word));
                        target.truncate(COMPOSE_BEAM_WIDTH);
                    }
                }
            }
        }

        let mut results = Vec::<Candidate>::new();
        for (end_index, end) in beam[n].iter().enumerate() {
            cancel.check()?;
            if results.len() == COMPOSE_RESULT_LIMIT || end.cost > beam[n][0].cost + COMPOSE_MAX_GAP {
                break;
            }
            let mut words = Vec::new();
            let mut readings = Vec::new();
            let (mut node, mut bi) = (n, end_index);
            while node != g.start {
                let state = &beam[node][bi];
                words.push(state.word.to_string());
                readings.push(self.reading_of(state.seq.as_slice()));
                node = state.prev_node;
                bi = state.prev_beam;
            }
            words.reverse();
            let word = words.concat();
            if results.iter().any(|c| c.word == word) { continue; }
            // Avoid filling the strip with sentences differing by one arbitrary
            // homophone (e.g. a sentence-final particle). Extra paths may reuse
            // single characters only in the same positions as the best path.
            if let Some(best) = results.first() {
                if words.iter().enumerate().any(|(i, part)| {
                    part.chars().count() == 1 && best.segments.get(i) != Some(part)
                }) { continue; }
            }
            readings.reverse();
            let reading = readings.join(" ");
            // Reject invalid paths instead of relabelling a different input.
            if crate::reviewed::reading(&word, &reading) != Some(reading.as_str()) { continue; }
            results.push(Candidate {
                word,
                original_word: None,
                reading,
                consumed: n,
                tier: TIER_COMPOSED,
                cost: end.cost,
                segments: words,
            });
        }
        Ok(results)
    }
}
