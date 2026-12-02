package cz.keslicer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class ThemeMode(val label: String) { System("Podle systému"), Light("Světlý"), Dark("Tmavý") }

class Palette(
    val bg: Color, val surface: Color, val surface2: Color, val border: Color, val viewport: Color,
    val text: Color, val textDim: Color, val muted: Color,
    val accentText: Color, val accentSoft: Color, val ok: Color, val danger: Color,
)

private val DarkPalette = Palette(
    bg = Color(0xFF0F1216), surface = Color(0xFF171B21), surface2 = Color(0xFF20262E),
    border = Color(0xFF2A313B), viewport = Color(0xFF12161B),
    text = Color(0xFFE8ECF1), textDim = Color(0xFFC9D1DB), muted = Color(0xFF9AA4B2),
    accentText = Color(0xFFF5A524), accentSoft = Color(0xFF1A1710),
    ok = Color(0xFF4ADE80), danger = Color(0xFFF87171),
)

private val LightPalette = Palette(
    bg = Color(0xFFF4F5F7), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFE9ECF0),
    border = Color(0xFFD6DBE2), viewport = Color(0xFFE3E7EC),
    text = Color(0xFF14181D), textDim = Color(0xFF374151), muted = Color(0xFF5B6675),
    accentText = Color(0xFF9A5800), accentSoft = Color(0xFFFFF4E0),
    ok = Color(0xFF1E7E34), danger = Color(0xFFC62828),
)

/** Current theme; read by C's colors, so changing it recomposes the whole UI. */
object ThemeState {
    var dark by mutableStateOf(true)
}

/** App colors. Accent fills (buttons, chips) are the same in both themes; text in accent uses AccentText. */
object C {
    private val p get() = if (ThemeState.dark) DarkPalette else LightPalette
    val Bg get() = p.bg
    val Surface get() = p.surface
    val Surface2 get() = p.surface2
    val Border get() = p.border
    val Viewport get() = p.viewport
    val Text get() = p.text
    val TextDim get() = p.textDim
    val Muted get() = p.muted
    val Accent = Color(0xFFF5A524)
    val AccentText get() = p.accentText
    val OnAccent = Color(0xFF14110A)
    val AccentSoft get() = p.accentSoft
    val Ok get() = p.ok
    val Danger get() = p.danger
}

private val typography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun KETheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    ThemeState.dark = dark
    val scheme = if (dark) darkColorScheme(
        primary = C.Accent, onPrimary = C.OnAccent, secondary = C.Accent,
        background = C.Bg, onBackground = C.Text, surface = C.Surface, onSurface = C.Text,
        surfaceVariant = C.Surface2, onSurfaceVariant = C.TextDim, outline = C.Border, error = C.Danger,
    ) else lightColorScheme(
        primary = C.Accent, onPrimary = C.OnAccent, secondary = C.Accent,
        background = C.Bg, onBackground = C.Text, surface = C.Surface, onSurface = C.Text,
        surfaceVariant = C.Surface2, onSurfaceVariant = C.TextDim, outline = C.Border, error = C.Danger,
    )
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
