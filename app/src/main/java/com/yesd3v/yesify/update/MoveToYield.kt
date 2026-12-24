// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.update

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.yesd3v.yesify.BuildConfig
import com.yesd3v.yesify.data.Downloads
import com.yesd3v.yesify.data.Prefs
import com.yesd3v.yesify.data.Sound
import com.yesd3v.yesify.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** Yield's APK on GitHub, and what it has to be. */
data class YieldApp(val version: String, val url: String, val size: Long, val sha256: String?)

sealed interface MoveState {
    data object None : MoveState
    /** Yield is out: get it, or not now. */
    data class Offer(val app: YieldApp) : MoveState
    data class Downloading(val app: YieldApp, val bytes: Long, val total: Long) : MoveState {
        val progress get() = if (total > 0) bytes.toFloat() / total else 0f
    }
    data class Installing(val app: YieldApp) : MoveState
    /** Android is waiting on the user: to allow Yesify to install apps ([forPermission]), or to tap Install. */
    data class Waiting(val app: YieldApp, val forPermission: Boolean) : MoveState
    data class Failed(val app: YieldApp, val message: String) : MoveState
    /** Yield is on this phone: it only has to be opened, and gets the library along. */
    data object Ready : MoveState
}

/**
 * Yesify is now Yield, a new app. This is the last update: it finds Yield on GitHub, installs it when you
 * say so, and opens it with your library. Yesify itself stays as it is.
 *
 * Yield is an app of its own, not a part of this one: it's downloaded and installed by itself.
 */
object MoveToYield {
    /** Yield's own releases first; if there are none to be had, the APK that's next to this app's last release. */
    private val PLACES = listOf("yield-android", "Yesify-Android").map { "${BuildConfig.MOVE_FROM}/repos/YesD3v/$it/releases/latest" }
    private const val YIELD = BuildConfig.MOVE_TO
    /** What Yield listens for: a library that's handed over. It asks before it takes anything. */
    private const val HAND_OVER = "com.yesd3v.yield.LIBRARY"
    private const val DAY = 20 * 3_600_000L
    /** The first Yield that takes over everything that's packed here (2026.12.24.2). An older one is replaced first. */
    private const val SINCE = 2026122402L

    private val http = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val _state = MutableStateFlow<MoveState>(MoveState.None)
    val state: StateFlow<MoveState> = _state

    /** Something that went wrong, in words for the user. */
    private class Said(message: String) : Exception(message)

    private var looking = false
    private var apk: File? = null
    /** Android's "install this app?" screen, to show again if it was put away. */
    private var confirm: Intent? = null

