"""Select Android everyday vocabulary from pinned Wanxiang dictionaries.

See lexicon/life-expansion.md. This is a maintainer tool, never a build step.
"""
import argparse
import gzip
import hashlib
import io
import json
import re
import string
import unicodedata
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
LEX = ROOT / "lexicon"
DATA = ROOT / "data_sources"
HASHES = {
    "jichu": "66ea65073cc04f25b54d330d05e0272a971fe969592ded81e55ae27d02fb73cc",
    "diming": "86052a3f42cabd25b31ff1e114028f29e3867e93a58e1c8b0a96f7200c708f8f",
    "mingren": "57b18decd3247f487c1f4e5ca0b5c3ccee981c0f631b2efe512ddcc895e90880",
    "yiren": "188d718f5a8e0a0eda4002666ea4714489b051555b06ba2e5be7ff423ee2248b",
}
LIFE_DIR = DATA / "life"
LIMIT = {2: 20000, 3: 40000, 4: 40000}
DIGITS = str.maketrans(string.ascii_lowercase, "22233344455566677778889999", " ")
UMLAUT = str.maketrans("ǖǘǚǜü", "vvvvv")
# Focus on everyday concepts. These anchors only rank attested whole words.
TOPICS = set("""
附近 小区 楼道 楼梯 大门 电梯 房租 房东 小孩 宝贝 女儿 儿子 儿童 老人 男孩 女孩 生日 聚餐 约会 见面
餐厅 饭店 食堂 餐馆 菜单 点餐 美食 味道 口味 味美 酸奶 饮料 奶粉 瓶子 米粉 蔬菜 土豆 鸡肉 烤肉 海鲜
西瓜 苹果 葡萄 饺子 零食 蛋糕 辣椒 面粉 包子 方便 早餐 早点 减肥 饮食 热量 体重 皮肤 睡眠 穿衣
洗衣 口罩 牙刷 牙膏 拖鞋 眼镜 眼睛 头发 头疼 宠物 洗脸 洗手 衣物 卫生 客厅 厨房 卧室 窗户 地板
空调 冰箱 家具 电器 电源 电视 家电 电池 汽车 车辆 路线 交通 车费 座位 车上 上车 下车 自行 公交
司机 乘客 车门 车里 车内 车票 换乘 乘车 出行 出租 驾驶 停车 行李 旅行 行程 景点 车厢 航班 机票
周一 周二 周三 周四 周五 周六 周日 周天 星期 礼拜 每天 日常 早晚 中秋 国庆 临时 平时 今年 明年
电话 联系 报名 朋友 同桌 读书 大家 业务 通知 安排 计划 放心 道理 习惯 好友 群聊 账号 地址 附件
文件 文档 编辑 表格 邮箱 邮件 系统 设备 屏幕 连接 安装 维修 电脑 打印 键盘 通话 音量 语音 输入
购物 买家 卖家 商家 物流 客服 送达 配送 购买 消费 现金 银行 还款 转账 费用 收费 免费 服务 保修
预约 取货 快速 质量 需要 申请 完成 报名 签到 打卡 迟到 早退 加班 请假 休假 上课 放学 课程 放松
手机 电话 电脑 照片 视频 聊天 消息 微信 短信 软件 下载 网络 充电 蓝牙 电量 相机 拍照 图片 游戏
语音 声音 直播 流量 密码 登录 支付 转账 付款 收款 订单 退款 快递 取件 外卖 购物 包裹 地址
收货 发货 退货 送货 邮寄 价格 折扣 优惠 买菜 超市 店里 门口 楼下 楼上 房间 衣服 裤子 鞋子
衣柜 装修 房子 家里 家人 孩子 宝宝 妈妈 爸爸 老公 老婆 爷爷 奶奶 朋友 同事 同学 老师 学校
上学 上课 放学 学习 作业 考试 上班 下班 加班 开会 公司 工作 工资 时间 休息 周末 假期 放假
今天 明天 昨天 后天 下午 上午 中午 晚上 早上 早晨 晚点 睡觉 睡着 起床 睡醒 回家 到家 出门
回来 回去 过来 过去 等我 找我 有空 见面 吃饭 吃完 喝水 早饭 午饭 晚饭 做饭 好吃 早餐 午餐
晚餐 水果 蔬菜 牛奶 鸡蛋 奶茶 咖啡 火锅 烧烤 蛋糕 面包 牛肉 羊肉 猪肉 鸡肉 豆腐 面条 米饭
酒店 旅游 出去 打车 停车 公交 地铁 火车 高铁 飞机 车站 机场 车票 车子 开车 路上 到了 出发
天气 下雨 下雪 温度 衣服 洗澡 身体 健康 运动 锻炼 医院 医生 感冒 发烧 吃药 预约 保险 生活
喜欢 开心 快乐 难受 感觉 担心 真的 没事 可以 不用 不要 没有 需要 忘了 记得 知道 问问 帮忙
谢谢 辛苦 麻烦 不好 好看 好玩 好用 等等 一下 一会 一起 再见 生日 新年 春节 过年 快乐
""".split())
ACTION = set("买卖取送收发寄换借还点吃喝煮炒泡洗刷穿戴睡醒起坐躺站走跑开关停玩找等看听说问聊叫接拿放用做打写读学考给帮带去来回到想爱怕疼累饿冷热忙懂忘记笑哭试拍选装修改付存搬约订抢领交挂退晒切加")
LIFE = ACTION | set("饭面米粉汤菜肉鱼鸡虾蛋奶茶糖水果瓜酒油盐酸甜辣饼锅碗杯筷包鞋衣裤袜帽床门窗锁灯房楼家店车票路钱卡电网机屏线码键书课班假年天月周夜时钟点分次元块斤岁爸妈哥姐弟妹娃猫狗头手脚眼脸牙心病药雨雪风纸箱盒袋瓶号单件")
ENTITY = re.compile(
    r"(?:共产|共和国|国民党|国民政府|皇室|朝廷|唐代|战役|时期|陆军|海军|空军|战术|国防|军事|作战|军队|"
    r"部队|部落|帝国|天皇|皇宫|领袖|总统|主席|君主|天使|仙子|神仙|深渊|中学|小学|大学|学院|公司|集团|"
    r"股份|证券|政府|法院|县城|街道|社区|公园|大桥|一中|大厦|广场|大道|市委|市局|市区|学校|景区|支队|"
    r"人民|中华|中国|美国|日本|韩国|北京|上海|广东|深圳|广州|香港|台湾|皇后|皇帝|公主|王朝|三国|诸葛|"
    r"司马|将军|大帝|主义|理论|经济|金融|政策|战争|政治|战略|资本|投资|股票|产业|贸易|历史|文学|文化|"
    r"游戏王)|[省县镇村乡寨岭湾苑阁郡寺庙祠墓堡氏帝王皇侯妃宗传]$"
)
UNSAFE = re.compile(
    r"去死|死吧|你妹|死你|杀|别活|日奶|大奶|小便|大便|贼|奶子|阴部|大腿根|约泡|菊花残|傻[逼比屌叉缺]|"
    r"[逼屌操肏艹骚妓淫嫖撸裸奸粪屎尿屁婊贱睾肛乳胸臀癌尸殡葬坟杀毒枪炮弹]|约炮|他妈|你妈|尼玛|妈的|去死|死了|"
    r"狗日|草泥|法西斯|希特勒|办证|假证|色情|内裤|性交|做爱|阴茎|阴道|性爱|黄片|十八禁|日你|脑残|滚蛋|"
    r"废物|白痴|蠢货|畜生|杂种|变态|垃圾人|自杀|跳楼|性欲|裸聊|裸体|性侵|强暴|黄片|赌钱|彩票|博彩|赌场|"
    r"六合彩|洗钱|暴力|砍人|死刑|台独|吸毒|邪教|代孕|小三|情妇|恐怖分子"
)
FRAGMENT = re.compile(
    r"^[的了着与而被从之把及但所且或对由将并因让为以向该其此于个更和跟比在如使]"
    r"|"
    r"[的得之与及和从把被将由对为向于而或但且因以并让给所往比跟像则按经其在这那个些种名位第着每各们只才也再都就很更最较太又还却是有成想能要去来叫做当讲说用看拿找靠过不没到等多少]$"
    r"|(?:这个|那个|一种|一些|一样的|还是|不是|就是|所以|如果|因为|虽然|但是|不过|然后|以及|还有|"
    r"没有|已经|其实|同时|可能|开始|需要|自己|我们|你们|他们|可以|只有|一直|是否|一定|如何|关于|除了|"
    r"对于|比如|只是|这样|那么|很多|出现|时候|方面|之间|其中|其他|重要|成为|不能|一个|的话)$"
    r"|^(?:那么|这样|这个|那个|其余|因此|如果|但是|因为|虽然|所以|还是|就是|只是|不过|以及|一些|"
    r"对于|只有|其中|无论|这种|导致|进行|自己|所有|可能|作为|主要|关于|通过|根据|随着|包括|并且|甚至|"
    r"同时|比如|然后|下面|不会是|由于|一个|第二|第一|另外|任何|目前|特别是|已经|那些|这些|每个|一种|"
    r"所谓|表示|各种)"
    r"|[的之与及被而且或把将]|(.)\1\1|[这那哪]一|[一二三四五六七八九十百千万亿零两]{2,}"
)
QUESTION = re.compile(
    r"(?:怎么|哪里|哪儿|多少|几点|多久|什么|为啥|干嘛|咋样|去哪|谁家|几天|几号|多大|多远|多长|多钱|"
    r"几次|哪种|行不行|好不好|能不能|有没有|要不要)"
)
COMPLETE = re.compile(
    r"(?:一下|一会|一次|一遍|一起|好了|完了|回来|回去|过来|过去|下来|下去|上来|上去|起来|出去|出来|"
    r"不到|不了|不住|不下|不动|不懂|不着|不起|不开|不错|不够|不行|不对|不见|不用|不好|可以|没事|再说|"
    r"清楚|明白|开心|好看|好吃|好玩|好用|方便|合适|舒服|放心|一下子|多了|一点|点儿|没有|再见|一下吧|"
    r"小心|多少钱|没时间|再来|多大|哪里|干嘛|哪儿|多久|什么|几点|多少|怎么样|咋样|怎么了|是谁|着呢)$"
)


