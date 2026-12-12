// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.ui

import android.app.Application
import android.content.ComponentName
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.yesd3v.yesify.data.CoverUrls
import com.yesd3v.yesify.data.HomeItem
import com.yesd3v.yesify.data.Prefs
import com.yesd3v.yesify.data.Sound
import com.yesd3v.yesify.data.StreamResolver
import com.yesd3v.yesify.data.HomeSection
import com.yesd3v.yesify.data.ItemKind
import com.yesd3v.yesify.data.Downloads
import com.yesd3v.yesify.data.ImportResult
import com.yesd3v.yesify.data.Importer
import com.yesd3v.yesify.data.Library
import com.yesd3v.yesify.data.LyricLine
import com.yesd3v.yesify.data.Lyrics
import com.yesd3v.yesify.data.MusicPage
import com.yesd3v.yesify.data.SearchResults
import com.yesd3v.yesify.data.Spotify
import com.yesd3v.yesify.data.Track
import com.yesd3v.yesify.data.UserPlaylist
import com.yesd3v.yesify.data.asEntry
import com.yesd3v.yesify.data.entryKey
import com.yesd3v.yesify.data.YouTubeMusic
import com.yesd3v.yesify.playback.PlaybackService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

enum class Tab { Home, Explore, Radio, Library, Search }

data class RadioUi(
    /** The song Your Station starts from. */
    val seed: Track? = null,
    val songs: List<Track> = emptyList(),
    val artists: List<HomeItem> = emptyList(),
    val starting: Boolean = false,
)

/** What a page shows: an album, artist, playlist, genre, a mix, Liked Songs... */
data class PageRequest(
    val kind: ItemKind,
    val id: String?,
    val title: String,
    val params: String? = null,
    val imageUrl: String? = null,
    val subtitle: String = "",
    /** A mix or Liked Songs: its songs are already known. */
    val tracks: List<Track>? = null,
    /** Liked Songs: kept in sync with the library. */
    val liked: Boolean = false,
)

data class PageState(val request: PageRequest, val page: MusicPage? = null, val error: String? = null) {
    val loading get() = page == null && error == null
}

data class QueueEntry(val index: Int, val track: Track)

enum class Repeat { Off, All, One }

data class PlayerUi(
    val track: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val hasNext: Boolean = false,
    val queue: List<QueueEntry> = emptyList(),
    val currentIndex: Int = -1,
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.Off,
    val error: String? = null,
)

data class HomeUi(
    val greeting: String = "",
    val sections: List<HomeSection> = emptyList(),
    val building: Boolean = false,
    val stats: Library.Stats? = null,
    val message: String? = null,
)

data class SearchUi(
    val query: String = "",
    val loading: Boolean = false,
    val results: SearchResults? = null,
    val error: String? = null,
    val browse: List<HomeSection> = emptyList(),
)

data class LyricsUi(val videoId: String? = null, val loading: Boolean = false, val lines: List<LyricLine> = emptyList()) {
    val synced get() = lines.any { it.timeMs != null }
}

enum class NowPlayingMode { Cover, Lyrics, Queue }

/** The Spotify import sheet: the pasted link, then the import it started ([watching], a key of [Importer.jobs]). */
data class ImportUi(
    val open: Boolean = false,
    val link: String = "",
    val watching: String? = null,
    val error: String? = null,
)

/** The playlist dialogs: name a new one (and maybe add something to it), rename, delete. */
sealed interface PlaylistDialog {
    data class New(val adding: HomeItem?, val suggested: String) : PlaylistDialog
    data class Rename(val id: String, val name: String) : PlaylistDialog
    data class Delete(val id: String, val name: String) : PlaylistDialog
}

/** A short message over the app ("Added to Road trip"). */
data class Toast(val text: String, val at: Long = System.nanoTime())

class MainViewModel(app: Application) : AndroidViewModel(app) {
    companion object {
        const val DOWNLOADS = "downloads"
        /** How many songs of a radio a playlist keeps. */
        const val RADIO_SONGS = 50
    }

    private val music = YouTubeMusic()
    init { Importer.init(app); Prefs.init(app); Sound.init(app) }
    private val lyricsService = Lyrics()
    val library = Library.get(app.filesDir)
    val downloads = Downloads.apply { init(app.filesDir) }
    private var controller: MediaController? = null

    // ---------------------------------------------------------------- navigation

    private val _tab = MutableStateFlow(Tab.Home)
    val tab: StateFlow<Tab> = _tab

    private val stacks = Tab.entries.associateWith { MutableStateFlow<List<PageState>>(emptyList()) }
    fun stack(tab: Tab): StateFlow<List<PageState>> = stacks.getValue(tab)

    private val _nowPlaying = MutableStateFlow(false)
    val nowPlaying: StateFlow<Boolean> = _nowPlaying

    private val _npMode = MutableStateFlow(NowPlayingMode.Cover)
    val npMode: StateFlow<NowPlayingMode> = _npMode

    /** Same tab again goes back to its top, like Apple Music. */
    fun selectTab(t: Tab) {
        if (_tab.value == t) stacks.getValue(t).value = emptyList()
        _tab.value = t
        if (t == Tab.Explore && _explore.value.isEmpty()) loadExplore()
        if ((t == Tab.Search || t == Tab.Radio) && _search.value.browse.isEmpty()) loadBrowse()
        if (t == Tab.Radio) loadRadio()
    }

    /** Back: closes Now Playing, then a page, then goes Home. False when there's nowhere to go back to. */
    fun back(): Boolean {
        if (_settings.value) { _settings.value = false; return true }
        if (_nowPlaying.value) { _nowPlaying.value = false; return true }
        val s = stacks.getValue(_tab.value)
        if (s.value.isNotEmpty()) { s.value = s.value.dropLast(1); return true }
        if (_tab.value != Tab.Home) { _tab.value = Tab.Home; return true }
        return false
    }

    private val _settings = MutableStateFlow(false)
    /** Settings is open (over everything, like the import sheet). */
    val settings: StateFlow<Boolean> = _settings
    fun openSettings() { _settings.value = true }
    fun closeSettings() { _settings.value = false }

    fun openNowPlaying(mode: NowPlayingMode? = null) {
        mode?.let { _npMode.value = it }
        _nowPlaying.value = true
    }

    fun closeNowPlaying() { _nowPlaying.value = false }

