package io.github.wuyhong715.tidetune.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.annotation.WorkerThread
import io.github.wuyhong715.tidetune.engine.CatalogException
import io.github.wuyhong715.tidetune.engine.MusicPlatform
import io.github.wuyhong715.tidetune.engine.PlatformCookie
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** One non-exportable device key and authenticated, no-backup file per search origin. */
internal class CookieVault(context: Context) {
    private val directory = File(context.noBackupFilesDir, "musiclib")
    private val keys by lazy { KeyStore.getInstance(STORE).apply { load(null) } }

    private fun MusicPlatform.file() = AtomicFile(File(directory, "$key.bin"))
    private fun MusicPlatform.alias() = "TideTune.musiclib.v1.$key"
    private fun MusicPlatform.binding() = "${alias()}@$host".toByteArray()
    private fun AtomicFile.present() = baseFile.isFile || File("${baseFile.path}.bak").isFile

    private fun MusicPlatform.secret(create: Boolean): SecretKey {
        val entry = keys.getKey(alias(), null) as? SecretKey
        if (entry != null) return entry
        check(create)
        val spec = KeyGenParameterSpec.Builder(
            alias(), KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec) }.generateKey()
    }

    @WorkerThread
    @Synchronized
    fun configured(): Set<MusicPlatform> = MusicPlatform.entries.filterTo(mutableSetOf()) { it.file().present() }

    @WorkerThread
    @Synchronized
    fun read(platform: MusicPlatform): PlatformCookie? {
        val file = platform.file()
        if (!file.present()) return null
        try {
            val bytes = file.readFully()
            check(bytes.size in (IV_SIZE + 16 + 1)..(IV_SIZE + 16 + PlatformCookie.MAX_LENGTH))
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, platform.secret(false), GCMParameterSpec(128, bytes, 0, IV_SIZE))
            cipher.updateAAD(platform.binding())
            val clear = cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE)
            return try {
                requireNotNull(PlatformCookie.parse(clear.toString(Charsets.US_ASCII)))
            } finally {
                clear.fill(0)
            }
        } catch (_: Exception) {
            throw CatalogException("无法读取此平台的 Cookie，请重新设置或清除")
        }
    }

    @WorkerThread
    @Synchronized
    fun update(platform: MusicPlatform, value: PlatformCookie?) {
        val file = platform.file()
        if (value == null) {
            file.delete()
            check(!file.present())
            keys.deleteEntry(platform.alias())
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, platform.secret(true))
        check(cipher.iv.size == IV_SIZE)
        cipher.updateAAD(platform.binding())
        val clear = value.bytes()
        val sealed = try {
            cipher.iv + cipher.doFinal(clear)
        } finally {
            clear.fill(0)
        }
        val stream = file.startWrite()
        try {
            stream.write(sealed)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
        check(file.readFully().contentEquals(sealed))
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
