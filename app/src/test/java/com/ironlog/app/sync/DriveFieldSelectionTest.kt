package com.ironlog.app.sync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards the Drive REST request shapes against the v3 field-selection rules.
 *
 * The real bug: `fields=id,name,etag` and `fields=id,etag` were sent to Drive. API v3 removed
 * `etag` from the File resource (it existed in v2), so Drive rejected both requests with
 * `400 Invalid field selection etag`. The metadata call swallowed that 400 and returned null,
 * which silently disabled `If-Match` optimistic concurrency; the write call surfaced it as a
 * sync failure on every pass after the first.
 *
 * The ETag is an HTTP response header, never a body field, so it must not be requested in
 * `fields`. These checks read the source because the real backend cannot be exercised without
 * a Google account.
 */
class DriveFieldSelectionTest {

    private val source: String? = sequenceOf(
        "src/main/java/com/ironlog/app/sync/drive/GoogleDriveBackend.kt",
        "app/src/main/java/com/ironlog/app/sync/drive/GoogleDriveBackend.kt"
    ).map { File(it) }.firstOrNull { it.exists() }?.readText()

    /** Every literal `fields=...` value appearing in the backend. */
    private fun fieldSelections(): List<String> {
        val text = source ?: return emptyList()
        return Regex("""fields=([A-Za-z0-9_(),]+)""").findAll(text).map { it.groupValues[1] }.toList()
    }

    @Test
    fun theBackendSourceIsAvailableToTheTest() {
        assertTrue(
            "The backend source must be readable so this contract stays enforced",
            source != null
        )
    }

    @Test
    fun noFieldSelectionAsksForEtag() {
        val offenders = fieldSelections().filter { it.contains("etag", ignoreCase = true) }
        assertTrue(
            "Drive API v3 has no etag field; requesting it returns 400. Offenders: $offenders",
            offenders.isEmpty()
        )
    }

    @Test
    fun fieldSelectionsAreRestrictedToFieldsThatExistInV3() {
        // Only fields this app actually needs, all valid on the v3 File resource.
        val allowed = setOf("id", "name", "files(id,name)", "id,name", "id,name,version")
        val offenders = fieldSelections().filterNot { it in allowed }
        assertTrue(
            "Unexpected field selections that Drive may reject: $offenders",
            offenders.isEmpty()
        )
    }

    @Test
    fun theEtagIsReadFromTheResponseHeaderNotTheBody() {
        val text = source ?: return
        assertTrue(
            "The ETag must come from the HTTP response header",
            text.contains("getHeaderField(\"ETag\")")
        )
    }

    @Test
    fun theMetadataRequestDoesNotSelectEtag() {
        val text = source ?: return
        val start = text.indexOf("private suspend fun getMeta(")
        val end = text.indexOf("override suspend fun read()", start)
        if (start < 0 || end < 0) return

        val body = text.substring(start, end)
        assertFalse(
            "getMeta must not request etag in fields — that is what returned 400",
            body.contains("fields=id,name,etag") || body.contains("fields=id,etag")
        )
        assertTrue(
            "getMeta must still request the fields it needs",
            body.contains("fields=id,name")
        )
    }

    @Test
    fun theWriteRequestDoesNotSelectEtag() {
        val text = source ?: return
        val start = text.indexOf("override suspend fun write(")
        val end = text.indexOf("private suspend fun createFile", start)
        if (start < 0 || end < 0) return

        val body = text.substring(start, end)
        assertFalse(
            "The PATCH branch must not request etag in fields",
            body.contains("fields=id,etag")
        )
        assertTrue("The PATCH branch must request id", body.contains("fields=id"))
    }

    @Test
    fun aRejectedMetadataRequestIsNotSilentlySwallowed() {
        val text = source ?: return
        val start = text.indexOf("private suspend fun getMeta(")
        val end = text.indexOf("override suspend fun read()", start)
        if (start < 0 || end < 0) return

        val body = text.substring(start, end)
        // The old code returned null for every non-2xx status, hiding the 400 and leaving the
        // ETag null, which disabled If-Match. A rejection must now surface.
        assertFalse(
            "getMeta must not swallow a rejected request as null",
            body.contains("if (code in 200..299) FileMeta(fileId, etag) else null")
        )
        assertTrue(
            "getMeta must report a non-2xx status",
            body.contains("Drive metadata request failed")
        )
    }

    @Test
    fun ifMatchConcurrencyIsStillWired() {
        val text = source ?: return
        assertTrue(
            "Writes must still send If-Match so a concurrent write is rejected, not clobbered",
            text.contains("setRequestProperty(\"If-Match\", it)")
        )
        assertTrue(
            "A 412 must still become a version conflict",
            text.contains("HTTP_PRECON_FAILED")
        )
    }
}
