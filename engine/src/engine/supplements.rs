//! Spelling corrections and optional nine-key completions.

use super::*;

impl Engine {
    pub(super) fn corrected(
        &self, req: &Request, user: &UserModel, ctx: &Context, existing: &FxHashSet<&str>, spelling: bool,
        cancel: &QueryCancellation<'_>,
    ) -> Result<Vec<Candidate>, QueryCancelled> {
        cancel.check()?;
        let variants = crate::correction::variants(&self.dict.syllables, req.raw, spelling, req.touch_corrections);
        if variants.is_empty() {
            return Ok(Vec::new());
        }
        let mut best: FxHashMap<String, Candidate> = FxHashMap::default();
        let opt = Options { full: true, abbreviations: false, double_initials: false, fuzzy_mask: 0 };
        let mut budget = 20_000;
        let mut hits = Vec::new();
        for (variant, penalty) in variants {
            cancel.check()?;
            let g = Graph::build(&self.dict.syllables, &variant, false, None, opt);
            hits.clear();
            let mut walker = Walker {
                idx: &self.dict,
                dict_first: Some(&self.dict),
                g: &g,
                src: Src::Dict,
                start: g.start,
                budget: &mut budget,
                out: &mut hits,
                plain_only: true,
                complete_nine: false,
                cancel,
            };
            walker.walk(g.start, 0, 0, self.dict.size(), PathInfo::default())?;
            for hit in hits.iter().filter(|h| h.end == g.len && h.info.full >= 2 && h.info.prefix == 0) {
                for i in hit.lo..hit.hi.min(hit.lo + 4) {
                    cancel.step()?;
                    let entry = self.dict.entry(i);
                    let word = self.dict.word(entry.word);
                    if entry.score < 1_000 || existing.contains(word) || user.is_blocked(word) {
                        continue;
                    }
                    let seq = self.dict.entry_syllables_buf(&entry);
                    let cost = base_cost(entry.score) + WORD_COST + penalty
                        - user.bonus(word, seq.as_slice(), ctx.query_time) - ctx.bonus(user, word);
                    if best.get(word).is_none_or(|old| cost < old.cost) {
                        best.insert(word.to_string(), Candidate {
                            word: word.to_string(),
                            original_word: None,
                            reading: self.reading_of(seq.as_slice()),
                            consumed: req.raw.len(),
                            tier: TIER_FUZZY,
                            cost,
                            segments: Vec::new(),
                        });
                    }
                }
            }
            if budget == 0 {
                break;
            }
        }
        let mut found: Vec<Candidate> = best.into_values().collect();
        cancel.check()?;
        found.sort_by(|a, b| a.cost.cmp(&b.cost).then(a.word.cmp(&b.word)));
        found.truncate(CORRECTION_LIMIT);
        Ok(found)
    }

    pub(super) fn nine_completions(
        &self, hits: &[RangeHit], user: &UserModel, ctx: &Context, existing: &FxHashMap<Cow<'_, str>, usize>, limit: usize,
        cancel: &QueryCancellation<'_>,
    ) -> Result<Vec<Candidate>, QueryCancelled> {
        if limit == 0 {
            return Ok(Vec::new());
        }
        let mut best: Vec<Candidate> = Vec::with_capacity(limit + 1);
        for hit in hits.iter().filter(|hit| hit.completion) {
            for i in hit.lo..hit.hi {
                cancel.step()?;
                let entry = self.dict.entry(i);
                if !(3..=4).contains(&entry.len) || entry.score < COMMON_SCORE {
                    continue;
                }
                let word = self.dict.word(entry.word);
                if existing.contains_key(word) || user.is_blocked(word) || word.chars().count() != entry.len as usize {
                    continue;
                }
                let seq = self.dict.entry_syllables_buf(&entry);
                let cost = base_cost(entry.score) + WORD_COST + hit.info.penalty
                    - user.bonus(word, seq.as_slice(), ctx.query_time) - ctx.bonus(user, word);
                if let Some(old) = best.iter().position(|c| c.word == word) {
                    if best[old].cost <= cost {
                        continue;
                    }
                    best.remove(old);
                } else if best.len() == limit && best.last().is_some_and(|c| (cost, word) >= (c.cost, c.word.as_str())) {
                    continue;
                }
                best.push(Candidate {
                    word: word.to_string(),
                    original_word: None,
                    reading: self.reading_of(seq.as_slice()),
                    consumed: hit.end,
                    tier: TIER_PREFIX,
                    cost,
                    segments: Vec::new(),
                });
                best.sort_by(|a, b| a.cost.cmp(&b.cost).then(a.word.cmp(&b.word)));
                best.truncate(limit);
            }
        }
        Ok(best)
    }
}
