package com.opentune.app.provider.youtube

import com.metrolist.innertubex.extraction.StreamAttemptDiagnostic
import com.metrolist.innertubex.extraction.StreamDiagnostics
import com.metrolist.innertubex.extraction.StreamResolveException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

/** What the log says when YouTube gives no stream: the reason, and nothing that could be a link. */
class ExtractionReportTest {

    @Test
    fun `the reason and every attempt are named`() {
        val failure = failure(StreamAttemptDiagnostic("VISIONOS", "p1", "agent", "LOGIN_REQUIRED"), StreamAttemptDiagnostic("WEB", "p2", "agent", "no formats"))
        assertEquals("reason=NO_PLAYABLE_STREAM; cause=IOException; attempts=2; VISIONOS: LOGIN_REQUIRED; WEB: no formats", failure.describeExtractionFailure())
    }

    @Test
    fun `no link or message reaches the log`() {
        val line = failure(StreamAttemptDiagnostic("WEB", "p", "agent", "failed https://host/videoplayback?sig=SECRET ${"x".repeat(80)}")).describeExtractionFailure()
        assertFalse(line, "SECRET" in line || "https" in line || "xxx" in line || "the message" in line)
    }

    @Test
    fun `a failure without details still says what it was`() {
        assertEquals("reason=UNAVAILABLE; attempts=0", StreamResolveException(StreamResolveException.Reason.UNAVAILABLE, "m", null, null).describeExtractionFailure())
        assertEquals("IOException", IOException("the message").describeExtractionFailure())
    }

    @Test
    fun `only a stream Melofy can't play is explained`() {
        val good = audioStream()
        assertNull(good.whyUnplayable())
        assertEquals("nothing found", null.whyUnplayable())
        assertEquals("${good.clientName}: SABR only", good.copy(isSabr = true).whyUnplayable())
        assertEquals("${good.clientName}: video/mp4", good.copy(mimeType = "video/mp4; codecs=x").whyUnplayable())
    }

    private fun failure(vararg attempts: StreamAttemptDiagnostic) = StreamResolveException(
        StreamResolveException.Reason.NO_PLAYABLE_STREAM, "the message", IOException("the message"), StreamDiagnostics(attempts.toList(), false),
    )
}
