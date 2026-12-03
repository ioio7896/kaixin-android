//! Offline Chinese ASR post-processing: spoken punctuation, clause and sentence
//! punctuation, and inverse text normalization (numbers, dates, times, units).
//!
//! This is a dependency-free port of the former Java implementation. The
//! recognizer emits UTF-8 text; every offset handled here is a character index,
//! matching the Java version's UTF-16 indices for the BMP text it produces.

const SENTENCE_ENDERS: &str = "。？！；,.!?;：:\n";

const QUESTION_PATTERNS: &[&str] = &[
    "为什么", "为啥", "怎么", "怎样", "怎么样", "多少", "几点", "几个", "几天", "几年",
    "哪里", "哪儿", "哪个", "哪位", "哪些", "哪天", "谁", "什么", "啥", "是不是", "能不能",
    "可不可以", "有没有", "好不好", "行不行", "对不对", "会不会", "要不要", "来不来",
    "去不去", "忙不忙", "贵不贵", "远不远", "是否", "难道", "何必", "几号", "星期几", "周几",
];

const EXCLAMATION_PATTERNS: &[&str] = &[
    "太好了", "真棒", "太棒了", "真不错", "太厉害了", "天哪", "糟糕", "加油",
    "小心", "快点", "哈哈", "太开心了", "真好看", "太赞了", "谢谢你",
];

const STRICT_UNITS: &[&str] = &[
    "块钱", "元", "角", "美元", "欧元", "米", "厘米", "毫米", "公里", "千米", "千克",
    "公斤", "克", "吨", "毫升", "升", "度", "分钟", "小时", "秒", "页", "楼", "层",
    "室", "路", "平米", "平方米", "岁",
];

const GENERAL_UNITS: &[&str] = &[
    "块", "斤", "天", "年", "个月", "周", "次", "倍", "个", "名", "人", "条", "张",
    "件", "份", "本", "台", "辆", "家", "套", "座",
];

const NUMERAL: &str = "零一二两三四五六七八九十百千万";
const TIME_HOUR: &str = "零一二两三四五六七八九十";
const TIME_MINUTE: &str = "零一二三四五六七八九十";
const PLAIN_DIGITS: &str = "零〇一幺二三四五六七八九";

pub fn insert_clause_commas(raw: &str, pauses: &[i32], auto_punct: bool) -> String {
    if !auto_punct || raw.is_empty() || pauses.is_empty() {
        return raw.to_string();
    }
    let chars: Vec<char> = raw.chars().collect();
    let mut out = String::with_capacity(raw.len() + pauses.len());
    let mut cursor = 0usize;
    let mut last_break = 0usize;
    for &pause in pauses {
        if pause < 0 {
            continue;
        }
        let pos = pause as usize;
        if pos <= cursor || pos >= chars.len() {
            continue;
        }
        for c in &chars[cursor..pos] {
            out.push(*c);
        }
        cursor = pos;
        if pos - last_break >= 4 {
            let prev = out.chars().last().unwrap_or('\0');
            let next = chars[pos];
            if !SENTENCE_ENDERS.contains(prev)
                && prev != '，'
                && prev != '、'
                && !SENTENCE_ENDERS.contains(next)
                && next != '，'
                && next != '、'
            {
                out.push('，');
                last_break = pos;
            }
        }
    }
    for c in &chars[cursor..] {
        out.push(*c);
    }
    out
}

pub fn process(text: &str, spoken_punctuation: bool, smart_numbers: bool) -> String {
    if text.is_empty() {
        return String::new();
    }
    let mut result = text.to_string();
    if spoken_punctuation {
        result = apply_spoken_punctuation(&result);
    }
    if smart_numbers {
        result = normalize_numbers(&result);
    }
    clean_redundant_punctuation(&result)
}

