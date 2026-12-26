# 素词 (SuCi Vocab)

一款面向**初中生、高中生及四六级**学习者的简约离线安卓背单词软件，原生适配**手机端与平板端**（支持横竖屏无缝旋转与分栏布局）。

> 开发者：**HamiyaYui / 羽宫昀熠**  
> 哔哩哔哩主页：https://space.bilibili.com/348425592  
> GitHub 主页：https://github.com/HamiyaYui  
> 下载更新：https://github.com/HamiyaYui/SuCi-Vocab/releases

---

## 主要特性

- **简约舒缓风格**：浅色暖米纸感底色 + 沉静松青主色，支持深色护眼模式与跟随系统，无广告、无多余干扰。
- **手机与平板自适应**：
  - 手机竖屏采用简洁底部导航栏。
  - 平板 / 横屏自动切换左侧 `NavigationRail` 与双栏仪表盘、词库主从分栏、学习页右侧进度与助记面板。
  - 横竖屏旋转不中断背词进度、输入状态与音频播放，搭配平滑过渡动画。
- **内置四大核心词库（各 110 词，共 440 词）**：初中（中考）、高中（高考）、四级（CET-4）、六级（CET-6），含 IPA 音标、词性与双语例句，完全离线可用。
- **五种学习与趣味记忆模式**：
  - **卡片**：点击翻面查看释义、例句与个人助记备注。
  - **选义**：四选一快速认读测验。
  - **拼写**：带渐进首字母提示的拼写训练。
  - **连连看**：左列英文、右列中文释义连线配对（平滑贝塞尔连线、连击提示、答错自动进错题本巩固）。
  - **拼词**：打乱字母重组拼词，边玩边强化拼写记忆。
- **广范围自定义词库导入 & 导出**：
  - 支持 **CSV / TSV / TXT / JSON / 四六级 NDJSON / Excel (`.xlsx`) / Anki (`.apkg`) / Markdown (`.md`) / 有道生词本 (`.xml`)**。
  - 自动识别 **UTF-8 / UTF-16 / GB18030（兼容 GBK 中文文件）** 编码，表格格式支持交互式列映射。
  - 支持新建词库 / 合并至已有词库、跳过或覆盖重复词条，以及词库与错题本导出为 CSV。
- **间隔重复 + 错题重练闭环**：答错/模糊自动本轮延迟重排巩固并加入错题本；连续答对指定次数（2 / 3 / 5 次可调）自动攻克移出。
- **双引擎发音**：优先使用词典真人 MP3 发音（自动缓存到本地离线复用），无网络时自动回退系统 `TextToSpeech`（美式 / 英式可切换）。
- **应用内在线检查更新**：直接对接 [GitHub Releases](https://github.com/HamiyaYui/SuCi-Vocab/releases)。

---

## 本地构建

环境要求：JDK 17、Android SDK 34（`local.properties` 中配置 `sdk.dir`）。

```bash
./gradlew testDebugUnitTest assembleDebug
```

编译产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

---

## 安装

直接前往 [Releases 页面](https://github.com/HamiyaYui/SuCi-Vocab/releases) 下载最新 APK 安装到安卓手机或平板即可使用。
