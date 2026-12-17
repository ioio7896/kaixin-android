//! English, emoji and next-word suggestions.

use super::*;

impl Engine {
    pub(super) fn alpha_matches(
        &self, code: &str, user: &UserModel, completions: bool, query_time: u64, cancel: &QueryCancellation<'_>,
    ) -> Result<Vec<Candidate>, QueryCancelled> {
        let mut out = Vec::new();
        let range = self.dict.alpha_prefix(code);
        let mut prefix_rows = Vec::new();
        for i in range {
            cancel.step()?;
            let (code_id, word_id, score, kind) = self.dict.alpha(i);
            if kind == ALPHA_EMOJI {
                continue;
            }
            let row_code = self.dict.word(code_id);
            let word_ref = self.dict.word(word_id);
            if user.is_blocked(word_ref) {
                continue;
            }
            let word = word_ref.to_string();
            let english = kind == ALPHA_ENGLISH;
            let personal = user.english_bonus_lower(row_code, query_time);
            if row_code == code {
                let extra = if english { 380 } else { 120 };
                out.push(Candidate {
                    consumed: code.len(),
                    tier: TIER_EXACT_FULL,
                    cost: base_cost(score) + extra + WORD_COST - personal,
                    reading: String::new(),
                    segments: Vec::new(),
                    original_word: None,
                    word,
                });
            } else if completions {
                prefix_rows.push(Candidate {
                    consumed: code.len(),
                    tier: TIER_PREFIX,
                    cost: base_cost(score) + 500 + WORD_COST - personal,
                    reading: String::new(),
                    segments: Vec::new(),
                    original_word: None,
                    word,
                });
            }
        }
        cancel.check()?;
        prefix_rows.sort_by_key(|c| c.cost);
        prefix_rows.truncate(16);
        out.extend(prefix_rows);
        Ok(out)
    }

    /// Emoji keywords use the selected Chinese word, never its spelling.
    pub fn emoji_suggestions(&self, word: &str) -> Vec<String> {
        let lookup = |term: &str| {
            if term.is_empty() {
                return Vec::new();
            }
            self.dict.alpha_prefix(term)
                .map(|i| self.dict.alpha(i))
                .take_while(|(code, _, _, _)| self.dict.word(*code) == term)
                .filter(|(_, _, _, kind)| *kind == ALPHA_EMOJI)
                .map(|(_, id, _, _)| self.dict.word(id).to_string())
                .collect()
        };
        let exact = lookup(word);
        if !exact.is_empty() {
            return exact;
        }
        let stem = word.trim_end_matches(['的', '了', '啊', '呀']);
        let stem = ["非常", "特别", "真的", "好", "很", "太", "真", "超"]
            .into_iter()
            .find_map(|prefix| stem.strip_prefix(prefix).filter(|rest| rest.chars().count() >= 2))
            .unwrap_or(stem);
        if stem != word && stem.chars().count() >= 2 { lookup(stem) } else { Vec::new() }
    }

    pub(super) fn english(&self, raw: &str, limit: usize, cancel: &QueryCancellation<'_>) -> Result<Vec<Candidate>, QueryCancelled> {
        let code: String = raw.chars().filter(|c| c.is_ascii_alphabetic()).collect::<String>().to_ascii_lowercase();
        if code.is_empty() {
            return Ok(Vec::new());
        }
        let user = self.user();
        cancel.check()?;
        let query_time = now();
        let mut best: FxHashMap<String, Candidate> = FxHashMap::default();
        let mut add = |c: Candidate| {
            let key = c.word.to_lowercase();
            if best.get(&key).is_none_or(|old| c.cost < old.cost) {
                best.insert(key, c);
            }
        };
        for i in self.dict.alpha_prefix(&code) {
            cancel.step()?;
            let (code_id, word_id, score, kind) = self.dict.alpha(i);
            if kind != ALPHA_ENGLISH {
                continue;
            }
            let row_code = self.dict.word(code_id);
            let word_ref = self.dict.word(word_id);
            if user.is_blocked(word_ref) {
                continue;
            }
            let word = word_ref.to_string();
            let extra = if row_code == code { 0 } else { 200 + 10 * (row_code.len() - code.len()) as i32 };
            add(Candidate {
                cost: base_cost(score) + extra - user.english_bonus_lower(row_code, query_time),
                consumed: raw.len(),
                tier: if extra == 0 { TIER_EXACT_FULL } else { TIER_PREFIX },
                reading: String::new(),
                segments: Vec::new(),
                original_word: None,
                word,
            });
        }
        for (word, bonus) in user.english_prefix(&code, query_time) {
            cancel.step()?;
            if user.is_blocked(&word) {
                continue;
            }
            let exact = word.to_lowercase() == code;
            add(Candidate {
                cost: base_cost(3_000) + if exact { 0 } else { 200 } - bonus,
                consumed: raw.len(),
                tier: if exact { TIER_EXACT_FULL } else { TIER_PREFIX },
                reading: String::new(),
                segments: Vec::new(),
                original_word: None,
                word,
            });
        }
        let mut list: Vec<Candidate> = best.into_values().collect();
        cancel.check()?;
        list.sort_by(|a, b| a.cost.cmp(&b.cost).then(a.word.len().cmp(&b.word.len())));
        list.truncate(limit.max(1));
        Ok(list)
    }

    /// Next-word suggestions after the last committed words.
    pub fn predict(&self, prev2: &str, prev: &str, limit: usize, basic: bool) -> Vec<String> {
        let user = self.user();
        let mut scores: FxHashMap<String, u32> = FxHashMap::default();
        for (word, weight) in user.predict(prev2, prev) {
            if user.is_blocked(&word) {
                continue;
            }
            *scores.entry(word).or_default() += weight * 100;
        }
        if basic {
            if let Some(id) = self.dict.word_id(prev) {
                for (next, weight) in self.dict.collocations(id) {
                    let next_word = self.dict.word(next);
                    if user.is_blocked(next_word) {
                        continue;
                    }
                    *scores.entry(next_word.to_string()).or_default() += weight;
                }
            }
        }
        let mut list: Vec<(String, u32)> = scores.into_iter().collect();
        list.sort_by(|a, b| b.1.cmp(&a.1).then(a.0.cmp(&b.0)));
        list.into_iter().take(limit).map(|(w, _)| w).collect()
    }
}
