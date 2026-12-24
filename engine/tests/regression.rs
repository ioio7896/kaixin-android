use kaixin_engine::compile;
use kaixin_engine::dict::{Backing, Dict, Field, FLAG_CORE, VERSION};
use kaixin_engine::engine::{
    parse_parts, split_all, Engine, Request, F_FULL, F_SHORT, MODE_PINYIN, TIER_EXACT_FULL,
};
use kaixin_engine::graph::Part;
use kaixin_engine::syllable::{Syllables, STANDARD};
use kaixin_engine::user::UserModel;
use std::fs;
use std::path::PathBuf;
use std::time::{SystemTime, UNIX_EPOCH};

fn standard_syllables() -> Syllables {
    Syllables::new(STANDARD.iter().map(|s| s.to_string()).collect())
}

#[test]
fn segmentation_keeps_both_readings_of_xian() {
    let syllables = standard_syllables();
    let paths = split_all(&syllables, "xian", 32);
    assert!(paths.iter().any(|path| path == &["xian"]));
    assert!(paths.iter().any(|path| path == &["xi", "an"]));
    assert!(split_all(&syllables, "xyz", 32).is_empty());
}

#[test]
fn editor_constraints_keep_the_original_key_spans() {
    let encoded = "~0,2,\u{1f}=2,5,hao\u{1f}^5,6,sh\u{1f}|6,8,kuai,king";
    let parts = parse_parts(encoded).unwrap();
    assert!(matches!(
        parts.as_slice(),
        [
            Part::Raw { start: 0, end: 2 },
            Part::Locked { start: 2, end: 5, reading },
            Part::LockedPrefix { start: 5, end: 6, prefix },
            Part::Alternatives { start: 6, end: 8, readings },
        ] if reading == "hao" && prefix == "sh" && readings == &["kuai", "king"]
    ));
    assert!(parse_parts("").is_none());
    assert!(parse_parts("=a,2,ni").is_none());
    assert!(parse_parts("?0,2,ni").is_none());
}

struct Fixture(PathBuf);

impl Fixture {
    fn new() -> Self {
        let stamp = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let path = std::env::temp_dir().join(format!("kaixin-dict-{}-{stamp}", std::process::id()));
        fs::create_dir(&path).unwrap();
        Self(path)
    }

    fn write(&self, name: &str, data: &str) {
        let path = self.0.join(name);
        fs::create_dir_all(path.parent().unwrap()).unwrap();
        fs::write(path, data).unwrap();
    }
}

impl Drop for Fixture {
    fn drop(&mut self) {
        let _ = fs::remove_dir_all(&self.0);
    }
}

#[test]
fn compiled_dictionary_round_trips_readings_and_collocations() {
    let fixture = Fixture::new();
    for folder in ["lexicon/zh", "lexicon/zh-ext"] {
        fs::create_dir_all(fixture.0.join(folder)).unwrap();
    }
    fixture.write(
        "lexicon/core/fixture.txt",
        "你好\tni hao\t9000\n世界\tshi jie\t6000\n",
    );
    fixture.write(
        "lexicon/en/kaixin_common_english.txt",
        "Hello\thello\t8000\n",
    );
    for file in [
        "lexicon/en/kaixin_mixed_100.txt",
        "data_sources/desktop_single_char_readings.txt",
        "data_sources/lexicon-corrections/rules.tsv",
        "data_sources/lexicon-corrections/idioms.txt",
        "data_sources/lexicon-corrections/organizations.txt",
    ] {
        fixture.write(file, "");
    }
    fixture.write(
        "data_sources/language-model/collocations.tsv",
        "你好\t世界\t120\n",
    );
    let output = fixture.0.join("fixture.dict");
    let summary = compile::build(&fixture.0, &output, None).unwrap();
    assert_eq!(summary.entries, 2);
    let mut bytes = fs::read(output).unwrap();
    let dict = Dict::open(Backing::Owned(bytes.clone())).unwrap();
    let hello = dict.word_id("你好").unwrap();
    let world = dict.word_id("世界").unwrap();
    let entries = dict.entries_of_word(hello);
    assert_eq!(dict.word(hello), "你好");
    assert_eq!(entries.len(), 1);
    assert_eq!(entries[0].score, 9000);
    assert_eq!(entries[0].flags, FLAG_CORE);
    assert_eq!(
        dict.entry_syllables(&entries[0]),
        ["ni", "hao"].map(|reading| dict.syllables.id(reading).unwrap())
    );
    assert_eq!(dict.collocations(hello), [(world, 120)]);
    let alpha_row = dict.alpha_prefix("hel").next().unwrap();
    assert_eq!(dict.word(dict.alpha(alpha_row).1), "Hello");

    let version_offset = Field::Version as usize;
    bytes[version_offset..version_offset + 4].copy_from_slice(&(VERSION + 1).to_le_bytes());
    assert_eq!(
        Dict::open(Backing::Owned(bytes)).err().as_deref(),
        Some("unsupported dictionary version")
    );
}

