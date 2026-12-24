package org.podbahn.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// Start here to change PodBahn's colours across the entire app.
val Asphalt = Color(0xFF141516)
val Panel = Color(0xFF202224)
val Raised = Color(0xFF2C2F31)
val Amber = Color(0xFF67A9F5)
val Ink = Color(0xFFF4F2EE)
val Muted = Color(0xFFB7BCBF)
val Selected = lerp(Panel, Amber, 0.20f) // follows your accent colour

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
        ),
        content = content
    )
}
