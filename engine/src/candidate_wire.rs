//! Candidate frames: KX, version, flags, u32 row count, then little-endian rows.
//! Strings are length-prefixed UTF-8. There are no pointers into the dictionary.
use crate::cancellation::{QueryCancellation, QueryCancelled};
use crate::engine::Candidate;
use crate::protocol::CANDIDATE_VERSION;

pub(crate) fn write_text(out: &mut Vec<u8>, text: &str) {
    out.extend_from_slice(&(text.len() as u32).to_le_bytes());
    out.extend_from_slice(text.as_bytes());
}

pub(crate) fn encode(
    candidates: &[Candidate],
    more: bool,
    cancel: &QueryCancellation<'_>,
) -> Result<Vec<u8>, QueryCancelled> {
    cancel.check()?;
    let mut out = Vec::with_capacity(8 + candidates.len() * 48);
    out.extend_from_slice(b"KX");
    out.extend_from_slice(&[CANDIDATE_VERSION, u8::from(more)]);
    out.extend_from_slice(&(candidates.len() as u32).to_le_bytes());
    for c in candidates {
        cancel.step()?;
        out.extend_from_slice(&(c.consumed as u32).to_le_bytes());
        out.extend_from_slice(&c.tier.to_le_bytes());
        out.extend_from_slice(&100_000i32.saturating_sub(c.cost).to_le_bytes());
        write_text(&mut out, &c.word);
        write_text(&mut out, c.original_word.as_deref().unwrap_or(""));
        write_text(&mut out, &c.reading);
        out.extend_from_slice(&(c.segments.len() as u32).to_le_bytes());
        for segment in &c.segments {
            write_text(&mut out, segment);
        }
    }
    cancel.check()?;
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::protocol::{TIER_COMPOSED, TIER_USER};
    use std::sync::atomic::AtomicU64;

    #[test]
    fn matches_android_fixture() {
        let candidates = [
            Candidate {
                word: "開心".into(),
                original_word: Some("开心".into()),
                reading: "kai'xin".into(),
                consumed: 6,
                tier: TIER_COMPOSED,
                cost: 123,
                segments: vec!["开".into(), "心".into()],
            },
            Candidate {
                word: "🌟".into(),
                original_word: None,
                reading: String::new(),
                consumed: 2,
                tier: TIER_USER,
                cost: 101_000,
                segments: vec![],
            },
        ];
        let frame = encode(&candidates, true, &QueryCancellation::none()).unwrap();
        assert_eq!(frame, include_bytes!("../tests/fixtures/candidates.bin").as_slice());
    }

    #[test]
    fn empty_and_cancelled_are_distinct() {
        let generation = AtomicU64::new(2);
        let cancelled = QueryCancellation::from_atomic(&generation, 1);
        assert!(encode(&[], false, &cancelled).is_err());
        let empty = encode(&[], false, &QueryCancellation::none()).unwrap();
        assert_eq!(empty, [75, 88, CANDIDATE_VERSION, 0, 0, 0, 0, 0]);
    }

    #[test]
    #[ignore = "manual release-mode throughput measurement"]
    fn batch_encoding() {
        use std::{hint::black_box, time::Instant};
        let row = Candidate {
            word: "开心".into(),
            original_word: None,
            reading: "kai xin".into(),
            consumed: 6,
            tier: TIER_USER,
            cost: 100,
            segments: vec![],
        };
        for size in [24, 72, 256, 1024] {
            let batch = vec![row.clone(); size];
            let iterations = 1_000_000 / size;
            let cancel = QueryCancellation::none();
            let started = Instant::now();
            for _ in 0..iterations {
                black_box(encode(black_box(&batch), true, &cancel).unwrap());
            }
            let nanos = started.elapsed().as_nanos() / iterations as u128;
            let bytes = encode(&batch, true, &cancel).unwrap().len();
            println!("{size} rows, {bytes} bytes, {nanos} ns/frame");
        }
    }
}
