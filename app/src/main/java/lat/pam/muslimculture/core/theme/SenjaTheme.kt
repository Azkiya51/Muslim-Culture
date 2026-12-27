package lat.pam.muslimculture.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(
    primary = Color(0xFF173B50), onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEAF1), onPrimaryContainer = Color(0xFF102D40),
    secondary = Color(0xFF78531C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3E5CC), onSecondaryContainer = Color(0xFF49300D),
    tertiary = Color(0xFF235A95), onTertiary = Color.White,
    background = Color(0xFFF4F5F7), onBackground = Color(0xFF122A3B),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF122A3B),
    surfaceVariant = Color(0xFFE8EDF1), onSurfaceVariant = Color(0xFF465B6B),
    surfaceContainer = Color(0xFFEEF1F4), surfaceContainerHigh = Color(0xFFE7EDF1),
    outline = Color(0xFF627786), outlineVariant = Color(0xFFD5DEE5)
)
private val Dark = darkColorScheme(
    primary = Color(0xFFF2D39D), onPrimary = Color(0xFF372606),
    primaryContainer = Color(0xFF26445B), onPrimaryContainer = Color(0xFFF1F5F9),
    secondary = Color(0xFFE2C58F), onSecondary = Color(0xFF342507),
    secondaryContainer = Color(0xFF4C3C23), onSecondaryContainer = Color(0xFFFFE4B0),
    tertiary = Color(0xFFA1C9FC), onTertiary = Color(0xFF0A3058),
    background = Color(0xFF0A1723), onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF142838), onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF233847), onSurfaceVariant = Color(0xFFB9CBD8),
    surfaceContainer = Color(0xFF192F40), surfaceContainerHigh = Color(0xFF22394B),
    outline = Color(0xFFA0B5C6), outlineVariant = Color(0xFF385164)
)
private val SenjaTypography = Typography(
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun SenjaTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) Dark else Light,
        typography = SenjaTypography,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp)),
        content = content
    )
}

@Composable
fun streakAccent(orange: Boolean): Color {
    val dark = MaterialTheme.colorScheme.background == Dark.background
    return when {
        orange && dark -> Color(0xFFFFAF79)
        orange -> Color(0xFFA6400A)
        dark -> Color(0xFF9AC8FF)
        else -> Color(0xFF245C9E)
    }
}