pub fn finish_sentence(text: &str, auto_punctuation: bool) -> String {
    if !auto_punctuation {
        return text.to_string();
    }
    let mut chars: Vec<char> = text.chars().collect();
    if chars.is_empty() {
        return String::new();
    }
    let mut last = *chars.last().unwrap();
    if last == '，' || last == '、' {
        chars.pop();
        let Some(&value) = chars.last() else { return String::new() };
        last = value;
    }
    if SENTENCE_ENDERS.contains(last) {
        return chars.into_iter().collect();
    }
    let clause = last_sentence_slice(&chars);
    if clause.is_empty() {
        return chars.into_iter().collect();
    }
    let mut out: String = chars.into_iter().collect();
    out.push(classify_ending(&clause));
    out
}

fn last_sentence_slice(chars: &[char]) -> String {
    let mut start = chars.len();
    while start > 0 {
        let c = chars[start - 1];
        if matches!(c, '。' | '？' | '！' | '\n' | '?' | '!') {
            break;
        }
        start -= 1;
    }
    chars[start..].iter().collect::<String>().trim().to_string()
}

fn classify_ending(clause: &str) -> char {
    let Some(last) = clause.chars().last() else { return '。' };
    if last == '吗' || last == '呢' || last == '嘛' {
        return '？';
    }
    if last == '么' && !clause.ends_with("那么") && !clause.ends_with("这么") {
        return '？';
    }
    if QUESTION_PATTERNS.iter().any(|cue| clause.contains(cue)) {
        return '？';
    }
    if EXCLAMATION_PATTERNS.iter().any(|cue| clause.contains(cue)) {
        return '！';
    }
    if matches!(last, '啊' | '呀' | '啦' | '哇')
        && (clause.contains('太') || clause.contains('真') || clause.contains("多么"))
    {
        return '！';
    }
    '。'
}

fn apply_spoken_punctuation(input: &str) -> String {
    input
        .replace("另起一行", "\n")
        .replace("换行", "\n")
        .replace("感叹号", "！")
        .replace("叹号", "！")
        .replace("问号", "？")
        .replace("句号", "。")
        .replace("逗号", "，")
        .replace("冒号", "：")
        .replace("分号", "；")
        .replace("顿号", "、")
}

fn clean_redundant_punctuation(input: &str) -> String {
    let chars: Vec<char> = input.chars().collect();
    if chars.len() < 2 {
        return input.to_string();
    }
    let mut out: Vec<char> = Vec::with_capacity(chars.len());
    let mut prev = '\0';
    for c in chars {
        if c == prev && "，。？！；：、".contains(c) {
            continue;
        }
        if (prev == '，' || prev == '、') && "。？！；".contains(c) {
            if let Some(last) = out.last_mut() {
                *last = c;
            }
            prev = c;
            continue;
        }
        out.push(c);
        prev = c;
    }
    out.into_iter().collect()
}

pub fn normalize_numbers(input: &str) -> String {
    if input.chars().count() < 2 {
        return input.to_string();
    }
    let mut result = replace_scan(input, match_year);
    result = replace_scan(&result, match_percent);
    result = replace_scan(&result, match_date);
    result = replace_scan(&result, match_time);
    result = replace_scan(&result, match_decimal);
    result = replace_scan(&result, match_digit_run);
    result = replace_scan(&result, match_ordinal);
    result = replace_scan(&result, match_strict_unit);
    replace_scan(&result, match_general_unit)
}

fn replace_scan(
    input: &str,
    matcher: impl Fn(&[char], usize) -> Option<(usize, String)>,
) -> String {
    let chars: Vec<char> = input.chars().collect();
    if chars.is_empty() {
        return String::new();
    }
    let mut out = String::with_capacity(input.len());
    let mut index = 0usize;
    while index < chars.len() {
        match matcher(&chars, index) {
            Some((end, replacement)) if end > index => {
                out.push_str(&replacement);
                index = end;
            }
            _ => {
                out.push(chars[index]);
                index += 1;
            }
        }
    }
    out
}

fn match_year(chars: &[char], i: usize) -> Option<(usize, String)> {
    if i + 5 > chars.len() || chars[i + 4] != '年' {
        return None;
    }
    if !chars[i..i + 4].iter().all(|c| "零〇一二三四五六七八九".contains(*c)) {
        return None;
    }
    let text: String = chars[i..i + 4].iter().collect();
    let digits = spoken_digits_to_ascii(&text, false)?;
    Some((i + 5, format!("{}年", digits)))
}

