//! Candidate generation and ranking.
//!
//! Costs are in hundredths of a natural log: a word costs
//! `100 * (ln 10000 - ln score)` plus per-syllable penalties for
//! abbreviations, completions and fuzzy matches, plus `WORD_COST` per word so
//! longer dictionary words beat compositions of shorter ones. Personal and
//! context evidence subtract from the cost.

mod chinese;
mod composition;
mod paths;
mod suggestions;
mod supplements;

pub use crate::protocol::*;
use crate::cancellation::{QueryCancellation, QueryCancelled};
use crate::dict::{Backing, Dict, SeqIndex, StrokeCandidate, SylBuf, ALPHA_EMOJI, ALPHA_ENGLISH};
use crate::fxhash::{FxHashMap, FxHashSet};
use crate::graph::{Edge, EdgeIds, Graph, Kind, Options, Part};
use crate::syllable::{split_reading, to_t9, Syllables, MAX_SYLLABLE_LEN};
use crate::user::{now, AliasIndex, NameIndex, UserModel, UserWord};
use std::borrow::Cow;
use std::cmp::Reverse;
use std::ops::Range;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex, OnceLock, RwLock};

const WORD_COST: i32 = 300;
const MAX_DEPTH: usize = 12;
const USER_WALK_BUDGET: usize = 40_000;
const DICT_START_BUDGET: usize = 280_000;
const DICT_MID_BUDGET: usize = 160_000;
const NAMES_WALK_BUDGET: usize = 40_000;
const COMPOSE_BEAM_WIDTH: usize = 4;
const COMPOSE_SPAN_LIMIT: usize = 3;
const COMPOSE_RESULT_LIMIT: usize = 3;
// Keep only close alternatives. A whole additional word costs 300.
const COMPOSE_MAX_GAP: i32 = 60;
const COMMON_SCORE: u16 = 4_000;
const NINE_COMPLETION_LIMIT: usize = 2;
const CORRECTION_LIMIT: usize = 6;
const MIN_DIRECT_RANGE_LIMIT: usize = 32;

#[derive(Clone, Debug)]
pub struct Candidate {
    pub word: String,
    pub original_word: Option<String>,
    pub reading: String,
    pub consumed: usize,
    pub tier: i32,
    pub cost: i32,
    pub segments: Vec<String>,
}

#[derive(Clone, Copy, Default)]
struct PathInfo {
    penalty: i32,
    abbr: u8,
    prefix: u8,
    fuzzy: u8,
    full: u8,
    automatic_prefix: bool,
}

impl PathInfo {
    fn add(mut self, kind: Kind, numeric: bool) -> PathInfo {
        self.penalty += kind.penalty(numeric);
        match kind {
            Kind::Abbr => self.abbr += 1,
            Kind::Prefix => {
                self.prefix += 1;
                self.automatic_prefix = true;
            }
            Kind::LockedPrefix => self.prefix += 1,
            Kind::Fuzzy => self.fuzzy += 1,
            Kind::Full | Kind::Locked => self.full += 1,
        }
        self
    }

    fn tier(&self) -> i32 {
        if self.fuzzy > 0 {
            TIER_FUZZY
        } else if self.prefix > 0 {
            TIER_PREFIX
        } else if self.abbr > 0 {
            if self.full == 0 { TIER_EXACT_SHORT } else { TIER_MIXED }
        } else {
            TIER_EXACT_FULL
        }
    }
}

#[derive(Clone, Copy, PartialEq, Eq, Hash)]
enum Src {
    Dict,
    User,
    Names,
}

#[derive(Clone, Copy)]
struct RangeHit {
    src: Src,
    start: usize,
    end: usize,
    lo: usize,
    hi: usize,
    info: PathInfo,
    completion: bool,
}

struct Walker<'a, I: SeqIndex> {
    idx: &'a I,
    dict_first: Option<&'a Dict>,
    g: &'a Graph<'a>,
    src: Src,
    start: usize,
    budget: &'a mut usize,
    out: &'a mut Vec<RangeHit>,
    /// Sentence-only walks skip edges that composition would discard anyway.
    plain_only: bool,
    complete_nine: bool,
    cancel: &'a QueryCancellation<'a>,
}

