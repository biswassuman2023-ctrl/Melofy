package com.opentune.app.ui.feature.about

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenSourcePartsTest {

    private val project = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "gradle/libs.versions.toml").exists() }

    @Test
    fun `every library Melofy is built with is named`() {
        val names = Regex("""^([\w-]+)\s*=\s*\{ group = "([^"]+)", name = "([^"]+)"""", RegexOption.MULTILINE)
            .findAll(File(project, "gradle/libs.versions.toml").readText()).associate { it.groupValues[1].replace('-', '.') to "${it.groupValues[2]}:${it.groupValues[3]}" }
        val used = Regex("""(?m)^\s+implementation\((?:platform\()?libs\.([\w.]+)\)""").findAll(File(project, "app/build.gradle.kts").readText()).map { it.groupValues[1] }.toList()
        assertTrue("the build file was read", used.size > 20)
        val missing = used.map { names.getValue(it) }.filter { module -> OpenSourceParts.none { part -> part.modules.any(module::startsWith) } }
        assertEquals("add them to OpenSourceParts", emptyList<String>(), missing)
    }

    @Test
    fun `each part has its own id, and its licence can be read in the app or online`() {
        assertEquals(OpenSourceParts.size, OpenSourceParts.map { it.id }.toSet().size)
        PartLicence.entries.forEach { licence ->
            val file = licence.file?.let { File(project, "app/src/main/assets/licences/$it") }
            assertTrue(licence.name, if (file != null) file.length() > 500 else licence.page!!.startsWith("https://"))
        }
    }

    @Test
    fun `every font in the app has its licence`() {
        val fonts = File(project, "app/src/main/res/font").list()!!.map { it.substringBefore('.') }.toSet()
        assertEquals(fonts, PartLicence.entries.filter { it.name.startsWith("OFL_") }.map { it.file!!.substringBefore('_') }.toSet())
    }

    @Test
    fun `the notices of Google's libraries are there, with each project's name`() {
        val notices = File(project, "app/src/main/assets/licences/google_notices.txt").readText()
        for (name in listOf("Kotlin", "J2ObjC", "Tink", "Protocol Buffers for Java", "chrome_sync", "JSR 305", "AndroidX core library")) assertTrue(name, name in notices)
    }

    @Test
    fun `the legal pages follow the website, and there are none without it`() {
        assertNull(MelofyLinks.pageOf(null, "privacy"))
        assertEquals("https://music.example/privacy", MelofyLinks.pageOf("https://music.example/", "privacy"))
        assertEquals("https://music.example/terms", MelofyLinks.pageOf("https://music.example", "terms"))
        assertEquals("https://melofy-website.vercel.app/privacy", MelofyLinks.PRIVACY_POLICY)
        assertEquals("https://melofy-website.vercel.app/terms", MelofyLinks.TERMS_OF_USE)
    }

    @Test
    fun `what's new stays away until a second release has notes`() {
        val notes = listOf(ReleaseNotes(1, listOf(1)), ReleaseNotes(2, listOf(7)), ReleaseNotes(3, emptyList()))
        assertNull(ReleaseNotes.of(1, notes))
        assertNotNull(ReleaseNotes.of(2, notes))
        assertNull("empty notes", ReleaseNotes.of(3, notes))
        assertNotNull("this build", ReleaseNotes.of(MelofyBuild().number, all = ReleaseNotes.All))
    }

    @Test
    fun `a licence keeps its words and loses only its line breaks`() {
        assertEquals(listOf("One two three.", "Four."), paragraphsOf("One two\r\n   three.\r\n\r\n-----\r\n\r\nFour.\n"))
    }
}
