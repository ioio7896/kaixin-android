//! Offline emoji search: Unicode items, kaomoji, combos, decorations, custom
//! entries and optional WeChat markers.
//!
//! The catalog is compiled once per Java-side `EmojiCatalog` instance and kept
//! here as a native index; queries then cross JNI once and return only glyphs.

use crate::fxhash::FxHashMap;

pub struct Item {
    glyph: String,
    glyph_key: String,
    name_lower: String,
    searchable: String,
    base: String,
    visible: bool,
}

pub struct TextEntry {
    glyph: String,
    glyph_lower: String,
    description_lower: String,
    searchable: String,
}

pub struct WeChatEntry {
    token: String,
    name_lower: String,
    searchable: String,
}

pub struct Index {
    items: Vec<Item>,
    texts: Vec<TextEntry>,
    wechat: Vec<WeChatEntry>,
    base_of: FxHashMap<String, String>,
    postings: FxHashMap<char, Vec<u32>>,
}

const PINYIN_EXPANSIONS: &[(&str, &str)] = &[
    ("kaixin", "开心"), ("kx", "开心"), ("gaoxing", "高兴"), ("weixiao", "微笑"),
    ("haha", "哈哈"), ("hh", "哈哈"), ("daxiao", "大笑"), ("xiaosi", "笑死"), ("xiao", "笑"),
    ("ku", "哭"), ("daku", "大哭"), ("nanguo", "难过"), ("weiqu", "委屈"), ("shangxin", "伤心"),
    ("shengqi", "生气"), ("qi", "生气"), ("fennu", "愤怒"),
    ("ai", "爱"), ("aixin", "爱心"), ("xihuan", "喜欢"), ("bixin", "比心"), ("qinqin", "亲亲"),
    ("baobao", "抱抱"), ("tietie", "贴贴"), ("haixiu", "害羞"), ("keai", "可爱"),
    ("zan", "赞"), ("dianzan", "点赞"), ("bang", "棒"), ("lihai", "厉害"), ("niu", "牛"),
    ("jiayou", "加油"), ("chong", "冲"), ("wuyu", "无语"), ("ganga", "尴尬"), ("han", "汗"),
    ("chigua", "吃瓜"), ("goutou", "狗头"), ("xiaochou", "小丑"), ("moyu", "摸鱼"),
    ("tangping", "躺平"), ("bailan", "摆烂"), ("shuijiao", "睡觉"), ("shui", "睡"),
    ("wanan", "晚安"), ("zaoan", "早安"), ("xiexie", "谢谢"), ("ganxie", "感谢"),
    ("zaijian", "再见"), ("baibai", "拜拜"), ("nihao", "你好"), ("shoudao", "收到"),
    ("shengri", "生日"), ("dangao", "蛋糕"), ("hongbao", "红包"), ("facai", "发财"),
    ("gongxi", "恭喜"), ("qingzhu", "庆祝"), ("xinnian", "新年"), ("zhongqiu", "中秋"),
    ("kafei", "咖啡"), ("naicha", "奶茶"), ("ganbei", "干杯"), ("shiwu", "食物"), ("chi", "吃"),
    ("dongwu", "动物"), ("mao", "猫"), ("gou", "狗"), ("xiong", "熊"), ("tuzi", "兔子"),
    ("jingya", "惊讶"), ("zhenjing", "震惊"), ("xingxing", "星星"), ("hua", "花"),
    ("jiantou", "箭头"), ("yanhua", "烟花"), ("liwu", "礼物"), ("huo", "火"),
];

pub fn build(item_rows: &[String], text_rows: &[String], wechat_rows: &[String]) -> Index {
    let mut items = Vec::with_capacity(item_rows.len());
    let mut base_of = FxHashMap::default();
    base_of.reserve(item_rows.len());
    for row in item_rows {
        let mut parts = row.splitn(5, '\t');
        let (Some(glyph), Some(name), Some(searchable), Some(base), Some(visible)) =
            (parts.next(), parts.next(), parts.next(), parts.next(), parts.next())
        else {
            continue;
        };
        base_of.insert(glyph.to_string(), base.to_string());
        items.push(Item {
            glyph_key: key(glyph),
            glyph: glyph.to_string(),
            name_lower: name.to_lowercase(),
            searchable: searchable.to_lowercase(),
            base: base.to_string(),
            visible: visible == "1",
        });
    }

    let mut texts = Vec::with_capacity(text_rows.len());
    for row in text_rows {
        let mut parts = row.splitn(3, '\t');
        let (Some(glyph), Some(description), Some(searchable)) =
            (parts.next(), parts.next(), parts.next())
        else {
            continue;
        };
        texts.push(TextEntry {
            glyph: glyph.to_string(),
            glyph_lower: glyph.to_lowercase(),
            description_lower: description.to_lowercase(),
            searchable: searchable.to_lowercase(),
        });
    }

    let mut wechat = Vec::with_capacity(wechat_rows.len());
    for row in wechat_rows {
        let mut parts = row.splitn(2, '\t');
        let (Some(token), Some(name)) = (parts.next(), parts.next()) else {
            continue;
        };
        wechat.push(WeChatEntry {
            token: token.to_string(),
            name_lower: name.to_lowercase(),
            searchable: format!("{} | {}", token, name).to_lowercase(),
        });
    }

    // One sorted posting per character. Keep the original catalog order for ranking ties.
    let mut postings = FxHashMap::<char, Vec<u32>>::default();
    for (id, item) in items.iter().enumerate().filter(|(_, item)| item.visible) {
        for ch in item.searchable.chars().chain(item.glyph_key.chars()).chain(item.name_lower.chars()) {
            let list = postings.entry(ch).or_default();
            if list.last() != Some(&(id as u32)) {
                list.push(id as u32);
            }
        }
    }
    Index { items, texts, wechat, base_of, postings }
}

