//! Exact word and reading rules shared by dictionary compilation and sentence decoding.
use std::collections::{HashMap, HashSet};
use std::sync::LazyLock;

#[derive(Default)]
struct Policy {
    rejected_keys: HashSet<String>,
    excluded: HashSet<&'static str>,
    replacements: HashMap<&'static str, HashMap<&'static str, &'static str>>,
}

static RULES: LazyLock<Policy> = LazyLock::new(|| {
    let mut rules = Policy::default();
    for row in include_str!("../../data_sources/lexicon-corrections/reviewed.tsv").lines() {
        if row.is_empty() || row.starts_with('#') {
            continue;
        }
        let mut fields = row.split('\t');
        let word = fields.next().unwrap();
        match (fields.next(), fields.next(), fields.next()) {
            (Some(old), None, None) => {
                rules.excluded.insert(word);
                rules.rejected_keys.insert(old.replace(' ', ""));
            }
            (Some(old), Some(new), None) => {
                rules.rejected_keys.insert(old.replace(' ', ""));
                rules.replacements.entry(word).or_default().insert(old, new);
            }
            _ => panic!("invalid reviewed phrase: {row}"),
        }
    }
    rules
});

pub(crate) fn reading<'a>(word: &str, input: &'a str) -> Option<&'a str> {
    if RULES.excluded.contains(word) {
        return None;
    }
    Some(RULES.replacements.get(word).and_then(|r| r.get(input)).copied().unwrap_or(input))
}

// Do not substitute a new blind split for a rejected phrase. Explicit
// syllable boundaries, dictionary entries and user words remain available.
pub(crate) fn rejected_key(key: &str) -> bool {
    RULES.rejected_keys.contains(key)
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn exact_readings_only() {
        assert_eq!(reading("用不了", "yong bu le"), Some("yong bu liao"));
        assert_eq!(reading("图书管", "tu shu guan"), None);
        assert_eq!(reading("图书管理", "tu shu guan li"), Some("tu shu guan li"));
        for (word, rules) in &RULES.replacements {
            for new in rules.values() {
                assert_eq!(word.chars().count(), new.split_whitespace().count());
                assert_eq!(reading(word, new), Some(*new));
            }
        }
    }
}
