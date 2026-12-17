package com.example.offlineime

import android.content.Context
import android.graphics.Paint
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.ArrayList
import java.util.Collections
import java.util.HashMap
import java.util.HashSet
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Unicode emoji, kaomoji, combos, decorative symbols, search annotations and device-supported
 * glyphs.
 */
internal class EmojiCatalog {
    companion object {
        const val SECTION_PREFIX: String = "\u0000SECTION:"
        @JvmField
        val CATEGORIES: Array<String> =
            arrayOf<String>(
                "最近",
                "收藏",
                "颜文字",
                "组合",
                "装饰",
                "笑脸",
                "人物",
                "动物",
                "食物",
                "旅行",
                "活动",
                "物品",
                "符号",
                "旗帜",
            )
        @JvmField
        val SEARCH_HOT_TAGS: Array<String> =
            arrayOf<String>("开心", "大笑", "赞", "哭", "爱", "加油", "吃瓜", "动物", "食物")
        private val DEFAULTS: Array<String> =
            "😀 😂 🥰 😍 😊 😎 🤔 🥺 😭 👍 🙏 👏 🎉 ❤️ ✨ 🔥 💪 🤝 🤗 😘 😅 🤣 😋 😴 🌹 🎂 ☕ 🍻 ✅ 💯"
                .split(Regex(" "))
                .toTypedArray()
        private val KAOMOJI_ENTRIES: Array<TextEntry> =
            arrayOf<TextEntry>(
                TextEntry("开心", "(^_^)", "开心微笑", "开心 高兴 笑 微笑 kaixin xiao", true),
                TextEntry("开心", "(≧▽≦)", "超级开心", "开心 大笑 高兴 哈哈 kaixin haha", true),
                TextEntry("开心", "(＾▽＾)", "乐呵呵", "开心 笑 高兴 xiao kaixin", true),
                TextEntry("开心", "(*^▽^*)", "甜甜一笑", "开心 微笑 可爱 xiao keai", true),
                TextEntry("开心", "(｡•̀ᴗ-)✧", "眨眼得意", "开心 眨眼 得意 酷 deyi", true),
                TextEntry("开心", "(๑•̀ㅂ•́)و✧", "加油打气", "加油 开心 努力 冲 jiayou chong", true),
                TextEntry("开心", "٩(๑❛ᴗ❛๑)۶", "元气满满", "开心 欢呼 元气 kaixin", true),
                TextEntry("开心", "ヽ(✿ﾟ▽ﾟ)ノ", "撒花欢呼", "开心 庆祝 撒花 欢呼 qingzhu", true),
                TextEntry("开心", "(●°u°●)​", "呆萌笑", "开心 可爱 呆萌 keai", true),
                TextEntry("开心", "(｡･ω･｡)", "乖巧", "开心 乖巧 可爱 keai", true),
                TextEntry("开心", "(◕‿◕)", "期待微笑", "微笑 期待 可爱 weixiao", true),
                TextEntry("开心", "(•̀ᴗ•́)و", "干劲十足", "加油 努力 冲 jiayou", true),
                TextEntry("开心", "\\(^o^)/", "欢呼耶", "开心 欢呼 耶 庆祝 kaixin", true),
                TextEntry("开心", "ヾ(◍°∇°◍)ﾉﾞ", "开心扑来", "开心 欢呼 撒娇 kaixin", true),
                TextEntry("开心", "☆*:.｡. o(≧▽≦)o .｡.:*☆", "星光庆祝", "开心 庆祝 撒花 太棒了 qingzhu", true),
                TextEntry("开心", "٩(ˊᗜˋ*)و", "欢呼打气", "开心 加油 打call jiayou", true),
                TextEntry("开心", "♪(^∇^*)", "哼歌开心", "开心 音乐 轻松 kaixin", true),
                TextEntry("贴贴卖萌", "(〃▽〃)", "害羞脸红", "害羞 脸红 卖萌 haixiu", true),
                TextEntry("贴贴卖萌", "(⁄ ⁄•⁄ω⁄•⁄ ⁄)", "超害羞", "害羞 脸红 心动 haixiu", true),
                TextEntry("贴贴卖萌", "(๑´ㅂ`๑)", "满足幸福", "开心 好吃 满足 卖萌 keai", true),
                TextEntry("贴贴卖萌", "(｡♥‿♥｡)", "爱心眼", "喜欢 爱你 花痴 心动 ai xihuan", true),
                TextEntry("贴贴卖萌", "(づ｡◕‿‿◕｡)づ", "求抱抱", "抱抱 贴贴 拥抱 撒娇 baobao tietie", true),
                TextEntry("贴贴卖萌", "(つ≧▽≦)つ", "飞扑抱抱", "抱抱 贴贴 开心 baobao tietie", true),
                TextEntry("贴贴卖萌", "(づ￣ ³￣)づ", "亲亲抱抱", "亲亲 抱抱 贴贴 爱你 qinqin baobao", true),
                TextEntry("贴贴卖萌", "(*￣3￣)╭", "飞吻亲亲", "亲亲 爱你 撒娇 qinqin", true),
                TextEntry("贴贴卖萌", "(っ´▽`)っ", "张手抱抱", "抱抱 贴贴 拥抱 baobao", true),
                TextEntry("贴贴卖萌", "(｡･ω･｡)ﾉ♡", "比心给你", "比心 爱你 喜欢 卖萌 bixin ai", true),
                TextEntry("贴贴卖萌", "(*´∀`*)", "温柔喜欢", "喜欢 幸福 开心 xihuan", true),
                TextEntry("贴贴卖萌", "♡(ӦｖӦ｡)", "心动比心", "爱你 喜欢 比心 ai bixin", true),
                TextEntry("贴贴卖萌", "( ˘ ³˘)♥", "甜蜜亲亲", "亲亲 爱你 喜欢 qinqin ai", true),
                TextEntry("贴贴卖萌", "(｡•́‿•̀｡)", "乖巧卖萌", "卖萌 可爱 乖巧 keai", true),
                TextEntry("贴贴卖萌", "(っ˘ω˘ς)", "安心贴贴", "安心 贴贴 舒服 tietie", true),
                TextEntry("贴贴卖萌", "(๑• . •๑)", "软萌发呆", "卖萌 发呆 可爱 keai", true),
                TextEntry("委屈哭哭", "(T_T)", "流泪哭", "哭 难过 伤心 委屈 ku nanguo", true),
                TextEntry("委屈哭哭", "(╥﹏╥)", "大哭泪奔", "哭 大哭 破防 难过 ku daku", true),
                TextEntry("委屈哭哭", "(；ω；)", "委屈想哭", "哭 委屈 可怜 ku weiqu", true),
                TextEntry("委屈哭哭", "(ಥ_ಥ)", "泪目感动", "哭 泪目 感动 难过 ku", true),
                TextEntry("委屈哭哭", "(｡•́︿•̀｡)", "委屈巴巴", "委屈 难过 失落 weiqu nanguo", true),
                TextEntry("委屈哭哭", "(つω`｡)", "揉眼哭", "哭 委屈 可怜 ku weiqu", true),
                TextEntry("委屈哭哭", "(ノ_<。)", "捂脸哭", "哭 委屈 难过 ku", true),
                TextEntry("委屈哭哭", "( ´•̥̥̥ω•̥̥̥` )", "眼泪汪汪", "哭 委屈 可怜 破防 ku weiqu", true),
                TextEntry("委屈哭哭", "ヽ(；▽；)ノ", "哭笑不得", "哭 感动 谢谢 哭笑不得 ku", true),
                TextEntry("生气", "(￣へ￣)", "哼不开心", "生气 哼 不爽 shengqi", true),
                TextEntry("生气", "(＃`Д´)", "发火生气", "生气 愤怒 气死了 shengqi", true),
                TextEntry("生气", "(╬ Ò﹏Ó)", "暴怒青筋", "生气 愤怒 暴怒 shengqi", true),
                TextEntry("生气", "(눈_눈)", "鄙视冷眼", "无语 鄙视 嫌弃 生气 wuyu", true),
                TextEntry("生气", "(¬_¬)", "斜眼嫌弃", "无语 嫌弃 白眼 wuyu", true),
                TextEntry("生气", "(￣︿￣)", "鼓嘴生气", "生气 哼 不满 shengqi", true),
                TextEntry("生气", "(╯°□°）╯︵ ┻━┻", "掀桌生气", "生气 掀桌 崩溃 气死了 shengqi", true),
                TextEntry("生气", "┬─┬ノ( º _ ºノ)", "淡定放回桌子", "冷静 淡定 放回桌子 搞笑", true),
                TextEntry("惊讶吃瓜", "Σ(°△°|||)", "震惊吓一跳", "惊讶 震惊 吓死了 jingya", true),
                TextEntry("惊讶吃瓜", "(⊙_⊙)", "瞪大眼惊讶", "惊讶 发呆 吃瓜 jingya chigua", true),
                TextEntry("惊讶吃瓜", "(°ロ°) !", "大吃一惊", "惊讶 震惊 天啊 jingya", true),
                TextEntry("惊讶吃瓜", "(・・;)", "汗颜尴尬", "尴尬 汗 无语 ganga wuyu", true),
                TextEntry("惊讶吃瓜", "(・_・ヾ", "挠头疑惑", "疑惑 尴尬 汗 yihuo", true),
                TextEntry("惊讶吃瓜", "(・・?)", "满脸问号", "疑问 问号 疑惑 不懂 yihuo", true),
                TextEntry("惊讶吃瓜", "¯\\_(ツ)_/¯", "摊手无奈", "无奈 无语 摊手 随便吧 wuyu", true),
                TextEntry("惊讶吃瓜", "┐(￣ヘ￣)┌", "耸肩无奈", "无奈 无语 耸肩 wuyu", true),
                TextEntry("惊讶吃瓜", "(￣▽￣;)", "尴尬微笑", "尴尬 汗 呵呵 无语 ganga", true),
                TextEntry("惊讶吃瓜", "(￢_￢)", "怀疑盯", "怀疑 暗中观察 吃瓜 chigua", true),
                TextEntry("惊讶吃瓜", "|･ω･｀)", "暗中观察", "暗中观察 偷看 吃瓜 围观 chigua", true),
                TextEntry("惊讶吃瓜", "|ω・）", "探头围观", "暗中观察 偷看 吃瓜 围观 chigua", true),
                TextEntry("惊讶吃瓜", "(｢･ω･)｢", "路过围观", "围观 吃瓜 嗨 chigua", true),
                TextEntry("惊讶吃瓜", "(｡ì _ í｡)", "认真围观", "认真 盯 观察", true),
                TextEntry("摆烂睡觉", "_(´ཀ`」 ∠)_", "吐血摆烂", "摆烂 累了 社死 躺平 摸鱼 bailan", true),
                TextEntry("摆烂睡觉", "_(¦3」∠)_", "咸鱼躺平", "躺平 摆烂 摸鱼 咸鱼 tangping moyu", true),
                TextEntry("摆烂睡觉", "(:3[▓▓]", "钻被窝躺平", "躺平 睡觉 摆烂 晚安 shuijiao wanan", true),
                TextEntry("摆烂睡觉", "orz", "五体投地服了", "服了 跪了 佩服 崩溃 摆烂", true),
                TextEntry("摆烂睡觉", "OTZ", "跪服崩溃", "服了 跪了 崩溃 摆烂", true),
                TextEntry("摆烂睡觉", "(－_－) zzZ", "困了睡觉", "睡觉 晚安 困 shuijiao wanan", true),
                TextEntry("摆烂睡觉", "(∪｡∪)｡｡｡zzZ", "香甜入睡", "睡觉 晚安 困 shuijiao wanan", true),
                TextEntry("摆烂睡觉", "(￣o￣) . z Z", "打瞌睡", "睡觉 困 摸鱼 shuijiao moyu", true),
                TextEntry("摆烂睡觉", "(－ω－) zzZ", "安心睡觉", "睡觉 晚安 困 shuijiao wanan", true),
                TextEntry("招呼加油", "ヾ(＾∇＾)", "挥手打招呼", "你好 嗨 再见 挥手 nihao zaijian", true),
                TextEntry("招呼加油", "(・ω・)ノ", "举手嗨", "你好 嗨 报道 收到 nihao", true),
                TextEntry("招呼加油", "( ´ ▽ ` )ﾉ", "开心再见", "你好 再见 拜拜 zaijian baibai", true),
                TextEntry("招呼加油", "ヾ(￣▽￣)Bye~", "拜拜再见", "再见 拜拜 zaijian baibai", true),
                TextEntry("招呼加油", "m(_ _)m", "鞠躬感谢", "谢谢 感谢 拜托 抱歉 xiexie", true),
                TextEntry("招呼加油", "(人´∀`)", "拜托谢谢", "谢谢 拜托 感谢 xiexie", true),
                TextEntry("招呼加油", "(o_ _)ﾉ彡☆", "拍桌大笑", "哈哈 笑死 大笑 haha xiaosi", true),
                TextEntry("招呼加油", "(ง •̀_•́)ง", "握拳加油", "加油 努力 冲 jiayou chong", true),
                TextEntry("招呼加油", "ᕦ(ò_óˇ)ᕤ", "秀肌肉加油", "加油 强 厉害 冲 jiayou", true),
                TextEntry("招呼加油", "( •̀ ω •́ )✧", "自信满满", "自信 加油 厉害 棒 jiayou", true),
                TextEntry("招呼加油", "(๑˃̵ᴗ˂̵)و", "胜利加油", "加油 耶 成功 jiayou", true),
                TextEntry("可爱动物", "(=^･ω･^=)", "小猫咪", "猫 猫咪 动物 可爱 mao dongwu", true),
                TextEntry("可爱动物", "ฅ^•ﻌ•^ฅ", "猫爪卖萌", "猫 猫咪 动物 卖萌 mao dongwu", true),
                TextEntry("可爱动物", "ฅ՞•ﻌ•՞ฅ", "软萌小猫", "猫 猫咪 动物 可爱 mao dongwu", true),
                TextEntry("可爱动物", "(=・ω・=)", "呆萌猫猫", "猫 猫咪 动物 mao dongwu", true),
                TextEntry("可爱动物", "(=ﾟωﾟ)ﾉ", "小猫挥手", "猫 你好 动物 mao dongwu", true),
                TextEntry("可爱动物", "ʕ•ᴥ•ʔ", "小熊熊", "熊 动物 可爱 xiong dongwu", true),
                TextEntry("可爱动物", "ʕ •ᴥ•ʔ", "圆脸小熊", "熊 动物 可爱 xiong dongwu", true),
                TextEntry("可爱动物", "／(･ × ･)＼", "小兔子", "兔子 动物 可爱 tuzi dongwu", true),
                TextEntry("可爱动物", "U・ᴥ・U", "小狗狗", "狗 狗狗 动物 可爱 gou dongwu", true),
                TextEntry("可爱动物", "( ´(00)ˋ )", "小猪猪", "猪 动物 可爱 zhu dongwu", true),
                TextEntry("可爱动物", "(•ө•)♡", "爱心小鸟", "鸟 动物 可爱 喜欢 dongwu", true),
                TextEntry("早安晚安", "ヾ(´〇` )ﾉ", "早安伸懒腰", "早上 起床 zaoan", true),
                TextEntry("早安晚安", "(っ﹏-) .｡o", "困得睁不开眼", "早安 困 kun", true),
                TextEntry("早安晚安", "( ˘ω˘ )ｽﾔｧ", "呼呼大睡", "睡觉 晚安 wanan", true),
                TextEntry("早安晚安", "(つ∀-)☆", "晚安好梦", "星星 睡觉 wanan", true),
                TextEntry("早安晚安", "(๑•̀ㅂ•́)و☀", "元气早安", "早上 加油 zaoan", true),
                TextEntry("早安晚安", "( ˶˙ᵕ˙˶ )☀", "早上好呀", "早安 zaoan", true),
                TextEntry("早安晚安", "( ˘ ³˘)☾", "晚安吻", "晚安 亲亲 wanan", true),
                TextEntry("早安晚安", "(-_-)zzz", "进入梦乡", "睡觉 晚安 shuijiao", true),
                TextEntry("拥抱安慰", "(っ´▽｀)っ", "给你大大的拥抱", "拥抱 安慰 baobao", true),
                TextEntry("拥抱安慰", "(つ´∀｀)つ", "伸手抱抱", "抱抱 baobao", true),
                TextEntry("拥抱安慰", "( ´･･)ﾉ(._.`)", "摸摸头", "安慰 摸头 momo", true),
                TextEntry("拥抱安慰", "( T_T)＼(^-^ )", "别哭啦", "委屈 安慰 weiqu", true),
                TextEntry("拥抱安慰", "(っ´ω`)ﾉ(╥ω╥)", "抱抱不哭", "抱抱 难过 baobao", true),
                TextEntry("拥抱安慰", "(ノ_<。)ヾ(´▽｀)", "拍拍肩膀", "安慰 拍拍 paipai", true),
                TextEntry("拥抱安慰", "ʕっ•ᴥ•ʔっ", "小熊抱抱", "熊 抱抱 xiong", true),
                TextEntry("拥抱安慰", "(っ˘з(˘⌣˘ )", "贴贴亲亲", "贴贴 亲亲 tietie", true),
                TextEntry("收到感谢", "(•̀ᴗ•́)و ̑̑", "收到没问题", "好的 收到 shoudao", true),
                TextEntry("收到感谢", "(￣^￣)ゞ", "收到敬礼", "明白 敬礼 shoudao", true),
                TextEntry("收到感谢", "(｀･ω･´)ゞ", "遵命", "收到 好的 shoudao", true),
                TextEntry("收到感谢", "( •̀∀•́ )✧", "包在我身上", "收到 可以 ok", true),
                TextEntry("收到感谢", "(人•ᴗ•♡)", "谢谢你", "感谢 拜托 xiexie", true),
                TextEntry("收到感谢", "(シ_ _)シ", "鞠躬致谢", "谢谢 感谢 ganxie", true),
                TextEntry("收到感谢", "<(_ _)>", "真诚道歉", "抱歉 对不起 duibuqi", true),
                TextEntry("收到感谢", "(｡-人-｡)", "拜托啦", "请求 拜托 baituo", true),
                TextEntry("吃喝干杯", "(๑´ڡ`๑)", "好好吃", "美食 好吃 haochi", true),
                TextEntry("吃喝干杯", "(っ˘ڡ˘ς)", "开饭啦", "饿 吃饭 chifan", true),
                TextEntry("吃喝干杯", "( ˘▽˘)っ♨", "请喝热茶", "喝茶 下午茶 he cha", true),
                TextEntry("吃喝干杯", "( ^-^)_旦", "给你咖啡", "咖啡 喝茶 kafei", true),
                TextEntry("吃喝干杯", "(*^▽^)旦", "一起干杯", "喝酒 干杯 ganbei", true),
                TextEntry("吃喝干杯", "(¬‿¬)つ旦", "边喝边吃瓜", "吃瓜 围观 chigua", true),
                TextEntry("吃喝干杯", "(๑•﹃•๑)", "馋哭了", "好吃 流口水 chan", true),
                TextEntry("吃喝干杯", "( ˙༥˙ )", "嚼嚼嚼", "吃饭 好吃 chi", true),
                TextEntry("庆祝撒花", "ヽ(•‿•)ノ☆", "庆祝成功", "撒花 胜利 qingzhu", true),
                TextEntry("庆祝撒花", "✧*｡٩(ˊᗜˋ*)و✧*｡", "开心撒花", "成功 开心 kaixin", true),
                TextEntry("庆祝撒花", "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧", "撒下星光", "星星 撒花 sahua", true),
                TextEntry("庆祝撒花", "(ﾉ´ヮ`)ﾉ*:･ﾟ✧", "生日快乐呀", "生日 祝福 shengri", true),
                TextEntry("庆祝撒花", "♪(┌・。・)┌", "开心起舞", "跳舞 音乐 tiaowu", true),
                TextEntry("庆祝撒花", "♫ヽ(゜∇゜ヽ)♪", "跟着节奏", "唱歌 跳舞 yinyue", true),
                TextEntry("庆祝撒花", "☆⌒(*＾-゜)v", "耶胜利", "开心 成功 shengli", true),
                TextEntry("庆祝撒花", "٩(˘◡˘)۶", "终于下班", "下班 开心 xiaban", true),
                TextEntry("打工日常", "(•_•)旦", "上班打卡", "上班 打卡 shangban", true),
                TextEntry("打工日常", "(｡•́︿•̀｡)φ", "认真记笔记", "学习 工作 xuexi", true),
                TextEntry("打工日常", "φ(．．;)", "赶作业", "学习 加班 jiaban", true),
                TextEntry("打工日常", "＿φ(￣ー￣ )", "记下了", "笔记 收到 shoudao", true),
                TextEntry("打工日常", "(－‸ლ)", "头疼扶额", "无语 加班 wuyu", true),
                TextEntry("打工日常", "(；一_一)", "陷入沉思", "无语 思考 sikao", true),
                TextEntry("打工日常", "(￣ρ￣)..zzZZ", "工位打盹", "摸鱼 困 moyu", true),
                TextEntry("打工日常", "ε=ε=┌( >_<)┘", "准点开溜", "下班 逃跑 xiaban", true),
            )
        private val COMBO_ENTRIES: Array<TextEntry> =
            arrayOf<TextEntry>(
                TextEntry("情绪连击", "😂😂😂", "笑哭三连", "哈哈 笑死 大笑 笑哭 haha xiaosi", true),
                TextEntry("情绪连击", "😭😭😭", "大哭三连", "哭 大哭 破防 泪目 ku daku", true),
                TextEntry("情绪连击", "👍👍👍", "点赞三连", "赞 点赞 太棒了 厉害 666 zan", true),
                TextEntry("情绪连击", "🔥🔥🔥", "火热三连", "火 厉害 牛逼 冲 燃 huo chong", true),
                TextEntry("情绪连击", "👏👏👏", "鼓掌三连", "鼓掌 恭喜 厉害 精彩 guzhang", true),
                TextEntry("情绪连击", "🙏🙏🙏", "感谢三连", "谢谢 感谢 拜托 辛苦了 xiexie", true),
                TextEntry("情绪连击", "💯✅", "满分确认", "满分 收到 完成 厉害 完美 ok", true),
                TextEntry("情绪连击", "❤️❤️❤️", "爱心三连", "爱 喜欢 比心 爱你 ai bixin", true),
                TextEntry("情绪连击", "🥺🥺🥺", "求求三连", "求求 委屈 可怜 拜托 weiqu", true),
                TextEntry("情绪连击", "🎉🎉🎉", "撒花三连", "庆祝 恭喜 撒花 太棒了 qingzhu", true),
                TextEntry("节日祝福", "🎉🎂🎈", "生日快乐", "生日 生日快乐 蛋糕 庆祝 shengri", true),
                TextEntry("节日祝福", "🧧🧨🏮", "新年快乐", "新年 过年 红包 恭喜发财 xinnian hongbao", true),
                TextEntry("节日祝福", "🎄🎁❄️", "圣诞快乐", "圣诞 礼物 冬天 节日 shengdan", true),
                TextEntry("节日祝福", "🌕🥮🐇", "中秋快乐", "中秋 月亮 月饼 兔子 zhongqiu", true),
                TextEntry("节日祝福", "🌸✨💖", "浪漫鲜花", "花 浪漫 好看 喜欢 开心 hua", true),
                TextEntry("节日祝福", "❤️🧡💛💚💙💜", "彩虹爱心", "爱心 彩虹 喜欢 爱你 ai", true),
                TextEntry("节日祝福", "💐🎁💝", "鲜花礼物", "礼物 鲜花 祝福 感谢 liwu", true),
                TextEntry("节日祝福", "🎆🎇✨", "烟花绽放", "烟花 庆祝 新年 跨年 yanhua", true),
                TextEntry("玩梗氛围", "👀🍿", "吃瓜围观", "吃瓜 围观 看戏 chigua", true),
                TextEntry("玩梗氛围", "🍉👀", "前排吃瓜", "吃瓜 西瓜 围观 chigua", true),
                TextEntry("玩梗氛围", "☕💻", "打工人摸鱼", "打工人 咖啡 工作 摸鱼 加班 moyu kafei", true),
                TextEntry("玩梗氛围", "🏃💨", "光速溜了", "溜了 跑了 冲 下班 liule chong", true),
                TextEntry("玩梗氛围", "🤡🔪", "小丑发疯", "小丑 搞笑 无语 发疯 xiaochou", true),
                TextEntry("玩梗氛围", "✨🌟💫", "闪闪发光", "闪耀 星星 好看 精致 xingxing", true),
                TextEntry("玩梗氛围", "🐶保命", "狗头保命", "狗头 保命 搞笑 玩梗 goutou", true),
                TextEntry("玩梗氛围", "🛌💤", "躺平睡觉", "躺平 睡觉 晚安 摆烂 shuijiao wanan", true),
                TextEntry("玩梗氛围", "🍻🥳", "干杯庆祝", "干杯 喝酒 庆祝 下班 ganbei", true),
                TextEntry("玩梗氛围", "🚀💪", "全力冲刺", "冲 加油 起飞 努力 chong jiayou", true),
            )
        private val DECORATION_ENTRIES: Array<TextEntry> =
            arrayOf<TextEntry>(
                TextEntry("装饰符号", "✦", "四角实心星", "星星 装饰 符号 排版 xingxing", false),
                TextEntry("装饰符号", "✧", "四角空心星", "星星 装饰 符号 排版 xingxing", false),
                TextEntry("装饰符号", "✩", "空心五角星", "星星 装饰 符号 xingxing", false),
                TextEntry("装饰符号", "✪", "圆圈五角星", "星星 装饰 符号 xingxing", false),
                TextEntry("装饰符号", "✫", "镂空星", "星星 装饰 符号 xingxing", false),
                TextEntry("装饰符号", "✬", "立体星", "星星 装饰 符号 xingxing", false),
                TextEntry("装饰符号", "✭", "粗框星", "星星 装饰 符号 xingxing", false),
                TextEntry("装饰符号", "★", "实心五角星", "星星 收藏 评分 xingxing", false),
                TextEntry("装饰符号", "☆", "空心星", "星星 收藏 评分 xingxing", false),
                TextEntry("装饰符号", "✿", "实心小花", "花 花朵 装饰 排版 hua", false),
                TextEntry("装饰符号", "❀", "空心小花", "花 花朵 装饰 排版 hua", false),
                TextEntry("装饰符号", "❁", "八瓣花", "花 花朵 装饰 hua", false),
                TextEntry("装饰符号", "✾", "六瓣花", "花 花朵 装饰 hua", false),
                TextEntry("装饰符号", "❖", "菱形花", "菱形 装饰 排版 符号", false),
                TextEntry("装饰符号", "❥", "斜爱心", "爱心 喜欢 装饰 ai", false),
                TextEntry("装饰符号", "❣", "感叹爱心", "爱心 喜欢 装饰 ai", false),
                TextEntry("装饰符号", "❤", "红心", "爱心 喜欢 ai", false),
                TextEntry("装饰符号", "♡", "空心爱心", "爱心 喜欢 装饰 ai", false),
                TextEntry("指引箭头", "➔", "粗右箭头", "箭头 指引 排版 jiantou", false),
                TextEntry("指引箭头", "➜", "圆头右箭头", "箭头 指引 排版 jiantou", false),
                TextEntry("指引箭头", "➝", "三角右箭头", "箭头 指引 排版 jiantou", false),
                TextEntry("指引箭头", "➢", "立体右箭头", "箭头 指引 排版 jiantou", false),
                TextEntry("指引箭头", "➤", "实心右箭头", "箭头 指引 排版 jiantou", false),
                TextEntry("指引箭头", "➥", "弯折下箭头", "箭头 指引 排版 jiantou", false),
                TextEntry("指引箭头", "➦", "弯折上箭头", "箭头 指引 排版 jiantou", false),
                TextEntry("指引箭头", "➸", "羽箭箭头", "箭头 装饰 jiantou", false),
                TextEntry("指引箭头", "➳", "丘比特箭头", "箭头 装饰 jiantou", false),
                TextEntry("序号角标", "①", "序号一", "序号 数字 排版 1", false),
                TextEntry("序号角标", "②", "序号二", "序号 数字 排版 2", false),
                TextEntry("序号角标", "③", "序号三", "序号 数字 排版 3", false),
                TextEntry("序号角标", "④", "序号四", "序号 数字 排版 4", false),
                TextEntry("序号角标", "⑤", "序号五", "序号 数字 排版 5", false),
                TextEntry("序号角标", "⑥", "序号六", "序号 数字 排版 6", false),
                TextEntry("序号角标", "⑦", "序号七", "序号 数字 排版 7", false),
                TextEntry("序号角标", "⑧", "序号八", "序号 数字 排版 8", false),
                TextEntry("序号角标", "⑨", "序号九", "序号 数字 排版 9", false),
                TextEntry("序号角标", "⑩", "序号十", "序号 数字 排版 10", false),
                TextEntry("序号角标", "❶", "实心序号一", "序号 数字 排版 1", false),
                TextEntry("序号角标", "❷", "实心序号二", "序号 数字 排版 2", false),
                TextEntry("序号角标", "❸", "实心序号三", "序号 数字 排版 3", false),
                TextEntry("序号角标", "❹", "实心序号四", "序号 数字 排版 4", false),
                TextEntry("序号角标", "❺", "实心序号五", "序号 数字 排版 5", false),
                TextEntry("序号角标", "1️⃣", "按键一", "序号 数字 1", false),
                TextEntry("序号角标", "2️⃣", "按键二", "序号 数字 2", false),
                TextEntry("序号角标", "3️⃣", "按键三", "序号 数字 3", false),
                TextEntry("序号角标", "4️⃣", "按键四", "序号 数字 4", false),
                TextEntry("序号角标", "5️⃣", "按键五", "序号 数字 5", false),
                TextEntry("排版装饰", "─── ✦ ───", "星光分割线", "分割线 排版 装饰 星星", true),
                TextEntry("排版装饰", "⋆｡°✩", "微光星尘", "星星 装饰 排版 xingxing", true),
                TextEntry("排版装饰", "✧･ﾟ: *✧･ﾟ:*", "星芒装饰", "星星 装饰 排版 xingxing", true),
                TextEntry("排版装饰", "【】", "方头括号", "括号 标题 排版", true),
                TextEntry("排版装饰", "『』", "空心直角引号", "括号 标题 排版", true),
                TextEntry("排版装饰", "「」", "直角引号", "括号 标题 排版", true),
                TextEntry("排版装饰", "〖〗", "空心方头括号", "括号 标题 排版", true),
                TextEntry("排版装饰", "〔〕", "六角括号", "括号 标题 排版", true),
                TextEntry("排版装饰", "❝ ❞", "花体双引号", "引号 装饰 排版", true),
            )
        private val TEXT_FACES: MutableSet<String> = HashSet()
        private val WIDE_TILES: MutableSet<String> = HashSet()
        private val TEXT_ENTRY_BY_GLYPH: MutableMap<String, TextEntry> = HashMap()
        private val KAOMOJI_WITH_SECTIONS: List<String>
        private val COMBO_WITH_SECTIONS: List<String>
        private val DECORATION_WITH_SECTIONS: List<String>

        init {
            KAOMOJI_WITH_SECTIONS = indexTextEntries(KAOMOJI_ENTRIES)
            COMBO_WITH_SECTIONS = indexTextEntries(COMBO_ENTRIES)
            DECORATION_WITH_SECTIONS = indexTextEntries(DECORATION_ENTRIES)
        }

        private fun indexTextEntries(entries: Array<TextEntry>): List<String> {
            val list: MutableList<String> = ArrayList()
            var lastGroup: String? = null
            for (entry in entries) {
                TEXT_FACES.add(entry.glyph)
                if (entry.wide) WIDE_TILES.add(entry.glyph)
                TEXT_ENTRY_BY_GLYPH.put(entry.glyph, entry)
                if (entry.group != lastGroup) {
                    list.add(SECTION_PREFIX + entry.group)
                    lastGroup = entry.group
                }
                list.add(entry.glyph)
            }
            return Collections.unmodifiableList(list)
        }

        private val GLYPH_PAINT: ThreadLocal<Paint> =
            ThreadLocal.withInitial(
                createPaint@{
                    val paint = Paint()
                    paint.setTextSize(48f)
                    return@createPaint paint
                }
            )
        private val GLYPHS: MutableMap<String, Boolean> = ConcurrentHashMap()
        @Volatile private var referenceEmojiWidth: Float = -1f
        @Volatile private var instance: EmojiCatalog? = null

        private var revision = 0L

        private val groupsByName = KAOMOJI_ENTRIES.map { it.group }.distinct()
        fun kaomojiGroups() = groupsByName
        fun kaomojiList(): List<TextEntry> = KAOMOJI_ENTRIES.asList()

        @JvmStatic fun peek(): EmojiCatalog? = instance

        @JvmStatic
        fun releaseMemory() {
            synchronized(EmojiCatalog::class.java) { revision++; instance = null }
            GLYPHS.clear()
        }

        // Calls are serialized on the emoji worker. Never hold the trim lock during asset I/O.
        fun load(context: Context): EmojiCatalog {
            instance?.let { return it }
            val ticket = synchronized(EmojiCatalog::class.java) { revision }
            val catalog = EmojiCatalog(context.applicationContext)
            synchronized(EmojiCatalog::class.java) {
                if (ticket == revision) instance = catalog
            }
            return catalog
        }

        @JvmStatic fun key(glyph: String): String = glyph.replace("\uFE0F", "")

        /** Strips Unicode Fitzpatrick skin-tone modifiers without loading the full catalog. */
        @JvmStatic
        fun stripSkinTone(glyph: String?): String {
            if (glyph == null || glyph.isEmpty()) return ""
            var out: StringBuilder? = null
            var i: Int = 0
            while (i < glyph.length) {
                val cp: Int = glyph.codePointAt(i)
                val len: Int = Character.charCount(cp)
                if (cp >= 0x1F3FB && cp <= 0x1F3FF) {
                    if (out == null) {
                        out = StringBuilder(glyph.length)
                        out.append(glyph, 0, i)
                    }
                } else if (out != null) {
                    out.appendCodePoint(cp)
                }
                i += len
            }
            return (if (out == null) glyph else out.toString())
        }

        @JvmStatic
        fun isSectionHeader(value: String?): Boolean =
            value != null && value.startsWith(SECTION_PREFIX)

        @JvmStatic
        fun sectionTitle(value: String): String =
            (if (isSectionHeader(value)) value.substring(SECTION_PREFIX.length) else "")

        @JvmStatic
        fun visible(glyph: String?): Boolean {
            if (glyph == null || glyph.isEmpty() || isSectionHeader(glyph)) return false
            if (isTextFace(glyph)) return true
            return GLYPHS.computeIfAbsent(glyph, EmojiCatalog::checkGlyphSupport)
        }

        private fun checkGlyphSupport(value: String): Boolean {
            val paint: Paint? = GLYPH_PAINT.get()
            if (paint == null || !paint.hasGlyph(value)) return false
            // Filter ZWJ sequences that older ROMs render split into multiple side-by-side icons.
            if (value.indexOf('\u200D') >= 0) {
                var ref: Float = referenceEmojiWidth
                if (ref <= 0f) {
                    ref = paint.measureText("😀")
                    if (ref > 0f) referenceEmojiWidth = ref
                }
                if (ref > 0f && paint.measureText(value) > ref * 1.35f) return false
            }
            return true
        }

        @JvmStatic
        fun isTextFace(glyph: String): Boolean =
            TEXT_FACES.contains(glyph) || WeChatEmojiCatalog.contains(glyph)

        @JvmStatic
        fun isWideTile(glyph: String?): Boolean {
            if (glyph == null || glyph.isEmpty()) return false
            if (WIDE_TILES.contains(glyph) || WeChatEmojiCatalog.contains(glyph)) return true
            if (TEXT_FACES.contains(glyph)) return false
            // Custom user text/kaomoji/combos that are not a single Unicode emoji sequence.
            if (glyph.indexOf('\u200D') < 0 && glyph.codePointCount(0, glyph.length) > 2) {
                var hasAsciiOrHan: Boolean = false
                var i: Int = 0
                while (i < glyph.length) {
                    val cp: Int = glyph.codePointAt(i)
                    if (
                        (cp >= 0x20 && cp <= 0x7E) ||
                            Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN
                    ) {
                        hasAsciiOrHan = true
                        break
                    }
                    i += Character.charCount(cp)
                }
                if (hasAsciiOrHan) return true
            }
            return false
        }

        @JvmStatic
        fun categoryLabel(category: String): String {
            when (category) {
                "笑脸" -> return "😀"
                "人物" -> return "👤"
                "动物" -> return "🐶"
                "食物" -> return "🍔"
                "旅行" -> return "🚗"
                "活动" -> return "⚽"
                "物品" -> return "💡"
                "符号" -> return "♥"
                "旗帜" -> return "🏁"
                else -> return category
            }
        }
    }

