package com.opentune.app.provider.opensubsonic

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.remote.safeApiCall
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import java.io.IOException
import java.security.SecureRandom
import javax.inject.Inject
import javax.net.ssl.SSLException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Asks an OpenSubsonic server over the shared client. Every request is signed with a fresh salt, as
 * the protocol asks: the password itself is never sent. Addresses hold that signature, so none is
 * saved, logged or put in an error.
 */
internal class SubsonicClient @Inject constructor(private val http: HttpClient, private val json: Json) {

    private val random = SecureRandom()

    /** The signed address of [method], for what is opened elsewhere: streams, files and covers. */
    fun address(account: ServerAccount, method: String, vararg asking: Pair<String, String>): String {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        return URLBuilder(account.address).apply {
            appendPathSegments("rest", "$method.view")
            parameters.append("u", account.username)
            parameters.append("t", digest("MD5", account.password + salt))
            parameters.append("s", salt)
            parameters.append("v", PROTOCOL)
            parameters.append("c", CLIENT)
            parameters.append("f", "json")
            asking.forEach { (name, value) -> parameters.append(name, value) }
        }.buildString()
    }

    /**
     * The server's answer. A refusal comes as HTTP 200 with an error inside: "not there" becomes
     * `NotFound`, anything else `Unexpected` with the protocol's number ([refusalCode]).
     */
    suspend fun ask(account: ServerAccount, method: String, vararg asking: Pair<String, String>): AppResult<SubsonicAnswer> {
        val answer = send(account, method, asking)
        // To a song that should play, a connection that isn't secure is one that can't be made.
        return if (answer is AppResult.Failure && answer.error == UNTRUSTED) AppResult.Failure(AppError.Network) else answer
    }

    /** Whether the server answers and takes the sign-in. Tells [UNTRUSTED] apart, for the page that connects. */
    suspend fun ping(account: ServerAccount): AppResult<SubsonicAnswer> = send(account, "ping", emptyArray())

    private suspend fun send(account: ServerAccount, method: String, asking: Array<out Pair<String, String>>): AppResult<SubsonicAnswer> {
        var untrusted = false
        val got = safeApiCall {
            try {
                http.get(address(account, method, *asking)).bodyAsText()
            } catch (e: IOException) {
                untrusted = generateSequence<Throwable>(e) { it.cause }.take(CAUSES).any { it is SSLException }
                throw e
            }
        }
        if (untrusted) return AppResult.Failure(UNTRUSTED)
        val text = when (got) {
            is AppResult.Success -> got.value
            // Ktor's own words can hold the address.
            is AppResult.Failure -> return if (got.error is AppError.Unexpected && !got.error.isHttpStatus()) failure(NOT_UNDERSTOOD) else got
        }
        val answer = try {
            json.decodeFromString(SubsonicEnvelope.serializer(), text).answer
        } catch (_: SerializationException) {
            null
        } ?: return failure(NOT_UNDERSTOOD)
        if (answer.status == "ok") return AppResult.Success(answer)
        val code = answer.error?.code ?: 0
        return if (code == NOT_THERE) AppResult.Failure(AppError.NotFound) else failure("$REFUSED$code")
    }

    private fun AppError.isHttpStatus() = (this as? AppError.Unexpected)?.message?.startsWith("HTTP ") == true

    private fun failure(message: String) = AppResult.Failure(AppError.Unexpected(message))

    companion object {
        const val NOT_UNDERSTOOD = "Not an OpenSubsonic answer"
        val UNTRUSTED = AppError.Unexpected("No secure connection")
        private const val CAUSES = 8
        private const val REFUSED = "OpenSubsonic error "
        private const val PROTOCOL = "1.16.1"
        private const val CLIENT = "Melofy"
        private const val NOT_THERE = 70
        private const val SALT_BYTES = 12

        fun AppError.refusalCode(): Int? =
            (this as? AppError.Unexpected)?.message?.takeIf { it.startsWith(REFUSED) }?.removePrefix(REFUSED)?.toIntOrNull()
    }
}
