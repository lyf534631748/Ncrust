# Ncrust Android Miuix 重构与 UI 治理规格说明书

## 1. 背景与目标

本规格定义 Ncrust Android 客户端（`app/`）从外部本地组合构建组件库 `Kanesumi-sec-a` 全面迁移至 **`compose-miuix-ui/miuix`**，并建立统一 Design Token 体系、业务组件收敛规范、现代 Android 工具链（SDK 33–37.1）与 GitHub Actions 自动化编译打包流水线的完整技术方案。

### 1.1 目标
1. **组件库与视觉体系**：全量切换为 Miuix (`0.9.5-rc06`) 原生组件与视觉语言，不再自造基础组件库。
2. **Design Token 与 UI 治理**：在 `ui/tokens/` 建立单一真相源（Miuix 原生规范优先，缺口处以 Google Android / Material 3 补齐），并通过 JVM 静态守卫单测防止硬编码回流。
3. **业务组件收敛**：将所有音乐业务定制组件收口到 `ui/components/`，消除跨目录分散定义与重复控件。
4. **SDK 与工具链现代化**：升级至 Gradle `9.9.4` + AGP `9.5.3` + Kotlin `2.5.0` + Compose Compiler Gradle Plugin，`minSdk = 33`、`compileSdk = 37.1`、`targetSdk = 37`，并清理所有 API < 33 死代码。
5. **交互与稳定性修复**：保留并验证全量已定位的 UI/状态 Bug 修复，同时严守播放器 GPU 零重组、队列不变量与会话纪元检测等核心架构红线。
6. **CI/CD 自动化**：建立覆盖单测、Lint、Debug APK 与正式签名 Release APK 的 GitHub Actions 流水线。

### 1.2 非目标（严格不动）
- 不修改非 Android 平台目录：`windows/`、`lumia/`、`rust/`、`walkman/`、`spec/`、`ncrust-api/`。
- 不引入系统壁纸动态取色（Monet）。
- 不变更现有 NetEase 协议加解密（`EapiCrypto` / `WeapiCrypto` / `XeapiCrypto`）、播放内核（Media3 ExoPlayer）、音质阶梯与 8 语种运行时 i18n 结构。
- 暂保持版本号为 `versionName = "1.5.0"`、`versionCode = 12`。

---

## 2. 工具链、SDK 与依赖规格

| 配置项 | 目标值 | 说明 |
|---|---|---|
| Gradle Wrapper | `9.9.4` | 与 AGP 9.5.x / Miuix 主线对齐 |
| Android Gradle Plugin | `9.5.3` | 支持 Android 17.1 minorApiLevel DSL |
| Kotlin / Compose Compiler Plugin | `2.5.0` | 使用 `org.jetbrains.kotlin.plugin.compose`，移除 `kotlinCompilerExtensionVersion` |
| JDK | `21` | Daemon & CI 统一 JDK 21 |
| `minSdk` | `33` | Android 13+ |
| `compileSdk` | `release(37) { minorApiLevel = 1 }` | Android 17.1 (`platforms;android-37.1`) |
| `targetSdk` | `37` | Android Manifest 仅支持整数主版本 |
| `buildToolsVersion` | `37.0.0` | 随 SDK 37.1 安装 |
| Miuix UI | `top.yukonga.miuix.kmp:miuix-ui:0.9.5-rc06` | 核心组件与主题 |
| Miuix Preference | `top.yukonga.miuix.kmp:miuix-preference:0.9.5-rc06` | 设置与偏好控件 |
| Miuix Icons Symbol | `top.yukonga.miuix.kmp:miuix-icons-symbol:0.9.5-rc06` | 通用导航与操作图标 |
| Material Icons | `androidx.compose.material:material-icons-extended` | 补齐音乐专属图标（严禁引入 `material3`） |

### 2.1 依赖与配置清理
- 删除 `settings.gradle.kts` 中的 `includeBuild("../Kanesumi-sec-a")` 与全部 `kanesumi-*` 依赖。
- 同步升级 `:benchmark` 模块的 AGP/Kotlin/SDK 配置以维持全工程可编译，不改写既有 3 个 Benchmark 测量逻辑。
- 更新 `app/src/main/java/.../update/UpdateService.kt` 的 Releases 查询源为 `lyf534631748/Ncrust`。

---

## 3. UI 架构与组件策略

### 3.1 Miuix 原生优先原则
以下基础控件**直接调用 Miuix 原生 API**，不编写无业务语义的透传封装：
- 页面壳层与导航：`Scaffold`、`TopAppBar` / `SmallTopAppBar`、`NavigationBar`（`< 600dp`）/ `NavigationRail`（`>= 600dp`）
- 容器与分组：`Card`、`SmallTitle`、`Surface`、`HorizontalDivider`
- 输入与切换：`Button` / `TextButton`、`IconButton`、`Text`、`TextField`、`SearchBar`、`TabRow` / `TabRowWithContour`、`Switch`、`RadioButton`、`Checkbox`、`Slider`、`ProgressIndicator`、`Snackbar`
- 浮层与弹窗：`OverlayDialog`、`OverlayBottomSheet`、`OverlayListPopup`
- 设置页偏好：`ArrowPreference`、`SwitchPreference`、`OverlayDropdownPreference`、`RadioButtonPreference`

