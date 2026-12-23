//! Chinese query orchestration: reuse graph walks, collect matches, rank and supplement.
use super::*;

mod ranking;

struct RawCandidate<'a> {
    front: u8,
    // Kept separately from tier because a learned pin can also be a completion.
    secondary_single: bool,
    score: u16,
    word: Cow<'a, str>,
    word_chars: u16,
    seq: SylBuf,
    reading: Option<String>,
    consumed: usize,
    tier: i32,
    cost: i32,
    segments: Vec<String>,
}

impl Engine {
    pub(super) fn chinese(&self, req: &Request, cancel: &QueryCancellation<'_>) -> Result<(Vec<Candidate>, bool), QueryCancelled> {
        let numeric = req.mode == MODE_NINE;
        let limit = req.limit.max(1);
        let creation = req.flags & F_CREATION != 0;
        let constrained = req.parts.is_some();
        let opt = self.options(req.flags, numeric);
        let cache_flags = req.flags & !F_TRADITIONAL;
        let prior = if creation { None } else {
            self.cache.lock().unwrap_or_else(|p| p.into_inner()).as_ref()
                .filter(|c| c.mode == req.mode && c.flags == cache_flags && c.parts == req.parts).cloned()
        };
        let g = Graph::build_incremental(&self.dict.syllables, req.raw, numeric, req.parts.clone(), opt,
            prior.as_ref().map(|c| (c.raw.as_str(), c.graph_rows.as_slice())));
        let n = g.len;
        if g.start >= n {
            return Ok((Vec::new(), false));
        }
        let user = self.user();
        cancel.check()?;
        let ctx = Context::new(req, &self.dict);
        let sentence = !creation && req.flags & F_SENTENCE != 0;
        let names = !creation && req.flags & F_NAMES != 0;
        let complete_nine = numeric && !creation && req.flags & (F_NINE_COMPLETION | F_FULL) == (F_NINE_COMPLETION | F_FULL);
        // Reuse the bounded dictionary completion walk after three complete
        // syllables, before the next initial has been entered.
        let complete_letters = !numeric && !constrained && !creation && opt.full
            && g.start == 0 && n >= 6 && g.raw.bytes().all(|b| b.is_ascii_lowercase());
        let previous = prior.filter(|cached| {
            cached.index_revision == user.index_revision
                && cached.custom_words_revision == user.custom_words_revision
                && (g.raw == cached.raw || !constrained && g.raw.starts_with(&cached.raw))
        });
        enum HitsRef<'a> {
            Reused(&'a [RangeHit]),
            NewCache(Arc<QueryCache>),
            Owned(Vec<RangeHit>),
        }
        let hits_storage = if let Some(cached) = previous.as_ref().filter(|cached| cached.raw == g.raw) {
            HitsRef::Reused(&cached.hits)
        } else {
            let starts = if sentence { g.reachable() } else { vec![g.start] };
            let mut built_hits = Vec::new();
            let mut completed = (!creation && !constrained).then(CompletedWalks::default);
            self.collect_hits(
                &g, &user, &starts, names, complete_nine || complete_letters, &mut built_hits, cancel,
                previous.as_deref(), &mut completed,
            )?;
            if numeric && !creation {
                // Mark early completion hits before storing in QueryCache so pass-2 cache hits stay zero-copy.
                for hit in &mut built_hits {
                    cancel.step()?;
                    if hit.src == Src::Dict && hit.start == g.start && hit.end == n
                        && (2..=3).contains(&hit.info.full) && hit.info.abbr == 0
                        && hit.info.prefix == 1 && hit.info.automatic_prefix
                    {
                        hit.completion = true;
                    }
                }
            }
            if !creation {
                // Appending can change syllables near the end, even after skipped apostrophes.
                let can_reach_tail = if constrained { Vec::new() }
                    else { g.can_reach_tail(n.saturating_sub(MAX_SYLLABLE_LEN)) };
                let next = Arc::new(QueryCache {
                    mode: req.mode,
                    flags: cache_flags,
                    raw: g.raw.clone(),
                    parts: req.parts.clone(),
                    index_revision: user.index_revision,
                    sentence: Mutex::new(None),
                    graph_rows: if constrained { Vec::new() } else { g.owned_rows() },
                    custom_words_revision: user.custom_words_revision,
                    hits: built_hits,
                    can_reach_tail,
                    completed: completed.unwrap_or_default(),
                });
                {
                    let mut guard = self.cache.lock().unwrap_or_else(|p| p.into_inner());
                    cancel.check()?;
                    *guard = Some(Arc::clone(&next));
                }
                HitsRef::NewCache(next)
            } else {
                HitsRef::Owned(built_hits)
            }
        };
        let hits: &[RangeHit] = match &hits_storage {
            HitsRef::Reused(slice) => slice,
            HitsRef::NewCache(cache) => &cache.hits,
            HitsRef::Owned(vec) => vec,
        };
        let correct_spelling = req.flags & F_SPELLING_CORRECTION != 0;
        let corrections_enabled = !numeric && !constrained && !creation && req.flags & F_FULL != 0
            && (correct_spelling || !req.touch_corrections.is_empty())
            && (4..=32).contains(&req.raw.len()) && req.raw.bytes().all(|b| b.is_ascii_lowercase());

        let exact_single_syllable = !numeric
            && !creation
            && opt.full
            && g.start == 0
            && !constrained
            && g.raw.bytes().all(|b| b.is_ascii_lowercase())
            && self.dict.syllables.standard_id(&g.raw).is_some();
        // Keep the graph intact: "an" can also mean "ai ni", and "xian" can
        // represent "xi an". Only filter single characters during expansion.
        let match_single = exact_single_syllable && req.flags & F_SINGLE_FREE == 0;
        let smart = req.flags & F_SINGLE_SMART != 0;
        let single_full_dict_hit = |hit: &RangeHit| {
            !numeric
                && !creation
                && opt.full
                && hit.src == Src::Dict
                && hit.start == g.start
                && hit.end == n
                && hit.info.tier() == TIER_EXACT_FULL
                && hit.info.full == 1
        };
        let better_candidate = |old_consumed: usize, old_tier: i32, old_cost: i32,
                                new_consumed: usize, new_tier: i32, new_cost: i32| {
            if new_consumed != old_consumed {
                return new_consumed > old_consumed;
            }
            if exact_single_syllable && new_consumed == n {
                let old_exact = old_tier <= TIER_EXACT_FULL;
                let new_exact = new_tier <= TIER_EXACT_FULL;
                if new_exact != old_exact {
                    return new_exact;
                }
            }
            new_cost < old_cost
        };

        let mut by_word: FxHashMap<Cow<'_, str>, usize> = FxHashMap::default();
        let mut list: Vec<RawCandidate<'_>> = Vec::new();
        fn push_raw<'a>(
            list: &mut Vec<RawCandidate<'a>>,
            by_word: &mut FxHashMap<Cow<'a, str>, usize>,
            c: RawCandidate<'a>,
            better: &impl Fn(usize, i32, i32, usize, i32, i32) -> bool,
        ) {
            if let Some(&i) = by_word.get(c.word.as_ref()) {
                let old = &list[i];
                if better(old.consumed, old.tier, old.cost, c.consumed, c.tier, c.cost) {
                    list[i] = c;
                }
            } else {
                let key = match &c.word {
                    Cow::Borrowed(s) => Cow::Borrowed(*s),
                    Cow::Owned(s) => Cow::Owned(s.clone()),
                };
                by_word.insert(key, list.len());
                list.push(c);
            }
        }