impl<I: SeqIndex> Walker<'_, I> {
    fn collect(
        &mut self, previous: Option<&QueryCache>, completed: &mut Option<CompletedWalks>,
    ) -> Result<(), QueryCancelled> {
        let key = (self.src, self.start);
        let initial_budget = *self.budget;
        let first_hit = self.out.len();
        let reusable = previous.and_then(|cache| {
            if *cache.can_reach_tail.get(self.start)? {
                return None;
            }
            let walk = cache.completed.get(&key)?;
            (walk.steps < initial_budget).then_some((cache, walk))
        });
        if let Some((cache, walk)) = reusable {
            for &hit in &cache.hits[walk.hits.clone()] {
                self.cancel.step()?;
                self.out.push(hit);
            }
            // A cache hit spends the same source budget as a fresh traversal.
            *self.budget -= walk.steps;
        } else {
            self.walk(self.start, 0, 0, self.idx.size(), PathInfo::default())?;
        }
        // A walk that used its entire budget might have stopped partway through this start.
        if *self.budget != 0 {
            if let Some(completed) = completed {
                completed.insert(key, CachedWalk {
                    steps: initial_budget - *self.budget,
                    hits: first_hit..self.out.len(),
                });
            }
        }
        Ok(())
    }

    fn walk(&mut self, node: usize, depth: usize, lo: usize, hi: usize, info: PathInfo) -> Result<(), QueryCancelled> {
        let exact_end = if depth == 0 {
            lo
        } else {
            self.idx.lower(lo, hi, depth, 0)
        };
        if depth > 0 && exact_end > lo {
            self.out.push(RangeHit { src: self.src, start: self.start, end: node, lo, hi: exact_end, info, completion: false });
        }
        if self.complete_nine && node == self.g.len && info.full >= 2
            && (self.g.numeric || info.full == 3)
            && info.abbr == 0 && (2..4).contains(&depth) && exact_end < hi
        {
            self.out.push(RangeHit { src: self.src, start: self.start, end: node, lo: exact_end, hi, info, completion: true });
        }
        if depth >= MAX_DEPTH || exact_end >= hi {
            return Ok(());
        }
        let g = self.g;
        for edge in &g.out[node] {
            if self.plain_only && matches!(edge.kind, Kind::Abbr | Kind::Fuzzy) {
                continue;
            }
            if *self.budget == 0 {
                return Ok(());
            }
            // Fast path: depth 0 on Dict uses O(1) first-syllable bucket ranges.
            if depth == 0 {
                if let Some(dict) = self.dict_first {
                    let next_info = info.add(edge.kind, g.numeric);
                    for &id in edge.ids.as_slice() {
                        if *self.budget == 0 {
                            return Ok(());
                        }
                        self.cancel.step()?;
                        *self.budget -= 1;
                        let (sub_lo, sub_hi) = dict.first_syllable_range(id);
                        if sub_lo < sub_hi {
                            self.walk(edge.to, 1, sub_lo, sub_hi, next_info)?;
                        }
                    }
                    continue;
                }
            }
            // Fast path: single-syllable edge avoids binary_search + extra syllable read.
            if let EdgeIds::Single(target) = edge.ids {
                self.cancel.step()?;
                *self.budget -= 1;
                let sub_lo = self.idx.lower(exact_end, hi, depth, target as i32);
                if sub_lo < hi && self.idx.syllable(sub_lo, depth) == target as i32 {
                    let up = self.idx.lower_gallop(sub_lo + 1, hi, depth, target as i32 + 1);
                    self.walk(edge.to, depth + 1, sub_lo, up, info.add(edge.kind, g.numeric))?;
                }
                continue;
            }
            let ids = edge.ids.as_slice();
            let mut pos = exact_end;
            let mut id_idx = 0usize;
            while pos < hi && id_idx < ids.len() {
                if *self.budget == 0 {
                    return Ok(());
                }
                self.cancel.step()?;
                *self.budget -= 1;
                let value = self.idx.syllable(pos, depth) as u16;
                match ids[id_idx..].binary_search(&value) {
                    Ok(rel) => {
                        id_idx += rel + 1;
                        let up = self.idx.lower_gallop(pos + 1, hi, depth, value as i32 + 1);
                        self.walk(edge.to, depth + 1, pos, up, info.add(edge.kind, g.numeric))?;
                        pos = up;
                    }
                    Err(rel) => {
                        id_idx += rel;
                        if id_idx >= ids.len() {
                            break;
                        }
                        pos = self.idx.lower_gallop(pos + 1, hi, depth, ids[id_idx] as i32);
                    }
                }
            }
        }
        Ok(())
    }
}