fn match_percent(chars: &[char], i: usize) -> Option<(usize, String)> {
    let prefix: Vec<char> = "百分之".chars().collect();
    if i + 3 > chars.len() || chars[i..i + 3] != prefix[..] {
        return None;
    }
    let mut end = i + 3;
    while end < chars.len() && "零一二两三四五六七八九十百千万点".contains(chars[end]) {
        end += 1;
    }
    if end == i + 3 {
        return None;
    }
    let number: String = chars[i + 3..end].iter().collect();
    let original: String = chars[i..end].iter().collect();
    Some(match parse_chinese_decimal_or_int(&number) {
        Some(value) => (end, format!("{}%", value)),
        None => (end, original),
    })
}

fn match_date(chars: &[char], i: usize) -> Option<(usize, String)> {
    let mut month_end = i;
    while month_end < chars.len()
        && month_end - i < 3
        && "一二三四五六七八九十".contains(chars[month_end])
    {
        month_end += 1;
    }
    if month_end == i || month_end >= chars.len() || chars[month_end] != '月' {
        return None;
    }
    let day_start = month_end + 1;
    let mut day_end = day_start;
    while day_end < chars.len()
        && day_end - day_start < 3
        && "一二三四五六七八九十".contains(chars[day_end])
    {
        day_end += 1;
    }
    if day_end == day_start || day_end >= chars.len() {
        return None;
    }
    let suffix = chars[day_end];
    if suffix != '日' && suffix != '号' {
        return None;
    }
    let end = day_end + 1;
    let month_text: String = chars[i..month_end].iter().collect();
    let day_text: String = chars[day_start..day_end].iter().collect();
    let month = parse_chinese_int(&month_text);
    let day = parse_chinese_int(&day_text);
    let original: String = chars[i..end].iter().collect();
    if (1..=12).contains(&month) && (1..=31).contains(&day) {
        Some((end, format!("{}月{}{}", month, day, suffix)))
    } else {
        Some((end, original))
    }
}

fn match_time(chars: &[char], i: usize) -> Option<(usize, String)> {
    if i > 0 && NUMERAL.contains(chars[i - 1]) {
        return None;
    }
    let mut hour_end = i;
    while hour_end < chars.len()
        && hour_end - i < 3
        && TIME_HOUR.contains(chars[hour_end])
    {
        hour_end += 1;
    }
    if hour_end == i || hour_end >= chars.len() || chars[hour_end] != '点' {
        return None;
    }
    let hour_text: String = chars[i..hour_end].iter().collect();
    let hour = parse_chinese_int(&hour_text);
    let after = hour_end + 1;

    if after < chars.len() && (chars[after] == '半' || chars[after] == '钟') {
        let end = after + 1;
        let original: String = chars[i..end].iter().collect();
        return Some(if (0..=24).contains(&hour) {
            (end, format!("{}点{}", hour, chars[after]))
        } else {
            (end, original)
        });
    }

    let mut minute_end = after;
    while minute_end < chars.len()
        && minute_end - after < 3
        && TIME_MINUTE.contains(chars[minute_end])
    {
        minute_end += 1;
    }
    if minute_end > after && minute_end < chars.len() && chars[minute_end] == '分' {
        if chars.get(minute_end + 1) != Some(&'钟') {
            let end = minute_end + 1;
            let original: String = chars[i..end].iter().collect();
            if !(0..=24).contains(&hour) {
                return Some((end, original));
            }
            let minute_text: String = chars[after..minute_end].iter().collect();
            return Some((end, time_value(hour, &minute_text, true, &original)));
        }
    }

    let mut spoken_end = after;
    if spoken_end < chars.len() && "一二三四五".contains(chars[spoken_end]) {
        spoken_end += 1;
    }
    if spoken_end < chars.len() && chars[spoken_end] == '十' {
        spoken_end += 1;
        if spoken_end < chars.len() && "一二三四五六七八九".contains(chars[spoken_end]) {
            spoken_end += 1;
        }
        let next = chars.get(spoken_end).copied();
        if !matches!(next, Some(c) if "零一二三四五六七八九十分".contains(c)) {
            let original: String = chars[i..spoken_end].iter().collect();
            if !(0..=24).contains(&hour) {
                return Some((spoken_end, original));
            }
            let minute_text: String = chars[after..spoken_end].iter().collect();
            return Some((spoken_end, time_value(hour, &minute_text, false, &original)));
        }
    }
    None
}

