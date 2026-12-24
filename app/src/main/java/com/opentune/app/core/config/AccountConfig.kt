package com.opentune.app.core.config

/**
 * Where Melofy's accounts are. All of it is public: what a user may do is decided on the server.
 * [url] is the Supabase project's address, [key] its publishable key, and [googleClientId] the
 * *web* client id, for which Google makes out the identity it hands over.
 */
class AccountConfig(url: String, val key: String, val googleClientId: String) {
    val url: String = url.trimEnd('/')

    /** False in a build made without these settings: then there are no accounts, and nothing is contacted. */
    val isComplete: Boolean = this.url.startsWith("https://") && key.isNotBlank() && googleClientId.isNotBlank()
}