        let direct = || hits.iter().filter(|h| h.start == g.start && !h.completion);
        // Completion filters against all direct words, including those outside the returned list.
        let range_limit = if complete_nine { usize::MAX } else { limit.max(MIN_DIRECT_RANGE_LIMIT) };
        let bonus_rows = if direct().any(|h| h.src == Src::Dict && !single_full_dict_hit(h) && h.hi - h.lo > range_limit) {
            let personal = hits.iter().filter(|hit| hit.start == g.start && hit.src == Src::User)
                .flat_map(|hit| hit.lo..hit.hi).map(|row| user.word_at(row).word.as_str());
            self.bonus_rows(personal, &user, &ctx, cancel)?
        } else {
            Vec::new()
        };
        let mut may_have_more = false;
        for hit in direct() {
            let hit_limit = if single_full_dict_hit(hit) { usize::MAX } else { range_limit };
            let take = self.frequency_take(hit, hit_limit, cancel)?;
            may_have_more |= take < hit.hi - hit.lo;
            let tier_base = hit.info.tier();
            let end = hit.end;
            let other_reading = match_single &&
                (end != n || tier_base != TIER_EXACT_FULL || hit.info.full != 1);
            self.for_each_expanded(hit, &user, take, &ctx, &bonus_rows, cancel, |word, seq, cost, score, pinned| {
                let secondary_single = other_reading && word.chars().nth(1).is_none();
                if secondary_single && !smart {
                    return;
                }
                let tier = if pinned { TIER_USER } else { tier_base };
                if let Some(&i) = by_word.get(word) {
                    let old = &list[i];
                    let replace = if old.secondary_single != secondary_single {
                        !secondary_single
                    } else {
                        better_candidate(old.consumed, old.tier, old.cost, end, tier, cost)
                    };
                    if replace {
                        list[i].secondary_single = secondary_single;
                        list[i].score = score;
                        list[i].seq = seq;
                        list[i].reading = None;
                        list[i].consumed = end;
                        list[i].tier = tier;
                        list[i].cost = cost;
                        list[i].segments.clear();
                    }
                } else {
                    let word_chars = word.chars().count() as u16;
                    by_word.insert(Cow::Borrowed(word), list.len());
                    list.push(RawCandidate {
                        front: 10,
                        secondary_single,
                        score,
                        word: Cow::Borrowed(word),
                        word_chars,
                        seq,
                        reading: None,
                        consumed: end,
                        tier,
                        cost,
                        segments: Vec::new(),
                    });
                }
            })?;
        }

