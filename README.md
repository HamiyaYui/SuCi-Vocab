# 素词 (SuCi Vocab)

一款面向**初中生、高中生及四六级**学习者的简约离线背单词软件，覆盖 **Android 手机 / 平板** 与 **Windows PC 单文件便携版**。

> 开发者：**HamiyaYui / 羽宫昀熠**  
> 哔哩哔哩：[羽宫昀熠](https://space.bilibili.com/348425592)  
> GitHub：[HamiyaYui](https://github.com/HamiyaYui)  
> 下载更新：[GitHub Releases](https://github.com/HamiyaYui/SuCi-Vocab/releases)

---

## 主要特性

- **简约舒缓风格**：浅色暖米纸感底色 + 沉静松青主色，支持深色护眼模式与跟随系统，无广告、无多余干扰。
- **全端适配**：
  - **Android 手机 / 平板**：竖屏底部导航栏，横屏 / 平板左侧 `NavigationRail` 与双栏仪表盘、词库主从分栏、学习页右侧进度与助记面板；横竖屏旋转不中断当前状态，配柔和过渡动画。
  - **Windows PC 单文件便携版**：自包含单个 `.exe` 双击即用，标题栏颜色随主题同步，支持全套键盘快捷键（`Space` / `Enter` / `1`–`4` / `R` / `H` / `Esc`）。
- **内置四大核心词库（各 110 词，共 440 词）**：初中（中考）、高中（高考）、四级（CET-4）、六级（CET-6），含 IPA 音标、词性与双语例句，完全离线可用。
- **两阶段科学学习流**：
  - **新学模式**：卡片直接展示单词、音标、发音、中文释义与双语例句，先建立初印象；可标为重点。
  - **复习巩固（默认「智能混合」）**：刚学新词与到期旧词混合打乱，在 **选义 / 拼词 / 拼写 / 卡片自测** 之间自动轮换题型；答错重排时自动切换不同题型强化记忆。
- **独立「连连看」栏目**：左侧英文、右侧中文释义点选配对，支持 4 / 5 / 6 词切换、词库或仅错题范围、平滑贝塞尔连线与连击提示；连错自动记入错题本。
- **广范围自定义词库导入 & 导出**：
  - 支持 **CSV / TSV / TXT / JSON / 四六级 NDJSON / Excel (`.xlsx`) / Anki (`.apkg`) / Markdown (`.md`) / 有道生词本 (`.xml`)**。
  - 自动识别 **UTF-8 / UTF-16 / GB18030（兼容 GBK 中文文件）** 编码，表格格式支持交互式列映射（PC 端支持文件拖拽导入）。
  - 支持新建 / 合并词库、跳过或覆盖重复词条，以及一键导出 CSV。
- **双引擎发音**：优先使用词典真人 MP3 发音（自动缓存到本地离线复用），无网络时自动回退系统 TTS（美式 / 英式可切换）。
- **应用内在线检查更新**：直接对接 [GitHub Releases](https://github.com/HamiyaYui/SuCi-Vocab/releases)。

---

## 本地构建

### Android 端
环境要求：JDK 17、Android SDK 34（`local.properties` 中配置 `sdk.dir`）。
```bash
./gradlew testDebugUnitTest assembleDebug
```
产物：`app/build/outputs/apk/debug/app-debug.apk`

### Windows PC 单文件版
环境要求：Node.js 20+、.NET 8 SDK。
```bash
cd desktop/web && npm install && npm run build
cd ../host && dotnet publish -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true -p:EnableCompressionInSingleFile=true -p:DebugType=none -p:DebugSymbols=false -o ../dist
```
产物：`desktop/dist/SuCi-Vocab.exe`（单文件便携版）

---

## 下载安装

前往 [Releases 页面](https://github.com/HamiyaYui/SuCi-Vocab/releases) 下载对应版本：
- Android：`SuCi-Vocab-v1.2.0-android.apk`
- Windows PC：`SuCi-Vocab-v1.2.0-win-x64.exe`
