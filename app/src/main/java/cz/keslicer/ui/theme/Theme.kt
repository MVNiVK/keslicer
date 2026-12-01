package cz.keslicer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object C {
    val Bg = Color(0xFF0F1216)
    val Surface = Color(0xFF171B21)
    val Surface2 = Color(0xFF20262E)
    val Border = Color(0xFF2A313B)
    val Viewport = Color(0xFF12161B)
    val Text = Color(0xFFE8ECF1)
    val TextDim = Color(0xFFC9D1DB)
    val Muted = Color(0xFF9AA4B2)
    val Accent = Color(0xFFF5A524)
    val OnAccent = Color(0xFF14110A)
    val AccentSoft = Color(0xFF1A1710)
    val Ok = Color(0xFF4ADE80)
    val Danger = Color(0xFFF87171)
}

private val scheme = darkColorScheme(
    primary = C.Accent,
    onPrimary = C.OnAccent,
    secondary = C.Accent,
    background = C.Bg,
    onBackground = C.Text,
    surface = C.Surface,
    onSurface = C.Text,
    surfaceVariant = C.Surface2,
    onSurfaceVariant = C.TextDim,
    outline = C.Border,
    error = C.Danger,
)

private val typography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
)

@Composable
fun KETheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