impl Index {
    // Substrings must contain the rarest character of at least one spelling of
    // every term. Use the cheapest union, then verify the full predicate below.
    fn candidates(&self, variants: &[Vec<String>]) -> Option<Vec<u32>> {
        let mut cheapest = None;
        let mut cost = self.items.len();
        for term in variants {
            let mut lists = Vec::with_capacity(term.len());
            for spelling in term {
                let ids = spelling.chars().filter(|&c| c != '\u{fe0f}')
                    .map(|ch| self.postings.get(&ch).map(Vec::as_slice).unwrap_or_default())
                    .min_by_key(|ids| ids.len())?;
                lists.push(ids);
            }
            let count = lists.iter().map(|ids| ids.len()).sum::<usize>();
            if count < cost {
                cost = count;
                cheapest = Some(lists);
            }
        }
        let lists = cheapest?;
        let mut ids = Vec::with_capacity(cost);
        for list in &lists {
            ids.extend_from_slice(list);
        }
        if lists.len() > 1 {
            ids.sort_unstable();
            ids.dedup();
        }
        Some(ids)
    }
}

pub fn search(
    index: &Index,
    query: &str,
    favorites: &[String],
    recent: &[String],
    custom: &[String],
    include_wechat: bool,
) -> Vec<String> {
    search_impl(index, query, favorites, recent, custom, include_wechat, true)
}

fn search_impl(
    index: &Index,
    query: &str,
    favorites: &[String],
    recent: &[String],
    custom: &[String],
    include_wechat: bool,
    use_postings: bool,
) -> Vec<String> {
    let normalized = query.trim().to_lowercase();
    if normalized.is_empty() {
        return Vec::new();
    }

    let raw_terms: Vec<&str> = normalized.split_whitespace().collect();
    if raw_terms.is_empty() {
        return Vec::new();
    }
    let variants: Vec<Vec<String>> = raw_terms
        .iter()
        .map(|term| match PINYIN_EXPANSIONS.iter().find(|(key, _)| key == term) {
            Some((_, expansion)) => vec![(*term).to_string(), (*expansion).to_string()],
            None => vec![(*term).to_string()],
        })
        .collect();

    let mut usage_rank: FxHashMap<&str, i32> = FxHashMap::default();
    let mut next_rank = 0i32;
    for glyph in favorites.iter().chain(recent.iter()) {
        let base = index.base_of.get(glyph).map(String::as_str).unwrap_or(glyph.as_str());
        if !usage_rank.contains_key(base) {
            usage_rank.insert(base, next_rank);
            next_rank += 1;
        }
    }

    let literal_query = key(&normalized);
    let tones = normalized.contains("肤色") || normalized.contains("skin tone");

    let mut best: FxHashMap<String, (i32, i32, i32)> = FxHashMap::default();
    let mut order = 0i32;

    let candidates = use_postings.then(|| index.candidates(&variants)).flatten();
    let count = candidates.as_ref().map_or(index.items.len(), Vec::len);
    for pos in 0..count {
        let id = candidates.as_ref().map_or(pos, |ids| ids[pos] as usize);
        let item = &index.items[id];
        if !item.visible {
            continue;
        }
        let literal = item.glyph_key == literal_query;
        if !literal && !tones && item.base != item.glyph {
            continue;
        }
        let mut tier = -1;
        if literal || item.name_lower == normalized {
            tier = 0;
        } else if matches_all(&item.searchable, &variants) {
            let prefix = matches_prefix(&item.name_lower, &variants[0]);
            tier = if usage_rank.contains_key(item.base.as_str()) {
                1
            } else if prefix {
                2
            } else {
                3
            };
        }
        if tier >= 0 {
            let rank = usage_rank.get(item.base.as_str()).copied().unwrap_or(i32::MAX);
            add_best(&mut best, &item.glyph, tier, rank, order);
            order += 1;
        }
    }

    for entry in &index.texts {
        let mut tier = -1;
        if entry.glyph_lower == normalized || entry.description_lower == normalized {
            tier = 0;
        } else if matches_all(&entry.searchable, &variants) {
            let rank = usage_rank.get(entry.glyph.as_str());
            tier = if rank.is_some() {
                1
            } else if matches_prefix(&entry.description_lower, &variants[0]) {
                2
            } else {
                3
            };
        }
        if tier >= 0 {
            let rank = usage_rank.get(entry.glyph.as_str()).copied().unwrap_or(i32::MAX);
            add_best(&mut best, &entry.glyph, tier, rank, order);
            order += 1;
        }
    }

    for value in custom {
        let lower = value.to_lowercase();
        if lower == normalized || matches_all(&lower, &variants) {
            let tier = if lower == normalized { 0 } else { 1 };
            add_best(&mut best, value, tier, 0, order);
            order += 1;
        }
    }

    if include_wechat {
        for entry in &index.wechat {
            let mut tier = -1;
            if entry.token.eq_ignore_ascii_case(&normalized) || entry.name_lower == normalized {
                tier = 0;
            } else if matches_all(&entry.searchable, &variants) {
                let rank = usage_rank.get(entry.token.as_str());
                tier = if rank.is_some() {
                    1
                } else if matches_prefix(&entry.name_lower, &variants[0]) {
                    2
                } else {
                    3
                };
            }
            if tier >= 0 {
                let rank = usage_rank.get(entry.token.as_str()).copied().unwrap_or(i32::MAX);
                add_best(&mut best, &entry.token, tier, rank, order);
                order += 1;
            }
        }
    }

    let mut scored: Vec<(String, (i32, i32, i32))> = best.into_iter().collect();
    scored.sort_by(|a, b| a.1.cmp(&b.1));
    scored.into_iter().map(|(glyph, _)| glyph).collect()
}

