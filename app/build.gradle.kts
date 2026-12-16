import java.util.Properties
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) load(keystorePropsFile.inputStream())
}
val hasReleaseSigning = keystorePropsFile.exists() &&
    keystoreProps.getProperty("storeFile")?.let { file(it).exists() } == true

android {
    namespace = "com.takahashirinta.ncrust"
    buildToolsVersion = "37.0.0"

    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.takahashirinta.ncrust"
        minSdk = 33
        targetSdk = 37
        versionCode = 23
        versionName = "1.6.10"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                // 未提供正式密钥时回退 debug keystore 签名，保证 CI 产出的 R8 Release 包可直接安装验证。
                signingConfigs.getByName("debug")
            }
        }
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            isDebuggable = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            it.maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
            it.forkEvery = 0

            // 共享夹具直接从工作树读入，不在测试 classpath 中。
            it.inputs.files(fileTree(rootProject.layout.projectDirectory.dir("spec/fixtures")) {
                include("**/*.json")
            }).withPropertyName("sharedFixtures").withPathSensitivity(PathSensitivity.RELATIVE)
        }
    }
    lint {
        // 仅分析主源码，跳过测试源码与生成源码，避免额外起两个 UAST Lint 分析任务
        ignoreTestSources = true
        checkTestSources = false
        checkGeneratedSources = false
        checkDependencies = false
        // CI 与本地均已显式执行 lintDebug，避免 assembleRelease 再重复跑一遍 lintVitalAnalyzeRelease
        checkReleaseBuilds = false
        // 关闭联网查询 Maven 新版本与 TOML 提示类检查，避免网络阻塞与无关噪音
        disable += setOf(
            "GradleDependency",
            "NewerVersionAvailable",
            "AndroidGradlePluginVersion",
            "UseTomlInstead",
        )
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

val verifyAndroidSourcePolicy by tasks.registering(VerifyAndroidSourcePolicy::class) {
    description = "Checks Android source policies without compiling code or running Lint."
    group = "verification"
    appDirectory.set(layout.projectDirectory)
    sources.from(fileTree(layout.projectDirectory) {
        include("src/main/java/**/*.kt", "src/androidTest/java/**/*.kt", "src/main/baseline-prof.txt")
    })
}

tasks.register("checkDebugFast") {
    description = "Runs Android source policy checks and all Debug JVM logic tests; run lintDebug separately for full Android Lint."
    group = "verification"
    dependsOn(verifyAndroidSourcePolicy, "testDebugUnitTest")
}

tasks.named("check") {
    dependsOn(verifyAndroidSourcePolicy)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

dependencies {
    // Glass 首次随 0.9.5 发布；全部 Miuix 模块保持同版，避免与不含 Glass 的 0.9.4 混用。
    val miuixVersion = "0.9.5-rc06"
    val composeUiVersion = "1.13.1"
    val lifecycleVersion = "2.11.1"
    val retrofitVersion = "3.0.0"
    val okhttpVersion = "5.5.1"
    val coilVersion = "3.7.0"
    val media3Version = "1.11.1"
    val cameraVersion = "1.7.0"

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:$lifecycleVersion")
    implementation("androidx.activity:activity-compose:1.13.0")

    // Miuix UI 组件体系（核心组件 + Glass 玻璃质感 + Blur 实时模糊 + 设置偏好 + 通用符号图标）
    implementation("top.yukonga.miuix.kmp:miuix-ui:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-glass:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-blur:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-preference:$miuixVersion")
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol:$miuixVersion")

    // 音乐专属图标补齐（严禁引入 material3）
    implementation("androidx.compose.material:material-icons-extended:1.7.8")

    // Navigation & ViewModel
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycleVersion")

    // Network
    implementation("com.squareup.retrofit2:retrofit:$retrofitVersion")
    implementation("com.squareup.retrofit2:converter-gson:$retrofitVersion")
    implementation("com.squareup.okhttp3:okhttp:$okhttpVersion")
    implementation("com.squareup.okhttp3:logging-interceptor:$okhttpVersion")

    // Image loading
    implementation("io.coil-kt.coil3:coil-compose:$coilVersion")
    implementation("io.coil-kt.coil3:coil-network-okhttp:$coilVersion")

    // Media3 (ExoPlayer + MediaSession)
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")
    implementation("androidx.media3:media3-common:$media3Version")
    implementation("androidx.media:media:1.8.0")
    implementation("androidx.palette:palette-ktx:1.1.0")

    // QR Code (ZXing + CameraX)
    implementation("com.google.zxing:core:3.5.4")
    implementation("androidx.camera:camera-core:$cameraVersion")
    implementation("androidx.camera:camera-camera2:$cameraVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraVersion")
    implementation("androidx.camera:camera-view:$cameraVersion")

    // Profile Installer
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    // 对齐主应用和 androidTest 的 AndroidX Futures，避免 AGP 测试类路径冲突。
    constraints {
        implementation("androidx.concurrent:concurrent-futures:1.3.0")
        implementation("androidx.concurrent:concurrent-futures-ktx:1.3.0")
    }

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("org.json:json:20261213")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:$composeUiVersion")
    debugImplementation("androidx.compose.ui:ui-test-manifest:$composeUiVersion")
}

@DisableCachingByDefault(because = "Cheap source-only verification with no outputs")
abstract class VerifyAndroidSourcePolicy : DefaultTask() {
    @get:Internal
    abstract val appDirectory: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @TaskAction
    fun verify() {
        val app = appDirectory.get().asFile
        val files = sources.files.associateBy { it.relativeTo(app).invariantSeparatorsPath }.toSortedMap()
        val kotlin = files.filterKeys { it.endsWith(".kt") }.mapValues { (_, file) -> file.readText() }
        val main = "src/main/java/"
        val appPackage = "${main}com/takahashirinta/ncrust/"
        val ui = "${appPackage}ui/"
        val screens = "${ui}screen/"
        val designDirs = listOf(screens, "${ui}components/", "${ui}player/")
        val releaseFeed = "${appPackage}update/ReleaseFeed.kt"
        val baseline = "src/main/baseline-prof.txt"
        val legacySdk = Regex("""Build\.VERSION\.SDK_INT\s*[<>=!]+\s*(?:2[0-9]|3[0-2]|Build\.VERSION_CODES\.(?:N|O|P|Q|R|S|S_V2))\b""")
        val deadSymbols = listOf("SongDetailScreen", "SongViewModel", "NavRoutes.song(")
        val forbidden = listOf("io.github.takahashirinta.kanesumi", "androidx.compose.material3")
        val hexColor = Regex("""Color\(0x[0-9A-Fa-f]+\)""")
        val metro = Regex("""\bMetro[A-Z]\w*""")
        val scaffold = Regex("""\bScaffold\s*\(""")
        val violations = buildList {
            if (kotlin.isEmpty()) add("未找到任何 Kotlin 源码文件")
            if (kotlin.keys.none { it.startsWith(screens) }) add("未找到任何二级页面源码文件")
            if (baseline in files) add("过期的 $baseline 不应存在")
            if (kotlin[releaseFeed]?.lineSequence()?.none {
                    it.trim() == "internal const val UPDATE_REPOSITORY = \"lyf534631748/Ncrust\""
                } != false) {
                add("$releaseFeed 必须指向 fork 仓库 lyf534631748/Ncrust")
            }
            for ((path, text) in kotlin) {
                for (token in forbidden) if (token in text) add("$path 引用了禁止依赖 `$token`")
                if (!path.startsWith(main)) continue
                if (legacySdk.containsMatchIn(text)) add("$path 仍含 Android < 33 SDK_INT 分支")
                for (symbol in deadSymbols) if (symbol in text) add("$path 仍引用已清理死代码 `$symbol`")
                if (designDirs.any { path.startsWith(it) }) {
                    if (hexColor.containsMatchIn(text)) add("$path 存在硬编码 Color(0x...)，请改用 MiuixTheme 或 NcrustTokens")
                    if (metro.containsMatchIn(text)) add("$path 存在遗留 Metro* 调用")
                }
                if (path.startsWith(screens) && scaffold.containsMatchIn(text) && "popupHost = {}" !in text) {
                    add("$path 使用了内层 Scaffold 但未传入 `popupHost = {}`")
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(violations.joinToString("\n", prefix = "Android source policy violations:\n"))
        }
    }
}
