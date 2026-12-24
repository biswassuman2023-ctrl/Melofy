package com.opentune.app.domain.model

/** The user's own music server, as the screens show it. The password stays with what signs the requests. */
data class MusicServer(val address: String, val username: String)

/** The provider id of the user's own server, so the screens can say which songs are from it. */
val OWN_SERVER = ProviderId("opensubsonic")

/** Whether the user's own server has this song. */
val Song.isOnOwnServer: Boolean get() = refs.any { it.providerId == OWN_SERVER }

/** Why Melofy couldn't connect to a music server. */
enum class ConnectProblem {
    /** Nothing that could be an address. */
    BAD_ADDRESS,

    /** No user name, or no password. */
    NO_SIGN_IN,

    /** `http://`: the sign-in and the music would travel unprotected, so it isn't used. */
    NOT_SECURE,
    UNREACHABLE,

    /** No secure connection could be made: most often a certificate the phone doesn't trust. */
    NOT_TRUSTED,

    /** Something answered, but not a server of this kind. */
    NOT_A_MUSIC_SERVER,
    WRONG_SIGN_IN,

    /** The server wants another way of signing in than a name and a password. */
    OTHER_SIGN_IN,

    /** The sign-in couldn't be kept safely on this phone. */
    NOT_SAVED,
}