fn key(glyph: &str) -> String {
    glyph.replace('\u{FE0F}', "")
}

fn matches_all(searchable: &str, variants: &[Vec<String>]) -> bool {
    variants
        .iter()
        .all(|term| term.iter().any(|variant| searchable.contains(variant.as_str())))
}

fn matches_prefix(target: &str, variants: &[String]) -> bool {
    variants.iter().any(|variant| target.starts_with(variant.as_str()))
}

fn add_best(
    map: &mut FxHashMap<String, (i32, i32, i32)>,
    glyph: &str,
    tier: i32,
    rank: i32,
    order: i32,
) {
    match map.get(glyph) {
        Some(existing)
            if !(tier < existing.0 || (tier == existing.0 && rank < existing.1)) => {}
        _ => {
            map.insert(glyph.to_string(), (tier, rank, order));
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const QUERIES: &[&str] = &[
        "笑", "大笑", "kaixin", "kx", "爱心", "红色", "dog", "cat", "skin tone",
        "人", "太阳", "smiling face", "xiao", "开心", "shoudao", "咖啡", "赞",
        "❤️", "❤", "👍🏽", "笑 猫", "生日", "没有这个词", "🎁", "a", "😾",
    ];

    fn check(index: &Index, query: &str) {
        let run = |indexed| search_impl(index, query, &["😁".into()], &["👍🏽".into()],
            &["自定义".into()], true, indexed);
        assert_eq!(run(true), run(false), "{query}");
    }

    #[test]
    fn postings_keep_aliases_literals_and_order() {
        let rows = [
            "😁\t开怀\t笑 开心 grin\t😁\t1", "😆\t笑脸\t开心 大笑\t😆\t1",
            "❤️\t红心\t红色 爱心\t❤️\t1", "👍🏽\t赞\t赞 skin tone\t👍\t1",
            "😾\t生气的猫\t猫\t😾\t0", "🧡\t橙心\t爱心\t🧡\t1",
        ].map(String::from);
        let idx = build(&rows, &["(^_^)\t微笑\t开心 笑".into()], &["[笑]\t笑".into()]);
        for query in QUERIES.iter().copied().chain(["❤️️", "开怀", "自定义", "[笑]", "笑 开心"]) {
            check(&idx, query);
        }
        assert_eq!(search(&idx, "❤", &[], &[], &[], false), ["❤️"]);
        assert_eq!(search(&idx, "kx", &[], &[], &[], false), ["😁", "😆", "(^_^)"]);
    }

    #[test]
    #[ignore = "requires :app:generateEmojiCatalog; run in release mode"]
    fn benchmark_emoji_postings() {
        use std::{hint::black_box, time::Instant};
        let data = std::fs::read_to_string(concat!(env!("CARGO_MANIFEST_DIR"),
            "/../build/emoji-assets/emoji/catalog.tsv")).unwrap();
        let rows: Vec<_> = data.lines().map(|row| {
            let fields: Vec<_> = row.split('\t').collect();
            format!("{}\t{}\t{} | {}\t{}\t1", fields[1], fields[2], fields[2..6].join(" | "), fields[0], fields[6])
        }).collect();
        let start = Instant::now();
        let idx = build(&rows, &[], &[]);
        println!("rows={} build={:?} posting_capacity_bytes={}", rows.len(), start.elapsed(),
            idx.postings.values().map(|v| v.capacity() * 4).sum::<usize>());
        for q in QUERIES { check(&idx, q); }
        for indexed in [false, true] {
            let start = Instant::now();
            for _ in 0..100 {
                for q in QUERIES {
                    black_box(search_impl(&idx, q, &[], &[], &[], false, indexed));
                }
            }
            println!("indexed={indexed} queries={} elapsed={:?}", QUERIES.len() * 100, start.elapsed());
        }
    }
}
