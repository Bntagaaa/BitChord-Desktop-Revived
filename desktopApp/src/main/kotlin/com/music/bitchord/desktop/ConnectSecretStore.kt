package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectCrypto
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.prefs.Preferences
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Protected local storage for Cross Control secrets (identity private key, pairing PIN,
 * paired client tokens, and saved phone tokens).
 *
 * - On Windows: encrypts values with the current user's DPAPI via [DesktopWindowsCrypto].
 * - On macOS/Linux: stores values encrypted with a user-only (`0600`) AES-256-GCM master key
 *   inside a `0700` directory under the user's home folder (`~/.bitchord/connect-secrets`).
 *
 * Also supports one-time migration from legacy plaintext [Preferences] keys, removing the
 * plaintext entry once persisted securely.
 */
internal class ConnectSecretStore(
    private val dir: Path = defaultSecretsDir(),
) {
    private val lock = Any()
    private val safeKeyRegex = Regex("^[A-Za-z0-9_.-]{1,80}$")

    fun getString(key: String): String? = synchronized(lock) {
        validateKey(key)
        val file = dir.resolve("$key.sec")
        if (!Files.exists(file)) return@synchronized null
        val blob = runCatching { Files.readAllBytes(file) }.getOrNull() ?: return@synchronized null
        val plain = unseal(blob) ?: return@synchronized null
        String(plain, StandardCharsets.UTF_8)
    }

    fun putString(key: String, value: String) = synchronized(lock) {
        validateKey(key)
        ensurePrivateDir()
        val sealed = seal(value.toByteArray(StandardCharsets.UTF_8))
        val file = dir.resolve("$key.sec")
        writePrivateBytes(file, sealed)
    }

    fun remove(key: String) = synchronized(lock) {
        validateKey(key)
        runCatching { Files.deleteIfExists(dir.resolve("$key.sec")) }
    }

    /**
     * Reads [key] from [ConnectSecretStore]; if absent and present in legacy [prefs],
     * migrates it into protected storage and deletes the plaintext [prefs] entry.
     */
    fun getOrMigrate(prefs: Preferences, key: String): String? = synchronized(lock) {
        getString(key)?.let { return@synchronized it }
        val legacy = prefs.get(key, null) ?: return@synchronized null
        runCatching {
            putString(key, legacy)
            prefs.remove(key)
            prefs.flush()
        }
        legacy
    }

    private fun seal(plain: ByteArray): ByteArray {
        if (DesktopPlatform.isWindows) {
            val dpapi = DesktopWindowsCrypto.protect(plain)
            if (dpapi != null) {
                return byteArrayOf(FORMAT_DPAPI) + dpapi
            }
        }
        val masterKey = loadOrCreateMasterKey()
        val iv = ConnectCrypto.randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(masterKey, "AES"), GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plain)
        return byteArrayOf(FORMAT_AES_GCM) + iv + ct
    }

    private fun unseal(blob: ByteArray): ByteArray? {
        if (blob.isEmpty()) return null
        return when (blob[0]) {
            FORMAT_DPAPI -> {
                val payload = blob.copyOfRange(1, blob.size)
                DesktopWindowsCrypto.unprotect(payload)
            }
            FORMAT_AES_GCM -> {
                if (blob.size < 1 + 12 + 16) return null
                val masterKey = loadMasterKeyOrNull() ?: return null
                val iv = blob.copyOfRange(1, 13)
                val ct = blob.copyOfRange(13, blob.size)
                runCatching {
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(masterKey, "AES"), GCMParameterSpec(128, iv))
                    cipher.doFinal(ct)
                }.getOrNull()
            }
            else -> null
        }
    }

    private fun loadMasterKeyOrNull(): ByteArray? {
        val keyFile = dir.resolve(".master.key")
        if (!Files.exists(keyFile)) return null
        return runCatching { Files.readAllBytes(keyFile) }.getOrNull()?.takeIf { it.size == 32 }
    }

    private fun loadOrCreateMasterKey(): ByteArray {
        loadMasterKeyOrNull()?.let { return it }
        ensurePrivateDir()
        val generated = ConnectCrypto.randomBytes(32)
        writePrivateBytes(dir.resolve(".master.key"), generated)
        return generated
    }

    private fun ensurePrivateDir() {
        if (!Files.exists(dir)) {
            Files.createDirectories(dir)
        }
        runCatching {
            if (!DesktopPlatform.isWindows) {
                Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"))
            }
        }
    }

    private fun writePrivateBytes(path: Path, data: ByteArray) {
        Files.write(
            path,
            data,
            StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE,
        )
        runCatching {
            if (!DesktopPlatform.isWindows) {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
            }
        }
    }

    private fun validateKey(key: String) {
        require(safeKeyRegex.matches(key)) { "Invalid secret key name: $key" }
    }

    companion object {
        private const val FORMAT_DPAPI: Byte = 1
        private const val FORMAT_AES_GCM: Byte = 2

        val shared: ConnectSecretStore by lazy { ConnectSecretStore() }

        private fun defaultSecretsDir(): Path {
            val home = System.getProperty("user.home").orEmpty().ifBlank { "." }
            return Path.of(home, ".bitchord", "connect-secrets")
        }
    }
}
