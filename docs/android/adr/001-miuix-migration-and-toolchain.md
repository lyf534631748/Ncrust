# ADR-001：采用 compose-miuix-ui/miuix 并升级 Android 工具链至 SDK 33–37.2

## 状态
已采纳

## 背景
Ncrust Android 端此前依赖本地平级目录组合构建 `../Kanesumi-sec-a` 提供直角风格 UI 组件，存在三个结构性问题：
1. **构建强耦合**：单独克隆本仓库无法构建，CI 也需要额外维护外部未发布仓库。
2. **视觉与交互体验割裂**：手写直角风格与现代 Android 手感差距较大，设置页、弹窗、抽屉、搜索栏缺少统一精良的交互细节。
3. **工具链滞后**：当前 AGP `8.5.0` + Kotlin `1.9.24` + Compose Compiler `1.5.14` 无法消费最新 Compose 生态组件，也无法直接面向 Android 17.1（API 37.1）编译。

## 决策
1. **引入 `compose-miuix-ui/miuix:0.9.5-rc06`**（Maven Central 坐标：`miuix-ui`、`miuix-glass`、`miuix-blur`、`miuix-preference`、`miuix-icons-symbol`），彻底移除 `settings.gradle.kts` 中的 `includeBuild("../Kanesumi-sec-a")` 及全部 `kanesumi-*` 依赖。
2. **工具链同步升级**至与 Miuix 主线对齐的组合：
   - Gradle Wrapper `9.9.4`
   - Android Gradle Plugin `9.5.3`
   - Kotlin `2.5.0` + `org.jetbrains.kotlin.plugin.compose`
3. **SDK 配置更新**：
   - `minSdk = 33`（Android 13+）
   - `compileSdk` 采用 AGP 9.x `release(37) { minorApiLevel = 2 }`（Android 17.2，满足 Miuix `0.9.5-rc06` AAR metadata 的 `minCompileSdk=37.2` 约束）
   - `targetSdk = 37`
   - 同步清理 `app/` 内所有仅面向 API < 33 的过时兼容分支。
4. **主题策略**：采用 Miuix 原生浅/深底色，保留 6 套主题色预设 × 3 种主题模式（跟随系统 / 深色 / 浅色），不开启 Monet 动态取色；「素白」在浅色模式下自动反转为 `#1C1C1E`。
5. **图标策略**：通用导航与操作图标优先使用 `miuix-icons-symbol`，音乐专属图标由 `material-icons-extended` 补齐，仍禁止引入 `androidx.compose.material3`。

## 权衡与影响
- **正面影响**：消除本地 sibling 仓库依赖，CI 与本地构建完全自包含；获得成熟的 Miuix 卡片、设置项、悬浮导航、抽屉与弹窗体验；清理历史版本分支降低维护负担。
- **代价与缓解**：
  - Miuix `0.9.5-rc06` 处于 RC 阶段且依赖 AGP 9.5 / Kotlin 2.5：升级后通过全量 JVM 单测、Lint、androidTest 编译、`:benchmark` 编译与 GitHub Actions Debug+Release 打包验证兼容性。
  - 放弃 Android 7–12（API 24–32）设备支持：符合当前目标运行环境（Android 13+ 至 Android 17.1），换取更干净的权限/通知/签名读取与 Edge-to-Edge 实现。
  - 原 Kanesumi 提供的 `MetroLyricsPanel` 需独立重写：见 ADR-003。
