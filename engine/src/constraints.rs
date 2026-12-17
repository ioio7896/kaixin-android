//! Editor wire format. Offsets refer to ASCII raw keys before separators are skipped.
use crate::graph::Part;
use crate::protocol::PART_SEPARATOR;

pub fn parse_parts(encoded: &str) -> Option<Vec<Part>> {
    parse(encoded, None)
}

pub(crate) fn for_input(encoded: &str, raw: &str) -> Option<Vec<Part>> {
    if !raw.is_ascii() {
        return None;
    }
    parse(encoded, Some(raw))
}

fn parse(encoded: &str, raw: Option<&str>) -> Option<Vec<Part>> {
    let mut parts = Vec::new();
    let mut previous = 0;
    for item in encoded.split(PART_SEPARATOR as char) {
        let mut chars = item.chars();
        let kind = chars.next()?;
        let mut fields = chars.as_str().splitn(3, ',');
        let start: usize = fields.next()?.parse().ok()?;
        let end: usize = fields.next()?.parse().ok()?;
        let text = fields.next()?;
        if start < previous || start >= end {
            return None;
        }
        if let Some(keys) = raw {
            let span = keys.get(start..end)?;
            if !keys.get(previous..start)?.bytes().all(|b| b == b'\'')
                || span.contains('\'')
                || (kind == '~' && !text.is_empty() && text != span)
            {
                return None;
            }
        }
        previous = end;
        let spelling = |s: &str| !s.is_empty() && s.bytes().all(|c| c.is_ascii_lowercase());
        parts.push(match kind {
            '~' => Part::Raw { start, end },
            '=' if spelling(text) => Part::Locked {
                start,
                end,
                reading: text.into(),
            },
            '^' if spelling(text) => Part::LockedPrefix {
                start,
                end,
                prefix: text.into(),
            },
            '|' if text.split(',').all(spelling) => Part::Alternatives {
                start,
                end,
                readings: text.split(',').map(String::from).collect(),
            },
            _ => return None,
        });
    }
    if let Some(keys) = raw {
        if !keys[previous..].bytes().all(|b| b == b'\'') {
            return None;
        }
    }
    Some(parts)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_separators_can_be_uncovered() {
        let split = "=0,2,ni\u{1f}~3,6,hao";
        assert!(for_input(split, "ni'hao").is_some());
        assert!(for_input(split, "nixhao").is_none());
        assert!(for_input(split, "ni'hao'").is_some());
        assert!(for_input(split, "ni'hei").is_none());
        for row in [
            "~0,6,",
            "=2,2,ni",
            "|0,5,ni,",
            "~0,2,ni\u{1f}=1,5,hao",
            "^0,5,",
            "~0,3,",
        ] {
            assert!(for_input(row, "nihao").is_none(), "{row}");
        }
    }
}
