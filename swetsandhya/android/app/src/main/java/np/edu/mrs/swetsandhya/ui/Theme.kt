package np.edu.mrs.swetsandhya.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * SwetSandhya means "white twilight": white surfaces, warmed by the orange of a
 * low sun. Light only, because the white is the identity.
 *
 * `primary` is a deep orange that carries white text (4.9:1). `secondary` is the
 * brighter sun, for shapes and icons only (3.1:1 on white, too weak for text).
 */
private val Colors = lightColorScheme(
    primary = Color(0xFFC24A00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE0C9),
    onPrimaryContainer = Color(0xFF6B2A00),
    inversePrimary = Color(0xFFFFB68A),
    secondary = Color(0xFFF26A0F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFF0E5),
    onSecondaryContainer = Color(0xFF8A3600),
    background = Color.White,
    onBackground = Color(0xFF2B1B12),
    surface = Color.White,
    onSurface = Color(0xFF2B1B12),
    surfaceVariant = Color(0xFFFFF0E5),
    onSurfaceVariant = Color(0xFF705C51),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFFFF8F3),
    surfaceContainerHigh = Color(0xFFFFF0E5),
    surfaceContainerHighest = Color(0xFFFFE8D8),
    outline = Color(0xFF9C8577),
    outlineVariant = Color(0xFFF0DDD0),
    inverseSurface = Color(0xFF3A2619),
    inverseOnSurface = Color(0xFFFFF0E5),
)

/** The sky behind the controls: white overhead, the last light at the horizon. */
val Dusk = Brush.verticalGradient(
    0f to Color.White,
    0.55f to Color(0xFFFFF8F2),
    1f to Color(0xFFFFD9BC),
)

/**
 * The device's own font, on Material's scale. Hierarchy comes from size and
 * weight first: one loud line per card (the medicine), quiet labels, and body
 * text large enough to read at arm's length.
 */
private val Type = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(
            fontSize = 32.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.6).sp,
        ),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
        bodyLarge = bodyLarge.copy(letterSpacing = 0.1.sp),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    )
}

private val Rounded = Shapes(
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun SwetSandhyaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, shapes = Rounded, content = content)
}