def rows(path):
    with path.open(encoding="utf-8-sig") as src:
        for line in src:
            if "\t" in line and not line.startswith("#"):
                yield line.rstrip().split("\t")


def normalize(text):
    decomposed = unicodedata.normalize("NFD", text.translate(UMLAUT))
    return "".join(c for c in decomposed if not unicodedata.combining(c)).replace("lue", "lve").replace("nue", "nve")


def base_paths():
    # Keep every generated file out of both scoring and duplicate detection.
    generated = {"life_chat_hot.txt", "life_modern_hot.txt"}
    for folder in (LEX / "zh", LEX / "zh-ext", LEX / "core", DATA / "lexicon-corrections"):
        for path in sorted(folder.glob("*.txt")):
            if not path.name.startswith("life_expand_") and path.name not in generated:
                yield path


def base():
    seen, keys = set(), defaultdict(int)
    for path in base_paths():
        for row in rows(path):
            if len(row) < 3:
                continue
            word, reading, score = row[:3]
            seen.add(word)
            if path.parent.name != "zh-ext" and len(reading.split()) == len(word):
                key = reading.translate(DIGITS)
                keys[key] = max(keys[key], int(score))
    # Keep a generous margin for default-on category homophones. Do not boost
    # a rare word just because its homophone is a common category entry.
    categories = json.loads((LEX / "category_lexicons.json").read_text(encoding="utf-8-sig"))
    category_scores = defaultdict(int)
    for category in categories["categories"]:
        if category["default_enabled"]:
            for word, reading, score, *_ in rows(LEX / "zh-ext" / category["file"]):
                category_scores[reading] = max(category_scores[reading], int(score))
    return seen, keys, category_scores


