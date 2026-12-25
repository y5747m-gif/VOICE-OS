package ai.voiceos.ui

import android.graphics.Typeface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ai.voiceos.settings.AppFont

internal data class VoiceColors(
    val dark: Boolean,
    val panel: Color,
    val line: Color,
    val stageTop: Color,
    val stageBottom: Color,
    val ice: Color,
    val green: Color,
    val amber: Color,
)

private val night = darkColorScheme(
    primary = Color(0xFF93C5FD), onPrimary = Color(0xFF0A1E3C),
    primaryContainer = Color(0xFF142A4D), onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF94CBFF), onSecondary = Color(0xFF0A2746),
    tertiary = Color(0xFF7DD3FC), onTertiary = Color(0xFF082F49),
    background = Color(0xFF030712), onBackground = Color(0xFFEAF3FF),
    surface = Color(0xFF0A1220), onSurface = Color(0xFFEAF3FF),
    surfaceVariant = Color(0xFF12263F), onSurfaceVariant = Color(0xFF9DB4D4),
    outline = Color(0xFF3D5A80), outlineVariant = Color(0xFF1E344D),
    error = Color(0xFFFFA9B8), onError = Color(0xFF4D0E1D),
    errorContainer = Color(0xFF391724), onErrorContainer = Color(0xFFFFD9E0),
)
private val daylight = lightColorScheme(
    primary = Color(0xFF1D4ED8), onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE), onPrimaryContainer = Color(0xFF172554),
    secondary = Color(0xFF0284C7), onSecondary = Color.White,
    tertiary = Color(0xFF0369A1), onTertiary = Color.White,
    background = Color(0xFFEEF4FE), onBackground = Color(0xFF020617),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF020617),
    surfaceVariant = Color(0xFFDBEAFE), onSurfaceVariant = Color(0xFF3D5170),
    outline = Color(0xFF64748B), outlineVariant = Color(0xFFB9CCE8),
    error = Color(0xFFA62547), onError = Color.White,
    errorContainer = Color(0xFFFFE0E7), onErrorContainer = Color(0xFF65132A),
)
private val nightInk = VoiceColors(true, Color(0xFF0A1526), Color(0xFF1E3A5F), Color(0xFF0B1E3C), Color(0xFF020617),
    Color(0xFF9AE6FF), Color(0xFF91EAC2), Color(0xFFFFCD91))
private val dayInk = VoiceColors(false, Color(0xFFF8FBFF), Color(0xFFC3D4EE), Color(0xFFBFDBFE), Color(0xFFEFF6FF),
    Color(0xFF165C81), Color(0xFF1F7058), Color(0xFF7D4C0D))
internal val LocalVoiceColors = staticCompositionLocalOf { nightInk }

private val voiceTypography = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 44.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.75).sp),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
)

internal fun AppFont.composeFamily(): FontFamily =
    FontFamily(Typeface.create(familyName, Typeface.NORMAL))

private fun typographyWith(family: FontFamily): Typography {
    val base = voiceTypography
    return Typography(
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
    )
}

@Composable
internal fun VoiceTheme(dark: Boolean, fontFamily: FontFamily = FontFamily.Default, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalVoiceColors provides if (dark) nightInk else dayInk) {
        MaterialTheme(
            colorScheme = if (dark) night else daylight,
            typography = typographyWith(fontFamily),
            content = content,
        )
    }
}
