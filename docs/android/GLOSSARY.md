# Ncrust Android 架构与领域术语表（Glossary）

## 1. 产品与多语言术语

| 概念 | 简体中文（`zh-CN`） | 繁體中文（`zh-TW`） | 代码标识符 / 备注 |
|---|---|---|---|
| 用户创建或收藏的曲目集合 | 播放列表 | 播放清單 | `Playlist` / `PlaylistManager`（不写作“歌单”以保持应用内一致；协议字段和用户自建名称保持原样） |
| 当前临时播放序列 | 播放队列 | 播放佇列 | `playbackQueue` / `QueueView` |
| 无限续播模式 | 漫游 / 无限播放 | 漫遊 / 無限播放 | `QueueModes.INFINITY`（私人 FM 或相似歌曲尾插） |
| 私人电台 | 私人 FM | 私人 FM | `startFm` / `isFmMode` |
| 睡眠定时 | 睡眠定时器 | 睡眠定時器 | `SleepTimer`（以 `selectedMinutes: StateFlow<Int>` 广播） |

---

## 2. UI 与 Design Token 术语

| 术语 | 定义 |
|---|---|
| **Miuix + Glass 原生优先** | 通用基础控件直接调用 `top.yukonga.miuix.kmp`（`miuix-ui` / `miuix-glass` / `miuix-blur` / `miuix-preference` / `miuix-icons-symbol`），不额外编写无业务价值的透传基础组件。 |
| **Layered Backdrop Topology（分层采样拓扑）** | 参考 Melox 将 `LayerBackdrop` 严格划分为 `pageBackdrop`、`rootOverlayBackdrop` 与页面局部 `contentBackdrop`，保证各层玻璃组件正确模糊底层且不产生采样自循环。 |
| **Design Token（`ui/tokens/`）** | 应用视觉与布局参数的单一真相源，包含色彩语义、排版扩展、间距、圆角、尺寸、透明度、动效时长与 Z-Index 层级。 |
| **业务组件收敛（`ui/components/`）** | 仅承载音乐业务域定制组件（Backdrop 上下文、封面、歌曲/专辑/歌手/播放列表行、歌词面板、详情脚手架、四态容器、业务弹窗与歌单编辑组件），内部基于 Miuix + Glass 拼装。 |
| **悬浮玻璃迷你播放器（Floating Glass Mini Player）** | 窄屏位于 `GlassNavigationBar` 上方留白 `8.dp` 的悬浮液态玻璃卡片（高 `60.dp`、外圆角 `20.dp`、同心内封面圆角 `10.dp`），作为 `PlayerCard` 在 `progress = 0f` 时的折叠态视觉呈现。 |
| **三层独立图形架构** | 主内容页 / 播放器覆盖层 / 导航栏相互独立组合的架构，确保垂直拖拽展开播放器时无手势冲突、无底层重组。 |
| **GPU 零重组（Zero-Recomposition）** | 动画进度（`progress` / `lyricAnimProgress` / `queueSlideProgress` / 拖拽偏移）仅在 `graphicsLayer` 或 `Canvas` 绘制阶段读取，不触发每帧 Compose 重组。 |
| **HeightClass** | 依据内容区高度划分的三档播放器自适应等级：`Regular`（≥720dp）、`Compact`（≥560dp）、`Tiny`（<560dp），驱动封面缩放、控制区紧凑化与歌词字号切换。 |
| **BottomOverlayInsetDp** | 为底部导航栏与悬浮迷你播放器预留的列表底部 `contentPadding`，替代列表尾部手写 `Spacer`。 |
| **AsyncStateContent** | 统一的异步页面四态容器，规范 `Loading / Empty / Error(含 Retry) / Content` 的切换与过渡动画。 |
| **Tabular Numerals（`tnum`）** | OpenType 等宽数字特性，用于播放时长、倒计时与序号文本，防止数值刷新导致水平抖动。 |

---

## 3. 核心业务与状态不变量

| 术语 / 机制 | 不变量与约束 |
|---|---|
| **会话纪元（`RetrofitClient.sessionEpoch()`）** | 仅在显式登录/登出（`updateCookie`）时递增；响应 `Set-Cookie` 轮换 `MUSIC_U` 不递增纪元。判断账号是否切换必须比对 `sessionEpoch()`，严禁比对完整 Cookie 字符串（防止 Issue #45 误判）。 |
| **队列当前项不变量** | `playbackQueue[currentQueueIndex]` 必须始终指向当前正在播放的歌曲；任何去重或重排操作都必须先记录当前曲目 ID，变更后再重新定位索引，并经 `PlaybackStateManager.saveSession(...)` 原子持久化。 |
| **按需外推（On-Demand Extrapolation）** | `LyricsPanel` 基于 2Hz 进度采样锚点，仅计算并休眠到下一行歌词时间戳触发更新，避免 `withFrameNanos` 60fps 持续空转。 |
| **R8 + Gson 显式类型约束** | 持久化泛型集合必须通过匿名 `TypeToken` 或 `-keep` 规则保留泛型签名，会话落盘使用显式键名信封，避免 R8 裁剪后反序列化退化为 `LinkedTreeMap`。 |
| **写后回读确认（Read-Back Verification）** | 喜欢（`xeapi`）与播放列表写操作在未知结果下只回读确认、绝不自动重放，避免重复提交破坏云端数据。 |