pub fn base_cost(score: u16) -> i32 {
    static LUT: OnceLock<[i32; 10_001]> = OnceLock::new();
    let table = LUT.get_or_init(|| {
        let ln_max = 10_000f64.ln();
        let mut t = [0i32; 10_001];
        for (s, slot) in t.iter_mut().enumerate() {
            *slot = ((ln_max - (s.max(1) as f64).ln()) * 100.0) as i32;
        }
        t
    });
    let idx = score as usize;
    if idx < table.len() {
        table[idx]
    } else {
        ((10_000f64.ln() - (score as f64).ln()) * 100.0) as i32
    }
}

struct CachedWalk {
    steps: usize,
    hits: Range<usize>,
}

type CompletedWalks = FxHashMap<(Src, usize), CachedWalk>;

struct CachedSentence {
    prev2: String,
    prev: String,
    revisions: (u64, u64, u64),
    result: Vec<Candidate>,
}

struct QueryCache {
    sentence: Mutex<Option<CachedSentence>>,
    graph_rows: Vec<Vec<Edge<'static>>>,
    mode: i32,
    flags: u32,
    raw: String,
    parts: Option<Vec<Part>>,
    index_revision: u64,
    custom_words_revision: u64,
    hits: Vec<RangeHit>,
    can_reach_tail: Vec<bool>,
    completed: CompletedWalks,
}

pub struct Request<'a> {
    pub mode: i32,
    pub raw: &'a str,
    pub parts: Option<Vec<Part>>,
    pub prev2: &'a str,
    pub prev: &'a str,
    pub flags: u32,
    pub limit: usize,
    /// Consecutive triples: raw key position, ASCII neighbor, and penalty.
    pub touch_corrections: &'a [i32],
    pub creation_strokes: &'a str,
}

pub struct Engine {
    pub dict: Dict,
    pub user: RwLock<UserModel>,
    names: OnceLock<NameIndex>,
    cache: Mutex<Option<Arc<QueryCache>>>,
    cancel_gen: AtomicU64,
}

impl Engine {
    pub fn new(backing: Backing) -> Result<Engine, String> {
        Ok(Engine {
            dict: Dict::open(backing)?,
            user: RwLock::new(UserModel::default()),
            names: OnceLock::new(),
            cache: Mutex::new(None),
            cancel_gen: AtomicU64::new(1),
        })
    }

    pub fn cancel_queries(&self) -> u64 {
        self.cancel_gen.fetch_add(1, Ordering::AcqRel) + 1
    }