fn time_value(hour: i64, minute_text: &str, has_fen: bool, original: &str) -> String {
    let chars: Vec<char> = minute_text.chars().collect();
    let leading_zero =
        chars.len() == 2 && chars[0] == '零' && digit_value(chars[1], false) >= 0;
    let parse_text: String = if leading_zero {
        chars[1..].iter().collect()
    } else {
        minute_text.to_string()
    };
    let minute = parse_chinese_int(&parse_text);
    if (0..=59).contains(&minute) {
        format!(
            "{}点{}{}{}",
            hour,
            if leading_zero { "0" } else { "" },
            minute,
            if has_fen { "分" } else { "" }
        )
    } else {
        original.to_string()
    }
}

fn match_decimal(chars: &[char], i: usize) -> Option<(usize, String)> {
    let mut int_end = i;
    while int_end < chars.len() && NUMERAL.contains(chars[int_end]) {
        int_end += 1;
    }
    if int_end == i || int_end >= chars.len() || chars[int_end] != '点' {
        return None;
    }
    let fraction_start = int_end + 1;
    let mut fraction_end = fraction_start;
    while fraction_end < chars.len() && "零一二三四五六七八九".contains(chars[fraction_end]) {
        fraction_end += 1;
    }
    if fraction_end == fraction_start {
        return None;
    }
    let next = chars.get(fraction_end).copied();
    if matches!(next, Some('十') | Some('半') | Some('钟')) {
        return None;
    }
    if next == Some('分') && chars.get(fraction_end + 1) != Some(&'钟') {
        return None;
    }
    let int_text: String = chars[i..int_end].iter().collect();
    let fraction_text: String = chars[fraction_start..fraction_end].iter().collect();
    let int_part = parse_chinese_int(&int_text);
    let original: String = chars[i..fraction_end].iter().collect();
    Some(match spoken_digits_to_ascii(&fraction_text, false) {
        Some(fraction) if int_part >= 0 => (fraction_end, format!("{}.{}", int_part, fraction)),
        _ => (fraction_end, original),
    })
}

fn match_digit_run(chars: &[char], i: usize) -> Option<(usize, String)> {
    let mut end = i;
    while end < chars.len() && PLAIN_DIGITS.contains(chars[end]) {
        end += 1;
    }
    if end - i < 4 {
        return None;
    }
    let text: String = chars[i..end].iter().collect();
    let digits = spoken_digits_to_ascii(&text, true)?;
    Some((end, digits))
}

fn match_ordinal(chars: &[char], i: usize) -> Option<(usize, String)> {
    if chars[i] != '第' {
        return None;
    }
    let mut end = i + 1;
    while end < chars.len() && "一二三四五六七八九十百千万".contains(chars[end]) {
        end += 1;
    }
    if end - (i + 1) < 2 {
        return None;
    }
    let text: String = chars[i + 1..end].iter().collect();
    let value = parse_chinese_int(&text);
    let original: String = chars[i..end].iter().collect();
    Some(if value >= 10 {
        (end, format!("第{}", value))
    } else {
        (end, original)
    })
}

fn match_strict_unit(chars: &[char], i: usize) -> Option<(usize, String)> {
    let mut number_end = i;
    while number_end < chars.len() && "一二两三四五六七八九十百千万".contains(chars[number_end]) {
        number_end += 1;
    }
    if number_end == i {
        return None;
    }
    let unit = STRICT_UNITS
        .iter()
        .copied()
        .find(|unit| starts_with_chars(chars, number_end, unit))?;
    let end = number_end + unit.chars().count();
    let raw_number: String = chars[i..number_end].iter().collect();
    let original: String = chars[i..end].iter().collect();
    if original == "一度" {
        return Some((end, original));
    }
    let value = parse_chinese_int(&raw_number);
    if value >= 0 && (value >= 2 || raw_number.chars().count() >= 2 || unit != "度") {
        Some((end, format!("{}{}", value, unit)))
    } else {
        Some((end, original))
    }
}

