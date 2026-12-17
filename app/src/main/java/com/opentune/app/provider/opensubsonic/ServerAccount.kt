package com.opentune.app.provider.opensubsonic

import java.net.URI
import java.net.URISyntaxException
import java.security.MessageDigest
import kotlinx.serialization.Serializable

/** The sign-in to the user's server. [address] is an `https` address without a slash at its end. */
@Serializable
internal data class ServerAccount(val address: String, val username: String, val password: String) {

    /**
     * Names this server and user in song ids, so a song is only ever asked of the server it came
     * from. The same sign-in always gives the same key, which tells nothing about either.
     */
    val key: String get() = digest("SHA-256", "$address\n$username").take(KEY_LENGTH)

    /** Never the password, whoever prints it. */
    override fun toString() = "ServerAccount($key)"

    companion object {
        private const val KEY_LENGTH = 16
    }
}

internal sealed interface ServerAddress {
    data class Good(val address: String) : ServerAddress
    data object NotSecure : ServerAddress
    data object Bad : ServerAddress
}

/** What the user typed, as an address that can be used: `https` unless they said otherwise, nothing after the path. */
internal fun readServerAddress(typed: String): ServerAddress {
    val text = typed.trim()
    val uri = try {
        URI(if ("://" in text) text else "https://$text")
    } catch (_: URISyntaxException) {
        return ServerAddress.Bad
    }
    val host = uri.host?.lowercase() ?: return ServerAddress.Bad
    return when {
        uri.scheme.equals("http", ignoreCase = true) -> ServerAddress.NotSecure
        !uri.scheme.equals("https", ignoreCase = true) -> ServerAddress.Bad
        uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null -> ServerAddress.Bad
        else -> {
            val port = if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"
            ServerAddress.Good("https://$host$port${uri.rawPath.orEmpty().trimEnd('/')}")
        }
    }
}

internal fun digest(algorithm: String, text: String): String =
    MessageDigest.getInstance(algorithm).digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
