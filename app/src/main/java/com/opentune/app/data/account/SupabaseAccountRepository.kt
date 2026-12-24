package com.opentune.app.data.account

import com.opentune.app.core.common.dispatcher.ApplicationScope
import com.opentune.app.core.config.AccountConfig
import com.opentune.app.domain.model.AccountProblem
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.GoogleIdentity
import com.opentune.app.domain.repository.AccountGone
import com.opentune.app.domain.repository.AccountRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The Melofy account on Supabase. The saved sign-in shows at once, so that a phone without a
 * connection still knows its user, but it is only called confirmed once the server has said so.
 * It ends only when the server says that it has: never because of a lost connection or a fault.
 *
 * One thing happens at a time, and to its end even when the screen has gone: a refresh or a deletion
 * cut short would leave the phone and the server with different ideas.
 */
@Singleton
internal class SupabaseAccountRepository @Inject constructor(
    private val config: AccountConfig,
    private val auth: SupabaseAuth,
    private val sessions: AccountSessions,
    private val clock: Clock,
    private val gone: AccountGone,
    @param:ApplicationScope private val scope: CoroutineScope,
) : AccountRepository, AccountTokens {

    private val mutex = Mutex()
    private var session: AccountSession? = null
    private var confirmedAt: Instant? = null
    private val shown = MutableStateFlow(if (config.isComplete) AccountState.Loading else AccountState.NotSetUp)
    override val state: StateFlow<AccountState> = shown.asStateFlow()

    private val restored = scope.async {
        if (config.isComplete) {
            val saved = sessions.read()?.takeIf { it.project == config.url }
            session = saved
            shown.value = saved?.let { AccountState.SignedIn(it.user.toAccount(), confirmed = false) } ?: AccountState.SignedOut()
        }
    }

    override suspend fun signIn(google: GoogleIdentity): AccountProblem? = alone {
        when (val reply = auth.signIn(google)) {
            is Reply.NoAnswer -> AccountProblem.OFFLINE
            is Reply.Denied -> when (reply.status) {
                TOO_MANY -> AccountProblem.BUSY
                in 400..499 -> AccountProblem.REFUSED
                else -> AccountProblem.SERVICE
            }
            is Reply.Given -> {
                val before = session
                if (sessions.save(reply.value)) {
                    take(reply.value)
                    before?.let(::endOnServer)
                    null
                } else {
                    endOnServer(reply.value)
                    AccountProblem.NOT_SAVED
                }
            }
        }
    }

    override suspend fun check(): AccountProblem? = alone {
        val confirmed = confirmedAt
        if (session == null || (confirmed != null && Duration.between(confirmed, clock.instant()) < TRUSTED_FOR)) return@alone null
        when (val asked = signed(auth::user)) {
            Asked.Ended -> AccountProblem.ENDED
            is Asked.Answered -> when (val reply = asked.reply) {
                is Reply.Given -> {
                    session?.of(reply.value)?.let {
                        sessions.save(it)
                        take(it)
                    }
                    null
                }
                is Reply.NoAnswer -> AccountProblem.OFFLINE
                is Reply.Denied -> AccountProblem.SERVICE
            }
        }
    }

    override suspend fun signOut() {
        alone {
            session?.let {
                forget(ended = false)
                endOnServer(it)
            }
        }
    }

    override suspend fun deleteAccount(): AccountProblem? = alone {
        if (session == null) return@alone AccountProblem.ENDED
        when (val asked = signed(auth::deleteAccount)) {
            Asked.Ended -> AccountProblem.ENDED
            is Asked.Answered -> when (val reply = asked.reply) {
                is Reply.Given -> if (reply.value) deleted() else AccountProblem.NOT_DELETED
                is Reply.Denied -> if (reply.status == TOO_MANY) AccountProblem.BUSY else AccountProblem.NOT_DELETED
                // The account may be gone already, so the server is asked before anything is said.
                is Reply.NoAnswer -> if (reply.sent) afterLostAnswer() else AccountProblem.OFFLINE
            }
        }
    }

    override suspend fun token(owner: String, renewed: Boolean): Reply<String> = alone {
        val now = session?.takeIf { it.user.id == owner } ?: return@alone Reply.Denied(SIGNED_OUT, null)
        if (renewed || now.expiresAt - clock.instant().epochSecond <= EARLY) {
            when (val problem = renew(now)) {
                null -> Unit
                Asked.Ended -> return@alone Reply.Denied(SIGNED_OUT, null)
                is Asked.Answered -> return@alone problem.reply
            }
        }
        session?.let { Reply.Given(it.accessToken) } ?: Reply.Denied(SIGNED_OUT, null)
    }

    private suspend fun afterLostAnswer(): AccountProblem? {
        val reply = auth.user(session?.accessToken ?: return AccountProblem.UNSURE_DELETED)
        return when {
            reply is Reply.Denied && reply.code == USER_GONE -> deleted()
            else -> AccountProblem.UNSURE_DELETED
        }
    }

    private suspend fun deleted(): AccountProblem? {
        session?.let { gone.forget(it.user.id) }
        forget(ended = false)
        return null
    }

    private sealed interface Asked<out T> {
        class Answered<T>(val reply: Reply<T>) : Asked<T>

        /** The server no longer knows the sign-in; it has been forgotten here too. */
        data object Ended : Asked<Nothing>
    }

    /** Asks with a token that is still good: refreshed when it is about to run out, or when the server says it has. */
    private suspend fun <T> signed(ask: suspend (String) -> Reply<T>): Asked<T> {
        val now = session ?: return Asked.Ended
        val fresh = now.expiresAt - clock.instant().epochSecond > EARLY
        if (!fresh) renew(now)?.let { return it }
        val first = ask(session?.accessToken ?: return Asked.Ended)
        if (first !is Reply.Denied) return Asked.Answered(first)
        if (first.saysEnded()) return end(first)
        if (!fresh || first.status !in TOKEN_REFUSED) return Asked.Answered(first)
        renew(now)?.let { return it }
        val second = ask(session?.accessToken ?: return Asked.Ended)
        return if (second is Reply.Denied && second.saysEnded()) end(second) else Asked.Answered(second)
    }

    /** Null when there is a new token. */
    private suspend fun renew(old: AccountSession): Asked<Nothing>? = when (val reply = auth.refresh(old.refreshToken)) {
        is Reply.Given -> {
            session = reply.value
            sessions.save(reply.value)
            null
        }
        // Nothing but the refresh was asked, so what was meant to be asked was never sent.
        is Reply.NoAnswer -> Asked.Answered(Reply.NoAnswer(sent = false))
        is Reply.Denied -> if (reply.saysEnded()) end(reply) else Asked.Answered(reply)
    }

    private fun Reply.Denied.saysEnded() = code in ENDED

    private suspend fun end(answer: Reply.Denied): Asked.Ended {
        if (answer.code == USER_GONE) session?.let { gone.forget(it.user.id) }
        forget(ended = true)
        return Asked.Ended
    }

    private fun take(new: AccountSession) {
        session = new
        confirmedAt = clock.instant()
        shown.value = AccountState.SignedIn(new.user.toAccount(), confirmed = true)
    }

    private suspend fun forget(ended: Boolean) {
        session = null
        confirmedAt = null
        sessions.forget()
        shown.value = AccountState.SignedOut(ended)
    }

    /** Tells the server that a sign-in is over. The phone has forgotten it already, so nobody waits for this. */
    private fun endOnServer(old: AccountSession) {
        scope.launch {
            val token = if (old.expiresAt - clock.instant().epochSecond > EARLY) {
                old.accessToken
            } else {
                (auth.refresh(old.refreshToken) as? Reply.Given)?.value?.accessToken
            }
            token?.let { auth.signOut(it) }
        }
    }

    private suspend fun <T> alone(block: suspend () -> T): T = scope.async {
        restored.await()
        mutex.withLock { block() }
    }.await()

    private companion object {
        const val TOO_MANY = 429
        const val SIGNED_OUT = 401

        /** Seconds before a token runs out that a new one is fetched. */
        const val EARLY = 60L
        const val USER_GONE = "user_not_found"
        val TOKEN_REFUSED = setOf(401, 403)
        val TRUSTED_FOR: Duration = Duration.ofMinutes(5)

        /** The only answers after which the sign-in is really over (Supabase's error codes). */
        val ENDED = setOf(
            "refresh_token_not_found", "refresh_token_already_used", "invalid_grant",
            "session_not_found", "session_expired", USER_GONE, "user_banned",
        )
    }
}
