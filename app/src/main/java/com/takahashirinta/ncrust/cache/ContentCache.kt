package com.takahashirinta.ncrust.cache

import androidx.collection.LruCache
import com.takahashirinta.ncrust.network.PlaylistApi
import com.takahashirinta.ncrust.network.RetrofitClient
import com.takahashirinta.ncrust.network.SongItem
import com.takahashirinta.ncrust.network.model.AlbumDetailResponse
import com.takahashirinta.ncrust.network.model.ArtistAlbumsResponse
import com.takahashirinta.ncrust.playlist.PlaylistLibrary

// In-memory 缓存网络加载内容。进程存活期间常驻，进程被杀后失效。
//
// 目的：消除"空屏 -> spinner -> 内容跳变"的 UX。
// 新的加载策略：
//   1. 屏幕进入时读缓存作为初始 state，有则直接渲染。
//   2. 无论是否命中缓存，后台都发起刷新请求。
//   3. 请求返回后写回缓存，UI 层用 Crossfade 平滑替换。
//
// 与 LibraryManager 的区别：LibraryManager 是用户主动收藏的持久化数据（SharedPreferences），
// ContentCache 是网络加载的临时数据快照，不需要持久化。
//
// 详情页 cache 用 LruCache(32) 封顶，避免低端机无界增长导致 OOM。
// 首页和库页的快照各保留一份，不按历史账号累计。
object ContentCache {
    private class SessionSnapshot<T : Any> {
        private data class Entry<T>(val epoch: Int, val value: T)
        @Volatile private var entry: Entry<T>? = null

        fun get(epoch: Int = RetrofitClient.sessionEpoch()): T? =
            entry?.takeIf { it.epoch == epoch && epoch == RetrofitClient.sessionEpoch() }?.value

        @Synchronized
        fun put(epoch: Int, value: T, onlyIfAbsent: Boolean = false) {
            if (epoch != RetrofitClient.sessionEpoch() || (onlyIfAbsent && entry?.epoch == epoch)) return
            entry = Entry(epoch, value)
        }

        @Synchronized
        fun clear() { entry = null }
    }

    // ── 首页 ─────────────────────────────────────────────────────────
    private val dailySongs = SessionSnapshot<List<SongItem>>()
    private val recommendPlaylists = SessionSnapshot<List<PlaylistApi.PlaylistCard>>()
    private val profile = SessionSnapshot<PlaylistApi.UserProfile>()
    private val homeWarmedUpAt = SessionSnapshot<Long>()
    val homeDailySongs: List<SongItem>? get() = dailySongs.get()
    val homeRecommendPlaylists: List<PlaylistApi.PlaylistCard>? get() = recommendPlaylists.get()
    val userProfile: PlaylistApi.UserProfile? get() = profile.get()
    @Volatile var homeNewSongs: List<SongItem>? = null

    fun putHomeDailySongs(epoch: Int, songs: List<SongItem>, fromWarmup: Boolean = false) {
        if (songs.isNotEmpty()) dailySongs.put(epoch, songs, onlyIfAbsent = fromWarmup)
    }

    fun putHomeRecommendPlaylists(epoch: Int, playlists: List<PlaylistApi.PlaylistCard>, fromWarmup: Boolean = false) {
        recommendPlaylists.put(epoch, playlists, onlyIfAbsent = fromWarmup)
    }

    fun putHomeProfile(epoch: Int, value: PlaylistApi.UserProfile) { profile.put(epoch, value) }

    fun markHomeWarmed(epoch: Int) { homeWarmedUpAt.put(epoch, System.currentTimeMillis()) }

    /** 换会话后即使上一轮刚完成预热，也必须重新取当前会话的内容。 */
    fun isHomeFresh(ttlMs: Long = 15_000L): Boolean =
        homeWarmedUpAt.get()?.let { System.currentTimeMillis() - it < ttlMs } == true

    // ── 库页 ─────────────────────────────────────────────────────────
    private val libraryPlaylists = SessionSnapshot<PlaylistLibrary>()
    fun getLibraryPlaylists(epoch: Int): PlaylistLibrary? = libraryPlaylists.get(epoch)
    fun putLibraryPlaylists(epoch: Int, value: PlaylistLibrary) {
        if (value.ownerId > 0 && value.collection.complete) libraryPlaylists.put(epoch, value)
    }

    // ── 详情页（按 ID 缓存，LRU 32 项封顶） ──────────────────────────
    private val albumCache = LruCache<Long, AlbumDetailResponse>(32)
    private val playlistCache = LruCache<Long, List<SongItem>>(32)
    private val artistCache = LruCache<Long, ArtistAlbumsResponse>(32)

    fun getAlbum(id: Long): AlbumDetailResponse? = albumCache[id]
    fun putAlbum(id: Long, data: AlbumDetailResponse) { albumCache.put(id, data) }

    fun getPlaylistSongs(id: Long): List<SongItem>? = playlistCache[id]
    fun putPlaylistSongs(id: Long, data: List<SongItem>) { playlistCache.put(id, data) }
    fun invalidatePlaylist(id: Long) { playlistCache.remove(id) }

    fun getArtistAlbums(id: Long): ArtistAlbumsResponse? = artistCache[id]
    fun putArtistAlbums(id: Long, data: ArtistAlbumsResponse) { artistCache.put(id, data) }

    // 清空所有临时快照（内存压力 / 手动清缓存）。
    fun clearAll() {
        dailySongs.clear()
        recommendPlaylists.clear()
        profile.clear()
        homeWarmedUpAt.clear()
        libraryPlaylists.clear()
        homeNewSongs = null
        albumCache.evictAll()
        playlistCache.evictAll()
        artistCache.evictAll()
    }
}