ODD = re.compile(
    r"^(?:后|由|替|如|以|虽|按|该|因|较|即|及|又被|光是|只要|不论|比如|对于|如果|当时|其实|可能|"
    r"许多|目前|支持者|尽管|建议您|你可以|你也可以|就可以|这就是|没有了你|各类|这是|或者|本次|何必|好像是|"
    r"这些|同样|他们|我们都|你们都|为了|就是|似乎|仅仅|甚至|没有在|因为|说到|下列|虽然|有人说|有没有人|"
    r"来自|存在|进入了|有的是|各种|主要|那就|到了第|来到了|回到了|起到了)"
    r"|(?:负责|而已的|这样|什么都|他们|同时|的话|获得|决定|考虑到|发现|方面|一位|这一|其中|一种|不少|"
    r"系统的|一个|几个|一切|很多|一些|以后|这次|刚刚|很大|他是|继续|你是|知道我|可能|或者|所有|特别|"
    r"以上|还是|也是|肯定|已经|以及|所以|如果|但是|目前|这样子|今天|昨天|明天|就会|得多|起来是|一名|"
    r"一般会|那个|希望|比较|并未|觉得|应该|这个|当然|可以去|是因为|好像|我想|那些|发现了|会有|主要|就是|"
    r"为了|又有|还在|才会|好好|都有|出来的|都能|都有了|以为|想要|必须|就要|包括|可能会|让人|你能|你的|"
    r"你说我|到了我|我要|最爱|里面的|是个|有的|有些|感觉到|需要|第几|一定要|一辆|几位|一把|一条|一本|"
    r"一份|一台|一双|一颗|一部|一场|一家|一瓶|两个|两个字的|不是为了)$"
    r"|[的与及被而且或把将之]|^[那这它其某该与而但从把的了为因是被]|([你我他她])帮\1"
    r"|[你我他她][你我他她]|[你我他她]一[天次]|^[一二三四五六七八九十第].*[个块只条种名辆位项]$"
    r"|(?:医药|髓鞘|贲门|形态|齿轮|胃肠|肠胃炎|病菌|血管|肝脏|腺体|关节|血栓|胆囊|胃炎|溃疡|水肿|"
    r"炎症|妊娠|工艺|坡度|信托|跌停|股市|市场|利空|涨停|利率|股票|交易|金融|行情|均线|股权|诉讼|走私|"
    r"犯罪|侦查|审查|化肥|硬度|电力|导体|数学|科学|战术|传说|强者|公元|主力|江湖|王国|法师|出血|魔王|"
    r"妖怪|操作系统|技术|培训机构|行业|产业|贸易|国民|研究|帝国|天下|术语|语法|指数|函数|系数|概念|哲学|"
    r"高压|机械|化合物|细胞|反应堆|病变|肿瘤|疾病|治疗|动脉|神经|肌肉|化学|物理|电路|剂量|病理|病因|"
    r"症状|激素|感染|蛋白质|临床|分泌|胎儿|基因|地质|电压|军工|故障率|导弹|地层|溶液|运算|财政|利润|"
    r"资产|货币|证券|资金|期货|债券|股价|资本|商标|法律|条款|审判|条例|数据结构|思想|斗争|企业|科技|"
    r"体系|知识产权|学术|人才|行政|教育局|法院|机构|部门|事业|组织|全国|国家|社会|宗教|神话|天国|千年|"
    r"系统性|委员会|班子|专制|封建|王子|中共|党|督察|宪法|法定|战斗|法术|武侠|龙王|精灵|英雄|宇宙|武器|"
    r"天赋|技能|怪物|天尊|魔法|武功|人类|领域|纪元|战队|粉丝团|法老|模型|董事|选举|效应|原理|控制器|"
    r"变压|中药|甲基|化工|金属|细菌|球员|球队|王者|峡谷|传奇|剧情|主演|影视剧|下属|奉献|聚焦|发布会|"
    r"增长率|荣耀|人气值|叛军|战场|威胁|种族|主角|士兵|煤矿|境界|圣人|圣女|朝代|俄国|民主|大军|大会)"
)
# Avoid isolated surnames attached to titles and unverified business/place names.
TITLE = re.compile(
    r"^.(?:老师|同学|同事|先生|医生|小姐|领导|主任|妈妈|爸爸|奶奶|爷爷|叔叔|师傅|姐姐|妹妹|哥哥|"
    r"阿姨|教授|老板|经理|总监|大师|宝宝|酒店|医院|超市|家里|孩子)$|(?:酒店|宾馆|大酒店|中医院|会所|"
    r"花园|酒楼|大饭店|山庄|酒家|小镇|大道|市长|大街|路口|一中|社区|大叔|师兄|师父|姐姐|妹妹|娘娘|大人|"
    r"同学|老师|奶奶|爷爷|妈妈|爸爸)$"
)
DIALOG = re.compile(
    r"^(?:你|我|他|她|咱|谁|不|没|别|太|真|好|很|挺|还|再|都|就|快|又|刚|先|想|请|来|去|有|"
    r"等|要|多|少|给|帮|让|咋|能|可|看|听|吃|喝|走|买|卖|打|坐|发|换|拿|说|带|开|睡|玩|找|做|"
    r"回|到|放|用|试|写|问|起来|下班|现在|最近|明天|今天|昨天|早上|上午|晚上|今晚|下午|大家|感觉|"
    r"以后|马上|赶快|赶紧|直接|好像|竟然|到底|记得|已经|终于|完全|实在|真的|是不是|刚刚|可能|谢谢|下次|"
    r"特别|一直|肯定|一定|根本|干嘛|怎么|这么|那么|什么时候|不太|有点|有空)"
)
ENDING = re.compile(
    r"(?:[了吧吗呢呀啦嘛啊哦呗哇哈哟咯喽]|多长时间|有没有|没有|可以|好不好|行不行|不行|怎么样|在哪里|没事|"
    r"干什么|怎么办|咋办|咋样|不懂|不对|不够|就好|就行|才行|为什么|好吃|看见|好看|有空|没空|不怕|不去|"
    r"去哪|有事|多久|怎么说|不想去|不开心|有多远|不需要|多少钱|什么|多大|几点|哪里|多少|什么时候|好点|"
    r"快点|慢点|一下|一点|不好意思|就行了|以后再说|行吗|不可以|就好了|行吧)$"
)
OBJECT = re.compile(r"[鞋衣裙裤袜帽包床柜桌椅窗房门锁灯纸车票站店馆单钱卡饭面粉汤锅茶饼肉菜鱼蛋糖水酒奶油酱果瓜粥豆杯碗盘袋瓶盒箱垫筒线机键屏器套架布板管球笔本书课班假卷校餐巾刷盆刀镜码片夹糕丝干排肠虾鸡鸭饺丸米]$")
BLOCKED = set("""
买个 买块 这的 这和 的还 个中 将我 我帮我 你是问 一个 这个 那个 这些 那些
位子了 问讯了 说不吧 很没有 最没有 有几点 用刑了 给春天 考试报 到停车 等实际 来报了
起因吧 手没有 你猪啊 给吃药 到我啊 家放了 我病房 电汽车 三方便 叫个啥 说有啊
你有没有 你还可以 你也可以 又回到了 好几次我 到了最后 视频一出 需要合理 动用核武
""".split())
PARTICLE = set("了吧吗啊呀哦啦呢嘛呗哟哈哇喽")
CASUAL = set("呀哦啦呢嘛呗哟哈哇喽")


