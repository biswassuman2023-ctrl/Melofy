package com.opentune.app.ui.feature.about

import androidx.annotation.StringRes
import com.opentune.app.R

/** A licence, and where its words are: in Melofy ([file], in `assets/licences`) or, for Google's terms, at [page]. */
enum class PartLicence(val title: String, val file: String? = null, val page: String? = null) {
    APACHE("Apache License 2.0", "apache2.txt"),
    GPL3("GNU General Public License 3.0", "gpl3.txt"),
    GPL3_ONLY("GNU General Public License 3.0 only", "gpl3.txt"),
    MIT_SLF4J("MIT License", "slf4j_mit.txt"),
    BSD_PROTOBUF("BSD 3-Clause License", "protobuf_bsd.txt"),
    CC0("CC0 1.0 Universal", "simple_icons_cc0.txt"),
    OFL_INTER("SIL Open Font License 1.1", "inter_ofl.txt"),
    OFL_BRICOLAGE("SIL Open Font License 1.1", "bricolage_ofl.txt"),
    OFL_BITCOUNT("SIL Open Font License 1.1", "bitcount_ofl.txt"),
    MPL2("Mozilla Public License 2.0", "mpl2.txt"),
    /** The file holds the notices of what Google's libraries contain (`tools/licences/google_notices.py`). */
    ANDROID_SDK("Android Software Development Kit License", "google_notices.txt", page = "https://developer.android.com/studio/terms.html"),
}

enum class PartGroup(@param:StringRes val title: Int) {
    FONTS(R.string.parts_fonts),
    MUSIC(R.string.parts_music),
    ANDROID(R.string.parts_android),
    KOTLIN(R.string.parts_kotlin),
    SMALLER(R.string.parts_smaller),
}

/** One project inside Melofy. [modules] are the beginnings of its Maven names; a font or a picture has none. */
data class OpenSourcePart(
    val id: String,
    val name: String,
    val by: String,
    val licence: PartLicence,
    val page: String,
    val group: PartGroup,
    val modules: List<String> = emptyList(),
)

/**
 * Everything in Melofy's release build that others made. Written from what Gradle resolves and from
 * each project's own POM (`tools/licences/list.py`). `OpenSourcePartsTest` fails when a library is
 * added without its entry here.
 */