fn match_general_unit(chars: &[char], i: usize) -> Option<(usize, String)> {
    let mut number_end = i;
    while number_end < chars.len() && "一二两三四五六七八九十百千万".contains(chars[number_end]) {
        number_end += 1;
    }
    if number_end - i < 2 {
        return None;
    }
    let unit = GENERAL_UNITS
        .iter()
        .copied()
        .find(|unit| starts_with_chars(chars, number_end, unit))?;
    let end = number_end + unit.chars().count();
    let raw_number: String = chars[i..number_end].iter().collect();
    let original: String = chars[i..end].iter().collect();
    let value = parse_chinese_int(&raw_number);
    Some(if value >= 10 {
        (end, format!("{}{}", value, unit))
    } else {
        (end, original)
    })
}

fn starts_with_chars(chars: &[char], at: usize, value: &str) -> bool {
    let mut index = at;
    for c in value.chars() {
        if chars.get(index) != Some(&c) {
            return false;
        }
        index += 1;
    }
    true
}

fn parse_chinese_decimal_or_int(text: &str) -> Option<String> {
    let chars: Vec<char> = text.chars().collect();
    if let Some(dot) = chars.iter().position(|c| *c == '点') {
        let int_text: String = chars[..dot].iter().collect();
        let fraction_text: String = chars[dot + 1..].iter().collect();
        let int_part = parse_chinese_int(&int_text);
        let fraction = spoken_digits_to_ascii(&fraction_text, false)?;
        return (int_part >= 0).then(|| format!("{}.{}", int_part, fraction));
    }
    let value = parse_chinese_int(text);
    (value >= 0).then(|| value.to_string())
}

fn spoken_digits_to_ascii(text: &str, allow_yao: bool) -> Option<String> {
    if text.is_empty() {
        return None;
    }
    let mut out = String::with_capacity(text.len());
    for c in text.chars() {
        let value = digit_value(c, allow_yao);
        if value < 0 {
            return None;
        }
        out.push((b'0' + value as u8) as char);
    }
    Some(out)
}

fn digit_value(c: char, allow_yao: bool) -> i32 {
    match c {
        '零' | '〇' => 0,
        '一' => 1,
        '幺' => {
            if allow_yao {
                1
            } else {
                -1
            }
        }
        '二' | '两' => 2,
        '三' => 3,
        '四' => 4,
        '五' => 5,
        '六' => 6,
        '七' => 7,
        '八' => 8,
        '九' => 9,
        _ => -1,
    }
}

fn parse_chinese_int(text: &str) -> i64 {
    let chars: Vec<char> = text.chars().collect();
    if chars.is_empty() {
        return -1;
    }
    if chars.len() == 1 && chars[0] == '十' {
        return 10;
    }
    let mut total: i64 = 0;
    let mut section: i64 = 0;
    let mut number: i64 = -1;
    let mut saw_unit = false;
    for &c in &chars {
        let digit = digit_value(c, false);
        if digit >= 0 {
            if number >= 0 {
                return -1;
            }
            number = digit as i64;
            continue;
        }
        saw_unit = true;
        let unit: i64 = match c {
            '十' => 10,
            '百' => 100,
            '千' => 1000,
            '万' => {
                section += number.max(0);
                if section == 0 {
                    section = 1;
                }
                total += section * 10000;
                section = 0;
                number = -1;
                continue;
            }
            _ => return -1,
        };
        if number < 0 {
            number = if unit == 10 && section == 0 && total == 0 { 1 } else { 0 };
        }
        section += number * unit;
        number = -1;
    }
    if number >= 0 {
        let len = chars.len();
        if saw_unit && len >= 2 && chars[len - 2] == '百' {
            section += number * 10;
        } else if saw_unit && len >= 2 && chars[len - 2] == '千' {
            section += number * 100;
        } else if saw_unit && len >= 2 && chars[len - 2] == '万' {
            total += number * 1000;
        } else {
            section += number;
        }
    }
    total + section
}