        // A whole word for the entire input (including its unfinished last
        // syllable) is stronger evidence than a sequence of homophones.
        // Leave explicit segmentation and long sentence decoding intact.
        let has_whole_word = list.iter().any(|c| {
            c.consumed == n && (2..=5).contains(&c.word_chars) && c.tier <= TIER_PREFIX
                && (c.tier <= TIER_EXACT_FULL || c.score >= COMMON_SCORE)
        });
        let mut completed_word = false;
        if complete_letters && !has_whole_word && !list.iter().any(|c| c.consumed == n) {
            for hit in hits.iter().filter(|h| h.completion && h.info.full == 3) {
                for i in hit.lo..hit.hi.min(hit.lo + 32) {
                    cancel.step()?;
                    let entry = self.dict.entry(i);
                    if entry.len != 4 || entry.score < 6000 { continue; }
                    let word = self.dict.word(entry.word);
                    if user.is_blocked(word) { continue; }
                    let seq = self.dict.entry_syllables_buf(&entry);
                    let cost = base_cost(entry.score) + WORD_COST
                        - user.bonus(word, seq.as_slice(), ctx.query_time) - ctx.bonus(&user, word);
                    push_raw(&mut list, &mut by_word, RawCandidate {
                        front: 10, secondary_single: false, score: entry.score,
                        word: Cow::Borrowed(word), word_chars: 4, seq, reading: None,
                        consumed: n, tier: TIER_PREFIX, cost, segments: Vec::new(),
                    }, &better_candidate);
                    completed_word = true;
                }
            }
        }
        let reviewed_split = !numeric && crate::reviewed::rejected_key(&g.raw);
        if sentence && (constrained || !(has_whole_word || completed_word || reviewed_split)) {
            let basic_ctx = req.flags & F_BASIC_CONTEXT != 0;
            // The sentence does not depend on the page size. Reuse it for
            // supplemental ranking only with identical context and score time.
            let cache = match &hits_storage {
                HitsRef::Reused(_) => previous.as_deref(),
                HitsRef::NewCache(c) => Some(c.as_ref()),
                HitsRef::Owned(_) => None,
            };
            let revisions = (user.words_revision, user.context_revision, ctx.query_time);
            let cached = cache.and_then(|c| {
                let guard = c.sentence.lock().unwrap_or_else(|p| p.into_inner());
                guard.as_ref().filter(|s| s.revisions == revisions && s.prev2 == req.prev2
                    && s.prev == req.prev).map(|s| s.result.clone())
            });
            let sentence = if let Some(result) = cached { result } else {
                let result = self.compose(&g, hits, &user, &ctx, basic_ctx, cancel)?;
                if let Some(c) = cache {
                    *c.sentence.lock().unwrap_or_else(|p| p.into_inner()) = Some(CachedSentence {
                        prev2: req.prev2.into(), prev: req.prev.into(), revisions, result: result.clone(),
                    });
                }
                result
            };
            // A direct match already provides a full-length choice. Do not
            // crowd short inputs or exact dictionary words with speculative splits.
            let direct_full = list.iter().any(|c| c.consumed == n && c.tier <= TIER_EXACT_FULL);
            for (index, c) in sentence.into_iter().enumerate() {
                if index > 0 && (direct_full || c.word.chars().count() < 3) { continue; }
                let duplicate = by_word.get(c.word.as_str()).is_some_and(|&i| list[i].consumed == n);
                if !duplicate && !user.is_blocked(&c.word) {
                    let word_chars = c.word.chars().count() as u16;
                    push_raw(&mut list, &mut by_word, RawCandidate {
                        front: 10,
                        secondary_single: false,
                        score: 0,
                        word: Cow::Owned(c.word),
                        word_chars,
                        seq: SylBuf::empty(),
                        reading: Some(c.reading),
                        consumed: c.consumed,
                        tier: c.tier,
                        cost: c.cost,
                        segments: c.segments,
                    }, &better_candidate);
                }
            }
        }