#[test]
fn personal_data_round_trips_learned_words_and_context() {
    let syllables = standard_syllables();
    let mut original = UserModel::default();
    original.import(
        &syllables,
        Some("W\t你好\tni hao\t9\t100\t1\nW\tHello\thello\t6\t200\t2\n"),
        Some("KXCTX1\nB\t你好\t世界\t3\t300\nT\t大家\t你好\t世界\t2\t400\n"),
    );
    let words = original.export_words(&syllables);
    let context = original.export_context();
    let mut restored = UserModel::default();
    restored.import(&syllables, Some(&words), Some(&context));
    assert_eq!(restored.export_words(&syllables), words);
    assert_eq!(restored.export_context(), context);
    let reading = ["ni", "hao"].map(|s| syllables.id(s).unwrap());
    assert_eq!(restored.bonus("你好", &reading, 500), 3_000);
    assert_eq!(restored.english_prefix("hel", 500)[0].0, "Hello");
    assert_eq!(restored.predict("大家", "你好"), [("世界".into(), 12)]);
}

#[test]
fn standard_syllables_and_entered_prefix_cover_rare_and_umlaut_spellings() {
    let syllables = standard_syllables();
    for syl in ["biang", "cei", "fiao", "kei", "tei"] {
        assert!(
            syllables.standard_id(syl).is_some(),
            "expected '{syl}' in STANDARD syllables"
        );
    }
    assert!(syllables.is_entered_prefix("lue"));
    assert!(syllables.is_entered_prefix("nue"));
    assert_eq!(syllables.standard_id("lue"), syllables.standard_id("lve"));
    assert_eq!(syllables.standard_id("nue"), syllables.standard_id("nve"));
}

#[test]
fn compiled_dictionary_includes_supplemental_and_rare_syllable_single_chars() {
    let fixture = Fixture::new();
    for folder in ["lexicon/core", "lexicon/zh", "lexicon/zh-ext"] {
        fs::create_dir_all(fixture.0.join(folder)).unwrap();
    }
    for file in [
        "lexicon/en/kaixin_common_english.txt",
        "lexicon/en/kaixin_mixed_100.txt",
        "data_sources/lexicon-corrections/rules.tsv",
        "data_sources/lexicon-corrections/idioms.txt",
        "data_sources/lexicon-corrections/organizations.txt",
        "data_sources/language-model/collocations.tsv",
    ] {
        fixture.write(file, "");
    }
    fixture.write(
        "data_sources/desktop_single_char_readings.txt",
        "忒\ttei\t800\n刻\tkei\t600\n略\tlve\t5000\n",
    );
    let output = fixture.0.join("singles.dict");
    compile::build(&fixture.0, &output, None).unwrap();
    let engine = Engine::new(Backing::Owned(fs::read(output).unwrap())).unwrap();

    for (raw, expected) in [
        ("tei", "忒"),
        ("kei", "刻"),
        ("lue", "略"),
        ("ling", "〇"),
        ("tong", "々"),
        ("shen", "谌"),
        ("lao", "乐"),
        ("yao", "乐"),
    ] {
        let found = engine.query(&Request {
            mode: MODE_PINYIN,
            raw,
            parts: None,
            prev2: "",
            prev: "",
            flags: F_FULL | F_SHORT,
            limit: 64,
            touch_corrections: &[],
            creation_strokes: "",
        });
        assert!(
            found.iter().any(|c| c.word == expected && c.tier <= TIER_EXACT_FULL),
            "expected '{expected}' as exact candidate for '{raw}', got {:?}",
            found.iter().map(|c| &c.word).collect::<Vec<_>>()
        );
    }
}

