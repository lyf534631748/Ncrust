package com.takahashirinta.ncrust.network

import com.takahashirinta.ncrust.playlist.PlaylistProblem
import com.takahashirinta.ncrust.playlist.PlaylistRequestException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 歌单读取只按会话纪元判新旧；响应轮换 cookie 不算换账号。 */
class PlaylistReadSessionTest {
    @Test
    fun staleSongDetailResponseIsDiscardedAfterAccountSwitch() = runBlocking {
        val transport = RetrofitClient::class.java.getDeclaredField("plainClient\$delegate").apply { isAccessible = true }
        val delegate = transport.get(null) as Lazy<*>
        val original = delegate.value
        val slot = delegate.javaClass.getDeclaredField("_value").apply { isAccessible = true }
        val paths = mutableListOf<String>()
        val fake = OkHttpClient.Builder().addInterceptor { chain ->
            paths += chain.request().url.encodedPath
            RetrofitClient.updateCookie("MUSIC_U=fixture-next-session")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(
                    """{"code":200,"songs":[{"id":9001,"name":"旧账号曲目","dt":180000}]}"""
                        .toResponseBody("application/json".toMediaType())
                ).build()
        }.build()
        slot.set(delegate, fake)
        try {
            assertEquals(emptyList<SongItem>(), PlaylistApi.getSongsByIds(listOf(9001L)))
            assertEquals(listOf("/eapi/v3/song/detail"), paths)
        } finally {
            slot.set(delegate, original)
            RetrofitClient.updateCookie(null)
        }
    }

    @Test
    fun playlistDetailRejectsCredentialFromAnotherSessionBeforeNetwork() = runBlocking {
        val staleEpoch = RetrofitClient.sessionEpoch() - 1
        val error = try {
            PlaylistApi.getPlaylistDetail(playlistId = 1L, cookieOverride = "MUSIC_U=stale", expectedEpoch = staleEpoch)
            null
        } catch (e: PlaylistRequestException) {
            e
        }
        assertTrue(error?.problem == PlaylistProblem.ACCOUNT_CHANGED)
    }
}
