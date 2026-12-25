package ai.faresblur.ui

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ai.faresblur.FaresBlurApplication
import ai.faresblur.R
import ai.faresblur.settings.AppLanguage
import ai.faresblur.settings.Appearance
import ai.faresblur.settings.localized

internal enum class Page(val title: Int, val glyph: Glyph) {
    SHIELD(R.string.nav_shield, Glyph.SHIELD),
    BLUR(R.string.nav_blur, Glyph.SCREEN),
    SETTINGS(R.string.nav_settings, Glyph.SETTINGS),
    ABOUT(R.string.nav_about, Glyph.INFO);

    val isTab: Boolean get() = this != ABOUT
}

@Composable
internal fun FaresBlurRoot(
    activity: Activity,
    onRequestVpn: () -> Unit,
    onRequestScreenCapture: () -> Unit,
) {
    val application = activity.application as FaresBlurApplication
    val config by application.settings.state.collectAsStateWithLifecycle()
    val shieldStore = remember(activity) { application.shield }
    val base = LocalConfiguration.current
    val context = remember(config.language, base, activity) { activity.localized(config.language, base) }
    val dark = when (config.appearance) {
        Appearance.DARK -> true
        Appearance.LIGHT -> false
        Appearance.SYSTEM -> isSystemInDarkTheme()
    }
    SideEffect {
        val window = activity.window
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
    }

    var pageName by rememberSaveable { mutableStateOf(Page.SHIELD.name) }
    val page = Page.valueOf(pageName)

    CompositionLocalProvider(
        LocalContext provides context,
        LocalConfiguration provides context.resources.configuration,
        LocalLayoutDirection provides
            if (config.language == AppLanguage.ARABIC) LayoutDirection.Rtl else LayoutDirection.Ltr,
    ) {
        BlurTheme(dark = dark, fontFamily = config.font.composeFamily()) {
            Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    Header(page, onBack = { pageName = Page.SETTINGS.name })
                    Box(Modifier.weight(1f)) {
                        when (page) {
                            Page.SHIELD -> ShieldScreen(
                                activity = activity,
                                store = shieldStore,
                                onRequestVpn = onRequestVpn,
                                onRequestScreenCapture = onRequestScreenCapture,
                                navigate = { target -> pageName = target.name },
                            )
                            Page.BLUR -> BlurScreen(
                                activity = activity,
                                store = shieldStore,
                                onRequestScreenCapture = onRequestScreenCapture,
                                navigate = { target -> pageName = target.name },
                            )
                            Page.SETTINGS -> SettingsScreen(
                                config = config,
                                update = application.settings::update,
                                navigate = { target -> pageName = target.name },
                            )
                            Page.ABOUT -> AboutScreen()
                        }
                    }
                    if (page.isTab) Navigation(page) { target -> pageName = target.name }
                }
            }
        }
    }
}

@Composable
private fun Header(page: Page, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(min = 66.dp).padding(start = 20.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (page.isTab) {
                TileIcon(Glyph.SHIELD, boxSize = 38.dp)
            } else {
                IconButton(onClick = onBack) { Mark(Glyph.BACK, description = stringResource(R.string.back)) }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    stringResource(R.string.app_name),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.sp,
                )
                Kicker(stringResource(R.string.brand_caption), MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Navigation(selected: Page, navigate: (Page) -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 14.dp, vertical = 7.dp),
            shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, LocalBlurColors.current.line),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(5.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Page.entries.filter { it.isTab }.forEach { target ->
                    val active = target == selected
                    val foreground = if (active) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant
                    val shape = RoundedCornerShape(18.dp)
                    Column(
                        Modifier.weight(1f).heightIn(min = 52.dp).clip(shape)
                            .background(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                            .selectable(selected = active, role = Role.Tab, onClick = { navigate(target) })
                            .padding(horizontal = 3.dp, vertical = 5.dp)
                            .testTag("nav_${target.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Mark(target.glyph, Modifier.size(19.dp), tint = foreground)
                        Text(
                            stringResource(target.title),
                            color = foreground,
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
