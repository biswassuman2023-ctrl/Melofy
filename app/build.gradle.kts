import java.util.Base64
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

// Where Melofy's accounts are (CLAUDE.md §7.21). Without these lines in local.properties the app is
// built without accounts. All three are public by design; a secret key here stops the build.
val accountSettings = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun accountSetting(name: String): String {
    val value = (providers.gradleProperty(name).orNull ?: accountSettings.getProperty(name)).orEmpty().trim()
    val jwtRole = value.split('.').takeIf { it.size == 3 && value.startsWith("eyJ") }
        ?.let { String(Base64.getUrlDecoder().decode(it[1])) }.orEmpty()
    require(!value.startsWith("sb_secret_") && "service_role" !in jwtRole) {
        "$name is a secret server key. It must never be in the app: use the publishable key (sb_publishable_...)."
    }
    require('"' !in value && '\\' !in value) { "$name has a character that can't be in it." }
    return "\"$value\""
}

android {
    namespace = "com.opentune.app"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // What Android and Google know Melofy by. The code keeps its own package (namespace, above).
        // Never change it after a release: phones would take the next version for another app.
        applicationId = "com.melofy.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "SUPABASE_URL", accountSetting("melofy.supabaseUrl"))
        buildConfigField("String", "SUPABASE_KEY", accountSetting("melofy.supabasePublishableKey"))
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", accountSetting("melofy.googleWebClientId"))

        testInstrumentationRunner = "com.opentune.app.HiltTestRunner"
    }

    // What About calls this build. A published one is made with -Pmelofy.channel=Stable.
    val channel = providers.gradleProperty("melofy.channel")
    buildTypes {
        debug {
            buildConfigField("String", "RELEASE_CHANNEL", "\"${channel.getOrElse("Dev")}\"")
        }
        release {
            buildConfigField("String", "RELEASE_CHANNEL", "\"${channel.getOrElse("Preview")}\"")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets {
        // Fakes that both the unit tests and the device tests use.
        getByName("test").kotlin.directories.add("src/sharedTest/java")
        getByName("androidTest").kotlin.directories.add("src/sharedTest/java")
    }
}

room {
    // Exported schemas are committed and used by migration tests.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.room.runtime)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.innertubex)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kaml)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    testImplementation(libs.junit)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4.accessibility)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.compiler)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}