    fun installed(context: Context) = runCatching { PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(YIELD, 0)) }.getOrDefault(0) >= SINCE

    private fun prefs(context: Context) = context.getSharedPreferences("move", Context.MODE_PRIVATE)

    /** Yesify came to the front: says that Yield is out, once a day at most. */
    suspend fun look(context: Context) {
        val s = _state.value
        // Installed meanwhile, in whatever way.
        if (s !is MoveState.None && s !is MoveState.Ready && installed(context)) { done(context); return }
        if (s is MoveState.Waiting && s.forPermission && Updater.canInstall(context)) return install(context, s.app)
        if (s !is MoveState.None || looking || System.currentTimeMillis() - prefs(context).getLong("later", 0) < DAY) return
        looking = true
        try {
            if (installed(context)) _state.value = MoveState.Ready
            else find()?.let { _state.value = MoveState.Offer(it) }
        } finally { looking = false }
    }

    /** Yield's newest APK, or null when there's none to be had right now (then nothing is said either). */
    private suspend fun find(): YieldApp? = withContext(Dispatchers.IO) {
        PLACES.firstNotNullOfOrNull { place ->
            try {
                http.newCall(Request.Builder().url(place).header("Accept", "application/vnd.github+json").build()).execute().use { r ->
                    if (r.isSuccessful) read(JSONObject(r.body.string())) else null
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        }
    }

    /** Yield's APK in a release: the one that's named after it. */
    fun read(release: JSONObject): YieldApp? {
        val assets = release.optJSONArray("assets") ?: return null
        val a = (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { val n = it.optString("name").lowercase(); n.startsWith("yield") && n.endsWith(".apk") } ?: return null
        return YieldApp(release.optString("tag_name").removePrefix("v"), a.optString("browser_download_url"), a.optLong("size"),
            a.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase())
    }

    fun later(context: Context) {
        prefs(context).edit().putLong("later", System.currentTimeMillis()).apply()
        _state.value = MoveState.None
    }

    suspend fun get(context: Context) {
        val app = when (val s = _state.value) {
            is MoveState.Offer -> s.app
            is MoveState.Failed -> s.app
            is MoveState.Waiting -> return again(context, s)
            else -> return
        }
        try {
            if (apk?.isFile != true) apk = download(context.applicationContext, app)
            install(context, app)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            apk = null
            Log.w("Yesify", "Yield couldn't be fetched", e)
            _state.value = MoveState.Failed(app, (e as? Said)?.message ?: "Yield couldn't be downloaded. Check the internet and try again.")
        }
    }

    /** Still waiting on Android: its question again. */
    private suspend fun again(context: Context, s: MoveState.Waiting) {
        if (!Updater.canInstall(context)) return allow(context)
        val c = confirm
        if (s.forPermission || c == null) install(context, s.app)
        else runCatching { context.startActivity(c.fresh(context)) }.onFailure { install(context, s.app) }
    }

    private fun allow(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(i.fresh(context)) }
    }

    private suspend fun install(context: Context, app: YieldApp) {
        val file = apk ?: return run { _state.value = MoveState.Offer(app) }
        if (!Updater.canInstall(context)) {
            _state.value = MoveState.Waiting(app, forPermission = true)
            return allow(context)
        }
        confirm = null
        _state.value = MoveState.Installing(app)
        val c = context.applicationContext
        try {
            withContext(Dispatchers.IO) {
                val installer = c.packageManager.packageInstaller
                val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(YIELD)
                    setSize(file.length())
                })
                installer.openSession(id).use { session ->
                    session.openWrite("yield.apk", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; session.fsync(out) }
                    session.commit(PendingIntent.getBroadcast(c, id, Intent(c, UpdateReceiver::class.java).setAction(UpdateReceiver.ACTION_MOVE),
                        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)).intentSender)
                }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            Log.w("Yesify", "Yield couldn't be installed", e)
            _state.value = MoveState.Failed(app, "Android couldn't install Yield.")
        }
    }

    /** Android's installer says how it went. */
    internal fun heard(context: Context, status: Int, question: Intent?, message: String?) {
        val app = when (val s = _state.value) { is MoveState.Installing -> s.app; is MoveState.Waiting -> s.app; else -> null }
        when {
            status == PackageInstaller.STATUS_SUCCESS -> done(context)
            status == PackageInstaller.STATUS_PENDING_USER_ACTION && question != null -> {
                confirm = question
                if (app != null) _state.value = MoveState.Waiting(app, forPermission = false)
                runCatching { context.startActivity(question.fresh(context)) }
            }
            app != null -> { confirm = null; _state.value = MoveState.Failed(app, if (status == PackageInstaller.STATUS_FAILURE_ABORTED) "Yield wasn't installed." else message ?: "Android couldn't install Yield.") }
        }
    }

    private fun done(context: Context) {
        confirm = null
        apk?.delete(); apk = null
        prefs(context).edit().remove("later").apply()
        _state.value = MoveState.Ready
    }

    /** Opens Yield, with everything that's yours: it's shown there first, and taken over when you confirm. */
    suspend fun open(context: Context) {
        val opened = try {
            // In the one folder that can be handed out.
            val file = withContext(Dispatchers.IO) { everything(context)?.let { all -> File(context.cacheDir, "move").apply { mkdirs() }.resolve("library.json").apply { writeText(all.toString()) } } }
            if (file == null) false else {
                // The downloaded songs lie where they always did: Yield may read them from there, and nothing else.
                context.grantUriPermission(YIELD, Uri.parse("content://${host(context)}/$SONGS/"), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                context.startActivity(Intent(HAND_OVER).setPackage(YIELD)
                    .setDataAndType(FileProvider.getUriForFile(context, host(context), file), "application/json")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("Yesify", "the library couldn't be handed over", e); false }
        if (!opened) context.packageManager.getLaunchIntentForPackage(YIELD)?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        later(context)
    }

    private fun host(context: Context) = "${context.packageName}.library"
    /** What the folder with the downloaded songs is called to the outside (see xml/library.xml). */
    private const val SONGS = "songs"

    private fun everything(context: Context): JSONObject? {
        val library = runCatching { JSONObject(File(context.filesDir, "library.json").readText()) }.getOrDefault(JSONObject())
        Prefs.init(context); Sound.init(context); Downloads.init(context.filesDir)
        val songs = Downloads.tracks.value.mapNotNull { t -> Downloads.file(t.videoId)?.let { f -> t to f } }
        return pack(library, songs, Prefs.hiddenSongs.value, Prefs.hiddenItems.value) { "content://${host(context)}/$SONGS/${it.name}" }
    }

    /**
     * Everything there is to hand over: the library as it's kept, and with it what isn't in that file: which songs are downloaded and where
     * they are, how Yesify looks and sounds, and what you're not interested in. Null when there's nothing of yours in it.
     */
    fun pack(library: JSONObject, songs: List<Pair<Track, File>>, hiddenSongs: Set<String>, hiddenItems: Set<String>, address: (File) -> String): JSONObject? {
        val yours = listOf("liked", "saved", "playlists", "history").any { (library.optJSONArray(it)?.length() ?: 0) > 0 } || songs.isNotEmpty()
        if (!yours) return null
        return library
            .put("downloads", JSONArray().also { a -> for ((t, f) in songs) a.put(JSONObject().put("t", t.toJson()).put("u", address(f)).put("n", f.length())) })
            .put("settings", JSONObject().put("look", Prefs.look.value).put("colorMode", Prefs.colorMode.value).put("color", Prefs.color.value).put("brightness", Prefs.brightness.value.toDouble())
                .put("eq", Sound.enabled.value).put("gains", JSONArray().also { a -> for (g in Sound.gains.value) a.put(g.toDouble()) }))
            .put("hiddenSongs", JSONArray().also { a -> hiddenSongs.forEach(a::put) }).put("hiddenItems", JSONArray().also { a -> hiddenItems.forEach(a::put) })
    }

    private fun Intent.fresh(context: Context) = if (context is Activity) this else Intent(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    // ---------------------------------------------------------------- the download

    private suspend fun download(context: Context, app: YieldApp): File = withContext(Dispatchers.IO) {
        _state.value = MoveState.Downloading(app, 0, app.size)
        val dir = File(context.cacheDir, "yield").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "Yield.apk")
        val sum = MessageDigest.getInstance("SHA-256")
        http.newCall(Request.Builder().url(app.url).build()).execute().use { r ->
            if (!r.isSuccessful) throw Said("GitHub didn't hand it out (${r.code}). Try again in a while.")
            val total = r.body.contentLength().takeIf { it > 0 } ?: app.size
            r.body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var had = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); sum.update(buf, 0, n)
                        had += n
                        _state.value = MoveState.Downloading(app, had, total)
                    }
                }
            }
            if (total > 0 && file.length() != total) throw Said("The download was cut short.")
        }
        val got = sum.digest().joinToString("") { "%02x".format(it) }
        if (app.sha256 != null && got != app.sha256 || !proper(context, file)) { file.delete(); throw Said("The download isn't what it should be, so it wasn't installed.") }
        file
    }

    /** Whether it really is Yield: its package, signed with the same key as this app. */
    @Suppress("DEPRECATION")
    private fun proper(context: Context, file: File): Boolean {
        val m = context.packageManager
        val flags = PackageManager.GET_SIGNATURES or if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0
        fun keys(p: PackageInfo?): Set<String> {
            val all = (if (Build.VERSION.SDK_INT >= 28) p?.signingInfo?.apkContentsSigners else null) ?: p?.signatures
            return all.orEmpty().map { it.toCharsString() }.toSet()
        }
        val it = m.getPackageArchiveInfo(file.path, flags) ?: return false
        val (its, ours) = keys(it) to keys(m.getPackageInfo(context.packageName, flags))
        return it.packageName == YIELD && its.isNotEmpty() && its == ours
    }
}
