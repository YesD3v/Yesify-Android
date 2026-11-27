package com.yesd3v.yesify.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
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
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") }
                ?: return@withContext null
            Release(tag.removePrefix("v"), apk.optString("browser_download_url"), apk.optLong("size"))
                .takeIf { isNewer(it.version, BuildConfig.VERSION_NAME) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    /** Checks (at most every 30 minutes) and, if there's an update, installs it. */
    suspend fun checkAndUpdate(context: Context, force: Boolean = false) {
        if (_state.value is UpdateState.Downloading || _state.value is UpdateState.Installing) return
        val now = System.currentTimeMillis()
        if (!force && now - lastCheck < 30 * 60_000) return
        lastCheck = now
        val release = latest() ?: return
        update(context, release)
    }

    suspend fun update(context: Context, release: Release) {
        val app = context.applicationContext
        try {
            _state.value = UpdateState.Downloading(release, 0, release.size)
            val apk = download(app, release)
            _state.value = UpdateState.Installing(release)
            install(app, apk)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(release, e.message ?: "The update couldn't be downloaded.")
        }
    }

    /** Lets the app be used again after a failed update ("Not now"). */
    fun dismiss() { if (_state.value is UpdateState.Failed) _state.value = UpdateState.None }

    internal fun installFailed(message: String) {
        val r = (_state.value as? UpdateState.Installing)?.release ?: return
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
