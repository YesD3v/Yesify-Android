// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yesd3v.yesify.update.UpdateState
import com.yesd3v.yesify.update.Updater
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Covers the whole app while an update downloads and installs. Nothing behind it can be touched and
 * Back does nothing; only a failed update, or one Android has been waiting on for a while, lets you
 * go on ("Not now").
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateScreen() {
    val state by Updater.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    AnimatedVisibility(state !is UpdateState.None, enter = fadeIn(tween(350)), exit = fadeOut(tween(250))) {
        BackHandler { } // locked
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF2A1260), Color(0xFF14091F), Color(0xFF0B0B0F))))
                .clickable(remember { MutableInteractionSource() }, indication = null) { }, // swallows touches
            contentAlignment = Alignment.Center,
        ) {
            Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val failed = state as? UpdateState.Failed
                val waiting = state as? UpdateState.Waiting
                AnimatedContent(failed != null, transitionSpec = { (fadeIn() + scaleIn(spring(0.5f, 400f))) togetherWith fadeOut() }, label = "updIcon") { f ->
                    if (!f) LoadingIndicator(Modifier.size(140.dp), color = Color.White)
                    else Box(Modifier.size(140.dp), Alignment.Center) { Text("!", fontSize = 72.sp, fontWeight = FontWeight.Black) }
                }
                Spacer(Modifier.height(28.dp))
                val release = when (val s = state) {
                    is UpdateState.Downloading -> s.release
                    is UpdateState.Installing -> s.release
                    is UpdateState.Waiting -> s.release
                    is UpdateState.Failed -> s.release
                    UpdateState.None -> null
                }
                val title = when {
                    failed != null -> "Update didn't finish"
                    waiting != null -> "Waiting for you"
                    else -> "Updating Yesify"
                }
                AnimatedContent(title, transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) }, label = "updTitle") {
                    Text(it, fontWeight = FontWeight.Black, fontSize = 28.sp, textAlign = TextAlign.Center)
                }
                if (release != null) Text("Version ${release.version}", fontWeight = FontWeight.SemiBold, color = Glass.TextDim,
                    modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(30.dp))

                // A thick, wavy bar: it fills while downloading and keeps waving while Android installs.
                val thick = with(density) { Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round) }
                val track = with(density) { Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round) }
                when (val s = state) {
                    is UpdateState.Downloading -> {
                        val shown by animateFloatAsState(s.progress, spring(stiffness = 120f), label = "updProgress")
                        LinearWavyProgressIndicator(
                            progress = { shown }, modifier = Modifier.width(280.dp).height(26.dp),
                            color = Color.White, trackColor = Color.White.copy(alpha = 0.18f), stroke = thick, trackStroke = track,
                            wavelength = 36.dp,
                        )
                        Text("${(s.progress * 100).toInt()}%  ·  ${mb(s.bytes)} of ${mb(s.total)} MB", color = Glass.TextDim, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 12.dp))
                    }
                    is UpdateState.Installing -> {
                        LinearWavyProgressIndicator(
                            modifier = Modifier.width(280.dp).height(26.dp), color = Color.White, trackColor = Color.White.copy(alpha = 0.18f),
                            stroke = thick, trackStroke = track, wavelength = 36.dp,
                        )
                        Text("Installing…", color = Glass.TextDim, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                    }
                    is UpdateState.Waiting -> {
                        // The bar stays full and keeps waving, dimmer, while Android waits on the user.
                        LinearWavyProgressIndicator(
                            progress = { 1f }, modifier = Modifier.width(280.dp).height(26.dp),
                            color = Color.White.copy(alpha = 0.55f), trackColor = Color.White.copy(alpha = 0.18f), stroke = thick, trackStroke = track,
                            wavelength = 36.dp,
                        )
                        Text(
                            if (s.forPermission) "Downloaded. Android needs you to let Yesify install its updates: turn on “Allow from this source”, then come back."
                            else "Downloaded. Android is asking you to confirm: tap Update. If Play Protect asks about Yesify, let it check the app.",
                            color = Glass.TextDim, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp),
                        )
                        // Still waiting after a few seconds: a button that goes straight to what's needed.
                        val late by produceState(false, s.since) {
                            delay((6_000 - (System.currentTimeMillis() - s.since)).coerceAtLeast(0))
                            value = true
                        }
                        AnimatedVisibility(late, enter = fadeIn(tween(300)) + scaleIn(spring(0.6f, 500f), initialScale = 0.9f), exit = fadeOut()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
                                PillButton("Not now", Icons.Rounded.Close, false, Modifier.weight(1f)) { Updater.dismiss() }
                                PillButton(if (s.forPermission || !Updater.canInstall(context)) "Allow" else "Update", Icons.Rounded.Check, true, Modifier.weight(1f)) {
                                    scope.launch { Updater.allow(context) }
                                }
                            }
                        }
                    }
                    is UpdateState.Failed -> {
                        Text(s.message, color = Glass.TextDim, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 22.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            PillButton("Not now", Icons.Rounded.Close, false, Modifier.weight(1f)) { Updater.dismiss() }
                            PillButton("Try again", Icons.Rounded.Refresh, true, Modifier.weight(1f)) {
                                scope.launch { Updater.update(context, s.release) }
                            }
                        }
                    }
                    UpdateState.None -> Unit
                }
                if (state is UpdateState.Downloading || state is UpdateState.Installing)
                    Text("Yesify closes for a moment while Android installs it, then opens again.", color = Glass.TextDim.copy(alpha = 0.7f),
                        fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 26.dp))
            }
        }
    }
}

private fun mb(bytes: Long) = String.format(Locale.US, "%.1f", bytes / 1_048_576.0)