    pub(crate) fn cancellation(&self, expected: u64) -> QueryCancellation<'_> {
        QueryCancellation::from_atomic(&self.cancel_gen, expected)
    }

    pub fn syllables(&self) -> &Syllables {
        &self.dict.syllables
    }

    pub(crate) fn user(&self) -> std::sync::RwLockReadGuard<'_, UserModel> {
        self.user.read().unwrap_or_else(|p| p.into_inner())
    }

    pub fn user_mut(&self) -> std::sync::RwLockWriteGuard<'_, UserModel> {
        self.user.write().unwrap_or_else(|p| p.into_inner())
    }

    fn names(&self) -> &NameIndex {
        self.names.get_or_init(|| NameIndex::new(&self.dict.syllables))
    }

    fn reading_of(&self, seq: &[u16]) -> String {
        let mut reading = String::with_capacity(seq.len() * 5);
        for &id in seq {
            if !reading.is_empty() { reading.push(' '); }
            reading.push_str(self.dict.syllables.name(id));
        }
        reading
    }

    pub fn query(&self, req: &Request) -> Vec<Candidate> {
        self.query_cancellable(req, &QueryCancellation::none()).unwrap_or_default().0
    }

    pub(crate) fn query_cancellable(
        &self, req: &Request, cancel: &QueryCancellation<'_>,
    ) -> Result<(Vec<Candidate>, bool), QueryCancelled> {
        cancel.check()?;
        let (mut candidates, may_have_more) = if req.mode == MODE_ENGLISH {
            let rows = self.english(req.raw, req.limit, cancel)?;
            let at_limit = rows.len() >= req.limit.max(1);
            (rows, at_limit)
        } else {
            self.chinese(req, cancel)?
        };
        if req.flags & F_TRADITIONAL != 0 && req.mode != MODE_ENGLISH {
            let user = self.user();
            for c in &mut candidates {
                cancel.step()?;
                if c.word.bytes().any(|b| b >= 0x80) {
                    if let Some(converted) = self.dict.convert_han(&c.word, true) {
                        if converted != c.word {
                            let orig = std::mem::replace(&mut c.word, converted);
                            c.original_word = Some(orig);
                        }
                    }
                }
            }
            if user.blocked_set().is_some() {
                candidates.retain(|c| !user.is_blocked(&c.word));
            }
        }
        if req.flags & F_CREATION != 0 && !req.creation_strokes.is_empty() && !candidates.is_empty() {
            let traditional = req.flags & F_TRADITIONAL != 0;
            let strokes = self.suggest_stroke_cancellable(req.creation_strokes, traditional, 10_000, cancel)?;
            let allowed: FxHashSet<u32> = strokes.unwrap_or_default().into_iter()
                .map(|(cp, _, _)| cp).collect();
            candidates.retain(|candidate| {
                let mut chars = candidate.word.chars();
                chars.next().is_some_and(|c| allowed.contains(&(c as u32))) && chars.next().is_none()
            });
        }
        cancel.check()?;
        Ok((candidates, may_have_more))
    }

    pub(crate) fn suggest_stroke_cancellable(
        &self, strokes: &str, traditional: bool, limit: usize, cancel: &QueryCancellation<'_>,
    ) -> Result<Option<Vec<StrokeCandidate>>, QueryCancelled> {
        let user = self.user();
        self.dict.suggest_stroke_cancellable(strokes, traditional, limit, user.blocked_set(), cancel)
    }

    fn options(&self, flags: u32, numeric: bool) -> Options {
        let mut opt = Options {
            full: flags & F_FULL != 0,
            abbreviations: flags & F_SHORT != 0,
            double_initials: flags & F_DOUBLE_INITIALS != 0,
            fuzzy_mask: if flags & F_FUZZY != 0 && !numeric { (flags >> FUZZY_SHIFT) & 0x1ff } else { 0 },
        };
        if !opt.full && !opt.abbreviations {
            opt.full = true;
        }
        opt
    }

    #[allow(clippy::too_many_arguments)]
    fn collect_hits(
        &self, g: &Graph<'_>, user: &UserModel, starts: &[usize], names: bool, complete_nine: bool,
        hits: &mut Vec<RangeHit>, cancel: &QueryCancellation<'_>,
        previous: Option<&QueryCache>, completed: &mut Option<CompletedWalks>,
    ) -> Result<(), QueryCancelled> {
        // Walk User first with an isolated budget so user words are never starved by Dict.
        let mut user_budget = USER_WALK_BUDGET;
        for &start in starts {
            if user_budget == 0 {
                break;
            }
            let mut w = Walker {
                idx: user,
                dict_first: None,
                g,
                src: Src::User,
                start,
                budget: &mut user_budget,
                out: hits,
                plain_only: start != g.start,
                complete_nine: false,
                cancel,
            };
            w.collect(previous, completed)?;
        }

        // Isolate g.start and mid-sentence budgets for Dict so long T9/fuzzy queries don't starve sentence arcs.
        let mut dict_start_budget = DICT_START_BUDGET;
        let mut dict_mid_budget = DICT_MID_BUDGET;
        for &start in starts {
            let budget = if start == g.start { &mut dict_start_budget } else { &mut dict_mid_budget };
            if *budget == 0 {
                continue;
            }
            let mut w = Walker {
                idx: &self.dict,
                dict_first: Some(&self.dict),
                g,
                src: Src::Dict,
                start,
                budget,
                out: hits,
                plain_only: start != g.start,
                complete_nine: complete_nine && start == g.start,
                cancel,
            };
            w.collect(previous, completed)?;
        }

        if names {
            let index = self.names();
            let mut names_budget = NAMES_WALK_BUDGET;
            for &start in starts {
                if names_budget == 0 {
                    break;
                }
                let mut w = Walker {
                    idx: index,
                    dict_first: None,
                    g,
                    src: Src::Names,
                    start,
                    budget: &mut names_budget,
                    out: hits,
                    plain_only: start != g.start,
                    complete_nine: false,
                    cancel,
                };
                w.collect(previous, completed)?;
            }
        }
        Ok(())
    }

    /// Expands a range hit without allocating temporary syllable sequences.
    #[allow(clippy::too_many_arguments)]
    fn for_each_expanded<'a>(
        &'a self, hit: &RangeHit, user: &'a UserModel, take: usize, ctx: &Context<'_>, bonus_rows: &[usize],
        cancel: &QueryCancellation<'_>,
        mut emit: impl FnMut(&'a str, SylBuf, i32, u16, bool),
    ) -> Result<(), QueryCancelled> {
        let base_penalty = hit.info.penalty + WORD_COST;
        match hit.src {
            Src::Dict => {
                let end = hit.hi.min(hit.lo.saturating_add(take));
                let extra = bonus_rows.partition_point(|&row| row < end);
                let boosted = bonus_rows[extra..].iter().copied().take_while(|&row| row < hit.hi);
                for i in (hit.lo..end).chain(boosted) {
                    cancel.step()?;
                    let e = self.dict.entry(i);
                    let word = self.dict.word(e.word);
                    if user.is_blocked(word) {
                        continue;
                    }
                    let seq = self.dict.entry_syllables_buf(&e);
                    let personal = user.bonus(word, seq.as_slice(), ctx.query_time);
                    let cost = base_cost(e.score) + base_penalty - personal - ctx.bonus(user, word);
                    emit(word, seq, cost, e.score, personal >= 3_000);
                }
            }
            Src::User => {
                for i in hit.lo..hit.hi {
                    cancel.step()?;
                    let w: &UserWord = user.word_at(i);
                    if user.is_blocked(&w.word) {
                        continue;
                    }
                    let seq = SylBuf::from_slice(&w.seq);
                    let personal = user.bonus(&w.word, seq.as_slice(), ctx.query_time);
                    // Legacy snapshots have no selection provenance. Only reduce
                    // the weight of rare out-of-dictionary rows, never custom or pinned.
                    let weak = !w.custom && !w.pinned && w.count < 3
                        && w.count < self.confirmation_threshold(&w.word, &w.seq);
                    let personal = if weak { personal / 4 } else { personal };
                    let score = if weak { 600 } else { 3_000 };
                    let cost = base_cost(score) + base_penalty
                        - personal - ctx.bonus(user, &w.word);
                    emit(&w.word, seq, cost, score, w.pinned);
                }
            }
            Src::Names => {
                let names = self.names();
                for i in hit.lo..hit.hi.min(hit.lo.saturating_add(take)) {
                    cancel.step()?;
                    let (word, seq_vec, score) = &names.rows[i];
                    if user.is_blocked(word) {
                        continue;
                    }
                    let seq = SylBuf::from_slice(seq_vec);
                    let cost = base_cost(*score) + base_penalty - 500 - user.bonus(word, seq.as_slice(), ctx.query_time);
                    emit(word, seq, cost, *score, false);
                }
            }
        }
        Ok(())
    }

    /// Keep rows whose learned reading or context can make them outrank their corpus frequency.
    fn rows_for_words<'a>(
        &self, words_iter: impl IntoIterator<Item = &'a str>, cancel: &QueryCancellation<'_>,
    ) -> Result<Vec<usize>, QueryCancelled> {
        let mut words = FxHashSet::default();
        for word in words_iter {
            cancel.step()?;
            if let Some(id) = self.dict.word_id(word) {
                words.insert(id);
            }
        }
        let mut rows = Vec::new();
        for row in words.into_iter().flat_map(|id| self.dict.entry_indices_of_word(id)) {
            cancel.step()?;
            rows.push(row);
        }
        cancel.check()?;
        rows.sort_unstable();
        Ok(rows)
    }

    fn bonus_rows<'a>(
        &self, personal: impl IntoIterator<Item = &'a str>, user: &'a UserModel, ctx: &Context<'a>,
        cancel: &QueryCancellation<'_>,
    ) -> Result<Vec<usize>, QueryCancelled> {
        let basic = ctx.collocations.keys().copied();
        let context = user.context_words(ctx.prev2, ctx.prev);
        self.rows_for_words(basic.chain(personal).chain(context), cancel)
    }

    fn frequency_take(&self, hit: &RangeHit, limit: usize, cancel: &QueryCancellation<'_>) -> Result<usize, QueryCancelled> {
        if hit.src != Src::Dict || hit.hi - hit.lo <= limit {
            return Ok(usize::MAX);
        }
        // Rounded frequency costs can tie at the cutoff. Keep those rows for the final tie-breakers.
        let mut end = hit.lo + limit;
        let cutoff = base_cost(self.dict.entry(end - 1).score);
        while end < hit.hi && base_cost(self.dict.entry(end).score) == cutoff {
            cancel.step()?;
            end += 1;
        }
        Ok(end - hit.lo)
    }

    /// Syllable ids for a reading of `word`, falling back to the corpus.
    pub fn resolve_reading(&self, reading: &str, word: &str) -> Option<Vec<u16>> {
        let chars = word.chars().count();
        let parsed: Option<Vec<u16>> = split_reading(reading).iter().map(|s| self.dict.syllables.id(s)).collect();
        if let Some(seq) = parsed.filter(|s| !s.is_empty() && s.len() == chars) {
            return Some(seq);
        }
        if let Ok(canonical) = canonical_reading(&self.dict.syllables, reading, word) {
            let seq: Option<Vec<u16>> = canonical.split('\'').map(|s| self.dict.syllables.id(s)).collect();
            if let Some(seq) = seq.filter(|s| s.len() == chars) {
                return Some(seq);
            }
        }
        let first = self.readings(word).into_iter().next()?;
        split_reading(&first).iter().map(|s| self.dict.syllables.id(s)).collect()
    }

    // Only a lexical entry with the same reading gets immediate credit.
    fn confirmation_threshold(&self, word: &str, seq: &[u16]) -> u32 {
        if seq.len() < 2 || self.dict.word_id(word).is_some_and(|id| {
            self.dict.entry_indices_of_word(id).any(|i| {
                self.dict.entry_syllables_buf(&self.dict.entry(i)).as_slice() == seq
            })
        }) {
            1
        } else if seq.len() < 4 {
            2
        } else {
            3
        }
    }

    pub fn learn(&self, reading: &str, word: &str, english: bool) -> bool {
        self.record_selection(reading, word, english).is_some()
    }

    pub(crate) fn record_selection(&self, reading: &str, word: &str, english: bool) -> Option<bool> {
        if word.is_empty() { return None; }
        if english || word.chars().all(|c| c.is_ascii_alphabetic()) {
            self.user_mut().learn_english(word);
            return Some(true);
        }
        let seq = self.resolve_reading(reading, word)?;
        let threshold = self.confirmation_threshold(word, &seq);
        Some(self.user_mut().learn_after(word, seq, threshold))
    }
}

