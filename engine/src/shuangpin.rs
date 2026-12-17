//! Xiaohe key assignments, raw key spans and reading alternatives.
use crate::protocol::{PART_SEPARATOR, SHUANGPIN_DISPLAY_KEYS, SHUANGPIN_DISPLAY_PATHS};
use crate::syllable::STANDARD;
use std::collections::HashMap;
use std::sync::OnceLock;

fn final_key(ending: &str) -> Option<char> {
    Some(match ending {
        "iu" => 'q', "ei" => 'w', "e" => 'e', "uan" => 'r', "ue" | "ve" => 't',
        "un" => 'y', "u" => 'u', "i" => 'i', "o" | "uo" => 'o', "ie" => 'p',
        "a" => 'a', "iong" | "ong" => 's', "ai" => 'd', "en" => 'f', "eng" => 'g',
        "ang" => 'h', "an" => 'j', "ing" | "uai" => 'k', "iang" | "uang" => 'l',
        "ou" => 'z', "ia" | "ua" => 'x', "ao" => 'c', "ui" | "v" => 'v',
        "in" => 'b', "iao" => 'n', "ian" => 'm', _ => return None,
    })
}

pub fn encode(syllable: &str) -> Option<String> {
    let first = syllable.chars().next()?;
    if !syllable.bytes().all(|c| c.is_ascii_lowercase()) { return None; }
    let (initial, ending) = if matches!(first, 'a' | 'e' | 'o') {
        match syllable.len() {
            1 => return Some(format!("{first}{first}")),
            2 => return Some(syllable.to_owned()),
            _ => (first, syllable),
        }
    } else if let Some(rest) = syllable.strip_prefix("zh") {
        ('v', rest)
    } else if let Some(rest) = syllable.strip_prefix("ch") {
        ('i', rest)
    } else if let Some(rest) = syllable.strip_prefix("sh") {
        ('u', rest)
    } else {
        (first, &syllable[1..])
    };
    Some(format!("{initial}{}", final_key(ending)?))
}

pub fn choices(keys: &str) -> Vec<&str> {
    if keys.len() == 1 {
        return vec![match keys { "v" => "zh", "i" => "ch", "u" => "sh", _ => keys }];
    }
    static PAIRS: OnceLock<HashMap<String, Vec<&'static str>>> = OnceLock::new();
    let pairs = PAIRS.get_or_init(|| {
        let mut pairs = HashMap::<_, Vec<_>>::new();
        for &syllable in STANDARD {
            if let Some(keys) = encode(syllable) { pairs.entry(keys).or_default().push(syllable); }
        }
        for values in pairs.values_mut() { values.sort_unstable(); }
        pairs
    });
    pairs.get(keys).cloned().unwrap_or_default()
}

/// Both the graph constraint and the displayed paths use these same raw key spans.
/// Only the display is capped; the graph always receives all readings of each pair.
pub fn decode(raw: &str, locks: &str) -> Option<(Vec<String>, Vec<i32>)> {
    if raw.is_empty() || !raw.bytes().all(|c| c.is_ascii_lowercase() || c == b'\'') {
        return None;
    }
    let mut selected = HashMap::new();
    for item in locks.split_terminator(';') {
        let (position, reading) = item.split_once('=')?;
        let position = position.parse::<usize>().ok()?;
        if selected.insert(position, reading).is_some() { return None; }
    }
    let display = raw.len() <= SHUANGPIN_DISPLAY_KEYS as usize;
    let mut parts = Vec::new();
    let mut spans = Vec::new();
    let mut options = Vec::new();
    let mut start = 0;
    while start < raw.len() {
        if raw.as_bytes()[start] == b'\'' { start += 1; continue; }
        let end = if raw.as_bytes().get(start + 1).is_some_and(|&c| c != b'\'') {
            start + 2
        } else { start + 1 };
        let (kind, readings) = if let Some(reading) = selected.remove(&start) {
            // A stale lock must never reinterpret the two keys currently under it.
            if end - start != 2 || encode(reading)? != raw[start..end] { return None; }
            ('=', vec![reading])
        } else {
            (if end == start + 1 { '^' } else { '|' }, choices(&raw[start..end]))
        };
        if readings.is_empty() { return None; }
        parts.push(format!("{kind}{start},{end},{}", readings.join(",")));
        if display {
            spans.extend_from_slice(&[start as i32, end as i32]);
            options.push(readings);
        }
        start = end;
    }
    if parts.is_empty() || !selected.is_empty() { return None; }
    let mut rows = vec![parts.join(&(PART_SEPARATOR as char).to_string())];
    if display {
        // Enumerate in key order, advancing the rightmost ambiguous pair first.
        let mut indices = vec![0; options.len()];
        for _ in 0..SHUANGPIN_DISPLAY_PATHS {
            let path: Vec<_> = options.iter().zip(&indices).map(|(values, &i)| values[i]).collect();
            rows.push(path.join("'"));
            let Some(i) = (0..indices.len()).rev().find(|&i| indices[i] + 1 < options[i].len()) else { break };
            indices[i] += 1;
            indices[i + 1..].fill(0);
        }
    }
    Some((rows, spans))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn stale_locks_do_not_select_an_unrelated_reading() {
        for lock in ["broken", "1=ni;", "0=ni;0=ni;", "0=hao;", "2=hao;", "9=ni;"] {
            assert!(decode("ni'hc", lock).is_none(), "{lock}");
        }
        let (rows, spans) = decode("ni'hc", "0=ni;3=hao;").unwrap();
        assert_eq!(spans, [0, 2, 3, 5]);
        assert_eq!(rows, ["=0,2,ni\u{1f}=3,5,hao", "ni'hao"]);
        assert!(decode("''", "").is_none());
    }

    #[test]
    fn display_limit_does_not_truncate_the_graph() {
        let keys = "ni".repeat(SHUANGPIN_DISPLAY_KEYS as usize / 2);
        let (rows, spans) = decode(&keys, "").unwrap();
        assert_eq!(spans.len(), keys.len());
        assert!(rows.len() > 1);
        let (rows, spans) = decode(&(keys + "v"), "").unwrap();
        assert_eq!(rows.len(), 1);
        assert!(rows[0].ends_with("^96,97,zh"));
        assert!(spans.is_empty());
    }
}
