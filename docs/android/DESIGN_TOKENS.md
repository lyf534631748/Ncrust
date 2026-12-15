# Ncrust Android Design Token 与 UI 治理规范

## 1. 规范优先级

1. **Miuix 原生规范优先**：色彩角色、基础排版、卡片圆角、按钮高度、弹窗/抽屉动效与内边距优先直接使用 `MiuixTheme` 与 Miuix 各组件 `*Defaults`。
2. **Google Android (Material 3) 补齐缺口**：Miuix 未定义的规则（触控热区、无障碍语义、数值等宽字体、四态反馈、Edge-to-Edge Insets 契约）统一遵循 Material 3 / Android 17 官方规范。
3. **单一真相源**：所有业务自定义数值与语义扩展统一定义在 `com.takahashirinta.ncrust.ui.tokens` 包下，严禁在 `ui/screen/`、`ui/components/`、`ui/player/` 中写魔法色值或散落硬编码常量。

---

## 2. 色彩规范（`NcrustColorTokens`）

### 2.1 基础色板（直接消费 `MiuixTheme.colorScheme`）
- 页面底色：`MiuixTheme.colorScheme.background`（浅 `#F7F7F7`，深 `#000000` / `#242424` 按 Miuix 角色）
- 分组卡片/列表容器：`MiuixTheme.colorScheme.surfaceContainer`
- 悬浮层（迷你播放器 / 浮层卡片）：`MiuixTheme.colorScheme.surfaceContainerHigh`
- 主文字 / 次文字 / 摘要文字：`onSurface` / `onSurfaceSecondary` / `onSurfaceVariantSummary`
- 禁用态：`disabledOnSurface`
- 边框 / 分割线 / 遮罩：`outline` / `dividerLine` / `windowDimming`
- 主题强调色：`primary` / `onPrimary` / `primaryContainer` / `onPrimaryContainer`

### 2.2 主题色预设与反色规则
保留 6 套预设 × 3 模式（`SYSTEM` / `DARK` / `LIGHT`），不启用 Monet 动态取色：

| 索引 | 名称 | 深色模式 `primary` (`onPrimary`) | 浅色模式 `primary` (`onPrimary`) |
|---|---|---|---|
| 0 | 云杉 | `#1DB954` (`#FFFFFF`) | `#169C46` (`#FFFFFF`) |
| 1 | 钴蓝 | `#3B82F6` (`#FFFFFF`) | `#2563EB` (`#FFFFFF`) |
| 2 | 绯红 | `#EF4444` (`#FFFFFF`) | `#DC2626` (`#FFFFFF`) |
| 3 | 琥珀 | `#F59E0B` (`#000000`) | `#D97706` (`#FFFFFF`) |
| 4 | 堇紫 | `#8B5CF6` (`#FFFFFF`) | `#7C3AED` (`#FFFFFF`) |
| 5 | 素白（单色） | `#FFFFFF` (`#000000`) | `#1C1C1E` (`#FFFFFF`) |

### 2.3 业务语义色与透明度阶梯（`NcrustAlpha`）
- 业务语义色：`favoriteActive`（喜欢红心）、`vipBadge`（会员角标）、`success`、`warning`、`error`（直接复用 `MiuixTheme.colorScheme.error`）、`playingContainer`（当前播放行高亮底色）。
- 统一透明度阶梯（禁止页面散写 `.copy(alpha = 0.57f)` 等随意值）：
  - `Disabled = 0.38f`
  - `Muted = 0.45f`
  - `Secondary = 0.64f`
  - `High = 0.87f`
  - `Divider = 0.12f`
  - `TintedSurface = 0.14f`
  - `Scrim = 0.50f`

---

## 3. 字体与排版规范（`NcrustTypographyTokens`）

