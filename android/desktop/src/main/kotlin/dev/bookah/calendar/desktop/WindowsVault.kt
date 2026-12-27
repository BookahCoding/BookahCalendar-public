package dev.bookah.calendar.desktop

import com.sun.jna.platform.win32.Crypt32Util
import dev.bookah.calendar.data.Vault
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Properties

/**
 * Secrets in a small file, each one encrypted by Windows for this Windows user (DPAPI): another user or another PC cannot read them.
 * A value that cannot be decrypted is treated as absent, so the app asks to sign in again.
 */
class WindowsVault(private val file: File) : Vault {
    private fun load() = Properties().apply { if (file.isFile) runCatching { file.inputStream().use { load(it) } } }

    private fun save(p: Properties) {
        val tmp = File(file.path + ".new")
        tmp.outputStream().use { p.store(it, null) }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    @Synchronized private fun read(name: String): String? = load().getProperty(name)?.let { v ->
        runCatching { Crypt32Util.cryptUnprotectData(Base64.getDecoder().decode(v)).toString(Charsets.UTF_8) }.getOrNull()
    }
    @Synchronized private fun write(name: String, value: String) { save(load().apply { setProperty(name, Base64.getEncoder().encodeToString(Crypt32Util.cryptProtectData(value.toByteArray()))) }) }
    @Synchronized private fun drop(name: String) { val p = load(); if (p.remove(name) != null) save(p) }

    override suspend fun get(name: String) = read(name)
    override suspend fun put(name: String, value: String) = write(name, value)
    override suspend fun remove(name: String) = drop(name)
}
