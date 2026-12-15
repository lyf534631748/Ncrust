# ADR-003：播放器 GPU 零重组保留与纯 Compose 自研歌词面板

## 状态
已采纳

## 背景
1. Ncrust 的全屏播放器依赖 `MainScreen` → `PlayerCardOverlay` → `PlayerCard` 三层图形结构，通过单一 `progress: Animatable<Float>` 在 `graphicsLayer` 内驱动展开、收起、封面缩放与透明度变化，确保手势拖拽期间 60/120fps 零重组。
2. 歌词展示此前直接委托给 Kanesumi 的 `MetroLyricsPanel`。移除 Kanesumi 后，Miuix 并不提供音乐歌词专用组件，需要自主承接且不得引入性能退化。

## 决策
1. **严守播放器零重组架构**：
   - 将迷你播放器视觉重构为悬浮液态玻璃卡片（`12.dp` 左右边距、高 `60.dp`、外圆角 `20.dp`、内边距 `10.dp` 配 `10.dp` 同心封面圆角、采样 `LocalPageBackdrop` 的 `GlassNavigationBarDefaults` 材质，窄屏位于 `GlassNavigationBar` 上方 `8.dp`），折叠态胶囊外透明不遮挡底栏；展开过程中在 `graphicsLayer` 内将封面圆角平滑过渡至全屏 `16.dp`。
   - **不改变**核心动画驱动机制：`progress`、`lyricAnimProgress`、`queueSlideProgress`、`railState.progress` 与拖拽偏移量全部仅在 `.layout` / `graphicsLayer` / `Canvas` 阶段消费；折叠态继续保持子面板挂载并冻结隐藏态位置流；高频 `StateFlow` 仅在叶子 Composable 收集；继续保留 `HeightClass`（Regular / Compact / Tiny）三档自适应。
2. **在 `ui/components/LyricsPanel.kt` 自研纯 Compose 双语歌词面板**：
   - 保持左对齐大字 + 双语译文排版，字号与行高读取 `NcrustTypographyTokens` 随 `HeightClass` 三档切换。
   - 保留 `LyricsView` 的按需外推策略（仅在跨行时间戳唤醒，避免每帧 `withFrameNanos` 空转）。
   - 实现黄金分割位平滑滚动居中、用户手滑后 5 秒暂停自动定位、点击歌词行即时 `seek` 与上下边缘主题色渐变淡出。
   - 歌词高亮与过渡采用 `graphicsLayer` 透明度/微缩放及 Miuix 语义文字色，同时适配浅色与深色主题。

## 权衡与影响
- **正面影响**：在全面切换至 Miuix 现代视觉的同时，完整守住原项目最核心的流畅度与低功耗优势；歌词面板完全脱离外部私有库，后续可自由演进。
- **风险与缓解**：自研 `LyricsPanel` 需特别注意 `LazyColumn` 首帧定位闪烁、切歌重置滚动位置、以及手滑暂停与点击跳转的优先级竞争；在实现中通过显式 `forcedScrollTrigger` 与用户拖拽状态机隔离，避免相互打架。
