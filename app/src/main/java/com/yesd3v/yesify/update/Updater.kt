// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.update

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.yesd3v.yesify.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** A newer Yesify on GitHub. */
data class Release(val version: String, val apkUrl: String, val size: Long)

sealed interface UpdateState {
    data object None : UpdateState
    data class Downloading(val release: Release, val bytes: Long, val total: Long) : UpdateState {
        val progress get() = if (total > 0) bytes.toFloat() / total else 0f
    }
    data class Installing(val release: Release) : UpdateState
    /**
     * Android is waiting on the user: to allow Yesify to install apps ([forPermission]), or to
     * confirm the update (and maybe a Play Protect check).
     */
    data class Waiting(val release: Release, val forPermission: Boolean, val since: Long = System.currentTimeMillis()) : UpdateState
    data class Failed(val release: Release, val message: String) : UpdateState
}

/**
 * Keeps Yesify up to date from its GitHub releases (YesD3v/Yesify-Android), automatically: when the
 * app opens and a newer release is out, it downloads the APK and installs it while a locked
 * "Updating" screen shows. Android itself asks once to allow Yesify to install apps; after that,
 * updates go through on their own (Android 12+).
 */
object Updater {
    private const val LATEST = "https://api.github.com/repos/YesD3v/Yesify-Android/releases/latest"
    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.None)
    val state: StateFlow<UpdateState> = _state

    private var lastCheck = 0L
    /** The downloaded update, kept so a retry doesn't download it again. */
    private var pending: Pair<Release, File>? = null
    /** Android's "Update this app?" screen, to show again if it was put away. */
    private var confirm: Intent? = null

    /** Marks an update this app started, so the new version knows to reopen. */
    internal fun reopenMarker(context: Context) = File(context.filesDir, "update-reopen")

    fun canInstall(context: Context) = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    private val busy get() = _state.value.let { it is UpdateState.Downloading || it is UpdateState.Installing || it is UpdateState.Waiting }

    /** Versions are dates, "2026.11.27" (a second build that day: "2026.11.27.2"). */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** The latest release if it's newer than this build, else null (also when offline). */
    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        try {
            val json = http.newCall(Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").build()).execute().use { r ->
                if (!r.isSuccessful) return@withContext null
                JSONObject(r.body.string())
            }
            val tag = json.optString("tag_name").ifEmpty { return@withContext null }
            val assets = json.optJSONArray("assets") ?: return@withContext null
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").let { n -> n.endsWith(".apk") && !n.startsWith("Yield", true) } } // (Yield has its own way: MoveToYield)
                ?: return@withContext null
            Release(tag.removePrefix("v"), apk.optString("browser_download_url"), apk.optLong("size"))
                .takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** Checks (at most every 30 minutes) and, if there's an update, installs it. */
    suspend fun checkAndUpdate(context: Context, force: Boolean = false) {
        if (busy) return
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck < 30 * 60_000) return
        lastCheck = now
        val release = latest() ?: return
        update(context, release)
    }

    suspend fun update(context: Context, release: Release) {
        val app = context.applicationContext
        try {
            val apk = pending?.takeIf { (r, f) -> r == release && f.isFile && (release.size <= 0 || f.length() == release.size) }?.second
                ?: run {
                    _state.value = UpdateState.Downloading(release, 0, release.size)
                    download(app, release)
                }
            pending = release to apk
            installOrAsk(context, release, apk)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(release, e.message ?: "The update couldn't be downloaded.")
        }
    }

    /** Installs, or first asks for "Allow from this source" when Yesify can't install apps yet. */
    private suspend fun installOrAsk(context: Context, release: Release, apk: File) {
        if (!canInstall(context)) {
            _state.value = UpdateState.Waiting(release, forPermission = true)
            openInstallSetting(context)
            return
        }
        _state.value = UpdateState.Installing(release)
        confirm = null
        reopenMarker(context).writeText(System.currentTimeMillis().toString())
        install(context.applicationContext, apk)
    }

    /** Yesify is back in front: if the user has just allowed installs, carry on by itself. */
    suspend fun resume(context: Context) {
        val s = _state.value as? UpdateState.Waiting ?: return
        val (release, apk) = pending ?: return
        if (s.forPermission && canInstall(context) && release == s.release) {
            try { installOrAsk(context, release, apk) } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _state.value = UpdateState.Failed(release, e.message ?: "Android couldn't install the update.")
            }
        }
    }

    /**
     * The "Allow" button while waiting: the "Allow from this source" setting if that's still off,
     * otherwise Android's update prompt again.
     */
    suspend fun allow(context: Context) {
        val s = _state.value as? UpdateState.Waiting ?: return
        when {
            !canInstall(context) -> openInstallSetting(context)
            !s.forPermission && confirm != null -> runCatching { context.startActivity(confirm!!.withNewTask(context)) }
                .onFailure { update(context, s.release) }
            else -> update(context, s.release)
        }
    }

    private fun openInstallSetting(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(settings.withNewTask(context)) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).withNewTask(context)) } }
    }

    private fun Intent.withNewTask(context: Context) = if (context is Activity) this else Intent(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Android wants the user to confirm: show its prompt and wait. */
    internal fun awaitUser(context: Context, prompt: Intent) {
        confirm = prompt
        val release = (_state.value as? UpdateState.Installing)?.release ?: (_state.value as? UpdateState.Waiting)?.release
        if (release != null) _state.value = UpdateState.Waiting(release, forPermission = false)
        runCatching { context.startActivity(Intent(prompt).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Lets the app be used again after a failed update ("Not now"). */
    fun dismiss() {
        if (_state.value is UpdateState.Failed || _state.value is UpdateState.Waiting) _state.value = UpdateState.None
    }

    internal fun installFailed(context: Context, message: String) {
        reopenMarker(context).delete()
        confirm = null
        val r = (_state.value as? UpdateState.Installing)?.release ?: (_state.value as? UpdateState.Waiting)?.release ?: return
        _state.value = UpdateState.Failed(r, message)
    }

    private suspend fun download(context: Context, release: Release): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "Yesify-${release.version}.apk")
        http.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { r ->
            if (!r.isSuccessful) error("GitHub answered ${r.code}")
            val total = r.body.contentLength().takeIf { it > 0 } ?: release.size
            r.body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(128 * 1024)
                    var done = 0L
                    var shown = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done - shown > 256 * 1024 || done == total) {
                            shown = done
                            _state.value = UpdateState.Downloading(release, done, total)
                        }
                    }
                }
            }
            if (total > 0 && file.length() != total) error("The download was cut short.")
        }
        file
    }

    /** Hands the APK to Android's installer; [UpdateReceiver] hears how it went. */
    private suspend fun install(context: Context, apk: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            // Android 12+: an app updating itself needs no tap once it's allowed to install apps.
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("yesify.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val callback = PendingIntent.getBroadcast(
                context, id, Intent(context, UpdateReceiver::class.java).setAction(UpdateReceiver.ACTION_STATUS),
                PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
            )
            session.commit(callback.intentSender)
        }
    }
}
