package com.quiver.app.ui.onboarding

import android.Manifest
import androidx.compose.runtime.ReadOnlyComposable
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.quiver.app.R
import com.quiver.app.ai.AiModel
import com.quiver.app.ui.components.Aurora
import com.quiver.app.ui.theme.Accents
import com.quiver.app.ui.theme.AppKey
import com.quiver.app.ui.theme.Display
import com.quiver.app.ui.theme.titleRes
import com.quiver.app.ui.theme.Quiver

// The brand colours follow the theme: Glass keeps purple→cyan, flat themes use their accent.
private val AiA: Color @Composable @ReadOnlyComposable get() = Accents.Hub.a
private val AiB: Color @Composable @ReadOnlyComposable get() = Accents.Hub.b
private val AiOn: Color @Composable @ReadOnlyComposable get() = Accents.Hub.on

/**
 * First-run flow: what Quiver is → why it needs notifications (asked HERE, with
 * context, instead of ambushing from onCreate) → the AI model offer. Finishing
 * with [onFinish]`(openAi = true)` drops the user into the AI panel's installer.
 */
@Composable
fun OnboardingOverlay(onFinish: (openAi: Boolean) -> Unit) {
    val colors = Quiver.colors
    val context = LocalContext.current
    var page by remember { mutableIntStateOf(0) }

    // Intro → one page per mini-app that needs something (each permission is asked
    // right there, with its reason) → the AI offer. Nothing else asks for permissions.
    // Only what still needs the user's consent (already-granted and not-applicable ones stay out), and
    // apps with nothing to ask get no page. Fixed at start so a row ticks over instead of vanishing.
    val toAsk = remember { PermApps.map { missingFor(context, it) }.filter { it.isNotEmpty() } }
    val apps = remember { PermApps.filter { missingFor(context, it).isNotEmpty() } }
    val last = apps.size + 1

    Box(Modifier.fillMaxSize().background(colors.bg)) {
        Aurora(Accents.Hub)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (page < last) {
                    Text(
                        stringResource(R.string.onboarding_skip), color = colors.dim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(100.dp))
                            .clickable { onFinish(false) }.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))

            AnimatedContent(page, label = "onboarding") { p ->
                when {
                    p == 0 -> Page(
                        icon = null,
                        title = stringResource(R.string.onboarding_p1_title),
                        body = stringResource(R.string.onboarding_p1_body),
                    )
                    p < last -> {
                        val app = apps[p - 1]
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Page(
                                icon = null,
                                title = stringResource(app.titleRes),
                                body = stringResource(permBlurb(app)),
                            )
                            Spacer(Modifier.height(18.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                toAsk[p - 1].forEach { PermRow(it) }
                            }
                        }
                    }
                    else -> Page(
                        icon = Icons.Filled.AutoAwesome,
                        title = stringResource(R.string.onboarding_p3_title),
                        body = if (AiModel.canDownload) stringResource(R.string.onboarding_p3_body, AiModel.DISPLAY_NAME, AiModel.SIZE_LABEL)
                        else stringResource(R.string.onboarding_p3_body_nano),
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // page dots
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                repeat(last + 1) { i ->
                    Box(
                        Modifier.size(if (i == page) 22.dp else 7.dp, 7.dp)
                            .clip(RoundedCornerShape(100.dp))
                            .background(if (i == page) AiA else colors.border2),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))

            if (page < last) {
                PrimaryButton(stringResource(R.string.onboarding_continue)) { page++ }
            } else if (AiModel.canDownload) {
                PrimaryButton(stringResource(R.string.onboarding_install_ai)) { onFinish(true) }
                GhostButton(stringResource(R.string.onboarding_maybe_later)) { onFinish(false) }
            } else {
                PrimaryButton(stringResource(R.string.onboarding_get_started)) { onFinish(false) }
            }
        }
    }
}

fun permBlurb(app: AppKey): Int = when (app) {
    AppKey.Calendar -> R.string.perm_page_calendar
    AppKey.Move -> R.string.perm_page_move
    AppKey.Screenshots -> R.string.perm_page_screenshots
    AppKey.Expenses -> R.string.perm_page_expenses
    AppKey.Focus -> R.string.perm_page_focus
    else -> R.string.perm_page_currency
}

@Composable
private fun Page(icon: ImageVector?, title: String, body: String) {
    val colors = Quiver.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(84.dp).clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(AiA, AiB))),
            contentAlignment = Alignment.Center,
        ) {
            if (icon == null) {
                Text("Q", color = AiOn, fontWeight = FontWeight.Bold, fontSize = 34.sp, fontFamily = Display)
            } else {
                Icon(icon, null, Modifier.size(40.dp), tint = AiOn)
            }
        }
        Spacer(Modifier.height(26.dp))
        Text(
            title, fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = Display,
            color = colors.text, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            body, fontSize = 14.5.sp, color = colors.dim, lineHeight = 21.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}

@Composable
private fun PrimaryButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(AiA, AiB)))
            .clickable(onClick = onClick).padding(vertical = 15.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Quiver.accent.on, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun GhostButton(label: String, onClick: () -> Unit) {
    val colors = Quiver.colors
    Spacer(Modifier.height(10.dp))
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .border(1.dp, colors.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = colors.dim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
}