def grade(w, freq, pos, common):
    """Integer ranking. Only score whole words found in the pinned source."""
    n = len(w)
    lexical = pos in {"n", "v", "a", "vn", "ad", "an", "l", "z", "b", "s", "t", "d", "vd"}
    if pos == "i" or w in BLOCKED or ODD.search(w) or TITLE.search(w) or w[:2] == w[2:]:
        return 0
    topic = any(w[j:j+2] in TOPICS for j in range(n-1))
    everyday = sum(c in LIFE for c in w)
    verb = w[0] in ACTION
    question = bool(QUESTION.search(w))
    ending = bool(ENDING.search(w))
    complete = bool(COMPLETE.search(w))
    dialog = bool(DIALOG.search(w))
    obj = bool(OBJECT.search(w))
    if FRAGMENT.search(w) and not (n > 2 and (complete or ending)):
        return 0
    if n == 2:
        if w[0] in "谁哪咋怎么我你他她咱它皆被才她第这那" and not lexical:
            return 0
        if w[-1] in "哥姐弟妹爷嫂氏总董某于经往个咋有者某则兮":
            return 0
        if not lexical and not (freq >= 240 and everyday and (verb or obj or everyday == 2)):
            return 0
        if freq < 310 and not everyday:
            return 0
    else:
        if w.endswith(("你是", "我在", "你在", "你就", "我就", "你也", "你还", "你们", "前往",
                       "上了个", "都有", "来到", "回到", "下次", "是问", "天天", "和你", "和我",
                       "心中", "一半", "相关", "后来", "关于", "看着", "今天干", "可以说")):
            return 0
        if w.startswith(("可以", "能够", "不能", "知道")) and not (ending or topic or question or complete):
            return 0
        head, tail = w[:2] in common, w[-2:] in common
        conversational = dialog and (ending or question or complete)
        if freq < (100 if conversational else 310):
            return 0
        if n == 3:
            # Spoken turns, recognizable predicates, and household nouns.
            if w[-1] in PARTICLE and not (head or dialog or topic or question or complete):
                return 0
            if not (conversational or lexical or question or complete or
                    (ending and head) or
                    (obj and (lexical or head or everyday >= 2)) or
                    (tail and (verb or w[0] in "不没真挺很太想去能会别请爱")) or
                    (topic and (verb or obj or w[-1] in "中前后里上时"))):
                return 0
        if n == 4:
            if not (conversational or
                    ((complete or ending or question) and (head or tail or topic or everyday)) or
                    (topic and (dialog or head or tail or obj)) or
                    (head and tail and (everyday or obj or verb))):
                return 0
            if freq < 500 and not (conversational or complete or question or topic):
                return 0
    # Prefer contextual signals over very frequent fragments.
    strength = min(2100, freq) // 6 + 105 * lexical + 125 * topic
    strength += 45 * everyday + 50 * obj + 35 * verb
    if n > 2:
        strength += 75 * complete + 80 * question + 65 * ending
        strength += 65 * dialog + 80 * conversational + 70 * (head and tail)
        if n == 3:
            strength += 90 * lexical + 50 * obj
            if w[-1] in PARTICLE and w[-1] != "吗":
                strength -= 110 if head else 190
                if w[-1] in CASUAL:
                    strength -= 45
                if strength < 180:
                    return 0
    return strength