### 3.2 `ui/components/` 定制业务组件收敛清单
所有音乐业务域定制组件统一归口至 `com.takahashirinta.ncrust.ui.components`（原散落在 `ui/screen/` 的 `AlbumSearchItem` 与 `ui/theme/` 的 `ThemeColorSelector`、`MarkdownText` 一并迁入）：

- **媒体与列表**：`NcrustArtwork`（统一 Coil 降采样/圆角/占位）、`SongRowItem`（替代 `SongCard`）、`AlbumListItem`、`ArtistListItem`、`PlaylistListItem`、`DetailScaffold`、`SwipeRevealRow`
- **歌词面板**：`LyricsPanel`（纯 Compose 重写，替代原 Kanesumi `MetroLyricsPanel`）
- **状态与通知**：`AsyncStateContent`（统一 Loading / Empty / Error+Retry 四态 + Crossfade）、`SessionBanner`、`UpdateBanner`、`PlaylistNotice`
- **业务弹窗与面板**：`SongMenuSheet`、`PlayAllDialog`、`ThemeColorSelector`、`BackgroundActivityDialog`、`QrLoginDialog`、`QrScannerScreen`、`MarkdownText`、歌单编辑与批量管理组件（`PlaylistCollectionContent`、`PlaylistDetailHeader`、`PlaylistEditBar`、`PlaylistEditPrimitives`、`PlaylistBatchDialog`、`PlaylistManagementPanel`）

### 3.3 主题与图标策略
- **底色**：完全采用 Miuix 原生浅色（`#F7F7F7` 背景 + `#FFFFFF` 卡片）与深色（`#000000` 底 + `#242424` 卡片）。
- **主题色与模式**：保留 6 套预设（云杉 / 钴蓝 / 绯红 / 琥珀 / 堇紫 / 素白）× 3 种模式（跟随系统 / 深色 / 浅色），不启用动态取色。
- **「素白」浅色反色**：深色模式下主色为 `#FFFFFF`（`onPrimary = #000000`）；浅色模式下主色自动反转为 `#1C1C1E`（`onPrimary = #FFFFFF`）。
- **图标**：返回、导航、搜索、设置、清除、更多等通用图标优先使用 `miuix-icons-symbol`；播放模式、音质、队列、歌词、私人 FM、歌单等音乐专属图标由 `material-icons-extended` 补齐。

---

## 4. 播放器与歌词面板规格

### 4.1 三层独立架构与 GPU 零重组（硬约束）
- 维持 `MainScreen` 主页面 / `PlayerCardOverlay` + `PlayerCard` / 底部导航栏三层独立结构。
- `progress: Animatable<Float>`、`lyricAnimProgress`、`queueSlideProgress` 及拖拽位移**仅允许在 `graphicsLayer` 或 `Canvas` draw 阶段读取**，禁止使用驱动每帧重组的 `animateFloatAsState`。
- `PlayerCard` 折叠态（`progress < 0.01`）保持子面板挂载并冻结传入的位置/进度流，展开立即恢复。
- 高频 `StateFlow`（`position` / `progress` / `buffering`）仅在叶子 Composable 内订阅。

### 4.2 视觉形态（Miuix 悬浮卡片层次）
- **窄屏迷你播放器**：位于 Miuix `NavigationBar` 上方留白 `8.dp` 处的悬浮圆角 `Card`（左右外边距 `12.dp`、圆角 `16.dp`、封面 `40.dp` 含 `8.dp` 圆角、底部细进度线）。
- **宽屏迷你播放器**：位于内容区底部的悬浮圆角卡片，左侧避让 `NavigationRail`。
- **全屏播放器**：专辑封面采用 `16.dp` 圆角，控制区按钮、音质徽章、弹窗与底部菜单全部采用 Miuix 视觉与交互质感；完整保留 `HeightClass`（Regular ≥720dp / Compact ≥560dp / Tiny <560dp）三档布局与宽屏双栏适配。

### 4.3 自研 `LyricsPanel` 规格（`ui/components/LyricsPanel.kt`）
- 排版：左对齐大字 + 紧随原句的双语译文，字号与行高随 `HeightClass` 三档缩放（`32/42/20/26sp`、`24/32/16/21sp`、`20/27/14/18sp`）。
- 同步：保留按需外推机制（仅在下一行时间戳到达时唤醒写入，杜绝 60fps 空转）。
- 交互：黄金分割位自动居中滚动；用户手动滑动后暂停自动跟随 5 秒；点击任意歌词行即时 `seek` 并立即更新本地高亮锚点；上下边缘叠加主题背景色渐变淡出。
- 样式：当前高亮行使用 Miuix 主题强调/主文字色与平滑透明度/缩放过渡，已播与未播行使用语义透明度区分，确保浅/深色下高可读性。

---

## 5. 死代码清理与 Bug 修复保留清单

