//! Rank existing matches without changing their reading or the number of consumed keys.
use super::*;

// Rescore existing dictionary matches only. Never insert fragments.
fn conversational_bonus(word: &str) -> i32 {
    match word {
        "你好" | "谢谢" | "再见" | "晚安" | "早安" | "收到" | "好的" |
        "没事" | "知道了" | "为什么" | "对不起" | "没关系" | "没问题" | "没办法" |
        "不客气" | "在干嘛" | "不知道" | "我知道" | "怎么样" | "可以吗" | "怎么办" |
        "什么样" | "等一下" | "一会儿" | "不要紧" | "辛苦了" | "好了吗" | "有时间" => 100,
        "订单" | "快递" | "邮箱" | "密码" | "手机" | "微信" | "文件" |
        "图片" | "视频" | "消息" | "电话" | "电脑" | "地址" | "付款" |
        "退款" | "照片" | "吃饭" | "睡觉" | "回家" | "上班" | "下班" |
        "朋友" | "感冒" | "房间" | "高铁" | "地铁" | "打车" | "开会" |
        "快到了" | "工作日" | "打电话" => 68,
        "今天" | "明天" | "现在" | "晚上" | "刚才" | "昨天" | "上午" |
        "下午" | "时间" | "星期" | "怎么" | "什么" | "哪里" | "多少" |
        "为啥" | "可以" | "知道" | "觉得" | "喜欢" | "希望" | "生活" |
        "时候" | "最好" | "之后" | "北京" | "广州" | "深圳" |
        "重庆" | "中国" | "爱你" => 32,
        "上海" | "工作" => 36,
        _ => 0,
    }
}

pub(super) struct Ranking {
    pub numeric: bool,
    pub unrestricted: bool,
    pub abbreviations: bool,
    pub exact_single_syllable: bool,
    pub corrections_enabled: bool,
    pub limit: usize,
    pub query_time: u64,
}