    class TextEntry {
        @JvmField val group: String
        @JvmField val glyph: String
        @JvmField val description: String
        @JvmField val searchable: String
        @JvmField val wide: Boolean

        constructor(
            group: String,
            glyph: String,
            description: String,
            tags: String,
            wide: Boolean,
        ) {
            this.group = group
            this.glyph = glyph
            this.description = description
            this.searchable = (description + " | " + tags + " | " + group).lowercase(Locale.ROOT)
            this.wide = wide
        }
    }

    class Item {
        @JvmField val category: String
        @JvmField val glyph: String
        @JvmField val name: String
        @JvmField val base: String
        @JvmField var searchable: String? = null

        constructor(row: Array<String>) {
            category = row[0]
            glyph = row[1]
            name = row[2]
            base = row[6]
            searchable =
                (name + " | " + row[3] + " | " + row[4] + " | " + row[5] + " | " + category)
                    .lowercase(Locale.ROOT)
        }
    }

    private val items: MutableMap<String, Item> = LinkedHashMap()
    private val groups: MutableMap<String, MutableList<String>> = HashMap()
    private val tones: MutableMap<String, MutableList<String>> = HashMap()
    private val visibleGroups: MutableMap<String, List<String>> = ConcurrentHashMap()

    private constructor(context: Context) {
        try {
            BufferedReader(
                    InputStreamReader(
                        context.getAssets().open("emoji/catalog.tsv"),
                        StandardCharsets.UTF_8,
                    )
                )
                .use { input ->
                    for (line in input.lineSequence()) {
                        val row = line.split('\t').toTypedArray()
                        if (row.size != 7) continue
                        val item = Item(row)
                        items.put(key(item.glyph), item)
                        if (item.base == item.glyph) {
                            groups
                                .computeIfAbsent(item.category, { ignored -> ArrayList() })
                                .add(item.glyph)
                        } else {
                            tones
                                .computeIfAbsent(item.base, { ignored -> ArrayList() })
                                .add(item.glyph)
                        }
                    }
                }
        } catch (error: IOException) {
            throw IllegalStateException("Emoji catalog unavailable", error)
        }
        check(items.isNotEmpty()) { "Empty emoji catalog" }
    }

