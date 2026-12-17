//! Reading paths and syllable choices for the editor.

use super::*;

impl Engine {
    /// Readable segmentations of the input, most plausible first.
    pub fn paths(&self, raw: &str, numeric: bool, double_initials: bool, limit: usize) -> Vec<Vec<String>> {
        let opt = Options { full: true, abbreviations: true, double_initials, fuzzy_mask: 0 };
        let g = Graph::build(&self.dict.syllables, raw, numeric, None, opt);
        let mut sequences: Vec<Vec<&Edge<'_>>> = Vec::new();
        let mut steps = 0usize;
        let mut stack: Vec<&Edge<'_>> = Vec::new();
        enumerate(&g, g.start, &mut stack, &mut sequences, &mut steps);
        let non_full = |s: &Vec<&Edge<'_>>| s.iter().filter(|e| e.kind != Kind::Full).count();
        sequences.sort_by_key(|s| (non_full(s), s.len()));
        let mut out: Vec<(bool, usize, u16, Vec<String>)> = Vec::new();
        let syl = &self.dict.syllables;
        for (order, seq) in sequences.iter().take(48).enumerate() {
            if !numeric {
                let readings = seq
                    .iter()
                    .map(|e| if e.kind == Kind::Full && e.ids.len() == 1 {
                        syl.name(e.ids.first()).to_string()
                    } else {
                        e.text(&g.raw).to_string()
                    })
                    .collect();
                out.push((true, order, 0, readings));
                continue;
            }
            let supported = self.best_sequences(seq, 3);
            let truncate = |e: &Edge<'_>, id: u16| {
                let name = syl.name(id);
                let text = e.text(&g.raw);
                if e.kind == Kind::Full { name.to_string() } else { name[..text.len().min(name.len())].to_string() }
            };
            if supported.is_empty() {
                let readings = seq.iter().map(|e| truncate(e, e.ids.first())).collect();
                out.push((false, order, 0, readings));
            }
            for (score, ids) in supported {
                let readings = seq.iter().zip(ids.iter()).map(|(e, &id)| truncate(e, id)).collect();
                out.push((true, order, score, readings));
            }
        }
        out.sort_by(|a, b| b.0.cmp(&a.0).then(a.1.cmp(&b.1)).then(b.2.cmp(&a.2)));
        let mut result: Vec<Vec<String>> = Vec::new();
        for (_, _, _, readings) in out {
            if !result.contains(&readings) {
                result.push(readings);
            }
            if result.len() >= limit {
                break;
            }
        }
        result
    }

    /// Up to `take` corpus syllable sequences matching a fixed edge sequence.
    fn best_sequences(&self, edges: &[&Edge<'_>], take: usize) -> Vec<(u16, Vec<u16>)> {
        let mut found: Vec<(u16, usize)> = Vec::new();
        let mut budget = 20_000usize;
        self.walk_fixed(edges, 0, 0, self.dict.size(), &mut found, &mut budget);
        found.sort_by_key(|a| std::cmp::Reverse(a.0));
        found
            .into_iter()
            .take(take)
            .map(|(score, row)| (score, self.dict.entry_syllables(&self.dict.entry(row))))
            .collect()
    }

    fn walk_fixed(&self, edges: &[&Edge<'_>], depth: usize, lo: usize, hi: usize, found: &mut Vec<(u16, usize)>, budget: &mut usize) {
        let exact_end = if depth == 0 { lo } else { self.dict.lower(lo, hi, depth, 0) };
        if depth == edges.len() {
            if exact_end > lo {
                found.push((self.dict.entry(lo).score, lo));
            }
            return;
        }
        let edge = edges[depth];
        if depth == 0 {
            for &id in edge.ids.as_slice() {
                if *budget == 0 {
                    return;
                }
                *budget -= 1;
                let (sub_lo, sub_hi) = self.dict.first_syllable_range(id);
                if sub_lo < sub_hi {
                    self.walk_fixed(edges, 1, sub_lo, sub_hi, found, budget);
                }
            }
            return;
        }
        let ids = edge.ids.as_slice();
        let mut pos = exact_end;
        let mut id_idx = 0usize;
        while pos < hi && id_idx < ids.len() && *budget > 0 {
            *budget -= 1;
            let value = self.dict.syllable(pos, depth) as u16;
            match ids[id_idx..].binary_search(&value) {
                Ok(rel) => {
                    id_idx += rel + 1;
                    let up = self.dict.lower_gallop(pos + 1, hi, depth, value as i32 + 1);
                    self.walk_fixed(edges, depth + 1, pos, up, found, budget);
                    pos = up;
                }
                Err(rel) => {
                    id_idx += rel;
                    if id_idx >= ids.len() {
                        break;
                    }
                    pos = self.dict.lower_gallop(pos + 1, hi, depth, ids[id_idx] as i32);
                }
            }
        }
    }

    /// Readings selectable for one typed span.
    pub fn syllable_choices(&self, raw: &str, numeric: bool) -> Vec<String> {
        let syl = &self.dict.syllables;
        let raw = raw.to_ascii_lowercase();
        let mut out: Vec<String> = Vec::new();
        if numeric {
            for &id in syl.t9_full(&raw) {
                out.push(syl.name(id).to_string());
            }
            for prefix in syl.entered_from_digits(&raw) {
                if !out.contains(&prefix) {
                    out.push(prefix);
                }
            }
        } else {
            if let Some(id) = syl.standard_id(&raw) {
                out.push(syl.name(id).to_string());
            }
            for &id in syl.letter_prefix(&raw) {
                let name = syl.name(id).to_string();
                if !out.contains(&name) {
                    out.push(name);
                }
            }
        }
        out
    }

    /// Every known reading of a word, most common first.
    pub fn readings(&self, word: &str) -> Vec<String> {
        let mut out: Vec<String> = Vec::new();
        if let Some(id) = self.dict.word_id(word) {
            for e in self.dict.entries_of_word(id) {
                let r = self.reading_of(&self.dict.entry_syllables(&e));
                if !out.contains(&r) {
                    out.push(r);
                }
            }
        }
        for r in self.user().learned_readings(&self.dict.syllables, word) {
            if !out.contains(&r) {
                out.push(r);
            }
        }
        if out.is_empty() {
            // Compose from single characters.
            let mut parts = Vec::new();
            for ch in word.chars() {
                let Some(id) = self.dict.word_id(&ch.to_string()) else { return out };
                let Some(e) = self.dict.entries_of_word(id).into_iter().next() else { return out };
                if e.len != 1 {
                    return out;
                }
                parts.push(self.dict.syllables.name(self.dict.seq_syllable(&e, 0)).to_string());
            }
            if !parts.is_empty() {
                out.push(parts.join(" "));
            }
        }
        out
    }
}

fn enumerate<'g, 'a>(g: &'g Graph<'a>, node: usize, stack: &mut Vec<&'g Edge<'a>>, out: &mut Vec<Vec<&'g Edge<'a>>>, steps: &mut usize) {
    if *steps > 4_000 || out.len() >= 256 {
        return;
    }
    *steps += 1;
    if node == g.len {
        if !stack.is_empty() {
            out.push(stack.clone());
        }
        return;
    }
    for e in &g.out[node] {
        if e.kind == Kind::Fuzzy {
            continue;
        }
        stack.push(e);
        enumerate(g, e.to, stack, out, steps);
        stack.pop();
    }
}