val OpenSourceParts: List<OpenSourcePart> = listOf(
    OpenSourcePart("inter", "Inter", "The Inter Project Authors", PartLicence.OFL_INTER, "https://github.com/rsms/inter", PartGroup.FONTS),
    OpenSourcePart("bricolage", "Bricolage Grotesque", "The Bricolage Grotesque Project Authors", PartLicence.OFL_BRICOLAGE, "https://github.com/ateliertriay/bricolage", PartGroup.FONTS),
    OpenSourcePart("bitcount", "Bitcount Single", "The Bitcount Project Authors", PartLicence.OFL_BITCOUNT, "https://github.com/petrvanblokland/TYPETR-Bitcount", PartGroup.FONTS),
    OpenSourcePart("simple-icons", "Simple Icons", "Simple Icons contributors", PartLicence.CC0, "https://github.com/simple-icons/simple-icons", PartGroup.FONTS),
    OpenSourcePart("material-icons", "Material Icons", "Google", PartLicence.APACHE, "https://github.com/google/material-design-icons", PartGroup.FONTS),

    OpenSourcePart("innertubex", "InnerTubeX", "Metrolist contributors", PartLicence.GPL3, "https://github.com/MetrolistGroup/innertubex", PartGroup.MUSIC, listOf("com.github.MetrolistGroup.innertubex:")),
    OpenSourcePart("quackjs", "QuackJS", "Metrolist", PartLicence.GPL3_ONLY, "https://github.com/MetrolistGroup/quackjs", PartGroup.MUSIC, listOf("com.github.MetrolistGroup.quackjs:")),
    OpenSourcePart("media3", "AndroidX Media3", "The Android Open Source Project", PartLicence.APACHE, "https://github.com/androidx/media", PartGroup.MUSIC, listOf("androidx.media3:")),
    OpenSourcePart("coil", "Coil", "Coil Contributors", PartLicence.APACHE, "https://github.com/coil-kt/coil", PartGroup.MUSIC, listOf("io.coil-kt.coil3:")),

    OpenSourcePart("compose", "Jetpack Compose", "The Android Open Source Project", PartLicence.APACHE, "https://developer.android.com/jetpack/compose", PartGroup.ANDROID, listOf("androidx.compose")),
    OpenSourcePart("androidx", "AndroidX libraries", "The Android Open Source Project", PartLicence.APACHE, "https://github.com/androidx/androidx", PartGroup.ANDROID, listOf("androidx.")),
    OpenSourcePart("room", "Room", "The Android Open Source Project", PartLicence.APACHE, "https://developer.android.com/jetpack/androidx/releases/room", PartGroup.ANDROID, listOf("androidx.room:", "androidx.sqlite:")),
    OpenSourcePart("hilt", "Dagger and Hilt", "The Dagger Authors", PartLicence.APACHE, "https://github.com/google/dagger", PartGroup.ANDROID, listOf("com.google.dagger:")),
    OpenSourcePart("play-services", "Google Play services and Sign in with Google", "Google", PartLicence.ANDROID_SDK, "https://developers.google.com/android/guides/overview", PartGroup.ANDROID, listOf("com.google.android.gms:", "com.google.android.libraries.identity.googleid:")),

    OpenSourcePart("kotlin", "Kotlin", "JetBrains and the Kotlin contributors", PartLicence.APACHE, "https://github.com/JetBrains/kotlin", PartGroup.KOTLIN, listOf("org.jetbrains.kotlin:")),
    OpenSourcePart("kotlinx", "Kotlin coroutines, serialization, io, datetime and atomicfu", "JetBrains", PartLicence.APACHE, "https://github.com/Kotlin", PartGroup.KOTLIN, listOf("org.jetbrains.kotlinx:")),
    OpenSourcePart("compose-multiplatform", "Compose Multiplatform", "JetBrains", PartLicence.APACHE, "https://github.com/JetBrains/compose-multiplatform", PartGroup.KOTLIN, listOf("org.jetbrains.compose", "org.jetbrains.androidx.")),
    OpenSourcePart("ktor", "Ktor", "JetBrains", PartLicence.APACHE, "https://github.com/ktorio/ktor", PartGroup.KOTLIN, listOf("io.ktor:")),
    OpenSourcePart("okhttp", "OkHttp", "Square", PartLicence.APACHE, "https://github.com/square/okhttp", PartGroup.KOTLIN, listOf("com.squareup.okhttp3:")),
    OpenSourcePart("public-suffix-list", "Public Suffix List", "Mozilla Foundation and contributors", PartLicence.MPL2, "https://github.com/publicsuffix/list", PartGroup.SMALLER),
    OpenSourcePart("okio", "Okio", "Square", PartLicence.APACHE, "https://github.com/square/okio", PartGroup.KOTLIN, listOf("com.squareup.okio:")),
    OpenSourcePart("kaml", "kaml", "Charles Korn", PartLicence.APACHE, "https://github.com/charleskorn/kaml", PartGroup.KOTLIN, listOf("com.charleskorn.kaml:")),

    OpenSourcePart("snakeyaml", "SnakeYAML Engine KMP", "Andrey Somov and Piotr Krzemiński", PartLicence.APACHE, "https://github.com/krzema12/snakeyaml-engine-kmp", PartGroup.SMALLER, listOf("it.krzeminski:")),
    OpenSourcePart("urlencoder", "UrlEncoder", "Erik C. Thauvin and Geert Bevin", PartLicence.APACHE, "https://github.com/ethauvin/urlencoder", PartGroup.SMALLER, listOf("net.thauvin.erik.urlencoder:")),
    OpenSourcePart("guava", "Guava", "The Guava Authors", PartLicence.APACHE, "https://github.com/google/guava", PartGroup.SMALLER, listOf("com.google.guava:")),
    OpenSourcePart("accompanist", "Accompanist", "Google", PartLicence.APACHE, "https://github.com/google/accompanist", PartGroup.SMALLER, listOf("com.google.accompanist:")),
    OpenSourcePart("protobuf", "Protocol Buffers", "Google", PartLicence.BSD_PROTOBUF, "https://github.com/protocolbuffers/protobuf", PartGroup.SMALLER, listOf("androidx.datastore:datastore-preferences-external-protobuf")),
    OpenSourcePart("slf4j", "SLF4J", "QOS.ch", PartLicence.MIT_SLF4J, "https://github.com/qos-ch/slf4j", PartGroup.SMALLER, listOf("org.slf4j:")),
    OpenSourcePart("annotations", "JetBrains annotations", "JetBrains", PartLicence.APACHE, "https://github.com/JetBrains/java-annotations", PartGroup.SMALLER, listOf("org.jetbrains:annotations")),
    OpenSourcePart("jspecify", "JSpecify", "The JSpecify Authors", PartLicence.APACHE, "https://github.com/jspecify/jspecify", PartGroup.SMALLER, listOf("org.jspecify:")),
    OpenSourcePart("inject", "Jakarta and javax.inject", "The JSR-330 Expert Group and the Eclipse Foundation", PartLicence.APACHE, "https://github.com/jakartaee/inject", PartGroup.SMALLER, listOf("jakarta.inject:", "javax.inject:")),
    OpenSourcePart("jsr305", "JSR-305 annotations", "The FindBugs project", PartLicence.APACHE, "https://github.com/findbugsproject/findbugs", PartGroup.SMALLER, listOf("com.google.code.findbugs:")),
)
