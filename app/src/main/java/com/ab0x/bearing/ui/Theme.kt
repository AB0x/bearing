package com.ab0x.bearing.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.ab0x.bearing.R

/**
 * Look: a lamp beam on a deep blue road sign. The beam is the one loud thing and always means the same: where the other person may be.
 * Overpass comes from the lettering of highway signs, drawn to be read at a glance while moving.
 */
class Ink(val dark: Boolean, val ground: Color, val raised: Color, val line: Color, val text: Color, val dim: Color, val beam: Color, val onBeam: Color, val alarm: Color, val pool: Color)
private val Night = Ink(true, Color(0xFF10204B), Color(0xFF1C2F68), Color(0xFF4760A8), Color(0xFFF4F7FF), Color(0xFFB1BFE8), Color(0xFFFFC83D), Color(0xFF10204B), Color(0xFFFF8674), Color(0xFF3F5DB8))
private val Day = Ink(false, Color(0xFFE6ECFA), Color(0xFFFFFFFF), Color(0xFF93A4D2), Color(0xFF10204B), Color(0xFF465788), Color(0xFFFFB700), Color(0xFF10204B), Color(0xFFB3261E), Color(0xFFB9C8F2))
val LocalInk = staticCompositionLocalOf { Night }

private val Face = FontFamily(Font(R.font.overpass_400), Font(R.font.overpass_600, FontWeight.SemiBold), Font(R.font.overpass_800, FontWeight.ExtraBold))
object T {
    val huge = TextStyle(fontFamily = Face, fontWeight = FontWeight.ExtraBold, fontSize = 88.sp, lineHeight = 88.sp, letterSpacing = (-2).sp, fontFeatureSettings = "tnum")
    val title = TextStyle(fontFamily = Face, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-.4).sp)
    val say = title.copy(fontSize = 24.sp, lineHeight = 29.sp, letterSpacing = 0.sp)
    val head = title.copy(fontSize = 20.sp, lineHeight = 25.sp, letterSpacing = 0.sp)
    val body = TextStyle(fontFamily = Face, fontSize = 17.sp, lineHeight = 25.sp)
    val strong = body.copy(fontWeight = FontWeight.SemiBold)
    val small = body.copy(fontSize = 15.sp, lineHeight = 21.sp)
    val data = small.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
}

@Composable
fun BearingTheme(content: @Composable () -> Unit) {
    val i = if (isSystemInDarkTheme()) Night else Day; val s = if (i.dark) darkColorScheme() else lightColorScheme()
    MaterialTheme(s.copy(background = i.ground, surface = i.ground, onSurface = i.text, onBackground = i.text, primary = i.text, onPrimary = i.ground, surfaceContainerHigh = i.raised, onSurfaceVariant = i.dim, outline = i.line)) { CompositionLocalProvider(LocalInk provides i, content = content) }
}