def source_rows(name):
    path = LIFE_DIR / f"{name}.dict.yaml.gz"
    content = gzip.decompress(path.read_bytes())
    if hashlib.sha256(content).hexdigest() != HASHES[name]:
        raise ValueError(f"Unexpected source revision: {name}")
    for number, line in enumerate(io.BytesIO(content), 1):
        if line.startswith(b"#") or b"\t" not in line:
            continue
        yield number, line.decode("utf8").strip().split("\t")


def priority_terms():
    result = {}
    for number, line in enumerate((LIFE_DIR / "priorities.txt").read_text(encoding="utf-8-sig").splitlines(), 1):
        if not line.strip() or line.startswith("#"):
            continue
        group, score, *words = line.split()
        for word in words:
            if word in result:
                raise ValueError(f"Repeated priority term: {word}")
            result[word] = (group, int(score), number)
    return result


def normalized_hash(path):
    return hashlib.sha256(path.read_bytes().replace(b"\r\n", b"\n")).hexdigest()


def generate():
    prior = priority_terms()
    overrides = dict(rows(LIFE_DIR / "readings.tsv"))
    seen, keys, category_scores = base()
    allowed = [r[0] for r in rows(LEX / "zh/single_char_common_8105.txt")]
    familiar = set(allowed[:3650])
    allowed = set(allowed)
    syllables = set((DATA / "category-syllables.txt").read_text(encoding="utf8").split())
    tags = {}
    for line in (DATA / "jieba-0.42.1-dict.txt").read_text(encoding="utf8").splitlines():
        word, _, pos = line.split()
        tags[word] = pos
    common = {w for w in seen if len(w) == 2 and tags.get(w) in ("n", "a", "v", "vn", "s", "t")}
    names = {row[0] for name in ("diming", "mingren", "yiren") for _, row in source_rows(name)}
    pool = {n: {} for n in LIMIT}
    readings = {}
    for line, row in source_rows("jichu"):
        if len(row) != 3:
            continue
        w, tone, raw = row
        n = len(w)
        if n not in LIMIT or not raw.isdigit():
            continue
        freq = int(raw)
        if w in prior:
            readings[w] = max(readings.get(w, ()), (freq, normalize(tone), line))
            continue
        if w in seen or w in names or freq < 75 or not allowed.issuperset(w):
            continue
        if not familiar.issuperset(w) and freq < 950:
            continue
        pos = tags.get(w, "")
        if pos.startswith(("nr", "ns", "nt", "nz")) or ENTITY.search(w) or UNSAFE.search(w):
            continue
        quality = grade(w, freq, pos, common)
        if not quality:
            continue
        reading = normalize(tone)
        if len(reading.split()) != n or not syllables.issuperset(reading.split()):
            continue
        pool[n][w] = max(pool[n].get(w, ()), (quality, freq, reading, line))

    result = defaultdict(list)
    for w, (group, score, priority_line) in prior.items():
        freq, reading, line = readings.get(w, (0, "", 0))
        if w in overrides:
            freq, reading, line = 0, overrides[w], 0
        if len(reading.split()) != len(w) or not syllables.issuperset(reading.split()):
            raise ValueError(f"Missing or invalid reading for {w}: {reading}")
        keys[reading.translate(DIGITS)] = max(score, keys[reading.translate(DIGITS)])
        result[f"life_{group}_hot.txt"].append((w, reading, score, line, freq, 0, priority_line))

    counts = Counter(len(w) for w in prior if w not in seen)
    # Allow eligible three-character terms to fill any remaining capacity.
    remaining = sum(LIMIT.values()) - sum(counts.values())
    for n in (2, 4, 3):
        data = pool[n]
        ranked = sorted(data, key=lambda w: (-data[w][0], -data[w][1], w))
        for w in ranked:
            if not remaining or (n != 3 and counts[n] >= LIMIT[n]):
                break
            quality, freq, reading, line = data[w]
            # Reserve early completion for curated expressions. Retain the current
            # high-frequency leader when the full T9 digit sequence collides.
            score = min(3350 if n == 2 else 3850, 900 + 2 * quality + min(freq, 2600) // 4)
            incumbent = keys.get(reading.translate(DIGITS), 0)
            if incumbent >= 2000:
                score = min(score, incumbent - 250)
            if category_scores.get(reading, 0) > score + 3500:
                continue
            result[f"life_expand_{n}char.txt"].append((w, reading, score, line, freq, quality, 0))
            counts[n] += 1
            remaining -= 1
        print(n, "eligible", len(data), "new", counts[n])
    write_outputs(result, counts)


def write_outputs(result, counts):
    inputs = [Path(__file__), DATA / "jieba-0.42.1-dict.txt", DATA / "category-syllables.txt",
              LEX / "category_lexicons.json", LIFE_DIR / "priorities.txt", LIFE_DIR / "readings.tsv",
              *base_paths()]
    manifest = {
        "upstream": "https://github.com/amzxyz/rime-wanxiang/tree/0ea19e29e4d6db65727bb934376adb6ca90e7246/dicts",
        "license": "https://creativecommons.org/licenses/by/4.0/",
        "upstream_sha256_uncompressed": HASHES,
        "inputs_sha256_lf": {p.resolve().relative_to(ROOT).as_posix(): normalized_hash(p) for p in inputs},
        "new_by_length": dict(counts),
        "outputs_sha256_lf": {},
    }
    ledger = ["word\treading\tscore\tjichu_line\tupstream_weight\tquality\tpriority_line"]
    for filename, records in sorted(result.items()):
        records.sort(key=lambda t: (-t[2], t[0], t[1]))
        path = LEX / "zh" / filename
        with path.open("w", encoding="utf8", newline="\n") as out:
            out.write(f"# 开心输入法 Android · {len(records):,} 条 · 工具生成，详见 ../life-expansion.md\n")
            out.write("# amzxyz 万象拼音（CC BY 4.0）及项目编辑数据，分数为本项目候选排序值。\n")
            for row in records:
                out.write("\t".join(map(str, row[:3])) + "\n")
                ledger.append("\t".join(map(str, row)))
        manifest["outputs_sha256_lf"][filename] = normalized_hash(path)
    audit = LIFE_DIR / "sources.tsv"
    audit.write_text("\n".join(ledger) + "\n", encoding="utf8", newline="\n")
    manifest["outputs_sha256_lf"][audit.name] = normalized_hash(audit)
    (LIFE_DIR / "manifest.json").write_text(
        json.dumps(manifest, indent=2, ensure_ascii=False, sort_keys=True) + "\n", encoding="utf8", newline="\n"
    )


if __name__ == "__main__":
    argparse.ArgumentParser(description=__doc__).parse_args()
    generate()