/// Previous-word evidence for ranking a candidate or the next word in a sentence.
struct Context<'a> {
    prev2: &'a str,
    prev: &'a str,
    query_time: u64,
    collocations: FxHashMap<&'a str, i32>,
}

impl<'a> Context<'a> {
    fn new(req: &Request<'a>, dict: &'a Dict) -> Self {
        Self::for_previous(req.prev2, req.prev, now(), dict, req.flags & F_BASIC_CONTEXT != 0)
    }

    fn for_previous(prev2: &'a str, prev: &'a str, query_time: u64, dict: &'a Dict, basic: bool) -> Self {
        let collocations = if basic && !prev.is_empty() {
            dict.word_id(prev).map_or_else(FxHashMap::default, |id| {
                dict.collocations(id).into_iter()
                    .map(|(next, weight)| (dict.word(next), weight.min(300) as i32))
                    .collect()
            })
        } else {
            FxHashMap::default()
        };
        Self { prev2, prev, query_time, collocations }
    }

    fn bonus(&self, user: &UserModel, word: &str) -> i32 {
        if self.prev.is_empty() {
            return 0;
        }
        let personal = user.context_bonus(self.prev2, self.prev, word);
        let basic = self.collocations.get(word).copied().unwrap_or(0);
        (personal + basic).min(700)
    }
}

