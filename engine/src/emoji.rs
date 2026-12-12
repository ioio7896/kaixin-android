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

    Index { items, texts, wechat, base_of }
}

pub fn search(
    index: &Index,
    query: &str,
    favorites: &[String],
    recent: &[String],
    custom: &[String],
    include_wechat: bool,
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

    for item in &index.items {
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
