package org.podbahn.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import org.podbahn.app.R

// Start here to change PodBahn's colours across the entire app.
// The metal, index and selection finishes live in Aluminium.kt.
val Asphalt = Color(0xFF101114)
val Panel = Color(0xFF212224)
val Raised = Color(0xFF303033)
val Amber = Color(0xFF79B9FF)
val Ink = Color.White
val Muted = Color(0xFFB9BABC)

@Composable
fun PodBahnTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Amber, onPrimary = Asphalt,
            background = Asphalt, onBackground = Ink,
            surface = Panel, onSurface = Ink,
            surfaceVariant = Raised, onSurfaceVariant = Muted,
            secondary = Amber, onSecondary = Asphalt,
            outline = Color(0xFF505457),
            error = Color(0xFFFFB4AB)
        )
    ) {
        ProvideTextStyle(TextStyle(fontFamily = FontFamily(Font(R.font.arimo)), letterSpacing = (-0.25).sp), content)
    }
}