### 5.1 死代码清理
1. **API < 33 兼容分支**（`minSdk = 33`）：
   - `MainActivity.kt`：移除 `SDK_INT >= TIRAMISU` 分支，直接执行 API 33+ 逻辑。
   - `PlaybackService.kt`、`PlayerViewModel.kt`、`UpdateService.kt`：移除 `SDK_INT >= O` 分支。
   - `SongUrlFetcher.kt`：移除 `SDK_INT < O_MR1` 提前返回（保留对真实 `MediaCodec` `audio/flac` 解码器检测，以防精简 ROM）。
   - `ApkArchive.kt`：移除 `SDK_INT >= 28` 分支与已废弃的 `FLAGS_LEGACY` 读取路径。
   - `AndroidManifest.xml`：清理过时的 `tools:targetApi="29"` 注释/属性，更新 `tools:targetApi="37"`。
2. **不可达页面**：删除 `SongDetailScreen.kt` 及 `NavGraph` 中无入口的 `NavRoutes.song(...)` 注册。

### 5.2 必须保留并验证的逻辑与交互 Bug 修复
1. `SleepTimer` 暴露 `selectedMinutes: StateFlow<Int>`，修复切页后定时选项状态不同步。
2. `MainActivity`、`LibraryScreen`、`PlaylistDetailScreen` 会话变化检测统一改用 `RetrofitClient.sessionEpoch()`（修复 Issue #45，禁止比对整串 Cookie）。
3. `MainActivity` 的 `showUpdate` / `showAbout` / `showWebLogin` 采用 `zIndex` 叠加层而非早退 `return`，补齐 `BackHandler`，避免销毁主导航与播放器状态。
4. `QueueView` 拖拽排序：`centerScrollOffset` 防空指针（`firstOrNull`）、列表唯一 key（`"s-$i-${queue[i].id}"`）、快照与隐藏索引防幽灵行。
5. `HomeScreen`：修复 `LazyVerticalGrid` 占位重叠、点击 `dailySongsLoginHint` 直达登录、解除推荐歌单对 `onPlayFm != null` 的误门控。
6. `AlbumDetailScreen`：接通失败重试 `onRetry` 回调。
7. `ArtistDetailScreen`：移除重复 `.statusBarsPadding()`。
8. `SearchScreen`：补全 `SearchContentState.Empty` 空态展示。

---

## 6. CI/CD 规格（`.github/workflows/android-ci.yml`）

- **触发**：`push` / `pull_request`（关注 `app/`、`benchmark/`、`build.gradle.kts`、`settings.gradle.kts`、`gradle*`、workflow 变更）及 `workflow_dispatch`。
- **环境**：`ubuntu-latest` + JDK 21 + Gradle 缓存 + 安装 `platforms;android-37.1` 与 `build-tools;37.0.0`。
- **验证步骤**：
  1. `./gradlew :app:testDebugUnitTest`（含 `DesignTokenGuardTest`）
  2. `./gradlew :app:compileDebugAndroidTestKotlin`（验证 5 个迁至 Miuix 的 `androidTest` 可编译）
  3. `./gradlew :benchmark:compileDebugKotlin`（验证 `:benchmark` 与新工具链兼容）
  4. `./gradlew :app:lintDebug`
  5. `./gradlew :app:assembleDebug`
  6. `./gradlew :app:assembleRelease`（检测到 `SIGNING_KEY` 等 Secrets 时自动生成 `keystore.properties` 正式签名；缺省时回退使用 debug keystore 签名 R8 Release 包）
- **产物上传**：分别上传 Debug APK、Release APK 与单元测试/Lint 报告。

---

## 7. 分阶段实施与验收标准

| 阶段 | 交付内容 | 验收标准 |
|---|---|---|
| **Docs** | `docs/android/` 规格、Token 规范、术语表与 3 篇 ADR | 文档落地且相互引用一致 |
| **Phase 1** | Gradle 9.9.4 / AGP 9.5.3 / Kotlin 2.5.0 / SDK 33..37.1 / Miuix 接入 / 移除 Kanesumi / API<33 清理 / CI Workflow | Gradle sync 成功，SDK 37.1 就位 |
| **Phase 2** | `ui/tokens/` + Miuix 主题桥接（6 色 × 3 模式，无动态取色） | Token 覆盖全部色彩/排版/间距/圆角/尺寸/动效/层级 |
| **Phase 3** | `ui/components/` 全量收口并迁至 Miuix（含 `LyricsPanel`） | 无 Kanesumi 引用，无重复基础壳子 |
| **Phase 4** | `MainActivity` / `NavGraph` / `ui/player/` 迁移 | 三层手势与零重组架构完整保留，悬浮迷你条成型 |
| **Phase 5** | 全部 `ui/screen/`（含 `UserScreen` 用 `miuix-preference`）与 `androidTest` 迁移、删除 `SongDetailScreen` | 全量无 Kanesumi 引用，8 处 Bug 修复均已到位 |
| **Phase 6** | 新增 `DesignTokenGuardTest`，本地跑通单测/Lint/Debug+Release 构建，push `feat/miuix-redesign` 验证 GitHub Actions | 本地全绿 + GitHub Actions CI 全绿并产出双 APK |