#[test]
fn single_syllable_query_never_evicts_low_frequency_exact_chars_under_limit() {
    let fixture = Fixture::new();
    for folder in ["lexicon/core", "lexicon/zh", "lexicon/zh-ext"] {
        fs::create_dir_all(fixture.0.join(folder)).unwrap();
    }
    for file in [
        "lexicon/en/kaixin_common_english.txt",
        "lexicon/en/kaixin_mixed_100.txt",
        "data_sources/lexicon-corrections/rules.tsv",
        "data_sources/lexicon-corrections/idioms.txt",
        "data_sources/lexicon-corrections/organizations.txt",
        "data_sources/language-model/collocations.tsv",
    ] {
        fixture.write(file, "");
    }
    let mut singles = String::new();
    // 10 exact "xi" characters including very low frequency ones (score = 1)
    let exact_chars = ['西', '希', '喜', '洗', '系', '戏', '细', '习', '夕', '兮'];
    for (idx, ch) in exact_chars.iter().enumerate() {
        let score = if idx < 5 { 9000 - idx * 500 } else { 1 };
        singles.push_str(&format!("{ch}\txi\t{score}\n"));
    }
    // 40 high-frequency prefix "xian" / "xiao" characters that outscore score=1 even with prefix penalty
    let prefix_chars = "先现线县限显险鲜闲献贤咸嫌衔掀仙纤弦馅腺小笑校效消销晓肖萧孝硝削哮嚣宵潇霄逍晓晓";
    for (idx, ch) in prefix_chars.chars().enumerate() {
        let syl = if idx < 20 { "xian" } else { "xiao" };
        singles.push_str(&format!("{ch}\t{syl}\t9500\n"));
    }
    fixture.write("data_sources/desktop_single_char_readings.txt", &singles);

    let output = fixture.0.join("evict.dict");
    compile::build(&fixture.0, &output, None).unwrap();
    let engine = Engine::new(Backing::Owned(fs::read(output).unwrap())).unwrap();

    // Limit = 16 is much smaller than total candidates (~50), but larger than exact_chars (10).
    use kaixin_engine::engine::{F_SINGLE_FREE, F_SINGLE_SMART};
    let query = |policy, limit| engine.query(&Request {
        mode: MODE_PINYIN, raw: "xi", parts: None, prev2: "", prev: "",
        flags: F_FULL | F_SHORT | policy, limit, touch_corrections: &[], creation_strokes: "",
    });
    // Reuse one engine and raw key to exercise the policy boundary in the query cache.
    let exact = query(0, 16);
    assert_eq!(exact.len(), exact_chars.len());
    assert!(exact.iter().all(|row| row.reading == "xi" && row.consumed == 2));
    let smart = query(F_SINGLE_SMART, 16);
    assert_eq!(smart.len(), 16);
    assert!(smart[..10].iter().all(|row| row.reading == "xi"));
    assert!(smart[10..].iter().all(|row| row.reading != "xi"));
    let found = query(F_SINGLE_FREE, 16);
    assert!(found[..10].iter().any(|row| row.reading != "xi"));
    assert_eq!(query(0, 16).len(), exact_chars.len());
    assert_eq!(found.len(), 16);
    for ch in exact_chars {
        let s = ch.to_string();
        assert!(
            found.iter().any(|c| c.word == s),
            "exact single char '{s}' was evicted from top-16 for 'xi': {:?}",
            found.iter().map(|c| &c.word).collect::<Vec<_>>()
        );
    }
}