    fun setNpMode(mode: NowPlayingMode) {
        _npMode.value = if (_npMode.value == mode) NowPlayingMode.Cover else mode
    }

    fun open(request: PageRequest) {
        _nowPlaying.value = false
        val s = stacks.getValue(_tab.value)
        val state = PageState(request)
        s.value = s.value + state
        if (UserPlaylist.isOwn(request.id)) return // shown straight from the library
        if (request.tracks != null) {
            setPage(request, MusicPage(request.kind, request.id, request.title, request.subtitle, imageUrl = request.imageUrl, songs = request.tracks))
            return
        }
        viewModelScope.launch {
            try {
                val page = when (request.kind) {
                    ItemKind.Album -> music.album(request.id!!)
                    ItemKind.Artist -> music.artist(request.id ?: music.findArtist(request.title)?.id ?: error("Couldn't find ${request.title} on YouTube Music"))
                    ItemKind.Playlist -> music.playlist(request.id!!).let { p ->
                        // Songs you added to a saved playlist come after YouTube Music's.
                        val yours = library.saved.value.firstOrNull { it.id == request.id }?.tracks.orEmpty()
                        if (yours.isEmpty()) p else p.copy(songs = (p.songs + yours).distinctBy { it.videoId })
                    }
                    ItemKind.Mix -> MusicPage(ItemKind.Mix, request.id, request.title, request.subtitle, imageUrl = request.imageUrl,
                        songs = music.radio(request.id, request.params))
                    else -> music.browse(request.id!!, request.params, request.title)
                }
                setPage(request, page)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                update(request) { it.copy(error = e.message ?: "Couldn't load this page") }
            }
        }
    }

    private fun setPage(request: PageRequest, page: MusicPage) {
        update(request) { it.copy(page = page) }
        StreamResolver.warm(page.songs.firstOrNull()?.videoId) // the likely first tap, as on desktop
    }

    private fun update(request: PageRequest, f: (PageState) -> PageState) {
        for (s in stacks.values) s.value = s.value.map { if (it.request === request) f(it) else it }
    }

    fun openItem(item: HomeItem) {
        when (item.kind) {
            ItemKind.Track -> item.tracks?.let { play(it, item.index) }
            ItemKind.Radio -> playRadio(item)
            else -> open(PageRequest(item.kind, item.id, item.title, item.params, item.imageUrl, item.subtitle,
                tracks = item.tracks.takeIf { item.kind != ItemKind.Playlist || item.id == null || item.id.startsWith("sp:") }))
        }
    }

    fun openMore(section: HomeSection) {
        val id = section.moreId ?: return
        open(PageRequest(if (id.startsWith("VL")) ItemKind.Playlist else ItemKind.Category, id, section.title, section.moreParams))
    }

    fun openArtist(track: Track) = open(PageRequest(ItemKind.Artist, track.artistId, track.primaryArtist))

    fun openAlbum(track: Track) {
        track.albumId?.let { open(PageRequest(ItemKind.Album, it, track.album)) }
    }

    fun openLiked() = open(PageRequest(ItemKind.Playlist, "liked", "Liked Songs", subtitle = "Your favourites", tracks = library.liked.value, liked = true))

    fun openDownloads() = open(PageRequest(ItemKind.Playlist, DOWNLOADS, "Downloads", subtitle = "On this phone, for listening offline", tracks = Downloads.tracks.value))

    // ---------------------------------------------------------------- downloads

    fun download(songs: List<Track>) = Downloads.download(songs)
    fun removeDownloads(songs: List<Track>) = Downloads.remove(songs.map { it.videoId })

    // ---------------------------------------------------------------- Spotify import

    private val _import = MutableStateFlow(ImportUi())
    val import: StateFlow<ImportUi> = _import
    /** Imports running in the background. */
    val importJobs = Importer.jobs

    fun showImport(link: String = "") { _import.value = ImportUi(open = true, link = link) }
    fun onImportLink(text: String) { _import.value = _import.value.copy(link = text, error = null) }

    /** Closes the sheet. An import it started carries on in the background and notifies when done. */
    fun dismissImport() { _import.value = ImportUi() }

    fun cancelImport(key: String) {
        Importer.cancel(key)
        if (_import.value.watching == key) _import.value = ImportUi()
    }

    /**
     * Starts importing the pasted Spotify playlist, album or song. It runs app-wide: the sheet shows
     * its progress, but closing the sheet (or leaving Yesify) doesn't stop it.
     */
    fun runImport() {
        val (kind, id) = Spotify.parseLink(_import.value.link) ?: run {
            _import.value = _import.value.copy(error = "Paste a Spotify playlist, album or song link.")
            return
        }
        if (kind !in setOf("playlist", "album", "track")) {
            _import.value = _import.value.copy(error = "Spotify $kind links can't be imported. Try a playlist, album or song.")
            return
        }
        _import.value = _import.value.copy(watching = Importer.start(kind, id), error = null)
    }

    /** Opens a playlist or album in the Library (a "finished" notification was tapped, or the sheet was watching). */
    fun openSaved(id: String) {
        val item = library.saved.value.firstOrNull { it.id == id } ?: return
        _nowPlaying.value = false
        _tab.value = Tab.Library
        stacks.getValue(Tab.Library).value = emptyList()
        openItem(item)
    }

    private suspend fun onImportResult(r: ImportResult) {
        val watching = _import.value.watching == r.key
        when (r) {
            is ImportResult.Song -> { if (watching) _import.value = ImportUi(); playSong(r.track) }
            is ImportResult.Saved -> if (watching) { _import.value = ImportUi(); r.item.id?.let(::openSaved) }
            is ImportResult.Failed -> if (watching) _import.value = _import.value.copy(watching = null, error = r.message)
        }
    }

    // ---------------------------------------------------------------- Home

    private val _home = MutableStateFlow(HomeUi())
    val home: StateFlow<HomeUi> = _home
    private var homeJob: Job? = null

