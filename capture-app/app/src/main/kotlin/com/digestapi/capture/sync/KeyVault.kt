package com.digestapi.capture.sync

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.time.Instant
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Clave de escritura. Al escribirla en un mensaje o en un error no se ve. */
class ServerKey private constructor(val value: String) {
    val ending get() = value.takeLast(ENDING)

    override fun toString() = "ServerKey"

    companion object {
        private const val ENDING = 4
        private val VALID = Regex("[A-Za-z0-9_-]{20,200}")

        /** Nulo si no puede ser una clave, por ejemplo si se ha pegado otra cosa. */
        fun parse(text: String): ServerKey? = text.trim().takeIf { VALID.matches(it) }?.let(::ServerKey)
    }
}

sealed interface KeyState {
    /** Aún no se ha leído. */
    data object Unknown : KeyState
    data object Missing : KeyState

    /** [ending] es lo único que se enseña. Con [refused], el servidor ya no la acepta. */
    data class Saved(val ending: String, val checkedAt: Instant, val refused: Boolean) : KeyState
}

/** Guarda la clave en [file], cifrada con otra que no sale del almacén de Android. */
class KeyVault(private val file: File, private val alias: String = "digestapi-server-key") {
    private class Content(val key: ServerKey, val checkedAt: Instant, val refused: Boolean)

    private val lock = Mutex()
    private val current = MutableStateFlow<KeyState>(KeyState.Unknown)
    val state = current.asStateFlow()

    /** La clave, si hay y el servidor no la ha rechazado. */
    suspend fun read(): ServerKey? = locked { load()?.takeIf { !it.refused }?.key }

    suspend fun save(key: ServerKey, checkedAt: Instant) = locked { store(Content(key, checkedAt, refused = false)) }

    /** El servidor ha rechazado [key]. No hace nada si mientras tanto se ha puesto otra. */
    suspend fun refuse(key: ServerKey) = locked {
        val saved = load()
        if (saved != null && saved.key.value == key.value) store(Content(saved.key, saved.checkedAt, refused = true))
    }

    suspend fun clear() = locked {
        file.delete()
        KeyStore.getInstance(STORE).apply { load(null) }.deleteEntry(alias)
        current.value = KeyState.Missing
    }

    private suspend fun <T> locked(work: () -> T): T = withContext(Dispatchers.IO) { lock.withLock { work() } }

    private fun load(): Content? {
        val content = try {
            if (file.exists()) decrypt(file.readBytes()) else null
        } catch (_: GeneralSecurityException) {
            // Dañado, o el almacén ha perdido su clave: hay que volver a escribirla.
            null
        } catch (_: IOException) {
            null
        }
        show(content)
        return content
    }

    private fun show(content: Content?) {
        current.value = content?.let { KeyState.Saved(it.key.ending, it.checkedAt, it.refused) } ?: KeyState.Missing
    }

    private fun store(content: Content) {
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, secret()) }
        val plain = ByteArrayOutputStream().also { bytes ->
            DataOutputStream(bytes).run {
                writeLong(content.checkedAt.toEpochMilli())
                writeBoolean(content.refused)
                writeUTF(content.key.value)
            }
        }
        val encrypted = cipher.doFinal(plain.toByteArray())
        file.parentFile?.mkdirs()
        val partial = File("${file.path}.tmp")
        partial.writeBytes(cipher.iv + encrypted)
        if (!partial.renameTo(file)) throw IOException("No se puede guardar la clave")
        show(content)
    }

    private fun decrypt(bytes: ByteArray): Content? {
        if (bytes.size <= IV_BYTES) return null
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES)) }
        val plain = cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
        return DataInputStream(ByteArrayInputStream(plain)).run {
            val checkedAt = Instant.ofEpochMilli(readLong())
            val refused = readBoolean()
            ServerKey.parse(readUTF())?.let { Content(it, checkedAt, refused) }
        }
    }

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(KEY_BITS).build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val KEY_BITS = 256
    }
}