#[test]
fn short_words_share_the_strip_with_exact_characters_and_learn_per_keyboard() {
    use kaixin_engine::engine::{F_DOUBLE_INITIALS, F_MIXED_ENGLISH, MODE_NINE};
    let fixture = Fixture::new();
    for folder in ["lexicon/zh", "lexicon/zh-ext"] {
        fs::create_dir_all(fixture.0.join(folder)).unwrap();
    }
    for file in [
        "lexicon/en/kaixin_mixed_100.txt",
        "data_sources/lexicon-corrections/rules.tsv",
        "data_sources/lexicon-corrections/idioms.txt",
        "data_sources/lexicon-corrections/organizations.txt",
        "data_sources/language-model/collocations.tsv",
    ] {
        fixture.write(file, "");
    }
    fixture.write("lexicon/core/short.txt", concat!(
        "你好\tni hao\t9700\n女孩\tnv hai\t9400\n手机\tshou ji\t9800\n",
        "世界\tshi jie\t9900\n时间\tshi jian\t9900\n上海\tshang hai\t9800\n",
        "晚安\twan an\t9000\n爱你\tai ni\t8500\n为什么\twei shen me\t9700\n",
        "我是\two shi\t9900\n",
    ));
    fixture.write("lexicon/en/kaixin_common_english.txt", "nh\tnh\t9999\n");
    fixture.write("data_sources/desktop_single_char_readings.txt",
        "瓦\twa\t9500\n哇\twa\t9300\n娃\twa\t9000\n安\tan\t9900\n你\tni\t9900\n是\tshi\t9990\n");
    let output = fixture.0.join("short.dict");
    compile::build(&fixture.0, &output, None).unwrap();
    let engine = Engine::new(Backing::Owned(fs::read(output).unwrap())).unwrap();
    let flags = F_FULL | F_SHORT | F_DOUBLE_INITIALS | F_MIXED_ENGLISH;
    let query = |mode, raw, flags, limit| engine.query(&Request {
        mode, raw, parts: None, prev2: "", prev: "", flags, limit, touch_corrections: &[], creation_strokes: "",
    });
    for (mode, raw, expected) in [
        (MODE_PINYIN, "nh", "你好"), (MODE_PINYIN, "wa", "晚安"),
        (MODE_PINYIN, "an", "爱你"), (MODE_PINYIN, "sh", "上海"),
        (MODE_NINE, "64", "你好"), (MODE_NINE, "976", "为什么"),
    ] {
        let small = query(mode, raw, flags, 3);
        let full = query(mode, raw, flags, 128);
        assert!(small.iter().any(|c| c.word == expected), "{raw}: {small:?}");
        assert!(small.iter().zip(full.iter()).all(|(a,b)| a.word == b.word));
    }
    assert_eq!(query(MODE_PINYIN, "nh", flags, 5)[0].word, "你好");
    assert_eq!(query(MODE_NINE, "64", flags, 5)[0].word, "你");
    assert!(query(MODE_PINYIN, "wa", F_FULL, 5).iter().all(|c| c.word != "晚安"));
    let words = query(MODE_PINYIN, "wsm", flags, 5);
    assert_eq!(words[0].word, "为什么");
    assert!(words.iter().any(|c| c.word == "我是" && c.consumed == 2));
    let first = |mode, raw| query(mode, raw, flags, 8)[0].word.clone();
    let before = first(MODE_NINE, "75");
    assert_eq!(first(MODE_PINYIN, "sj"), "手机");
    engine.user_mut().learn_context("", "#26:sj", "世界");
    assert_eq!(first(MODE_PINYIN, "sj"), "手机");
    engine.user_mut().learn_context("", "#26:sj", "世界");
    assert_eq!(first(MODE_PINYIN, "sj"), "世界");
    assert_eq!(first(MODE_NINE, "75"), before);
    let mut restored = UserModel::default();
    restored.import_bytes(&standard_syllables(), None, Some(&engine.user_mut().export_context_binary()));
    assert_eq!(restored.shortcut_bonus("#26:sj", "世界", 0), 75);
    assert_eq!(restored.shortcut_bonus("#26:sj", "世界", u64::MAX), 0);
    assert!(engine.user_mut().forget("世界"));
    assert_eq!(first(MODE_PINYIN, "sj"), "手机");
}