### 3.1 基础字阶（直接消费 `MiuixTheme.textStyles`）
页面与业务组件优先使用 `MiuixTheme.textStyles`：
- 页面大标题：`title1` (`32sp`) / `title2` (`24sp`)
- 模块与卡片标题：`title3` (`20sp`) / `title4` (`18sp`) / `headline1` (`17sp`) / `headline2` (`16sp`)
- 正文与列表主文案：`main` (`17sp`) / `body1` (`16sp`) / `paragraph` (`17sp`, `1.2em`)
- 副标题与列表次文案：`body2` (`14sp`) / `subtitle` (`14sp Bold`)
- 按钮：`button` (`17sp`)
- 辅助标注 / 角标 / 时间戳：`footnote1` (`13sp`) / `footnote2` (`11sp`)

### 3.2 Google Android / Material 3 补齐规则
- **字号单位**：所有字体严格使用 `sp`，禁止用 `dp` 固定字号，保证系统大字与无障碍缩放生效。
- **等宽数字（Tabular Numerals）**：播放进度、总时长、睡眠倒计时、曲目序号统一应用 `NcrustTypographyTokens.tabular(style)`（设置 `fontFeatureSettings = "tnum"`），防止数字跳动抖动。
- **截断策略**：单行标题/歌手名统一 `maxLines = 1, overflow = TextOverflow.Ellipsis`；简介摘要统一 `maxLines = 2..3, overflow = TextOverflow.Ellipsis`。
- **歌词三档大字**（随 `HeightClass` 切换）：
  - `Regular`（≥720dp）：主句 `32sp / 42sp`，译文 `20sp / 26sp`
  - `Compact`（≥560dp）：主句 `24sp / 32sp`，译文 `16sp / 21sp`
  - `Tiny`（<560dp）：主句 `20sp / 27sp`，译文 `14sp / 18sp`

---

## 4. 间距、圆角与尺寸规范

### 4.1 间距网格（`NcrustSpacing`，严格 4dp 步进）
- 基础阶梯：`Xxs = 2.dp`、`Xs = 4.dp`、`Sm = 8.dp`、`Md = 12.dp`、`Lg = 16.dp`、`Xl = 20.dp`、`Xxl = 24.dp`、`Xxxl = 32.dp`
- 语义间距：
  - `PageHorizontal = 12.dp`（窄屏，对齐 Miuix `Card` 列表边距）
  - `PageHorizontalWide = 24.dp`（宽屏 ≥600dp）
  - `CardPadding = 16.dp`
  - `SectionGap = 20.dp`
  - `ItemGap = 12.dp`
  - `GridGap = 10.dp`

### 4.2 圆角层级（`NcrustRadius`，对齐 Miuix 与 Glass 默认圆角）
- `None = 0.dp`
- `Xs = 6.dp`（小标签、VIP/音质微徽章）
- `Sm = 8.dp`（列表小封面、搜索历史芯片）
- `MiniArtwork = 10.dp`（悬浮玻璃迷你播放器封面同心内圆角：外框 `20.dp` 减去内边距 `10.dp`）
- `Md = 12.dp`（详情页中等封面、宫格歌单封面）
- `Card = 16.dp`（对齐 Miuix `CardDefaults.CornerRadius` 与全屏大封面）
- `GlassCard = 20.dp`（对齐 `GlassCardDefaults.CornerRadius`，用于悬浮玻璃迷你播放器与玻璃内部卡片）
- `Sheet = 20.dp`（底部抽屉内容容器）
- `GlassPopup = 24.dp`（对齐 `GlassPopupDefaults.CornerRadius`，用于玻璃溢出菜单）
- `Pill = 999.dp`（胶囊按钮、搜索框、进度条轨道）