        if !constrained && !creation {
            let lower = &g.raw;
            for (word, pinned) in user.aliases(lower, numeric) {
                cancel.step()?;
                if user.is_blocked(word) {
                    continue;
                }
                let word_chars = word.chars().count() as u16;
                push_raw(&mut list, &mut by_word, RawCandidate {
                    front: 10,
                    secondary_single: false,
                    score: 0,
                    word: Cow::Borrowed(word.as_str()),
                    word_chars,
                    seq: SylBuf::empty(),
                    reading: Some(String::new()),
                    consumed: n,
                    tier: if *pinned { TIER_USER } else { TIER_EXACT_SHORT },
                    cost: if *pinned { -3_000 } else { 0 },
                    segments: Vec::new(),
                }, &better_candidate);
            }
            let letters = lower.len() >= 2 && lower.bytes().all(|b| b.is_ascii_lowercase());
            if !numeric && letters && req.flags & F_MIXED_ENGLISH != 0 {
                let full_chinese = list.iter().any(|c| c.consumed == n);
                for c in self.alpha_matches(lower, &user, !full_chinese, ctx.query_time, cancel)? {
                    cancel.step()?;
                    let word_chars = c.word.chars().count() as u16;
                    push_raw(&mut list, &mut by_word, RawCandidate {
                        front: 10,
                        secondary_single: false,
                        score: 0,
                        word: Cow::Owned(c.word),
                        word_chars,
                        seq: SylBuf::empty(),
                        reading: Some(c.reading),
                        consumed: c.consumed,
                        tier: c.tier,
                        cost: c.cost,
                        segments: c.segments,
                    }, &better_candidate);
                }
            }
        }

        cancel.check()?;
        may_have_more |= ranking::Ranking {
            numeric,
            unrestricted: !constrained && !creation,
            abbreviations: opt.abbreviations,
            exact_single_syllable,
            corrections_enabled,
            limit,
            query_time: ctx.query_time,
        }.apply(&mut list, &g, &user, cancel)?;
        let mut final_list: Vec<Candidate> = Vec::with_capacity(limit.min(list.len()) + CORRECTION_LIMIT);
        let materialize = |raw: RawCandidate<'_>| Candidate {
            reading: raw.reading.unwrap_or_else(|| self.reading_of(raw.seq.as_slice())),
            word: raw.word.into_owned(),
            original_word: None,
            consumed: raw.consumed,
            tier: raw.tier,
            cost: raw.cost,
            segments: raw.segments,
        };

        let run_corrections = corrections_enabled && !hits.iter().any(|hit| {
            hit.src == Src::Dict && hit.start == g.start && hit.end == n
                && hit.info.tier() == TIER_EXACT_FULL && self.dict.entry(hit.lo).score >= COMMON_SCORE
        });

        if run_corrections {
            let existing_full: FxHashSet<&str> = list
                .iter()
                .filter(|c| c.consumed == n)
                .map(|c| c.word.as_ref())
                .collect();
            let corrections = self.corrected(req, &user, &ctx, &existing_full, correct_spelling, cancel)?;
            if !corrections.is_empty() {
                let words: FxHashSet<&str> = corrections.iter().map(|c| c.word.as_str()).collect();
                let mut inserted = false;
                for raw in list {
                    if words.contains(raw.word.as_ref()) {
                        continue;
                    }
                    if !inserted && raw.consumed < n {
                        final_list.extend(corrections.iter().cloned());
                        inserted = true;
                        if final_list.len() >= limit {
                            break;
                        }
                    }
                    final_list.push(materialize(raw));
                    if final_list.len() >= limit {
                        break;
                    }
                }
                if !inserted && final_list.len() < limit {
                    final_list.extend(corrections);
                }
            } else {
                for raw in list.into_iter().take(limit) {
                    final_list.push(materialize(raw));
                }
            }
        } else {
            for raw in list.into_iter().take(limit) {
                final_list.push(materialize(raw));
            }
        }

        if complete_nine {
            let slots = (limit - usize::from(!final_list.is_empty())).min(NINE_COMPLETION_LIMIT);
            let completions = self.nine_completions(&hits, &user, &ctx, &by_word, slots, cancel)?;
            final_list.truncate(limit - completions.len());
            final_list.extend(completions);
        }
        final_list.truncate(limit);
        // Check the limit before conversion can filter out blocked display forms.
        may_have_more |= final_list.len() >= limit;
        Ok((final_list, may_have_more))
    }
}