#[test]
fn conversation_ranking_preserves_readings_context_and_complete_paths() {
    use kaixin_engine::engine::{F_BASIC_CONTEXT, F_SENTENCE, MODE_NINE, TIER_COMPOSED};
    let fixture = Fixture::new();
    for folder in ["lexicon/zh", "lexicon/zh-ext"] {
        fs::create_dir_all(fixture.0.join(folder)).unwrap();
    }
    for file in [
        "lexicon/en/kaixin_common_english.txt",
        "lexicon/en/kaixin_mixed_100.txt",
        "data_sources/lexicon-corrections/rules.tsv",
        "data_sources/lexicon-corrections/idioms.txt",
        "data_sources/lexicon-corrections/organizations.txt",
    ] {
        fixture.write(file, "");
    }
    fixture.write("lexicon/core/words.txt", concat!(
        "这些\tzhe xie\t9977\n谢谢\txie xie\t9345\n",
        "回复\thui fu\t9460\n恢复\thui fu\t9133\n",
        "信息\txin xi\t9000\n系统\txi tong\t9500\n",
    ));
    fixture.write("data_sources/desktop_single_char_readings.txt",
        "时\tshi\t9939\n是\tshi\t9999\n由\tyao\t9920\n由\tyou\t9920\n要\tyao\t9970\n");
    fixture.write("data_sources/lexicon-corrections/conversation.tsv", "由\tyao\t200\n");
    fixture.write("data_sources/language-model/collocations.tsv", "系统\t恢复\t130\n");
    let output = fixture.0.join("conversation.dict");
    compile::build(&fixture.0, &output, None).unwrap();
    let engine = Engine::new(Backing::Owned(fs::read(output).unwrap())).unwrap();
    let query = |mode, raw, flags, limit| engine.query(&Request {
        mode, raw, parts: None, prev2: "", prev: "", flags, limit,
        touch_corrections: &[], creation_strokes: "",
    });
    for (mode, raw, first) in [
        (MODE_PINYIN, "shi", "是"), (MODE_NINE, "744", "是"),
        (MODE_PINYIN, "you", "由"), (MODE_NINE, "943943", "谢谢"),
    ] {
        for limit in [1, 24, 72, 256] {
            assert_eq!(query(mode, raw, F_FULL, limit)[0].word, first);
        }
    }
    let yao = query(MODE_PINYIN, "yao", F_FULL, 24);
    assert_eq!(yao[0].word, "要");
    assert!(yao.iter().any(|c| c.word == "由"));
    let flags = F_FULL | F_SENTENCE;
    let sentence = query(MODE_PINYIN, "huifuxinxi", flags, 24);
    let paths: Vec<_> = sentence.iter().filter(|c| c.tier == TIER_COMPOSED).collect();
    assert_eq!(paths.len(), 2);
    assert_eq!(paths[0].word, "回复信息");
    assert_eq!(paths[1].word, "恢复信息");
    assert!(paths.iter().all(|c| c.consumed == "huifuxinxi".len() && c.word == c.segments.concat()
        && c.reading == "hui fu xin xi"));
    assert_eq!(query(MODE_PINYIN, "xitonghuifu", flags, 24)[0].word, "系统回复");
    assert_eq!(query(MODE_PINYIN, "xitonghuifu", flags | F_BASIC_CONTEXT, 72)[0].word, "系统恢复");
    assert!(query(MODE_PINYIN, "huifuxinxi", F_FULL, 72).iter().all(|c| c.tier != TIER_COMPOSED));
}

