package com.opentune.app.provider.opensubsonic

import com.opentune.app.domain.repository.CoverAddresses
import java.net.URLDecoder
import java.net.URLEncoder
import javax.inject.Inject

/**
 * A cover on the user's server, as it is kept in the library and the queue:
 * `opensubsonic-cover://<server>/<cover>`. It holds no sign-in, so a saved song or a backup never does.
 */
internal data class ServerCover(val server: String, val id: String) {

    fun toUrl(): String = "$SCHEME$server/${URLEncoder.encode(id, UTF_8)}"

    companion object {
        private const val SCHEME = "opensubsonic-cover://"
        private const val UTF_8 = "UTF-8"

        fun parse(url: String): ServerCover? {
            if (!url.startsWith(SCHEME)) return null
            val rest = url.removePrefix(SCHEME)
            val server = rest.substringBefore('/')
            val id = runCatching { URLDecoder.decode(rest.substringAfter('/', ""), UTF_8) }.getOrNull()
            return if (server.isEmpty() || id.isNullOrEmpty()) null else ServerCover(server, id)
        }
    }
}

/** Signs a cover's address just before it is loaded. */
internal class SignedCovers @Inject constructor(
    private val accounts: ServerAccounts,
    private val client: SubsonicClient,
) : CoverAddresses {

    override suspend fun resolve(url: String): String? {
        val cover = ServerCover.parse(url) ?: return url
        val account = accounts.current()?.takeIf { it.key == cover.server } ?: return null
        return client.address(account, "getCoverArt", "id" to cover.id, "size" to SIZE)
    }

    private companion object {
        /** About as large as the player shows one. */
        const val SIZE = "600"
    }
}
