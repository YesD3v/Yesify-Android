// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The colors every screen uses. Liquid glass: the desktop's "bold glass", white accents on a dark,
 * cover-tinted backdrop. Halftone: flat near-black panels and one accent color (see [Look]).
 */
object Glass {
    val Fill: Color get() = if (Look.halftone) Color(0xFF161716) else Color.White.copy(alpha = 0.08f)
    val FillStrong: Color get() = if (Look.halftone) Color(0xFF1F201F) else Color.White.copy(alpha = 0.14f)
    val Edge: Color get() = if (Look.halftone) Color.Transparent else Color.White.copy(alpha = 0.14f)
    val TextDim: Color get() = Color.White.copy(alpha = 0.62f)
    val Backdrop: Color get() = if (Look.halftone) Color(0xFF0A0B0A) else Color(0xFF0B0B0F)
    /** Play buttons, the selected tab, what's playing, the second word of a heading. White in liquid glass. */
    val Accent: Color get() = Look.accent
    /** A selected row or chip. */
    val Selected: Color get() = if (Look.halftone) Look.accent.copy(alpha = 0.19f) else Color.White.copy(alpha = 0.14f)
    /** Menus and sheets. */
    val Menu: Color get() = if (Look.halftone) Color(0xFF1A1B1A) else Color(0xF0202028)
    /** Halftone's floating bars: solid, a shade above the page. */
    val Bar = Color(0xF7111211)
}

fun Modifier.glass(radius: Dp = 24.dp, strong: Boolean = false, shape: Shape = RoundedCornerShape(radius)): Modifier =
    if (Look.halftone) this.clip(shape).background(if (strong) Glass.FillStrong else Glass.Fill, shape)
    else this.clip(shape)
        .background(if (strong) Glass.FillStrong else Glass.Fill, shape)
        .border(1.dp, Glass.Edge, shape)

private val Scheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    secondary = Color.White,
    onSecondary = Color.Black,
    background = Color(0xFF0B0B0F),
    onBackground = Color.White,
    surface = Color(0xFF0B0B0F),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C22),
    onSurfaceVariant = Color.White.copy(alpha = 0.62f),
)

private val Type = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.Black, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 22.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
)

@Composable
fun YesifyTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = Scheme, typography = Type) {
        // No Surface sits under the screen, so say what colour text and icons default to.
        CompositionLocalProvider(LocalContentColor provides Color.White, content = content)
    }