#[test]
fn reviewed_readings_and_direct_words_survive_all_frames() {
    use kaixin_engine::engine::{F_SENTENCE, TIER_COMPOSED};
    let fixture = Fixture::new();
    for folder in ["lexicon/zh", "lexicon/zh-ext"] {
        fs::create_dir_all(fixture.0.join(folder)).unwrap();
    }
    for file in [
        "lexicon/en/kaixin_common_english.txt",
        "lexicon/en/kaixin_mixed_100.txt",
        "data_sources/lexicon-corrections/rules.tsv",
        "data_sources/lexicon-corrections/idioms.txt",
        "data_sources/lexicon-corrections/organizations.txt",
    ] {
        fixture.write(file, "");
    }
    fixture.write("lexicon/core/words.txt", concat!(
        "图书管\ttu shu guan\t9999\n图书馆\ttu shu guan\t9000\n",
        "图书\ttu shu\t8700\n东躲西藏\tdong duo xi zang\t8300\n",
        "用不了\tyong bu le\t9500\n用不了\tyong bu liao\t2600\n",
        "行情\thang qing\t7500\n",
    ));
    fixture.write("data_sources/desktop_single_char_readings.txt",
        "航\thang\t9000\n亲\tqin\t9000\n管\tguan\t8000\n关\tguan\t7800\n");
    fixture.write("data_sources/language-model/collocations.tsv", "");
    let output = fixture.0.join("reviewed.dict");
    compile::build(&fixture.0, &output, None).unwrap();
    let engine = Engine::new(Backing::Owned(fs::read(output).unwrap())).unwrap();
    for (raw, expected) in [
        ("tushuguan", "图书馆"), ("hangqin", "行情"),
        ("dongduoxi", "东躲西藏"), ("dongduoxicang", "东躲西藏"), ("yongbuliao", "用不了"),
    ] {
        for limit in [1, 24, 72, 256] {
            let rows = engine.query(&Request {
                mode: MODE_PINYIN, raw, parts: None, prev2: "", prev: "",
                flags: F_FULL | F_SHORT | F_SENTENCE, limit,
                touch_corrections: &[], creation_strokes: "",
            });
            assert_eq!(rows[0].word, expected, "{raw} at {limit}");
            assert_eq!(rows[0].consumed, raw.len());
            assert!(rows.iter().all(|c| c.word != "图书管" && c.tier != TIER_COMPOSED));
        }
    }
}

#[test]
#[ignore = "requires the dictionary generated by :app:buildEngineDictionary"]
fn spoken_polyphones_in_packaged_dictionary() {
    let path = PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../build/engine-assets/engine/kaixin.dict");
    let engine = Engine::new(Backing::Owned(fs::read(path).unwrap())).unwrap();
    for (raw, word, limit) in [
        ("jiao", "嚼", 10), ("jue", "嚼", 128), ("chong", "重", 10),
        ("bao", "剥", 15), ("cheng", "盛", 15), ("hang", "行", 15),
        ("jiaojin", "嚼劲", 5), ("jujue", "咀嚼", 5),
        ("xijiaomanyan", "细嚼慢咽", 3), ("jiaobudong", "嚼不动", 3),
    ] {
        let rows = engine.query(&Request {
            mode: MODE_PINYIN, raw, parts: None, prev2: "", prev: "",
            flags: F_FULL | F_SHORT, limit: 128, touch_corrections: &[], creation_strokes: "",
        });
        let rank = rows.iter().position(|row| row.word == word && row.consumed == raw.len())
            .map(|i| i + 1);
        println!("{raw} {word} {rank:?}");
        assert!(rank.is_some_and(|i| i <= limit), "{raw} {word}");
    }
}
