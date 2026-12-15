# ADR-002：Design Token 单一真相源与业务组件收敛治理

## 状态
已采纳

## 背景
此前 Android 端 UI 存在多处样式漂移与组件分散问题：
- 页面内散落大量硬编码 `Color(0x...)`、随意透明度 `.copy(alpha = ...)` 与不一致的内边距/字号/圆角。
- 可复用组件分散在 `ui/components/`、`ui/screen/`（如 `AlbumSearchItem`）、`ui/theme/`（如 `ThemeColorSelector`、`MarkdownText`）以及各页面私有函数内，导致同类列表项和弹窗在不同页面行为不一致。
- 若为每一个 Miuix 基础组件再手写透传包装类，又会制造冗余抽象层并削弱 Miuix 原生升级红利。

## 决策
1. **规范优先级**：优先遵循 **Miuix 原生规范**（色彩角色、`TextStyles`、组件 `*Defaults` 圆角与内边距）；Miuix 未定义的规则（48dp 触控热区、等宽数字 `tnum`、四态容器、Edge-to-Edge Insets 契约、无障碍文案）以 **Google Android (Material 3)** 补齐。
2. **禁止无意义基础封装**：`Scaffold`、`GlassTopAppBar`、`GlassNavigationBar`、`GlassNavigationRail`、`Card` / `GlassCard`、`Button`、`TextField` / `GlassTextField`、`GlassSegmentedTabRow`、`SmallTitle`、`GlassDialog`、`GlassBottomSheet`、`OverlayIconCascadingDropdownMenu` 与 `miuix-preference`（含 `GlassDropdownPreference`）控件均在业务代码中直接调用，仅在 `ui/components/NcrustBackdrop.kt` 提供三层 `LayerBackdrop` / `GlassNavigationRailState` 的组合局部透传。
3. **Design Token 单一真相源（`ui/tokens/`）**：收口业务语义色、透明度阶梯、排版扩展（`tnum`、歌词三档）、4dp 间距网格、圆角层级、封面/图标/热区尺寸、动效时长与 Z-Index 层级。
4. **业务组件收敛（`ui/components/`）**：所有音乐业务定制组件统一归口至 `ui/components/`，迁入原散落在 `ui/screen/` 与 `ui/theme/` 的复用组件，同时删除不可达的 `SongDetailScreen`。
5. **自动化门禁（`DesignTokenGuardTest`）**：在 JVM 单测中增加静态源码守卫，阻止页面与组件回流硬编码 `Color(0x...)`、`kanesumi` 或 `material3` 依赖。

## 权衡与影响
- **正面影响**：全应用视觉比例、交互反馈与无障碍基线高度一致；代码层级扁平，无“二次封装地狱”；静态单测确保规范不会随后续迭代退化。
- **约束**：新增业务颜色或通用尺寸必须先登记在 `ui/tokens/`，禁止在页面临时硬编码。