/// Normalizes a user-entered reading for `word` to `syl'syl'...`.
/// Errors carry a user-facing message.
pub fn canonical_reading(syl: &Syllables, value: &str, word: &str) -> Result<String, String> {
    let normalized: String = value
        .trim()
        .to_lowercase()
        .replace("u:", "v")
        .replace('ü', "v")
        .replace(['’', '·'], "'")
        .split_whitespace()
        .collect::<Vec<_>>()
        .join("'");
    let valid = !normalized.is_empty()
        && normalized.split('\'').all(|t| !t.is_empty() && t.bytes().all(|b| b.is_ascii_lowercase()));
    if !valid {
        return Err("请填写完整拼音，音节用空格或 ' 分隔".into());
    }
    if normalized.contains('\'') {
        let mut readings = Vec::new();
        for token in normalized.split('\'') {
            let Some(id) = syl.standard_id(token) else {
                return Err(format!("音节「{token}」不完整或不合法"));
            };
            readings.push(syl.name(id));
        }
        return Ok(readings.join("'"));
    }
    let paths = split_all(syl, &normalized, 32);
    let length = word.chars().count();
    let matching: Vec<&Vec<String>> = paths.iter().filter(|p| p.len() == length).collect();
    if matching.len() == 1 {
        return Ok(matching[0].join("'"));
    }
    if matching.is_empty() && paths.len() == 1 {
        return Ok(paths[0].join("'"));
    }
    if paths.is_empty() {
        return Err(format!("音节「{normalized}」不完整或不合法"));
    }
    Err("拼音有多种切分，请用空格明确音节，例如 xi an".into())
}

