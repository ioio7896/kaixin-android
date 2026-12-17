# Android 生活词表的离线重建与核对

## 适用范围

这里记录 Android 新增的两张精选表和三张普通扩充表的生成过程。2026-12-14 早期版本曾用商业输入法的导出词面决定部分词的入选与加分。本次重新生成五张表，旧表和旧对照数据均不作为输入。未对历史版本作追溯性改写。基础词表和分类词表用于去重、常用搭配识别及同码保护，各自沿用原有的来源说明。

## 原料和许可

- 四份 `*.dict.yaml.gz` 是 [amzxyz 与贡献者的万象拼音词典](https://github.com/amzxyz/rime-wanxiang/tree/0ea19e29e4d6db65727bb934376adb6ca90e7246/dicts) 的无损 gzip 快照，版本为 `0ea19e29e4d6db65727bb934376adb6ca90e7246`，适用 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)。压缩前未改动上游文件。仅 `jichu` 提供普通词和读音，`diming`、`mingren`、`yiren` 用来过滤专名。项目去掉声调、规范化拼音、筛选、去重并重算候选权重。署名与改动说明见 [随包文件](../../lexicon/life-expansion.md)。
- [jieba 0.42.1 词性](../jieba-0.42.1-dict.txt)用于辅助分类，许可见 [MIT 声明](../../lexicon/category-LICENSE.jieba.md)。
- `priorities.txt` 是本次按生活场景整理的编辑优先级，`readings.tsv` 是项目自行编写的读音。两者由生成式 AI 辅助编写，分数不代表用户输入频次。优先级清单中的读音取同词最高上游权重的读音，显式读音优先。

## 生成与复核

在源码根目录使用 Python 3.10 或更高版本执行 `python tools/build_life_lexicon.py`。只用标准库，无需联网。生成器先校验四份原料解压后的 SHA-256。它根据词性、场景、句尾、完整性和上游权重选词。二、四字词未用完的名额留给合格的三字词。对普通词按完整九键数字串限制同码权重，再按分数降序、词面和拼音升序输出。常规 APK 构建直接编译已生成的词表，不打包这些原始快照。

1. 在 `sources.tsv` 查找词语。前 3 列是生成表中的词面、全拼和分数。同词同音还会与基础库合并，最终分数以引擎为准。
2. `jichu_line` 为原始词典中从 1 开始的行号，包含文件头。值为 0 时查 `readings.tsv`。`upstream_weight` 记录原始权重。`priority_line` 非零时直接对应 `priorities.txt` 的行号，普通词的 `quality` 由生成器的 `grade` 函数算出。
3. 保留原 `manifest.json`，在源码副本运行生成器后比对两份清单。原料哈希按解压后的字节计算，文本输入、输出哈希将 CRLF 换成 LF 后计算。所有输入都随源码附带。生成器不读取旧的五张输出表、来源表或清单。
