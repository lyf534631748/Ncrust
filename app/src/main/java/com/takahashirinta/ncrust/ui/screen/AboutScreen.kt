package com.takahashirinta.ncrust.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.takahashirinta.ncrust.BuildConfig
import com.takahashirinta.ncrust.R
import com.takahashirinta.ncrust.ui.ResponsiveContent
import com.takahashirinta.ncrust.ui.components.TopScrimIconButton
import com.takahashirinta.ncrust.ui.components.optionalLayerBackdrop
import com.takahashirinta.ncrust.ui.components.rememberManualUpdateCheck
import com.takahashirinta.ncrust.ui.components.rememberSurfaceLayerBackdrop
import com.takahashirinta.ncrust.ui.i18n.LocalStrings
import com.takahashirinta.ncrust.ui.motion.LocalMotion
import com.takahashirinta.ncrust.ui.motion.MotionTransition
import com.takahashirinta.ncrust.ui.tokens.NcrustRadius
import com.takahashirinta.ncrust.ui.tokens.NcrustSpacing
import com.takahashirinta.ncrust.update.UpdateService
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

// 版本号动态读取 BuildConfig.VERSION_NAME（对应 build.gradle.kts 的 versionName），
// 避免发版时忘记同步。
private val VERSION = "v${BuildConfig.VERSION_NAME}"
private const val FORK_MAINTAINER = "lyf534631748"
private const val FORK_REPOSITORY = "github.com/$FORK_MAINTAINER/Ncrust"
private const val UPSTREAM_REPOSITORY = "GuitaristRin/Ncrust"

@Composable
fun AboutScreen(onBack: () -> Unit, onOpenUpdate: () -> Unit = {}) {
    val s = LocalStrings.current
    val colors = MiuixTheme.colorScheme
    val accent = colors.primary
    val manualUpdateCheck = rememberManualUpdateCheck(onFound = onOpenUpdate)
    val updateState = UpdateService.state.collectAsState().value
    val contentBackdrop = rememberSurfaceLayerBackdrop()

    BackHandler { onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
    ) {
        ResponsiveContent(
            maxWidth = 720.dp,
            modifier = Modifier
                .fillMaxSize()
                .optionalLayerBackdrop(contentBackdrop),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = NcrustSpacing.PageHorizontal)
                    .padding(top = 72.dp, bottom = NcrustSpacing.Xxl),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CascadeBlock(delayMillis = 0) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher),
                            contentDescription = "Ncrust",
                            modifier = Modifier
                                .size(80.dp)
                                .clip(RoundedCornerShape(NcrustRadius.Card)),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.height(NcrustSpacing.Lg))
                        Text(
                            text = "Ncrust",
                            color = accent,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = VERSION,
                            color = accent,
                            style = MiuixTheme.textStyles.body2,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = s.aboutAppSubtitle,
                            color = colors.onSurfaceVariantSummary,
                            style = MiuixTheme.textStyles.footnote1,
                        )
                        Spacer(Modifier.height(NcrustSpacing.Xxl))
                    }
                }

                CascadeBlock(delayMillis = 40) {
                    AboutCardSection(title = s.aboutSectionProject) {
                        AboutRow(s.aboutVersion, VERSION)
                        HorizontalDivider(color = colors.dividerLine)
                        AboutActionRow(
                            label = s.updateCheckNow,
                            value = if (updateState.checking) s.updateChecking else "",
                            enabled = !updateState.checking,
                            onClick = manualUpdateCheck
                        )
                        HorizontalDivider(color = colors.dividerLine)
                        AboutLinkRow(s.aboutDeveloper, "@$FORK_MAINTAINER", "https://github.com/$FORK_MAINTAINER")
                        HorizontalDivider(color = colors.dividerLine)
                        AboutRow(s.aboutLicense, "MIT")
                        HorizontalDivider(color = colors.dividerLine)
                        AboutLinkRow(s.aboutRepository, FORK_REPOSITORY, "https://$FORK_REPOSITORY")
                    }
                }

                Spacer(Modifier.height(NcrustSpacing.Md))

                CascadeBlock(delayMillis = 80) {
                    AboutCardSection(title = s.aboutSectionTechStack) {
                        AboutRow(s.aboutLangLabel, "Kotlin")
                        HorizontalDivider(color = colors.dividerLine)
                        AboutRow(s.aboutUIFrameworkLabel, "Jetpack Compose")
                        HorizontalDivider(color = colors.dividerLine)
                        AboutRow(s.aboutDesignSystemLabel, "Miuix Glass")
                        HorizontalDivider(color = colors.dividerLine)
                        AboutRow(s.aboutAudioEngineLabel, "Media3 ExoPlayer")
                        HorizontalDivider(color = colors.dividerLine)
                        AboutRow(s.aboutNetworkLabel, "Retrofit + OkHttp")
                        HorizontalDivider(color = colors.dividerLine)
                        AboutRow(s.aboutImageLabel, "Coil")
                    }
                }

                Spacer(Modifier.height(NcrustSpacing.Md))

                CascadeBlock(delayMillis = 120) {
                    AboutCardSection(title = s.aboutSectionCredits) {
                        AboutLinkRow(UPSTREAM_REPOSITORY, "Takahashi_Rinta", "https://github.com/$UPSTREAM_REPOSITORY")
                        HorizontalDivider(color = colors.dividerLine)
                        AboutRow(s.aboutCreditCli, "Suxiaoqinx/Netease_url (MIT)")
                        HorizontalDivider(color = colors.dividerLine)
                        AboutRow(s.aboutCreditAnim, "SaltPlayerSource")
                        HorizontalDivider(color = colors.dividerLine)
                        AboutRow(s.aboutCreditDesign, "Miuix / Melox / Apple Music")
                    }
                }
            }
        }

        TopScrimIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = s.back,
            onClick = onBack,
            backdrop = contentBackdrop,
        )
    }
}

