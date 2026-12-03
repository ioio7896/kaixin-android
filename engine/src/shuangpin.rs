//! Xiaohe key assignments, raw key spans and reading alternatives.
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
    let locks: HashMap<usize, &str> = locks.split_terminator(';').filter_map(|item| {
        let (start, reading) = item.split_once('=')?;
        Some((start.parse().ok()?, reading))
    }).collect();
    let mut parts = Vec::new();
    let mut spans = Vec::new();
    let mut options = Vec::new();
    let mut start = 0;
    while start < raw.len() {
        if raw.as_bytes()[start] == b'\'' { start += 1; continue; }
        let end = if raw.as_bytes().get(start + 1).is_some_and(|&c| c != b'\'') {
            start + 2
        } else { start + 1 };
        let (kind, readings) = if let Some(&reading) = locks.get(&start) {
            ('=', vec![reading])
        } else {
            (if end == start + 1 { '^' } else { '|' }, choices(&raw[start..end]))
        };
        if readings.is_empty() { return None; }
        parts.push(format!("{kind}{start},{end},{}", readings.join(",")));
        if raw.len() <= 96 {
            spans.extend_from_slice(&[start as i32, end as i32]);
            options.push(readings);
        }
        start = end;
    }
    let mut rows = vec![parts.join("\u{1f}")];
    if raw.len() <= 96 {
        // Enumerate in key order, advancing the rightmost ambiguous pair first.
        let mut indices = vec![0; options.len()];
        for _ in 0..8 {
            let path: Vec<_> = options.iter().zip(&indices).map(|(values, &i)| values[i]).collect();
            rows.push(path.join("'"));
            let Some(i) = (0..indices.len()).rev().find(|&i| indices[i] + 1 < options[i].len()) else { break };
            indices[i] += 1;
            indices[i + 1..].fill(0);
        }
    }
    Some((rows, spans))
}
