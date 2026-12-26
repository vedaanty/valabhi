package dev.valabhi.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Light = lightColorScheme(
    primary = Color(0xFF7A2E1D), onPrimary = Color.White, primaryContainer = Color(0xFFF3D9CC), onPrimaryContainer = Color(0xFF3B1009),
    secondary = Color(0xFF6B5A35), onSecondary = Color.White, secondaryContainer = Color(0xFFEADFC6), onSecondaryContainer = Color(0xFF2E2613),
    tertiary = Color(0xFF2F6B45), onTertiary = Color.White, tertiaryContainer = Color(0xFFD3E8D6), onTertiaryContainer = Color(0xFF0E3A1E),
    background = Color(0xFFF6F0E4), onBackground = Color(0xFF2B2620), surface = Color(0xFFF6F0E4), onSurface = Color(0xFF2B2620),
    surfaceVariant = Color(0xFFEAE1CF), onSurfaceVariant = Color(0xFF5E564A), outline = Color(0xFF857B6B), outlineVariant = Color(0xFFD9CFBD),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFFDF8), surfaceContainer = Color(0xFFFCF7EC), surfaceContainerHigh = Color(0xFFF1E9DA), surfaceContainerHighest = Color(0xFFEAE1CF),
    error = Color(0xFFA3281B), errorContainer = Color(0xFFFBE0D9), onErrorContainer = Color(0xFF5B130B),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFF0A78E), onPrimary = Color(0xFF4A170C), primaryContainer = Color(0xFF6A2718), onPrimaryContainer = Color(0xFFFFDBCF),
    secondary = Color(0xFFD9C69A), onSecondary = Color(0xFF3A2F13), secondaryContainer = Color(0xFF4A3F26), onSecondaryContainer = Color(0xFFF3E4C1),
    tertiary = Color(0xFF9BD3AB), onTertiary = Color(0xFF0B3A1C), tertiaryContainer = Color(0xFF204E31), onTertiaryContainer = Color(0xFFCDEBD4),
    background = Color(0xFF1B1713), onBackground = Color(0xFFEDE4D6), surface = Color(0xFF1B1713), onSurface = Color(0xFFEDE4D6),
    surfaceVariant = Color(0xFF3B342B), onSurfaceVariant = Color(0xFFCFC4B3), outline = Color(0xFF9A8F7F), outlineVariant = Color(0xFF4A4238),
    surfaceContainerLowest = Color(0xFF14110E), surfaceContainerLow = Color(0xFF26211B), surfaceContainer = Color(0xFF2A241E), surfaceContainerHigh = Color(0xFF342D26), surfaceContainerHighest = Color(0xFF3F372F),
)

private val Base = Typography()
private fun TextStyle.serif(weight: FontWeight = FontWeight.SemiBold) = copy(fontFamily = FontFamily.Serif, fontWeight = weight)

@Composable
fun ValabhiTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) Dark else Light,
    typography = Base.copy(
        displaySmall = Base.displaySmall.serif(), headlineMedium = Base.headlineMedium.serif(), headlineSmall = Base.headlineSmall.serif(),
        titleLarge = Base.titleLarge.serif(), titleMedium = Base.titleMedium.serif().copy(fontSize = 18.sp, lineHeight = 25.sp),
        bodyLarge = Base.bodyLarge.copy(fontSize = 17.sp, lineHeight = 28.sp),
    ),
    shapes = Shapes(small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(20.dp)),
    content = content,
)

object Icons {
    private fun icon(path: String, mirror: Boolean = false) = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f, autoMirror = mirror)
        .addPath(addPathNodes(path), fill = SolidColor(Color.Black)).build()
    val Info = icon("M11,7h2v2h-2zM11,11h2v6h-2zM12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM12,20c-4.41,0 -8,-3.59 -8,-8s3.59,-8 8,-8 8,3.59 8,8 -3.59,8 -8,8z")
    val Back = icon("M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z", true)
    val Search = icon("M15.5,14h-0.79l-0.28,-0.27C15.41,12.59 16,11.11 16,9.5 16,5.91 13.09,3 9.5,3S3,5.91 3,9.5 5.91,16 9.5,16c1.61,0 3.09,-0.59 4.23,-1.57l0.27,0.28v0.79l5,4.99L20.49,19l-4.99,-5zM9.5,14C7.01,14 5,11.99 5,9.5S7.01,5 9.5,5 14,7.01 14,9.5 11.99,14 9.5,14z")
    val Close = icon("M19,6.41L17.59,5 12,10.59 6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 12,13.41 17.59,19 19,17.59 13.41,12z")
    val More = icon("M12,8c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,16c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z")
    val Play = icon("M8,5v14l11,-7z")
    val Stop = icon("M6,6h12v12H6z")
    val Camera = icon("M9,2L7.17,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V6c0,-1.1 -0.9,-2 -2,-2h-3.17L15,2H9zM12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5zM12,9a3,3 0,1 0,0 6a3,3 0,1 0,0 -6z")
    val Check = icon("M9,16.17L4.83,12l-1.42,1.41L9,19 21,7l-1.41,-1.41z")
    val Previous = icon("M15.41,7.41L14,6l-6,6 6,6 1.41,-1.41L10.83,12z", true)
    val Next = icon("M10,6L8.59,7.41 13.17,12l-4.58,4.59L10,18l6,-6z", true)
}