@Composable
private fun AboutCardSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SmallTitle(
            text = title,
            insideMargin = PaddingValues(horizontal = NcrustSpacing.Xs, vertical = NcrustSpacing.Sm),
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = NcrustRadius.Card,
            insideMargin = PaddingValues(horizontal = NcrustSpacing.Lg, vertical = NcrustSpacing.Xs),
        ) {
            content()
        }
    }
}

@Composable
private fun CascadeBlock(delayMillis: Int, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 8.dp.roundToPx() }
    val motion = LocalMotion.current
    val visibleState = remember {
        MutableTransitionState(false).apply { targetState = true }
    }
    AnimatedVisibility(
        visibleState = visibleState,
        enter = fadeIn(
            animationSpec = motion.tween(MotionTransition.AboutSectionEnter, delayMillis = delayMillis),
        ) + slideInVertically(
            animationSpec = motion.tween(MotionTransition.AboutSectionEnter, delayMillis = delayMillis),
            initialOffsetY = { slideOffsetPx }
        )
    ) { content() }
}

@Composable
private fun AboutRow(label: String, value: String) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = colors.onSurface,
            style = MiuixTheme.textStyles.body2,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.5f)
        )
    }
}

@Composable
private fun AboutLinkRow(label: String, value: String, url: String) {
    val uriHandler = LocalUriHandler.current
    AboutActionRow(label, value) {
        try {
            uriHandler.openUri(url)
        } catch (_: IllegalArgumentException) {
            // 没有能处理此链接的应用时保留当前页面。
        }
    }
}

@Composable
private fun AboutActionRow(
    label: String,
    value: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(color = Color.Transparent, disabledColor = Color.Transparent),
        insideMargin = PaddingValues(vertical = 10.dp),
    ) {
        Text(
            text = label,
            color = if (enabled) colors.primary else colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = colors.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.5f)
        )
    }
}