/// Every split of `letters` into complete standard syllables.
pub fn split_all(syl: &Syllables, letters: &str, limit: usize) -> Vec<Vec<String>> {
    let n = letters.len();
    // ways[i] = splits of letters[i..]
    let mut ways: Vec<Vec<Vec<String>>> = vec![Vec::new(); n + 1];
    ways[n].push(Vec::new());
    for i in (0..n).rev() {
        let mut here = Vec::new();
        for len in 1..=crate::syllable::MAX_SYLLABLE_LEN.min(n - i) {
            let piece = &letters[i..i + len];
            let Some(id) = syl.standard_id(piece) else {
                continue;
            };
            for rest in &ways[i + len] {
                if here.len() >= limit {
                    break;
                }
                let mut path = vec![syl.name(id).to_string()];
                path.extend(rest.iter().cloned());
                here.push(path);
            }
        }
        ways[i] = here;
    }
    std::mem::take(&mut ways[0])
}

pub use crate::constraints::parse_parts;

/// Custom words from the word manager: flat rows of
/// (word, readings separated by ';', aliases separated by ';', pinned "1"/"0").
pub(crate) fn custom_words(syl: &Syllables, rows: &[String]) -> (Vec<UserWord>, AliasIndex) {
    let mut words = Vec::new();
    let mut aliases = AliasIndex::default();
    for chunk in rows.chunks(4) {
        if chunk.len() < 4 {
            break;
        }
        let pinned = chunk[3] == "1";
        for reading in chunk[1].split(';').filter(|r| !r.is_empty()) {
            let seq: Option<Vec<u16>> = split_reading(reading).iter().map(|s| syl.id(s)).collect();
            if let Some(seq) = seq.filter(|s| !s.is_empty()) {
                words.push(UserWord { word: chunk[0].clone(), seq, count: 1, last: 0, pinned, custom: true, pending: false });
            }
        }
        for alias in chunk[2].split(';').filter(|a| !a.is_empty()) {
            let code = alias.to_ascii_lowercase();
            if code.bytes().all(|b| b.is_ascii_lowercase()) {
                aliases.letters.entry(code).or_default().push((chunk[0].clone(), pinned));
            }
            aliases.digits.entry(to_t9(alias)).or_default().push((chunk[0].clone(), pinned));
        }
    }
    (words, aliases)
}
