package io.github.wuyhong715.tidetune

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.wuyhong715.tidetune.data.CookieVault
import io.github.wuyhong715.tidetune.engine.CatalogException
import io.github.wuyhong715.tidetune.engine.MusicLibCatalog
import io.github.wuyhong715.tidetune.engine.MusicPlatform
import io.github.wuyhong715.tidetune.engine.PlatformCookie
import io.github.wuyhong715.tidetune.engine.musicHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class MusicLibDeviceTest {
    private val fixture = testApp as FixtureApplication

    @Test fun nativeSearchSendsOnlyTheSelectedPlatformsCookie() = runBlocking(Dispatchers.IO) {
        val vault = fixture.cookies
        try {
            for (platform in MusicPlatform.entries) {
                vault.update(platform, requireNotNull(PlatformCookie.parse("fixture=${platform.key}")))
            }
            for (platform in MusicPlatform.entries) {
                val songs = fixture.musicLib.search(platform, "钢琴")
                assertTrue(songs.isNotEmpty() && songs.all { it.platform == platform && it.page.startsWith("https://") })
                assertEquals(platform, fixture.lastPlatform)
                assertTrue(fixture.receivedTestCookie)
                vault.update(platform, null)
                assertEquals(songs, fixture.musicLib.search(platform, "钢琴"))
                assertFalse(fixture.receivedTestCookie)
            }
        } finally {
            MusicPlatform.entries.forEach { vault.update(it, null) }
        }
    }

    @Test fun keystorePersistsReplacesIsolatesAndClearsCookies() {
        val vault = fixture.cookies
        val a = MusicPlatform.QQ
        val b = MusicPlatform.KUWO
        val secret = "fixture=local-test-only"
        val first = File(fixture.noBackupFilesDir, "musiclib/${a.key}.bin")
        val second = File(fixture.noBackupFilesDir, "musiclib/${b.key}.bin")
        try {
            vault.update(a, requireNotNull(PlatformCookie.parse(secret)))
            val ciphertext = first.readBytes()
            assertFalse(ciphertext.decodeToString().contains(secret))
            assertTrue(CookieVault(fixture).read(a)!!.bytes().contentEquals(secret.toByteArray()))
            vault.update(a, requireNotNull(PlatformCookie.parse(secret)))
            assertFalse(ciphertext.contentEquals(first.readBytes()))
            vault.update(a, requireNotNull(PlatformCookie.parse("fixture=changed")))
            assertTrue(CookieVault(fixture).read(a)!!.bytes().contentEquals("fixture=changed".toByteArray()))
            vault.update(b, requireNotNull(PlatformCookie.parse("fixture=second")))
            second.writeBytes(first.readBytes())
            assertThrows(CatalogException::class.java) { vault.read(b) }
            vault.update(b, null)
            assertNull(vault.read(b))
            assertEquals(setOf(a), vault.configured())
            val changed = first.readBytes()
            vault.update(a, null)
            assertNull(vault.read(a))
            first.writeBytes(changed)
            assertThrows(CatalogException::class.java) { vault.read(a) }
        } finally {
            vault.update(a, null)
            vault.update(b, null)
        }
    }

    @Test fun rejectsSearchRedirectWithoutContactingTheNextHost() {
        val count = AtomicInteger()
        val client = musicHttpClient().newBuilder().followRedirects(true).addInterceptor { chain ->
            count.incrementAndGet()
            chain.proceed(chain.request())
        }.apply {
            // Place the fixture at the HTTP boundary, after all real application interceptors.
            addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(302)
                    .message("Found").body("private diagnostic".toResponseBody())
                    .header("Location", "https://www.kuwo.cn/other").build()
            }
        }.build()
        val helper = File(fixture.applicationInfo.nativeLibraryDir, "libmusiclib.so")
        val search = MusicLibCatalog(helper, client) { PlatformCookie.parse("fixture=redirect") }
        val error = assertThrows(CatalogException::class.java) {
            runBlocking { search.search(MusicPlatform.KUWO, "钢琴") }
        }
        assertEquals("平台要求跳转，已停止请求", error.message)
        assertEquals(1, count.get())
    }
}
