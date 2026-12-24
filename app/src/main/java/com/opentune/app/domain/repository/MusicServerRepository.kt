package com.opentune.app.domain.repository

import com.opentune.app.domain.model.ConnectProblem
import com.opentune.app.domain.model.MusicServer
import kotlinx.coroutines.flow.Flow

/** The user's own music server (OpenSubsonic), if they have connected one. Nothing needs it. */
interface MusicServerRepository {

    /** Null while none is connected. */
    val server: Flow<MusicServer?>

    /** Signs in once to see that it works, then keeps the sign-in, encrypted. Null is success. */
    suspend fun connect(address: String, username: String, password: String): ConnectProblem?

    /** Whether the connected server answers and still takes the sign-in, asked now. Null is yes. */
    suspend fun check(): ConnectProblem?

    /** Forgets the sign-in. The server's songs stay in the library but can't be streamed. */
    suspend fun disconnect()
}

/** Covers whose real address needs a signature that must never be saved. */
interface CoverAddresses {

    /** Where the cover kept as [url] really is; null when it can't be reached now. Any other address is its own. */
    suspend fun resolve(url: String): String?
}
