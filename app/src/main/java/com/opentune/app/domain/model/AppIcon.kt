package com.opentune.app.domain.model

/** The grounds Melofy's star can stand on, on the phone's home screen. The names are kept by Android: never rename one. */
enum class AppIcon {
    NIGHT, PRISM, DUSK, TIDE, ROSE, EMBER, HONEY, PAPER;

    companion object {
        /** The one a new install has. The manifest must switch on the same one. */
        val Default = ROSE
    }
}