impl Ranking {
    /// Returns whether top-k selection discarded additional matches.
    pub(super) fn apply(
        self,
        list: &mut Vec<RawCandidate<'_>>,
        g: &Graph<'_>,
        user: &UserModel,
        cancel: &QueryCancellation<'_>,
    ) -> Result<bool, QueryCancelled> {
        let Self { numeric, unrestricted, abbreviations, exact_single_syllable,
            corrections_enabled, limit, query_time } = self;
        let n = g.len;
        let mut may_have_more = false;
        let shortcuts = abbreviations && unrestricted
            && (2..=6).contains(&n) && g.start == 0
            && g.raw.bytes().all(|b| if numeric { (b'2'..=b'9').contains(&b) } else { b.is_ascii_lowercase() });
        let short = |c: &RawCandidate<'_>| c.tier == TIER_EXACT_SHORT
            && (2..=3).contains(&c.word_chars) && !c.seq.as_slice().is_empty();
        if shortcuts && list.iter().any(|c| c.consumed == n && short(c)) {
            let key = format!("{}{}", if numeric { "#9:" } else { "#26:" }, g.raw);
            for c in list.iter_mut() {
                cancel.step()?;
                if c.consumed != n { continue; }
                if short(c) {
                    // Preserve sh+j alongside s+h+j. Numeric paths pay a larger
                    // per-initial cost and need their own compensation.
                    let compact = match (numeric, n, c.word_chars) {
                        (true, 2, 2) => 300,
                        (true, 3, 3) => 540,
                        (false, 2, 2) => 160,
                        (false, 3, 3) => 130,
                        _ => 0,
                    };
                    c.cost -= compact + conversational_bonus(&c.word)
                        + user.shortcut_bonus(&key, &c.word, query_time);
                } else if !numeric && n <= 3 && c.tier == TIER_EXACT_FULL && c.word.is_ascii()
                    && !matches!(g.raw.as_str(), "ai" | "cpu" | "usb" | "pdf" | "app" | "api" | "gps") {
                    c.cost += 360;
                }
            }
        }
        // A modest chat prior breaks close T9 collisions only on complete
        // multi-syllable words. Explicit paths, learned pins and prefixes keep their scores.
        if numeric && unrestricted {
            for c in list.iter_mut() {
                cancel.step()?;
                if c.tier == TIER_EXACT_FULL && c.consumed == n && c.word_chars >= 2 {
                    c.cost -= conversational_bonus(&c.word) / 8;
                }
            }
        }
        let base_rank = |a: &RawCandidate<'_>, b: &RawCandidate<'_>| {
            let fa = a.consumed == n;
            let fb = b.consumed == n;
            fb.cmp(&fa)
                .then_with(|| if fa { std::cmp::Ordering::Equal } else { b.consumed.cmp(&a.consumed) })
                .then(a.secondary_single.cmp(&b.secondary_single))
                .then(a.cost.cmp(&b.cost))
                .then(a.word_chars.cmp(&b.word_chars))
                // Integer log costs collapse high frequencies into the same bucket.
                .then_with(|| if a.word_chars == 1 { b.score.cmp(&a.score) } else { std::cmp::Ordering::Equal })
                .then(a.word.cmp(&b.word))
        };
        // Reserve positions before top-k selection. Both fast and supplemental
        // queries should expose the same leading words, with consumption intact.
        if shortcuts && !list.is_empty() {
            let dual = matches!(g.raw.as_str(), "sh" | "ch" | "zh");
            let ambiguous = n <= 3 && (numeric || exact_single_syllable || dual);
            let keep = if dual { 1 } else if ambiguous { 2 } else { 3 };
            // A small ordered prefix plus a single scan avoids sorting large T9 lists twice.
            if list.len() > keep {
                list.select_nth_unstable_by(keep, base_rank);
            }
            let k = keep.min(list.len());
            list[..k].sort_unstable_by(base_rank);
            let pure = list[0].tier == TIER_EXACT_SHORT && list[0].consumed == n
                && !list[0].seq.as_slice().is_empty();
            if ambiguous || pure && n >= 3 {
                for (i, c) in list[..k].iter_mut().enumerate() { c.front = i as u8; }
                let mut picks: [Option<usize>; 2] = [None, None];
                for (i, c) in list.iter().enumerate().skip(k) {
                    cancel.step()?;
                    let reserve = if ambiguous {
                        c.consumed == n && c.cost <= 1120
                    } else {
                        c.consumed < n && c.cost <= 1100
                    };
                    if !short(c) || !reserve { continue; }
                    if picks[0].is_none_or(|j| base_rank(c, &list[j]).is_lt()) {
                        picks[1] = picks[0];
                        picks[0] = Some(i);
                    } else if picks[1].is_none_or(|j| base_rank(c, &list[j]).is_lt()) {
                        picks[1] = Some(i);
                    }
                }
                for (slot, i) in picks.into_iter().flatten().enumerate() {
                    list[i].front = (k + slot) as u8;
                }
                // Never displace explicit full-input pins.
                for c in list.iter_mut() {
                    if c.tier == TIER_USER && c.consumed == n && !c.secondary_single { c.front = 0; }
                }
            }
        }
        // Keep the first four natural choices. Reserve one later slot for a
        // daily polyphone or a frequent unfinished reading on crowded keys.
        // Select before truncation so first-frame and expanded pages agree.
        if unrestricted && !numeric && g.start == 0 && !exact_single_syllable && list.len() > 4
            && !list.iter().any(|c| c.tier == TIER_USER && c.consumed == n) {
            let preferred = |c: &RawCandidate<'_>| {
                c.consumed == n && c.word_chars == 2 && !c.seq.as_slice().is_empty()
                    && ((n == 2 && c.tier == TIER_EXACT_SHORT
                        && matches!(c.word.as_ref(), "行长" | "行家" | "长相"))
                        || (n >= 4 && c.tier == TIER_PREFIX && c.score >= 9000))
            };
            if list.iter().any(preferred) {
                let current = |a: &RawCandidate<'_>, b: &RawCandidate<'_>| {
                    a.front.cmp(&b.front).then_with(|| base_rank(a, b))
                };
                list.select_nth_unstable_by(4, current);
                if !list[..4].iter().any(preferred) {
                    list[..4].sort_unstable_by(current);
                    for (i, c) in list[..4].iter_mut().enumerate() { c.front = i as u8; }
                    if let Some(c) = list[4..].iter_mut().filter(|c| preferred(c))
                        .min_by(|a, b| b.score.cmp(&a.score).then_with(|| base_rank(a, b))) {
                        c.front = 4;
                    }
                }
            }
        }
        let rank = |a: &RawCandidate<'_>, b: &RawCandidate<'_>| {
            a.front.cmp(&b.front).then_with(|| base_rank(a,b))
        };
        // Preserve the full deduplication set for corrections and exact-syllable quotas.
        // Otherwise only the visible prefix needs a total order, even for wide T9 ranges.
        if list.len() > limit && !exact_single_syllable && !corrections_enabled {
            list.select_nth_unstable_by(limit, rank);
            list.truncate(limit);
            may_have_more = true;
        }
        list.sort_unstable_by(rank);
        // Prevent high-frequency prefix/abbreviation completions from evicting low-frequency
        // exact single-syllable characters past the candidate limit, while preserving the
        // relative order of all kept candidates.
        if exact_single_syllable && list.len() > limit {
            let exact_count = list
                .iter()
                .filter(|c| c.consumed == n && c.tier <= TIER_EXACT_FULL && !c.secondary_single)
                .count();
            // On tiny first frames expose the same shortcut slots as the full page.
            let reserved = list.iter().take(limit).filter(|c| c.front < 10 && short(c)).count();
            let mut non_exact_budget = limit.saturating_sub(exact_count).max(reserved);
            let mut exact_budget = limit - non_exact_budget;
            list.retain(|c| {
                if c.consumed == n && c.tier <= TIER_EXACT_FULL && !c.secondary_single {
                    if exact_budget > 0 {
                        exact_budget -= 1;
                        true
                    } else {
                        false
                    }
                } else if non_exact_budget > 0 {
                    non_exact_budget -= 1;
                    true
                } else {
                    false
                }
            });
        }
        cancel.check()?;
        Ok(may_have_more)
    }
}
