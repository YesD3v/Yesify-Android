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

/** The desktop app's "bold glass": white accents on a dark, cover-tinted backdrop, heavy type. */
object Glass {
    val Fill = Color.White.copy(alpha = 0.08f)
    val FillStrong = Color.White.copy(alpha = 0.14f)
    val Edge = Color.White.copy(alpha = 0.14f)
    val TextDim = Color.White.copy(alpha = 0.62f)
    val Backdrop = Color(0xFF0B0B0F)
}

fun Modifier.glass(radius: Dp = 24.dp, strong: Boolean = false, shape: Shape = RoundedCornerShape(radius)): Modifier =
    this.clip(shape)
        .background(if (strong) Glass.FillStrong else Glass.Fill, shape)
        .border(1.dp, Glass.Edge, shape)

private val Scheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    secondary = Color.White,
    onSecondary = Color.Black,
    background = Glass.Backdrop,
    onBackground = Color.White,
    surface = Glass.Backdrop,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C22),
    onSurfaceVariant = Glass.TextDim,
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
