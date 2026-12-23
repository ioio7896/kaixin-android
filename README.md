# 开心离线输入法

开心离线输入法是一款 Android 中文输入法。拼音、手写、词库和表情资源都放在手机里，平时打字不需要联网，也不需要注册账号。

它适合希望在手机或平板上使用离线输入、自己管理词库，或者喜欢调整键盘外观和布局的朋友。项目仍在持续完善，候选排序和手写识别的实际效果会因输入内容、设备和使用习惯而不同。

## 下载和安装

1. 从 [GitHub Releases](https://github.com/ioio7896/kaixin-android/releases/latest) 下载带时间戳的通用 Debug APK。确认设备使用 ARM64 时，也可以下载文件名带 `arm64` 的较小安装包。同一发布附有 SHA-256 校验文件。
2. 在 Android 8.0 或更新版本的手机或平板上打开 APK，按系统提示安装。如果系统阻止安装，请按手机提示允许当前来源安装应用。
3. 打开“开心离线输入法”，根据提示进入系统的语言与输入法设置，启用它。
4. 在任意输入框打开键盘，通过系统的键盘切换入口选择“开心离线输入法”。不同品牌的入口名称可能略有不同。

安装后，可以从应用图标进入设置。覆盖安装通常需要新旧 APK 使用相同签名；如果系统提示签名不一致，请确认安装包来源。卸载会丢失本地数据。

## 能做什么

### 中文、英文和数字输入

- **拼音输入**：支持 26 键、九宫格，以及小鹤、自然码和自定义双拼；支持全拼、简拼和混合输入。候选词会结合词库、输入匹配情况和本地使用习惯排序。
- **九宫格选音**：按拼音完整度逐步出词，仍可解释为单音节时优先单字，完整输入两个音节后优先双字词，再随完整读音增加展示多字词。无需先点左侧路径；选定读音或添加分隔后严格按选择匹配。多音节输入保留首字供逐字选择，选字后继续处理剩余拼音。长按数字键可以输入数字。
- **全拼单字匹配**可在「设置 → 输入体验 → 全拼单字匹配模式」切换。默认「精确匹配」下，输入完整音节 `ni` 时只保留对应读音的单字。选「智能补全」可在同音字之后看其他读音的单字，选「自由补全」可恢复原来的混合排序。输入 `n`、`nia` 等未完成音节仍可补全。简拼词、用户设置的快捷码、连续拼音、手动选择的读音、九键和双拼保持原有规则。
- **九键候选补充**：简拼与混拼长词保留在后面；三四字词提前补全默认关闭，开启后最多补充两项，排在当前输入的匹配结果之后。冷启动、首屏和后台补充使用一致的排序规则。
- **手写和笔画**：支持单字手写和横向单行连写，也可以使用笔画输入。连写时可手动分字，识别后还能逐字修改。
- **离线语音**：点击工具栏麦克风，或在键盘布局中选择“语音”。首次授权录音后，回到输入框再次点击语音。说普通话时可预览识别文字，按停顿断句并添加句号，支持超过 30 秒的连续听写。点击“完成”输入，点击“取消”放弃。为限制单次输入的内存和上屏大小，文字达到约 2 万字时会停止录音并处理已有内容。密码等敏感输入框不提供语音。
- **其他输入**：支持英文、数字、符号、Emoji，以及简体和繁体输出。电话、日期、时间等输入框会使用相应的数字布局。
- **符号自动配对**：开启后，输入左括号或左引号会补齐右侧符号，并把光标放在两者之间。可在“输入体验”关闭。
- **候选辅助**：可在设置中调整组句、模糊音和纠错等功能；部分功能默认关闭，具体以应用内设置为准。

手写模型和词库都在本机运行，但识别并不保证每次准确。遇到生僻字、字迹重叠或识别不理想时，可以试试单字、分字或笔画输入。

### 常用内容和词库

- **日常用语**：内置二至四字生活词和聊天短语，例如“取件”“充电宝”“发个定位”。普通补充词不参与三四字提前补全，精选表达和原有高频词保留补全资格。详见[词库来源与改动](lexicon/life-expansion.md)。

- **自定义词**：添加、编辑和管理自己的词。
- **本地学习**：开启后，输入法可以记住常用词和上下文，帮助调整候选顺序；可在设置里关闭学习或清除记录。
- **快捷短语**：保存常用文字，需要时从键盘面板选择。
- **剪贴板**：新安装时默认开启剪贴板历史和后台自动记录。设为默认输入法且服务运行时，即使键盘隐藏，也可能记录新复制的文本。可在「设置 → 剪贴板」关闭历史，或将「记录模式」改为「仅键盘显示时」或「仅打开面板时」。普通记录默认最多保存 50 条，保留 7 天。
- **表情**：支持用中文、英文或表情字符搜索，显示系统支持的旗帜、职业、家庭和其他表情。长按可预览、收藏或选择肤色。收藏两项以上后，点「拖动排序」，长按要移动的表情并拖到目标位置。点「大小」可选小、中、大三档，点展开图标可增高面板。最近使用与默认推荐分开展示，切换分类时保留各自的滚动位置。颜文字支持按心情或场景跳转。拼音候选可按首选中文词推荐表情。「显示黄脸文字标记」默认关闭，开启后可发送由接收应用解释的方括号文字。

### 平板专属

平板可在「设置 → 平板专属」分别选择横屏、竖屏和分屏布局。窗口宽度达到 600 dp 时设置页采用双栏，达到 1100 dp 时外观、布局等页面将实时预览移到右侧。设备和系统提供的窗口尺寸会影响可用布局。

- PC 全键盘可独立开关数字行和功能行。键盘高度需达到 290 dp 才显示功能行。点按 Ctrl 或 Alt 后再按字母或方向键，组合键由目标应用处理。
- 双手分离模式可添加右 Shift 和重复 B。键盘宽度达到 680 dp 时可使用中间数字区、编辑区、方向控制或触控板。
- 滑动空格键可四向移动光标，双指切换选择模式。拖动悬浮键盘手柄调整位置，拖动缩放角后松手应用尺寸。
- 剪贴板和快捷短语使用网格时按可用宽度显示 2 至 4 列。外接键盘迷你栏可手动展开软键盘。

### 外观和布局

设置首页可搜索功能。「键盘外观」提供主题、键帽、背景和字体四个页面，支持中英文、九宫格和明暗预览。可使用 RGB 滑块或 HEX 色值调整颜色，将配色、键帽和字号保存为本机主题。照片背景单独管理，不随收藏切换。

「声音与振动」可设置按键气泡、音效和振动强度。「键盘布局」可调整高度、边距和中英文布局。手机和平板可使用单手或浮动布局；宽屏还支持分离式 26 键。部分布局与尺寸设置会分别记住横屏和竖屏状态。

## 隐私与本地数据

在「启用输入法」引导和「设置 → 隐私安全」中，可离线查看《使用条款》和《隐私政策》。接受使用条款与开启可选功能是各自独立的操作。

应用清单不声明网络权限，输入法的词库查询、手写和语音识别在设备上完成。语音输入需要录音权限，仅在使用语音时打开麦克风，不保存录音；离开键盘、切换输入框或取消时停止录音。自定义词、学习记录、快捷短语和剪贴板历史保存在本机。卸载或清除应用数据会移除这些内容。

隐私模式会暂停学习和剪贴板访问；密码等敏感输入场景也有相应限制。打开隐私模式不会自动删除已有历史，需要时可在设置中手动清除。剪贴板敏感内容过滤依赖系统标记和应用内规则，不能保证识别所有敏感内容，请谨慎保存和分享。

系统启用输入法时可能会提示输入法能够接触输入内容，这是 Android 对输入法的通用提示。建议只从可信来源安装 APK，并自行审阅源码和所用资源。

## 常见问题

**为什么安装包比较大？** 词库、表情素材、手写及语音识别模型和多种设备架构的原生库都放在安装包中，因此不需要首次联网下载这些资源。

**为什么输入后没有想要的词？** 可以检查拼音和读音，换一种输入方式，或者在词库管理中添加自定义词。九键简拼与混拼长词默认开启，三四字词提前补全默认关闭。开启提前补全后，输入至少两个完整音节可补充最多两个高频词。纠错功能可在设置中调整。

**换手机后词库还在吗？** 本地数据不会自动跟随设备迁移。本应用不提供个人数据迁移。

**手写为什么识别不准？** 尽量写清楚，连写时从左往右写一行；必要时使用“分字”或切换单字模式。扩展字符表并不覆盖所有汉字。

**可以作为日常主力输入法吗？** 可以自行尝试，但请根据自己的设备和使用场景判断。Debug 构建成功不代表已经完成所有机型的兼容性、识别准确率或性能验证。

## 技术概览

项目是原生 Android 应用，输入法服务与键盘继续使用原生 View。`OfflineImeService.java` 和 `KeyboardView.java` 负责系统生命周期和键盘组装。候选栏、按键触摸、造词、手写识别流程、语音会话、剪贴板、表情面板、词库管理与本地加密存储主要使用 Kotlin。Rust 负责拼音解析、候选召回和排序，手写与语音通过 JNI 调用 C++ 推理库。应用包名为 `com.example.offlineime`，最低支持 Android 8.0（API 26），编译和目标 SDK 为 API 35。

| 部分 | 实现方式 |
| --- | --- |
| 键盘与输入服务 | Android `InputMethodService`、自定义键盘视图、候选栏和设置页面 |
| 拼音与候选 | Rust 拼音引擎（`engine/`，经 JNI 调用）；词库编译为内存映射的只读词典，结合完整匹配、简拼、词频、本地学习与上下文进行召回和排序 |
| 手写识别 | 内置 Ismantic/Handwritten 常用字模型及 PP-OCRv5 Mobile 扩展模型，使用 NCNN 在 CPU 上推理；支持单字与横向连写 |
| 语音输入 | 内置 sherpa-ncnn 和中文 Zipformer 14M，在 CPU 上本地流式识别，按停顿断句 |
| 繁简转换 | 随应用打包的 OpenCC 字典 |
| 个人数据 | 使用本地存储和 Android Keystore 相关加密机制 |
| 支持架构 | `armeabi-v7a`、`arm64-v8a`、`x86`、`x86_64` |

拼音候选采用首批结果与后台补充查询，兼顾响应与更完整的召回；内部缓存、候选排序、可选纠错和组句规则均为本地实现。具体响应时间与识别准确率没有在这里作保证。

## 从源码构建

需要 JDK 17、Python 3.11 或更新版本、Rust（rustup，含 `aarch64-linux-android`、`armv7-linux-androideabi`、`i686-linux-android`、`x86_64-linux-android` 四个目标）、Android SDK 35、NDK `27.2.12479018` 和 CMake `3.22.1`。项目使用 Gradle Wrapper 8.14.7、Android Gradle Plugin 8.13.2 和 Kotlin 2.2.20，Java 和 Kotlin 的 JVM 目标均为 17。Wrapper 下载启用官方 SHA-256 校验。Android Studio 可以协助安装 SDK、NDK 和 CMake；首次获取构建工具和依赖可能需要联网。

```bash
git clone https://github.com/ioio7896/kaixin-android.git
cd kaixin-android
```

历史下载目录使用 Git LFS，源码构建所需的文件可通过 `GIT_LFS_SKIP_SMUDGE=1 git clone` 获取。NCNN 预编译库位于 `third_party/ncnn/`，如需恢复，参见 [NCNN 说明](third_party/ncnn/README.md)。

在 Android Studio 中打开项目并配置 SDK。Windows 下推荐使用统一入口，仅做源码静态检查、Android Lint、编译和 Debug 打包：

```powershell
.\tools\build_debug.ps1
```

Windows 构建脚本优先使用项目依赖缓存，也可以只读复用 Android Studio 的默认 Gradle 缓存。首次缺少依赖时使用 `.\tools\build_debug.ps1 -Online` 获取构建依赖。旧入口 `tools/run_validation.ps1` 也转发到此静态构建流程，不再运行测试或连接设备。

Lint 启用零告警门禁：出现任何错误或警告都会阻止导出 Debug APK，不使用基线或忽略规则隐藏问题。未使用的旧图标保存在 `design/unused-resources/`，不再编入安装包。

macOS 或 Linux 可使用 `./gradlew -PstaticOnlyBuild=true :app:lintDebug :app:exportDebugApks`。项目根目录输出：

```text
kaixin-android-debug-yyyyMMdd-HHmmss.apk
kaixin-android-arm64-debug-yyyyMMdd-HHmmss.apk
kaixin-android-debug-yyyyMMdd-HHmmss.sha256
```

通用包包含四种设备架构；ARM64 包只包含 `arm64-v8a` 原生库，词库、手写模型和其他功能资源保持完整。Gradle 中间输出位于 `build/offline-ime-app/outputs/apk/debug/`。统一入口还会静态核对 APK 内实际版本、SHA-256、签名、架构和词库文件；报告写入 `build/debug-verification.json`，Lint 报告位于 `build/offline-ime-app/reports/`。

构建过程中，`engine/` 的 `dictgen` 把 `lexicon/` 等文本词表编译为 `kaixin.dict`，以不压缩方式打包，运行时直接内存映射，无需安装或解压；Cargo 用 NDK 的 clang 链接器为四种架构编译 `libkaixin_engine.so`。构建还会校验手写和语音模型资源的 SHA-256。学习词和联想记录由引擎导出为文本，继续经 Android Keystore 加密保存。

Debug 版本名使用北京时间构建时间戳 `yyyyMMdd-HHmmss`，内部版本码使用相同时刻的 Unix 秒数；两个导出包使用同一时间戳和签名。发布签名需要通过环境变量提供，详情见 `app/build.gradle`；请勿把签名文件或口令提交到仓库。

桌面排序评估工具读取构建产生的词典。一份报告分别汇总人工集 `engine/eval/curated.tsv` 和词库抽样集 `app/src/androidTest/assets/pinyin-evaluation.tsv`。人工集用于观察日常输入的排序，抽样集用于检查词库召回。项目允许执行桌面评估时，在仓库根目录运行以下命令，为调整权重前后的两次评估分别指定报告路径。

```powershell
cargo run --manifest-path engine/Cargo.toml --release --bin evaluate -- build/pinyin-ranking-before.tsv
```

报告按类别、输入键数及两者组合汇总首选命中率、前三命中率、返回范围内的召回率，以及查询耗时的 P50、P95、最大值。失败区列出每个首选未命中的用例，包含实际首选、期望词名次、消耗的输入长度，以及期望词成本减首选成本。期望词超出返回范围时，名次和成本差留空。小鹤双拼使用原始按键，九键使用数字串。带上文的用例以已上屏的前词作为第一列，评估时启用系统搭配，用户词库为空。

### Kotlin 和 Rust 联合验证

从项目根目录运行以下命令。Windows 使用 `.\gradlew.bat` 替换 `./gradlew`。JVM 测试会编译当前电脑架构的 Rust 动态库并加载正式词典，无需连接设备。打包脚本仍只做静态检查、编译、Lint 和 APK 校验。

```bash
python tools/engine_contract.py --check
cargo test --manifest-path engine/Cargo.toml --offline --locked
./gradlew :app:testDebugUnitTest :app:assembleDebugAndroidTest
```

- `WordCreationController.kt` 管理造词草稿与保存，`CustomWordStore.kt` 校验和持久化自定义词条。设备本地文件由 `SecureLocalStore.kt` 加密。`PersonalDataIO.kt` 将后台写入和清除排在同一个队列中。
- `CandidateHeaderView.kt` 管理首屏渲染与按下时选中的词条，`CandidatePanel.kt` 和 `RecycledCandidateLayout.kt` 管理展开后的候选。`KeyTouchRow.kt` 处理按键间隙和多点触摸。
- `CandidateLookup.kt` 决定首屏与补全数量。`CandidatePipeline.kt` 负责分阶段查询，`CandidateQueryCoordinator.kt` 负责取消过期任务，`CandidateSession.kt` 管理可选结果与缓存。原生 View 和上屏逻辑留在 Android 层。
- Rust 的中文召回与排序位于 `engine/src/engine/chinese.rs` 和 `chinese/ranking.rs`。组句、纠错补全、联想和读音路径分别在同目录的 `composition.rs`、`supplements.rs`、`suggestions.rs` 和 `paths.rs`。
- `PinyinPathEditor.kt` 管理全拼和九键的读音锁定、光标偏移和分隔符，`ShuangpinInput.kt` 维护双拼选择。`engine/src/shuangpin.rs` 生成小鹤双拼读音和按键区间，`constraints.rs` 按原始输入校验查询区间。双拼超过 96 键时停止枚举显示路径，查询仍保留全部按键。
- `PinyinDictionary.kt` 提供查询和学习接口，`NativeLexicon.kt` 在原生调用期间保护句柄。`PersonalDictionary.kt` 校验学习快照，`ManagedWords.kt` 协调设置页编辑与后台保存。Rust 的 `user.rs` 解析二进制或旧版文本记录，统一处理同一词条的所有读音。`DictionaryMigrationTest` 通过 JNI 验证词条编辑、快照边界和句柄关闭。
- 修改 `engine/src/protocol.rs` 的模式、标志、匹配等级、路径限制或快照头长度后，执行 `python tools/engine_contract.py` 同步 `EngineContract.kt`。构建前会检查生成结果及 Java 和 Rust 的 JNI 方法签名。
- 候选帧由 `candidate_wire.rs` 写入、`CandidateCodec.kt` 读取。帧头为 `KX`、版本字节、标志字节和小端 32 位行数。每行依次存储消耗键数、等级、分数、显示词、原词、读音、分段数及分段。整数和 UTF-8 字符串的字节长度为小端 32 位。若修改布局，请同步更新版本、两端代码及共用样本 `engine/tests/fixtures/candidates.bin`。这是进程内接口，不改变词典或用户词库格式。
- `NativeEngineIntegrationTest` 实测桌面 JVM 的查询、JNI 传输和 Kotlin 解码耗时。仅测 Rust 批量编码可执行 `cargo test --manifest-path engine/Cargo.toml --release --lib batch_encoding -- --ignored --nocapture`。手机按键到候选可点的延迟需要单独测量。

### 离线表情搜索验证

在 Android 构建生成 `build/emoji-assets/emoji/catalog.tsv` 后，可单独运行以下测试。

```powershell
cargo test --manifest-path engine/Cargo.toml --release --lib emoji::tests -- --include-ignored --nocapture
```

它将同一批中文、拼音、英文、组合词和表情查询分别送入全表扫描与字符倒排索引，校验返回项与顺序，输出桌面端总耗时。该测试将目录内所有 Emoji 视为可用，不计入设备字形检查、JNI 调用、颜文字和界面绘制。Android 设备测试中的 `00_emoji_and_kaomoji`、`51_emoji_worker_and_search` 和 `52_emoji_size_height_and_favorite_drag` 覆盖实际界面和异步加载。

### 候选排序回归

准备好本地 Cargo 依赖后，在项目根目录执行以下命令。排序回归独立于 APK 打包，不需要连接手机。

```powershell
python tools/check_ranking.py
```

脚本从当前源码、词表和表情数据重新编译独立词典，输出 `build/ranking/report.tsv`。它核对用例文件的 SHA-256、抽样词对应的输入码，检查人工集在 24、72、256 个候选上限下首选的词面、消耗键数、读音和分词是否一致，并按类别比较首选、前三和召回数量。回归模式会预热同一输入的查询缓存，测独立查询耗时请使用上面的普通评估命令。

`engine/eval/baseline.json` 记录同一批用例下调整前的数据和当前最低命中数量。变更用例时，先用新旧引擎分别跑同一套用例，核对逐条变化后再更新基线。旧人工集的三条误码已改为 `mbf`、`bkq`、`shrufa`。抽样集保留原有 319 组有效编码，另外 181 组按原词长度从编译词典的单一读音词中补齐，排除原集合中的词，按词面 UTF-8 的 SHA-256 升序取样。每个词包含全拼、简拼和三类混拼。抽样用于检查词库覆盖，不代表日常输入的使用频率。

Android 单独维护的读音权重和短语在 `data_sources/lexicon-corrections/conversation.tsv`，按“词面、空格分隔的拼音、权重”三列存放，仅覆盖相同词面与读音的权重。上下文搭配在 `data_sources/language-model/collocations.tsv`。调整后可运行 `cargo test --manifest-path engine/Cargo.toml --offline --locked` 和上面的排序回归。

个人数据读写通过后台串行队列处理，键盘和快捷短语设置页读取内存快照。解密或格式读取失败时保留原文件，暂停覆盖并显示错误提示；可以重新打开相关页面重试。静态检查和编译成功不能替代设备上的实际性能与兼容性验证。

## 项目结构

```text
app/src/main/java/       Kotlin 和 Java 输入法服务、键盘、候选、设置和本地数据
app/src/main/cpp/        手写识别的 JNI 和原生代码
app/src/main/assets/     模型、字典、表情及其他随应用打包的资源
engine/                  Rust 拼音引擎与词典编译器（dictgen）
lexicon/                 中文、英文及分类词库
data_sources/            构建词库所需的辅助数据
third_party/ncnn/        NCNN 原生依赖及来源说明
tools/                   词库生成、同步和资源处理工具
downloads/               Git LFS 管理的 Debug APK
```

引擎词典由本地词表在构建时生成，安装后不依赖桌面项目或网络。更新桌面词库镜像及单字读音索引的工具位于 `tools/`；来源、许可和具体处理方式应参照相应目录中的说明。

修改二进制词典布局或字段含义时，必须递增 `engine/src/dict.rs` 中的 `VERSION`。编译器使用同一版本号写入文件，引擎在打开时拒绝不同版本。

### 维护 Android 生活扩充词表

APK 构建直接读取 `lexicon/zh` 中的五张生成表，包括 `life_chat_hot.txt`、`life_modern_hot.txt` 及 `life_expand_2char.txt` 至 `life_expand_4char.txt`。普通安装和输入均无需联网。

在项目根目录运行 `python tools/build_life_lexicon.py` 即可用 Python 3.10 或更高版本离线重建这五张表。生成器只用标准库，从源码包内的四份[万象词库快照](lexicon/life-expansion.md)、项目优先级及读音清单、jieba 词性和当前基础词表生成。生成时会排除全部五个旧输出文件。若需修改精选词，请编辑 `data_sources/life/priorities.txt` 和 `readings.tsv`，然后再生成。

可在 [逐词来源表](data_sources/life/sources.tsv) 检索一个词，按行号核对原料，在 [生成清单](data_sources/life/manifest.json) 查看输入与输出的 SHA-256。字段说明、规则及复现方法见[维护说明](data_sources/life/README.md)。这份来源记录覆盖 Android 新增的五张生活词表，其他历史词典沿用各自的来源记录。

## 许可证与再分发规则

开心输入法 Android 版（Kaixin IME Android）由原作者 `ioio7896` 发起并开源，项目原创代码采用 [Apache License 2.0](LICENSE) 授权。第三方模型、词库、字典、代码和图片各自遵循其许可证，不自动适用 Apache-2.0，详见 [LICENSE_SCOPE.md](LICENSE_SCOPE.md)、[第三方资源说明](THIRD_PARTY_NOTICES.md) 及资源目录内的声明。

欢迎免费使用和再分发本项目，但须遵守以下署名与品牌边界：

- **原样分发**：允许直接以“开心输入法”名称分发未修改的官方源码或安装包，但必须完整保留原作者署名（`ioio7896`）、本项目主页链接以及 `LICENSE`、`NOTICE`、`LICENSE_SCOPE.md`、`THIRD_PARTY_NOTICES.md` 等许可声明，不得篡改或捆绑推广程序后冒充官方版。
- **修改 / 二次开发后再分发**：须依据 Apache-2.0 第 4(d) 条在 `NOTICE`、随附文档或应用“关于/使用条款”界面保留“基于开心输入法（原作者：`ioio7896`）”的署名与项目链接，显著标明修改内容，并遵守第三方组件的原始许可证；同时不得冒充官方发布或暗示官方背书（建议另起名称和包名，或明确标注为非官方修改版）。

## 反馈与更新记录

遇到问题或有改进建议，欢迎到 [GitHub Issues](https://github.com/ioio7896/kaixin-android/issues) 反馈。描述问题时可以提供设备型号、Android 版本、输入方式和复现步骤；请不要提交密码、剪贴板内容等个人信息。提交词库或素材时，请注明来源和许可证。

历史修改记录见 [CHANGELOG.md](CHANGELOG.md)。其中记录的是当时的实现，当前行为请以本 README、源码和应用内设置为准。


## 双拼设置与练习

在「设置 → 输入体验 → 26键拼音方案」选择「双拼」，打开「双拼设置与练习」。默认使用小鹤，输入声母后键帽会显示能组成音节的韵母。也可以使用固定提示或隐藏提示。开启拼音显示后，可以选择完整拼音、原始按键或两者同显，未完成音节带下划线，无效键对标红。

- 小鹤输入「你好」使用 ni hc，自然码使用 ni hk。自定义方案以小鹤为基础，用 26 个不重复的字母重新分配第二键。修改后选择「自定义」生效。
- 反查支持输入单个音节或一对按键，ü 可用 v 代替。练习时切到英文键盘输入两个字母。
- 邻键纠错、漏键纠错、简拼混输默认关闭。没有完整精确匹配时才尝试补充候选，原始按键保持不变。邻键纠错使用触屏边缘采样，漏键纠错尝试补一个键，混输优先尝试完整双拼加简拼后缀。补充查询限 3 到 16 个连续字母，最多尝试 16 种切分或修正，在敏感输入、造词、锁定读音时停用。