    fun items(): Iterable<Item> = items.values

    fun releaseSearchableText() {
        for (item in items.values) item.searchable = null
    }

    fun comboEntries(): Array<TextEntry> = COMBO_ENTRIES

    fun decorationEntries(): Array<TextEntry> = DECORATION_ENTRIES

    fun prewarm() {
        for (category in groups.keys) values(category)
    }

    fun values(category: String): List<String> {
        if ("颜文字" == category) return KAOMOJI_WITH_SECTIONS
        if ("组合" == category) return COMBO_WITH_SECTIONS
        if ("装饰" == category) return DECORATION_WITH_SECTIONS
        return visibleGroups.computeIfAbsent(
            category,
            buildGroup@{ group ->
                val all: List<String>? = (if ("最近" == group) DEFAULTS.asList() else groups[group])
                val result: MutableList<String> = ArrayList()
                if (all != null) for (glyph in all) if (visible(glyph)) result.add(glyph)
                return@buildGroup Collections.unmodifiableList(result)
            },
        )
    }

    fun description(glyph: String): String {
        val item: Item? = items[key(glyph)]
        if (item != null) return item.name
        val entry: TextEntry? = TEXT_ENTRY_BY_GLYPH.get(glyph)
        if (entry != null) return entry.description
        val marker: String? = WeChatEmojiCatalog.name(glyph)
        return marker ?: glyph
    }

    fun base(glyph: String): String {
        val item: Item? = items[key(glyph)]
        return (if (item == null) glyph else item.base)
    }

    fun hasToneChoices(glyph: String): Boolean = tones.containsKey(base(glyph))

    fun skinTones(glyph: String): List<String> {
        val base: String = base(glyph)
        val variants: List<String>? = tones[base]
        if (variants == null) return emptyList()
        val result: MutableList<String> = ArrayList()
        if (visible(base)) result.add(base)
        for (variant in variants) if (visible(variant)) result.add(variant)
        return (if (result.size > 1) result else emptyList())
    }
}
