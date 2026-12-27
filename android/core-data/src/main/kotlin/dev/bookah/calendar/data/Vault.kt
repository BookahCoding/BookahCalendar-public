package dev.bookah.calendar.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Where secrets are kept: the Android Keystore on the phone, Windows' own data protection on the PC. A value that cannot be read is null. */
interface Vault {
    suspend fun get(name: String): String?
    suspend fun put(name: String, value: String)
    suspend fun remove(name: String)
}

/** The signed-in Nextcloud account: three small values in the vault. */
class VaultSessionStore(private val vault: Vault) : SessionStore {
    override suspend fun load(): Session? {
        val server = vault.get("server") ?: return null
        val user = vault.get("user") ?: return null
        val pw = vault.get("secret") ?: return null
        return Session(server, user, pw)
    }

    override suspend fun save(session: Session) {
        vault.put("server", session.server); vault.put("user", session.user); vault.put("secret", session.appPassword)
    }

    override suspend fun clear() {
        vault.remove("server"); vault.remove("user"); vault.remove("secret")
    }
}

/** A read-only iCal feed (Google). The address is the secret, so the whole list is stored encrypted. */
@Serializable
data class FeedConfig(val id: String, val name: String, val url: String, val colorHex: String) {
    override fun toString() = "FeedConfig(id=$id, name=$name, url=***)"   // the address is the secret: never print it
}

/** The list of read-only feeds. A list from the start: The owner may add a second one later. */
class FeedStore(private val vault: Vault) {
    private val json = Json { ignoreUnknownKeys = true }
    private val ser = ListSerializer(FeedConfig.serializer())

    suspend fun load(): List<FeedConfig> =
        vault.get("feeds")?.let { runCatching { json.decodeFromString(ser, it) }.getOrNull() } ?: emptyList()

    suspend fun save(feeds: List<FeedConfig>) {
        if (feeds.isEmpty()) vault.remove("feeds") else vault.put("feeds", json.encodeToString(ser, feeds))
    }
}
