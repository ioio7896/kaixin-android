//! Shared JNI constants. Run python tools/engine_contract.py after changes.

pub const CANDIDATE_VERSION: u8 = 1;
pub const PART_SEPARATOR: u8 = 31;
pub const SHUANGPIN_DISPLAY_KEYS: u32 = 96;
pub const SHUANGPIN_DISPLAY_PATHS: u32 = 8;
pub const SNAPSHOT_HEADER_BYTES: u32 = 24;
pub const WORD_PINNED: u8 = 1;
pub const WORD_ENGLISH: u8 = 2;
pub const WORD_PENDING: u8 = 4;

pub const TIER_USER: i32 = 0;
pub const TIER_EXACT_FULL: i32 = 10;
pub const TIER_EXACT_SHORT: i32 = 20;
pub const TIER_MIXED: i32 = 25;
pub const TIER_PREFIX: i32 = 30;
pub const TIER_FUZZY: i32 = 40;
pub const TIER_COMPOSED: i32 = 50;

pub const F_FULL: u32 = 1;
pub const F_SHORT: u32 = 2;
pub const F_FUZZY: u32 = 4;
pub const F_SENTENCE: u32 = 8;
pub const F_MIXED_ENGLISH: u32 = 16;
pub const F_BASIC_CONTEXT: u32 = 32;
pub const F_NAMES: u32 = 64;
pub const F_CREATION: u32 = 128;
pub const F_DOUBLE_INITIALS: u32 = 256;
pub const F_NINE_COMPLETION: u32 = 512;
pub const F_SPELLING_CORRECTION: u32 = 1024;
pub const F_TRADITIONAL: u32 = 2048;
// No override means exact single-character readings for complete full pinyin.
pub const F_SINGLE_SMART: u32 = 4096;
pub const F_SINGLE_FREE: u32 = 8192;
pub const FUZZY_SHIFT: u32 = 16;

pub const MODE_PINYIN: i32 = 0;
pub const MODE_NINE: i32 = 1;
pub const MODE_ENGLISH: i32 = 2;