    private fun greeting() = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }

    /** Shows the last Home right away and builds a new one if it's from another day. */
    private fun loadHome() {
        val (at, saved) = library.loadHome()
        _home.value = HomeUi(greeting(), saved, stats = library.stats().takeIf { it.plays > 0 })
        val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0) }.timeInMillis
        if (saved.isEmpty() || at < today) buildHome()
    }

    fun buildHome() {
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            _home.value = _home.value.copy(building = true, greeting = greeting(), stats = library.stats().takeIf { it.plays > 0 })
            try {
                val sections = homeSections()
                _home.value = _home.value.copy(sections = sections, message = null)
                library.saveHome(sections)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (_home.value.sections.isEmpty()) _home.value = _home.value.copy(message = "Couldn't reach YouTube Music (${e.message}). Pull down or tap ↻ to try again.")
            } finally {
                _home.value = _home.value.copy(building = false)
            }
        }
    }

    /**
     * Home from what you play, laid out like the desktop's: Your Mixes (a Discover Mix of artists new to you,
     * then Daily Mixes, the radio of your most-played songs), Songs you might like, more mixes (On Repeat,
     * Rewind, your top artists' Mixes), new releases and artists like yours, your top artists, Recently
     * played, fans' playlists, then YouTube Music's new releases, trending songs and charts. Yesify's own
     * mixes get the desktop's dotted covers.
     */
    private suspend fun homeSections(): List<HomeSection> = coroutineScope {
        val recent = library.recentTracks(20)
        val history = library.history.value
        val liked = library.liked.value
        val seeds = (library.topTracks(max = 6) + liked.take(6)).distinctBy { it.videoId }.filter { !Prefs.isHidden(it) }.take(6)
        val artists = library.topArtists(max = 8).filter { !Prefs.artistHidden(it.first) }
        val knownSongs = (history.map { it.track } + liked).mapTo(HashSet()) { it.videoId }
        val knownArtists = (history.map { it.track } + liked).mapTo(HashSet()) { YouTubeMusic.squash(it.primaryArtist) }

        val explore = async { music.explore() }
        val radios = seeds.map { seed -> async { runCatching { music.radio(seed.videoId, max = 50) }.getOrNull().orEmpty().filter { !Prefs.isHidden(it) } } }
        val artistTiles = artists.map { (name, id) ->
            async {
                runCatching { music.findArtist(name) }.getOrNull()
                    ?.takeIf { YouTubeMusic.squash(it.title) == YouTubeMusic.squash(name) || it.id == id }
            }
        }
        val fans = async {
            val lists = artists.take(4).map { (name, _) -> async { music.communityPlaylists(name, 6) } }.awaitAll()
            val picks = mutableListOf<HomeItem>()
            for (round in 0 until 6) for (l in lists) if (round < l.size && picks.none { it.id == l[round].id } && picks.size < 14) picks += l[round]
            picks
        }
        val tiles = artistTiles.awaitAll().filterNotNull().distinctBy { it.id }
        // Your top artists' pages: their Mixes, their new releases, and artists their fans like.
        val pages = tiles.take(4).map { a -> async { runCatching { music.artist(a.id!!) }.getOrNull() } }
        val artistRadios = pages.map { page ->
            async {
                val p = page.await() ?: return@async emptyList()
                runCatching { music.radio(p.radioVideoId, p.radioPlaylistId, 40) }.getOrNull().orEmpty().filter { !Prefs.isHidden(it) }
            }
        }

        fun names(songs: List<Track>) = songs.map { it.primaryArtist }.filter { it.isNotEmpty() }.distinct().take(3)
        fun picture(t: Track) = tiles.firstOrNull { YouTubeMusic.squash(it.title) == YouTubeMusic.squash(t.primaryArtist) }?.imageUrl ?: t.imageUrl
        fun mix(title: String, subtitle: String, cover: String, songs: List<Track>, image: String?, hue: Int) =
            HomeItem(ItemKind.Mix, title, subtitle, id = songs.first().videoId, imageUrl = CoverUrls.mix(cover, image, hue), tracks = songs)

        // ---- Your Mixes: a discovery mix, then Daily Mixes
        val daily = radios.awaitAll()
        val byArtist = artistRadios.awaitAll()
        val sources = (daily + byArtist).filter { it.isNotEmpty() }
        val discover = mutableListOf<Track>()
        val perArtist = HashMap<String, Int>()
        val seenTitles = HashSet<String>()
        for (round in 0 until 50) for (src in sources) {
            val t = src.getOrNull(round) ?: continue
            val who = YouTubeMusic.squash(t.primaryArtist)
            if (t.videoId in knownSongs || who in knownArtists || (perArtist[who] ?: 0) >= 2 || !seenTitles.add(Prefs.titleKey(t))) continue
            perArtist[who] = (perArtist[who] ?: 0) + 1
            if (discover.size < 30) discover += t
        }
        val mixes = mutableListOf<HomeItem>()
        if (discover.size >= 8) mixes += mix("Discover Mix", "New to you: " + names(discover).joinToString(", "), "DISCOVER", discover, discover.first().imageUrl, 0)
        daily.forEachIndexed { i, songs ->
            if (songs.size <= 5) return@forEachIndexed
            val n = mixes.count { it.title.startsWith("Daily") } + 1
            mixes += mix("Daily Mix $n", names(songs).joinToString(", ").ifEmpty { "Songs like ${seeds[i].title}" }, "MIX|$n", songs, picture(seeds[i]), n)
        }

        val out = mutableListOf<HomeSection>()
        if (mixes.isNotEmpty()) out += HomeSection("Your Mixes", "Built from what you play, new every day", mixes)
        if (discover.size >= 4) out += HomeSection("Songs you might like", "Based on the artists you listen to",
            discover.take(12).let { list -> list.mapIndexed { i, t -> HomeItem(ItemKind.Track, t.title, t.artist, imageUrl = t.imageUrl, tracks = list, index = i) } },
            asList = true)

        // ---- More mixes: what you can't stop playing, favourites you haven't played in a while, your top artists'
        val more = mutableListOf<HomeItem>()
        val month = System.currentTimeMillis() - 30 * 86_400_000L
        val lately = history.filter { it.atMs >= month }
        val repeat = lately.filter { it.listenedMs >= 60_000 }.groupBy { it.track.videoId }.filter { it.value.size >= 2 }
            .entries.sortedByDescending { it.value.size }.map { it.value.first().track }.filter { !Prefs.isHidden(it) }.take(30)
        if (repeat.size >= 8) more += mix("On Repeat", names(repeat).joinToString(", "), "ON\nREPEAT", repeat, repeat.first().imageUrl, 3)
        val heard = lately.mapTo(HashSet()) { it.track.videoId }
        val rewind = (liked + history.filter { it.atMs < month && it.listenedMs >= 90_000 }.map { it.track })
            .distinctBy { it.videoId }.filter { it.videoId !in heard && !Prefs.isHidden(it) }
            .shuffled(java.util.Random(System.currentTimeMillis() / 86_400_000L)).take(30)
        if (rewind.size >= 8) more += mix("Rewind", names(rewind).joinToString(", "), "REWIND", rewind, rewind.first().imageUrl, 5)
        pages.map { it.await() }.forEachIndexed { i, page ->
            if (page == null || i >= 3) return@forEachIndexed
            val name = page.title
            val yours = (liked + history.map { it.track }).filter { YouTubeMusic.squash(it.primaryArtist) == YouTubeMusic.squash(name) }.distinctBy { it.videoId }.take(12)
            val songs = (yours.zip(byArtist[i]) { a, b -> listOf(a, b) }.flatten() + byArtist[i].drop(yours.size) + yours.drop(byArtist[i].size))
                .distinctBy { it.videoId }.filter { !Prefs.isHidden(it) }.take(30)
            if (songs.size < 8) return@forEachIndexed
            val others = page.sections.firstOrNull { s -> s.items.any { it.kind == ItemKind.Artist } }?.items?.take(2)?.map { it.title }.orEmpty()
            more += mix("$name Mix", if (others.isNotEmpty()) "With ${others.joinToString(", ")} and more" else "Their songs, and some like them",
                artistCoverLines(name), songs, page.imageUrl, 7 + i)
        }
        if (more.isNotEmpty()) out += HomeSection("More mixes for you", "Made by Yesify around your favourites", more)

        // ---- New releases from your artists (this year and last), albums before singles
        val year = Calendar.getInstance().get(Calendar.YEAR)
        fun yearOf(s: String) = Regex("""\b(19|20)\d{2}\b""").findAll(s).lastOrNull()?.value?.toInt()
        val releases = pages.mapIndexedNotNull { rank, d -> d.await()?.let { rank to it } }.flatMap { (rank, page) ->
            page.sections.filter { s -> s.items.any { it.kind == ItemKind.Album } }.flatMap { s ->
                val single = s.title.contains("Single", true)
                s.items.filter { it.kind == ItemKind.Album }.mapNotNull { a ->
                    val y = yearOf(a.subtitle) ?: return@mapNotNull null
                    if (y < year - 1) null else Triple(a.copy(subtitle = "${if (single) "Single" else "Album"} · ${page.title} · $y"), y * 10 - (if (single) 1 else 0), rank)
                }
            }.take(2)
        }.sortedWith(compareByDescending<Triple<HomeItem, Int, Int>> { it.second }.thenBy { it.third }).map { it.first }.distinctBy { it.id }.take(12)
        if (releases.isNotEmpty()) out += HomeSection("New releases for you", "From artists you listen to", releases)

        if (tiles.isNotEmpty()) out += HomeSection("Your top artists", items = tiles)

        // ---- Artists you might like: the ones your top artists' fans listen to
        val mine = tiles.mapTo(HashSet()) { it.id } + knownArtists
        val suggested = mutableListOf<HomeItem>()
        val related = pages.map { it.await() }.map { p -> p?.sections?.firstOrNull { s -> s.items.count { it.kind == ItemKind.Artist } >= 3 }?.items.orEmpty().filter { it.kind == ItemKind.Artist } to p?.title }
        for (round in 0 until 10) for ((list, of) in related) {
            val a = list.getOrNull(round) ?: continue
            if (a.id in mine || YouTubeMusic.squash(a.title) in knownArtists || suggested.any { it.id == a.id } || suggested.size >= 12) continue
            suggested += a.copy(subtitle = "Fans of $of listen to them")
        }
        if (suggested.isNotEmpty()) out += HomeSection("Artists you might like", "Fans of your favourites listen to them", suggested)

        if (recent.isNotEmpty()) out += HomeSection("Recently played", items = recent.mapIndexed { i, t ->
            HomeItem(ItemKind.Track, t.title, t.artist, imageUrl = t.imageUrl, tracks = recent, index = i)
        })
        fans.await().takeIf { it.size >= 4 }?.let {
            out += HomeSection("Community playlists for you", "Made by fans of " + artists.take(3).joinToString(", ") { a -> a.first }, it)
        }
        out += runCatching { explore.await() }.getOrDefault(emptyList()).filter { !it.title.startsWith("Moods") }
        out
    }

    /** An artist's name as the letters on a mix cover: long names on two lines, broken near the middle. */
    private fun artistCoverLines(name: String): String {
        val n = name.uppercase().replace("|", "")
        if (n.length <= 7) return n
        val at = (1 until n.length - 1).filter { n[it] == ' ' }.minByOrNull { kotlin.math.abs(it - n.length / 2) } ?: return n
        return n.substring(0, at) + "\n" + n.substring(at + 1)
    }

    /** Home's big Play: all your mixes together, shuffled. */
    fun playMyMix() {
        val songs = _home.value.sections.flatMap { it.items }.filter { it.kind == ItemKind.Mix && CoverUrls.isOwn(it.imageUrl) }
            .flatMap { it.tracks.orEmpty() }.distinctBy { it.videoId }.filter { !Prefs.isHidden(it) }
            .ifEmpty { library.liked.value }
        if (songs.isEmpty()) { toast("Play or like a few songs first, and your mix fills up from them."); return }
        play(songs.shuffled(), radioAfter = false)
    }

    /** What Home shows: without what you said you're not interested in (Recently played is history, so it stays). */
    fun visibleHome(sections: List<HomeSection>): List<HomeSection> = sections.map { s ->
        if (s.title == "Recently played") s else s.copy(items = s.items.filter { !Prefs.isHidden(it) })
    }.filter { it.items.isNotEmpty() }

    // ---------------------------------------------------------------- Explore

    private val _explore = MutableStateFlow<List<HomeSection>>(emptyList())
    val explore: StateFlow<List<HomeSection>> = _explore
    private val _exploreError = MutableStateFlow<String?>(null)
    val exploreError: StateFlow<String?> = _exploreError

    fun loadExplore() {
        _exploreError.value = null
        viewModelScope.launch {
            try { _explore.value = music.explore() } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _exploreError.value = "Couldn't load Explore (${e.message})."
            }
        }
    }

    // ---------------------------------------------------------------- Search

    private val _search = MutableStateFlow(SearchUi())
    val search: StateFlow<SearchUi> = _search
    private var searchJob: Job? = null

    fun onQueryChange(q: String) {
        _search.value = _search.value.copy(query = q, results = if (q.isBlank()) null else _search.value.results)
    }

    fun runSearch() {
        val q = _search.value.query.trim()
        if (q.isEmpty()) return
        // A pasted Spotify link imports it.
        if (Spotify.parseLink(q) != null) { showImport(q); runImport(); return }
        stacks.getValue(Tab.Search).value = emptyList()
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _search.value = _search.value.copy(loading = true, error = null)
            _search.value = try {
                _search.value.copy(loading = false, results = music.searchAll(q))
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _search.value.copy(loading = false, error = "Search failed: ${e.message}")
            }
        }
    }

    private fun loadBrowse() = viewModelScope.launch {
        runCatching { music.moodsAndGenres() }.getOrNull()?.let { _search.value = _search.value.copy(browse = it) }
    }

    // ---------------------------------------------------------------- playback

    private val _player = MutableStateFlow(PlayerUi())
    val player: StateFlow<PlayerUi> = _player

    /** Plays [list] from [index] on, like tapping a song in a list. */
    fun play(list: List<Track>, index: Int = 0, shuffle: Boolean = false, radioAfter: Boolean = true) {
        val c = controller ?: return
        if (list.isEmpty()) return
        c.shuffleModeEnabled = shuffle
        val start = if (shuffle) list.indices.random() else index
        c.setMediaItems(list.map(PlaybackService::mediaItem), start, 0)
        c.prepare()
        c.play()
        if (list.size == 1 && radioAfter) appendRadio(list[0].videoId)
    }

    /** A song on its own (a search result): it plays, then its radio, as YouTube Music does. */
    fun playSong(track: Track) = play(listOf(track))

    fun playNext(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(track))
        c.addMediaItem(c.currentMediaItemIndex + 1, PlaybackService.mediaItem(track))
    }

    fun addToQueue(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(track))
        c.addMediaItem(PlaybackService.mediaItem(track))
    }

    // ---------------------------------------------------------------- Radio

    private val _radio = MutableStateFlow(RadioUi())
    val radio: StateFlow<RadioUi> = _radio

    /** Stations from what you play: the songs themselves right away, your top artists once found. */
    private fun loadRadio() {
        val seeds = (library.topTracks(max = 5) + library.liked.value.take(5)).distinctBy { it.videoId }
        _radio.value = _radio.value.copy(seed = _radio.value.seed?.takeIf { s -> seeds.any { it.videoId == s.videoId } } ?: seeds.randomOrNull(),
            songs = library.recentTracks(12))
        // Reuse Home's artists when it has them; otherwise look them up.
        val known = _home.value.sections.firstOrNull { it.title == "Your top artists" }?.items
        if (known != null) { _radio.value = _radio.value.copy(artists = known); return }
        if (_radio.value.artists.isNotEmpty()) return
        viewModelScope.launch {
            val found = coroutineScope {
                library.topArtists(max = 8).map { (name, _) -> async { runCatching { music.findArtist(name) }.getOrNull() } }.awaitAll()
            }.filterNotNull().distinctBy { it.id }
            _radio.value = _radio.value.copy(artists = found)
        }
    }

    /** Your Station: the radio of one of your most-played songs, or of today's top trending song. */
    fun playYourStation() = viewModelScope.launch {
        if (_radio.value.starting) return@launch
        _radio.value = _radio.value.copy(starting = true)
        try {
            val seed = _radio.value.seed
                ?: music.explore().firstOrNull { s -> s.items.any { it.kind == ItemKind.Track } }
                    ?.items?.firstOrNull { it.kind == ItemKind.Track }?.let { it.tracks?.getOrNull(it.index) }
            if (seed != null) runCatching { music.radio(seed.videoId) }.getOrNull()?.let { play(it) }
        } finally {
            _radio.value = _radio.value.copy(starting = false)
        }
    }

    /** An artist's Mix: their songs and artists like them, as YouTube Music builds it. */
    fun startArtistRadio(artist: HomeItem) = viewModelScope.launch {
        val id = artist.id ?: return@launch
        val page = runCatching { music.artist(id) }.getOrNull() ?: return@launch
        val songs = runCatching { music.radio(page.radioVideoId, page.radioPlaylistId) }.getOrNull()
        if (!songs.isNullOrEmpty()) play(songs) else if (page.songs.isNotEmpty()) play(page.songs, shuffle = true)
    }

    /** A radio saved in a playlist (a song's or artist's radio, a mix, Your Station): starts it. */
    fun playRadio(item: HomeItem) = viewModelScope.launch {
        val songs = runCatching { radioSongs(item.id.orEmpty()) }.getOrNull()
        if (songs.isNullOrEmpty()) toast("Couldn't start ${item.title}") else play(songs)
    }

    private suspend fun radioSongs(spec: String, max: Int = 60): List<Track> = when {
        spec == "you" -> {
            val seed = _radio.value.seed ?: (library.topTracks(max = 5) + library.liked.value.take(5)).randomOrNull()
                ?: library.recentTracks(1).firstOrNull()
            seed?.let { music.radio(it.videoId, max = max) } ?: emptyList()
        }
        spec.startsWith("a:") -> {
            val page = music.artist(spec.removePrefix("a:"))
            runCatching { music.radio(page.radioVideoId, page.radioPlaylistId, max) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: page.songs.shuffled()
        }
        spec.startsWith("m:") -> {
            val parts = spec.removePrefix("m:").split(':', limit = 2)
            music.radio(parts[0].ifEmpty { null }, parts.getOrNull(1)?.ifEmpty { null }, max)
        }
        else -> emptyList()
    }

    fun startRadio(track: Track) = viewModelScope.launch {
        val songs = runCatching { music.radio(track.videoId) }.getOrNull() ?: return@launch
        play(songs)
    }

    fun playPageRadio(page: MusicPage) = viewModelScope.launch {
        val songs = runCatching { music.radio(page.radioVideoId, page.radioPlaylistId) }.getOrNull() ?: return@launch
        play(songs)
    }

    private fun appendRadio(videoId: String) = viewModelScope.launch {
        val more = runCatching { music.radio(videoId) }.getOrNull() ?: return@launch
        val c = controller ?: return@launch
        if (c.mediaItemCount == 0 || c.getMediaItemAt(0).mediaId != videoId) return@launch // another song was picked meanwhile
        val have = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }.toSet()
        c.addMediaItems(more.filter { it.videoId !in have && !Prefs.isHidden(it) }.map(PlaybackService::mediaItem))
    }

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    // After a song that wouldn't play, the player waits: moving on starts it again.
    fun next() { controller?.run { seekToNextMediaItem(); if (playbackState == Player.STATE_IDLE) { prepare(); play() } } }
    fun previous() { controller?.run { seekToPrevious(); if (playbackState == Player.STATE_IDLE) { prepare(); play() } } }
    fun seekTo(ms: Long) { controller?.seekTo(ms); refresh() }
    fun jumpTo(index: Int) { controller?.run { seekTo(index, 0); play() } }
    fun removeFromQueue(index: Int) { controller?.removeMediaItem(index) }
    fun moveInQueue(from: Int, to: Int) { controller?.moveMediaItem(from, to) }

    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    // ---------------------------------------------------------------- library

    val liked get() = library.liked
    val saved get() = library.saved

    fun toggleLike(track: Track) {
        library.toggleLike(track)
        // An open Liked Songs page follows along.
        for (s in stacks.values) s.value = s.value.map {
            if (it.request.liked) it.copy(page = it.page?.copy(songs = library.liked.value)) else it
        }
    }

    fun isSaved(item: HomeItem) = library.isSaved(item.id)

    /** Saves (or removes) an album, playlist or artist from a tile's menu. */
    fun toggleSave(item: HomeItem) {
        val now = library.toggleSave(item.asEntryForLibrary())
        toast(if (now) "Saved to Library" else "Removed from Library")
    }

    private fun HomeItem.asEntryForLibrary() = copy(tracks = if (id?.startsWith("sp:") == true) tracks else null, index = 0)

    fun toggleSave(page: MusicPage) {
        // Imported playlists only exist here: their songs are kept with them.
        val own = page.id?.startsWith("sp:") == true
        library.toggleSave(HomeItem(page.kind, page.title, page.subtitle, page.id, imageUrl = page.imageUrl, tracks = if (own) page.songs else null))
    }

    // ---------------------------------------------------------------- not interested

    /** A song you don't want: off Home and out of mixes and radios from now on; skipped if it's playing. */
    fun notInterested(track: Track) {
        Prefs.hide(track)
        dropHidden()
        toast("You won't get “${track.title}” in your mixes")
    }

    /** A Home tile you don't want (an artist: none of their songs in mixes either). */
    fun notInterested(item: HomeItem) {
        Prefs.hide(item)
        dropHidden()
        toast(if (item.kind == ItemKind.Artist) "You won't get ${item.title} on Home or in mixes" else "Removed from Home")
    }

    /** Takes turned-down songs out of what's queued up next (and skips the playing one). */
    private fun dropHidden() {
        val c = controller ?: return
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (i == c.currentMediaItemIndex) continue
            if (Prefs.isHidden(PlaybackService.trackOf(c.getMediaItemAt(i)))) c.removeMediaItem(i)
        }
        c.currentMediaItem?.let { if (Prefs.isHidden(PlaybackService.trackOf(it)) && c.hasNextMediaItem()) next() }
    }

    fun clearNotInterested() { Prefs.clearHidden(); toast("Cleared") }

    fun clearHistory() {
        library.clearHistory()
        _home.value = _home.value.copy(stats = null)
        toast("Listening history cleared")
    }

    fun removeAllDownloads() = Downloads.remove(Downloads.tracks.value.map { it.videoId })

    // ---------------------------------------------------------------- your playlists

    val playlists = library.playlists

    private val _playlistDialog = MutableStateFlow<PlaylistDialog?>(null)
    val playlistDialog: StateFlow<PlaylistDialog?> = _playlistDialog

    private val startedAt = System.nanoTime() // older player notices were for a previous screen
    private val _toast = MutableStateFlow<Toast?>(null)
    val toast: StateFlow<Toast?> = _toast
    fun toast(text: String) { _toast.value = Toast(text) }
    fun clearToast(t: Toast) { if (_toast.value == t) _toast.value = null }

    /** Asks for a name; [adding] (already made an entry) goes in it once it's made. */
    fun newPlaylist(adding: HomeItem? = null) {
        _playlistDialog.value = PlaylistDialog.New(adding, "My playlist ${playlists.value.size + 1}")
    }

    fun renamePlaylist(pl: UserPlaylist) { _playlistDialog.value = PlaylistDialog.Rename(pl.id, pl.name) }
    fun askDeletePlaylist(pl: UserPlaylist) { _playlistDialog.value = PlaylistDialog.Delete(pl.id, pl.name) }
    fun dismissPlaylistDialog() { _playlistDialog.value = null }

    fun createPlaylist(name: String, adding: HomeItem?) {
        _playlistDialog.value = null
        val pl = library.createPlaylist(name)
        if (adding == null) { openUserPlaylist(pl); return }
        viewModelScope.launch {
            library.addTo(pl.id, withSongs(adding))
            toast("Added to ${pl.name}")
        }
    }

    fun confirmRename(id: String, name: String) {
        _playlistDialog.value = null
        library.renamePlaylist(id, name)
    }

    fun confirmDelete(id: String) {
        _playlistDialog.value = null
        val name = library.playlist(id)?.name
        library.deletePlaylist(id)
        for (s in stacks.values) s.value = s.value.filter { it.request.id != id }
        name?.let { toast("Deleted $it") }
    }

    fun addToPlaylist(pl: UserPlaylist, entry: HomeItem) {
        if (entry.id == pl.id) { toast("A playlist can't go inside itself"); return }
        if (pl.entries.any { it.entryKey == entry.entryKey }) { toast("Already in ${pl.name}"); return }
        viewModelScope.launch {
            if (library.addTo(pl.id, withSongs(entry))) toast("Added to ${pl.name}") else toast("Already in ${pl.name}")
        }
    }

    /** A radio keeps the songs it has right now (shown under it, playable offline once downloaded). */
    private suspend fun withSongs(entry: HomeItem): HomeItem {
        if (entry.kind != ItemKind.Radio || !entry.tracks.isNullOrEmpty()) return entry
        val songs = runCatching { radioSongs(entry.id.orEmpty(), max = RADIO_SONGS) }.getOrNull()
        return if (songs.isNullOrEmpty()) entry else entry.copy(tracks = songs)
    }

    /** "Get new songs": the radio's songs as it plays them now. */
    fun refreshRadio(pl: UserPlaylist, e: HomeItem) = viewModelScope.launch {
        val songs = runCatching { radioSongs(e.id.orEmpty(), max = RADIO_SONGS) }.getOrNull()
        if (songs.isNullOrEmpty()) { toast("Couldn't reach ${e.title}"); return@launch }
        library.updateEntry(pl.id, e.entryKey, e.copy(tracks = songs))
        toast("New songs for ${e.title}")
    }

    /**
     * Adds to a saved YouTube Music playlist or an imported one: songs as they are, and a radio, album
     * or playlist as its songs (they're lists of songs). Saved YouTube Music playlists keep theirs
     * coming from YouTube, with yours after them.
     */
    fun addToSaved(target: HomeItem, entry: HomeItem) {
        val id = target.id ?: return
        viewModelScope.launch {
            val songs = runCatching {
                if (entry.kind == ItemKind.Radio) entry.tracks ?: radioSongs(entry.id.orEmpty(), max = RADIO_SONGS)
                else songsOf(entry, mutableSetOf())
            }.getOrDefault(emptyList())
            if (songs.isEmpty()) { toast(if (entry.kind == ItemKind.Category) "Genres can't go in ${target.title}" else "Couldn't get the songs"); return@launch }
            val added = library.appendToSaved(id, songs)
            if (added.isEmpty()) { toast("Already in ${target.title}"); return@launch }
            toast(if (added.size == 1) "Added to ${target.title}" else "Added ${added.size} songs to ${target.title}")
            // An open page of it follows along.
            for (st in stacks.values) st.value = st.value.map {
                if (it.request.id == id) it.copy(page = it.page?.copy(songs = (it.page.songs + added).distinctBy { t -> t.videoId })) else it
            }
        }
    }

    /** Takes a song you added out of a saved or imported playlist. */
    fun removeFromSaved(id: String, track: Track) {
        library.removeFromSaved(id, track.videoId)
        for (st in stacks.values) st.value = st.value.map {
            if (it.request.id == id) it.copy(page = it.page?.copy(songs = it.page.songs.filter { t -> t.videoId != track.videoId })) else it
        }
    }

    /** Whether [track] on the page of saved playlist [id] is one you can take out (imported, or added by you). */
    fun canRemoveFromSaved(id: String?, track: Track): Boolean {
        val item = library.saved.value.firstOrNull { it.id == id && it.kind == ItemKind.Playlist } ?: return false
        return item.tracks.orEmpty().any { it.videoId == track.videoId }
    }

    fun removeEntry(pl: UserPlaylist, index: Int) = library.removeEntry(pl.id, index)
    fun moveEntry(pl: UserPlaylist, from: Int, to: Int) = library.moveEntry(pl.id, from, to)

    fun openUserPlaylist(pl: UserPlaylist) = open(PageRequest(ItemKind.Playlist, pl.id, pl.name))

    /** A tapped entry: a song plays the playlist from there, a radio starts, the rest open. */
    fun openEntry(pl: UserPlaylist, index: Int) {
        val e = pl.entries.getOrNull(index) ?: return
        when (e.kind) {
            ItemKind.Track -> playEntries(pl.entries, index)
            ItemKind.Radio -> playRadio(e)
            ItemKind.Playlist -> if (UserPlaylist.isOwn(e.id)) library.playlist(e.id)?.let(::openUserPlaylist) else openItem(e)
            else -> openItem(e)
        }
    }

    // The songs of albums, playlists and artists inside yours, once looked up (for Download and Play).
    private val _entrySongs = MutableStateFlow<Map<String, List<Track>>>(emptyMap())
    val entrySongs: StateFlow<Map<String, List<Track>>> = _entrySongs

    /** The songs an entry stands for that are known without asking YouTube Music. */
    fun knownSongs(e: HomeItem, cache: Map<String, List<Track>>, seen: MutableSet<String> = mutableSetOf()): List<Track> {
        val id = e.id
        return when (e.kind) {
            ItemKind.Track -> listOfNotNull(e.tracks?.getOrNull(e.index))
            ItemKind.Category -> emptyList()
            ItemKind.Playlist -> when {
                UserPlaylist.isOwn(id) -> if (!seen.add(id!!)) emptyList() else library.playlist(id)?.entries?.flatMap { knownSongs(it, cache, seen) }.orEmpty()
                id == "liked" -> library.liked.value
                id == DOWNLOADS -> Downloads.tracks.value
                else -> e.tracks ?: cache[e.entryKey].orEmpty()
            }
            else -> e.tracks ?: cache[e.entryKey].orEmpty()
        }
    }

    /**
     * When a playlist of yours opens: radios added before they kept their songs get them now, and the
     * songs of albums and playlists in it are looked up, so Download and Play have them all.
     */
    fun resolveEntries(pl: UserPlaylist, seen: MutableSet<String> = mutableSetOf()) {
        if (!seen.add(pl.id)) return
        for (e in pl.entries) {
            when {
                e.kind == ItemKind.Radio && e.tracks.isNullOrEmpty() -> viewModelScope.launch {
                    val songs = runCatching { radioSongs(e.id.orEmpty(), max = RADIO_SONGS) }.getOrNull()
                    if (!songs.isNullOrEmpty()) library.updateEntry(pl.id, e.entryKey, e.copy(tracks = songs))
                }
                e.kind == ItemKind.Playlist && UserPlaylist.isOwn(e.id) -> library.playlist(e.id)?.let { resolveEntries(it, seen) }
                e.kind in setOf(ItemKind.Album, ItemKind.Artist, ItemKind.Playlist, ItemKind.Mix) && e.tracks == null &&
                    e.id != "liked" && e.id != DOWNLOADS && e.entryKey !in _entrySongs.value -> viewModelScope.launch {
                    runCatching { songsOf(e, mutableSetOf()) }
                }
                else -> Unit
            }
        }
    }

    private var entriesJob: Job? = null

    /**
     * Plays a playlist of yours from entry [from] (song [skip] of it): its songs, and the songs of each
     * radio, album or playlist in it, in order. What's at hand plays at once; the rest joins the queue.
     */
    fun playEntries(entries: List<HomeItem>, from: Int = 0, shuffle: Boolean = false, skip: Int = 0) {
        entriesJob?.cancel()
        entriesJob = viewModelScope.launch {
            val list = entries.drop(from)
            if (list.isEmpty()) return@launch
            val seen = mutableSetOf<String>()
            val parts = list.mapIndexed { i, e ->
                async { runCatching { songsOf(e, seen) }.getOrDefault(emptyList()).let { if (i == 0) it.drop(skip) else it } }
            }
            if (shuffle) {
                val all = parts.awaitAll().flatten()
                if (all.isEmpty()) toast("Nothing to play here yet") else play(all, shuffle = true, radioAfter = false)
                return@launch
            }
            var first: String? = null
            for (part in parts) {
                val songs = part.await()
                if (songs.isEmpty()) continue
                val c = controller ?: return@launch
                if (first == null) {
                    play(songs, radioAfter = false)
                    first = songs[0].videoId
                } else {
                    // Only if what's playing is still this playlist.
                    if (c.mediaItemCount == 0 || c.getMediaItemAt(0).mediaId != first) return@launch
                    c.addMediaItems(songs.map(PlaybackService::mediaItem))
                }
            }
            if (first == null) toast("Couldn't load anything to play")
        }
    }

    /** The songs an entry stands for. A radio: the songs it kept (or a stretch of it, if it has none). */
    private suspend fun songsOf(e: HomeItem, seen: MutableSet<String>): List<Track> {
        val id = e.id
        if (e.kind == ItemKind.Track) return listOfNotNull(e.tracks?.getOrNull(e.index))
        if (e.kind == ItemKind.Radio) return e.tracks ?: radioSongs(id.orEmpty(), max = 25)
        if (e.kind == ItemKind.Playlist && UserPlaylist.isOwn(id)) {
            return if (!seen.add(id!!)) emptyList() // one inside another, inside the first...
            else library.playlist(id)?.entries?.flatMap { songsOf(it, seen) }.orEmpty()
        }
        knownSongs(e, _entrySongs.value).takeIf { it.isNotEmpty() || e.kind == ItemKind.Category || id == "liked" || id == DOWNLOADS }?.let { return it }
        val songs = when (e.kind) {
            ItemKind.Mix -> music.radio(id, e.params)
            ItemKind.Album -> if (id != null) music.album(id).songs else emptyList()
            ItemKind.Artist -> id?.let { music.artist(it).songs } ?: emptyList()
            ItemKind.Playlist -> id?.let { music.playlist(it).songs } ?: emptyList()
            else -> emptyList()
        }
        if (songs.isNotEmpty()) _entrySongs.value = _entrySongs.value + (e.entryKey to songs)
        return songs
    }

    // ---------------------------------------------------------------- lyrics

    private val _lyrics = MutableStateFlow(LyricsUi())
    val lyrics: StateFlow<LyricsUi> = _lyrics
    private var lyricsJob: Job? = null

    private fun loadLyrics(track: Track, durationMs: Long) {
        if (_lyrics.value.videoId == track.videoId) return
        lyricsJob?.cancel()
        _lyrics.value = LyricsUi(track.videoId, loading = true)
        lyricsJob = viewModelScope.launch {
            val lines = runCatching { lyricsService.get(track, durationMs) }.getOrDefault(emptyList())
            if (_lyrics.value.videoId == track.videoId) _lyrics.value = LyricsUi(track.videoId, false, lines)
        }
    }

    // ---------------------------------------------------------------- player state

    private val trackCache = HashMap<String, Track>()
    private var listenTrack: Track? = null
    private var listenedMs = 0L

    init {
        loadHome()
        viewModelScope.launch { Importer.results.collect { onImportResult(it) } }
        // An open Downloads page follows along as songs finish or are removed.
        viewModelScope.launch {
            Downloads.tracks.collect { list ->
                for (s in stacks.values) s.value = s.value.map {
                    if (it.request.id == DOWNLOADS) it.copy(page = it.page?.copy(songs = list)) else it
                }
            }
        }
        viewModelScope.launch {
            val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
            val c = MediaController.Builder(app, token).buildAsync().await()
            controller = c
            launch { PlaybackService.notices.collect { n -> if (n != null && n.at > startedAt) toast(n.text) } }
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = recordListen()
            })
            refresh()
            var last = System.currentTimeMillis()
            while (isActive) {
                delay(250)
                val now = System.currentTimeMillis()
                if (c.isPlaying) { listenedMs += now - last; refresh() }
                last = now
            }
        }
    }

    /** Saves how long the song that was playing was listened to (for Home and its stats). */
    private fun recordListen() {
        listenTrack?.let { library.recordListen(it, listenedMs) }
        listenTrack = controller?.currentMediaItem?.let(PlaybackService::trackOf)
        listenedMs = 0
    }

    private fun refresh() {
        val c = controller ?: return
        val current = c.currentMediaItem?.let(PlaybackService::trackOf)
        if (listenTrack == null && current != null) listenTrack = current
        val queue = (0 until c.mediaItemCount).map { i ->
            val item = c.getMediaItemAt(i)
            QueueEntry(i, trackCache.getOrPut(item.mediaId) { PlaybackService.trackOf(item) })
        }
        val duration = c.duration.takeIf { it > 0 } ?: (current?.durationMs ?: 0)
        _player.value = PlayerUi(
            track = current,
            isPlaying = c.isPlaying,
            isBuffering = c.playbackState == Player.STATE_BUFFERING,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = duration,
            hasNext = c.hasNextMediaItem(),
            queue = queue,
            currentIndex = if (c.mediaItemCount == 0) -1 else c.currentMediaItemIndex,
            shuffle = c.shuffleModeEnabled,
            repeat = when (c.repeatMode) { Player.REPEAT_MODE_ALL -> Repeat.All; Player.REPEAT_MODE_ONE -> Repeat.One; else -> Repeat.Off },
            error = c.playerError?.let { "Couldn't play this song" },
        )
        // Lyrics are matched to the real length of the audio, so wait until it's known.
        if (current != null && c.duration > 0) loadLyrics(current, c.duration)
    }

    override fun onCleared() {
        recordListen()
        controller?.release()
        controller = null
    }
}
