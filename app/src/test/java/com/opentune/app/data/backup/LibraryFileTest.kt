package com.opentune.app.data.backup

import com.opentune.app.domain.repository.RestoreProblem
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryFileTest {

    private val library = LibraryFile(
        songs = listOf(FileSong("s1", "Hollow", "Idris", durationMs = 1_000, refs = listOf(FileRef("test", "h")))),
        favourites = listOf(FileEntry("s1", 5)),
        playlists = listOf(FilePlaylist("p1", "Late", 1, 2, listOf(FileEntry("s1", 6)))),
    )

    @Test
    fun `what is written can be read back`() = assertEquals(ReadFile.Good(library), readLibraryFile(library.encode()))

    @Test
    fun `the file has exactly these names in it`() = assertEquals(
        """{"format":1,"songs":[{"id":"s1","title":"Hollow","artist":"Idris","duration_ms":1000,"refs":[{"provider":"test","id":"h"}]}],""" +
            """"favourites":[{"song":"s1","added_at":5}],"playlists":[{"id":"p1","name":"Late","created_at":1,"updated_at":2,""" +
            """"songs":[{"song":"s1","added_at":6}]}]}""",
        library.encode(),
    )

    @Test
    fun `something unknown in the file is passed over`() =
        assertEquals(ReadFile.Good(LibraryFile()), readLibraryFile("""{"format":1,"moods":[1,2]}"""))

    @Test
    fun `a newer format says so, whatever else it holds`() =
        assertEquals(ReadFile.Bad(RestoreProblem.NEWER), readLibraryFile("""{"format":2,"songs":"elsewhere"}"""))

    @Test
    fun `anything else is damaged`() = listOf(
        "", "{", "null", "[]", "hello", "{}", """{"format":"one"}""", """{"format":0}""", """{"format":{}}""",
        """{"format":1,"songs":[{"id":"s1"}]}""", library.encode().dropLast(20),
    ).forEach { assertEquals(it, ReadFile.Bad(RestoreProblem.DAMAGED), readLibraryFile(it)) }
}
