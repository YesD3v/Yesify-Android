// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.yesd3v.yesify.update.MoveToYield
import com.yesd3v.yesify.update.UpdateReceiver
import com.yesd3v.yesify.update.UpdateState
import com.yesd3v.yesify.update.Updater
import kotlinx.coroutines.launch
import com.yesd3v.yesify.playback.ImportService
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent { YesifyTheme { YesifyApp(vm) } }
        if (savedInstanceState == null) openFrom(intent)
    }

    /** Each time Yesify comes to the front: a newer release on GitHub installs itself. */
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            Updater.resume(this@MainActivity) // back from "Allow from this source": carry on
            Updater.checkAndUpdate(this@MainActivity)
            if (Updater.state.value is UpdateState.None) MoveToYield.look(this@MainActivity) // Yesify is now Yield
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    /** A tapped "Import finished" notification opens that playlist; a shared Spotify link imports it. */
    private fun openFrom(intent: Intent?) {
        if (intent?.getBooleanExtra(UpdateReceiver.EXTRA_UPDATED, false) == true)
            androidx.core.app.NotificationManagerCompat.from(this).cancel(UpdateReceiver.NOTIFICATION_ID)
        intent?.getStringExtra(ImportService.EXTRA_OPEN)?.let { vm.openSaved(it) }
        // A Spotify link shared to Yesify (Share → Yesify in Spotify) starts importing it.
        if (intent?.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT)
            ?.takeIf { com.yesd3v.yesify.data.Spotify.parseLink(it) != null }
            ?.let { vm.showImport(it); vm.runImport() }
    }
}