### 4.3 尺寸规格（`NcrustSize`）
- **最小触控热区**：`MinTouchTarget = 48.dp`（M3 无障碍规范，所有可点击图标按钮不低于此值）
- **图标规格**：`IconXs = 16.dp`、`IconSm = 20.dp`、`IconMd = 24.dp`、`IconLg = 28.dp`、`IconHero = 44.dp`
- **封面规格**：`ArtworkMini = 40.dp`、`ArtworkRow = 52.dp`、`ArtworkPlaylistRow = 56.dp`、`ArtworkDetailHeader = 148.dp`
- **壳层几何**：`MiniPlayerHeight = 60.dp`、`MiniPlayerBottomGap = 8.dp`、`MiniPlayerHorizontalMargin = 12.dp`、`MiniPlayerWideMaxWidth = 560.dp`、`NavBarHeight = 54.dp`、`NavBarMinBottomMargin = 24.dp`、`NavBarHorizontalMargin = 16.dp`、`WideMinBottomMargin = 16.dp`、`NavRailExpandedWidth = 250.dp`、`NavRailMargin = 12.dp`、`NavRailCollapsedHeight = 44.dp`

---

## 5. 层级、动效、Insets 与状态反馈规范

### 5.1 Z-Index 堆叠契约（`NcrustZIndex`）
1. `Content = 0f`：主导航内容页（含 `pageBackdrop`）
2. `Navigation = 10f`：底部 `GlassNavigationBar` / 侧边 `GlassNavigationRail`
3. `PlayerOverlay = 20f`：`PlayerCardOverlay`（悬浮玻璃迷你条 ↔ 全屏播放器）
4. `Notice = 30f`：`PlaylistNoticeHost` / 轻提示条
5. `GlobalOverlay = 40f`：全局覆盖层（`UpdateScreen`、`AboutScreen`、WebView 登录）

### 5.2 动效与零重组红线（`NcrustMotion`）
- 常规过渡：`Fast = 150ms`、`Normal = 250ms`、`Emphasized = 350ms`、`Expand = 400ms`、`Collapse = 260ms`。
- 播放器展开/收起、歌词切换、队列滑入、宽屏 `GlassNavigationRailState.progress` 避让与拖拽排序严格保留 `Animatable` + `.layout` / `graphicsLayer` 读取，禁止引入驱动每帧重组的 `animateFloatAsState`。

### 5.3 Edge-to-Edge、Backdrop 与 Insets 契约
- Android 17 默认强制 Edge-to-Edge；根 `Scaffold` 仅承载 `MiuixPopupHost()`，内部列表页面必须全屏铺展以供 `GlassTopAppBar(progressiveBlur = true)`、`GlassNavigationBar`、`GlassNavigationRail` 与悬浮 `MiniPlayer` 采样模糊。
- 详情页与子页面禁止手动叠写重复 `.statusBarsPadding()`。
- 所有可滚动主列表统一通过 `contentPadding` 预留 `BottomOverlayInsetDp`（由当前 `WindowInsets.navigationBars`/`displayCutout` 底距与导航/迷你条高度实时计算），禁止在列表尾部手写 `Spacer`。

### 5.4 四态容器与无障碍
- 异步网络页面统一通过 `AsyncStateContent` 处理 `Loading / Empty / Error(必带 onRetry) / Content`，配合 `Crossfade` 过渡。
- 所有纯图标按钮必须提供来自 `LocalStrings.current` 的 `contentDescription`，禁止硬编码可见文案。
- 破坏性确认（删除歌单、清空历史、退出登录等）统一使用 `GlassDialog` + `GlassDialogButton`；列表项上下文菜单统一使用 `GlassBottomSheet`；行内更多菜单使用 `OverlayIconCascadingDropdownMenu` + `glassSurface(...)`。

---

## 6. 自动化守卫规则（`DesignTokenGuardTest`）

JVM 单元测试 `DesignTokenGuardTest` 在每次构建与 CI 中自动扫描 `app/src/main/java/.../ui/`：
1. 禁止 `ui/` 下任何文件引入 `io.github.takahashirinta.kanesumi` 或 `androidx.compose.material3`。
2. 禁止 `ui/screen/`、`ui/components/`、`ui/player/` 中直接硬编码 `Color(0x...)`（所有颜色定义仅允许出现在 `ui/tokens/` 与 `ui/theme/`）。
3. 禁止 `ui/screen/` 中出现 `Metro*` 遗留组件调用。
4. 校验 `SongDetailScreen.kt` 已被移除且无死路由残留。
