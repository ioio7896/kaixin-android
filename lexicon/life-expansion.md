Android 生活词库来源与改动

生活扩充词表改编自 amzxyz 和贡献者维护的万象拼音，使用 CC BY 4.0 许可。
https://github.com/amzxyz/rime-wanxiang/tree/0ea19e29e4d6db65727bb934376adb6ca90e7246/dicts
https://creativecommons.org/licenses/by/4.0/

项目从 jichu.dict.yaml 选取二至四字词，用 diming、mingren、yiren 排除专名，
去掉声调、统一拼音写法、按词面去重，结合日常表达、九键重码和原始权重重新评分。
使用 jieba 0.42.1 词性辅助筛选。精选表达由项目结合聊天、出行和购物等场景编写，
拼音取自万象词库或项目读音清单。普通词和精选词均按项目规则确定分数，
分数仅用于候选排序。上游作者未参与本项目的筛选或排序。

本版已移除旧版商业输入法对照表及其评分依赖，五张词表均已重新生成。
源码包的 data_sources/life 目录包含固定原料、词条来源、生成参数和校验值。
