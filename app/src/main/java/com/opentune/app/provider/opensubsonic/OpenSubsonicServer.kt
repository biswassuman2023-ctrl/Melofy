package com.opentune.app.provider.opensubsonic

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ConnectProblem
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.repository.MusicServerRepository
import com.opentune.app.provider.opensubsonic.SubsonicClient.Companion.refusalCode
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Connects and disconnects the user's server. */
internal class OpenSubsonicServer @Inject constructor(
    private val accounts: ServerAccounts,
    private val client: SubsonicClient,
) : MusicServerRepository {

    override val server: Flow<MusicServer?> = accounts.account.map { account -> account?.let { MusicServer(it.address, it.username) } }

    override suspend fun connect(address: String, username: String, password: String): ConnectProblem? {
        val good = when (val read = readServerAddress(address)) {
            is ServerAddress.Good -> read.address
            ServerAddress.NotSecure -> return ConnectProblem.NOT_SECURE
            ServerAddress.Bad -> return ConnectProblem.BAD_ADDRESS
        }
        if (username.isBlank() || password.isEmpty()) return ConnectProblem.NO_SIGN_IN
        val account = ServerAccount(good, username.trim(), password)
        return when (val answer = client.ping(account)) {
            is AppResult.Success -> if (accounts.save(account)) null else ConnectProblem.NOT_SAVED
            is AppResult.Failure -> answer.error.toProblem()
        }
    }

    override suspend fun check(): ConnectProblem? {
        val account = accounts.current() ?: return ConnectProblem.NO_SIGN_IN
        return (client.ping(account) as? AppResult.Failure)?.error?.toProblem()
    }

    override suspend fun disconnect() = accounts.forget()

    private fun AppError.toProblem(): ConnectProblem = when {
        this == AppError.Network -> ConnectProblem.UNREACHABLE
        this == SubsonicClient.UNTRUSTED -> ConnectProblem.NOT_TRUSTED
        refusalCode() == 40 || refusalCode() == 50 || this == AppError.Unexpected("HTTP 401") -> ConnectProblem.WRONG_SIGN_IN
        refusalCode() in 41..44 -> ConnectProblem.OTHER_SIGN_IN
        else -> ConnectProblem.NOT_A_MUSIC_SERVER
    }
}
