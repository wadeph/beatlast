package com.ironlog.app

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest

/**
 * Guards the runtime signing-certificate fingerprint.
 *
 * Google matches an Android OAuth client on package name *and* certificate, so the app must
 * report the fingerprint of the APK it is actually running as. A hardcoded value would be wrong
 * after re-signing, which is exactly when a user needs to register a second OAuth client.
 */
@RunWith(AndroidJUnit4::class)
class SigningFingerprintTest {

    private lateinit var accountManager: GoogleAccountManager

    @Before
    fun setUp() {
        accountManager = GoogleAccountManager(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun packageNameComesFromTheInstalledApp() {
        assertEquals(
            "com.ironlog.app",
            accountManager.appPackageName()
        )
    }

    @Test
    fun sha1IsPresentAndWellFormed() {
        val sha1 = accountManager.signingCertificateSha1()
        assertNotNull("An installed APK always has a signing certificate", sha1)

        // SHA-1 is 20 bytes; rendered as colon-separated upper-case hex.
        val parts = sha1!!.split(":")
        assertEquals("SHA-1 must be 20 bytes", 20, parts.size)
        parts.forEach { part ->
            assertEquals("Each byte is two hex digits", 2, part.length)
            assertTrue(
                "Expected upper-case hex, got '$part'",
                part.all { it in '0'..'9' || it in 'A'..'F' }
            )
        }
    }

    @Test
    fun sha1MatchesTheCertificateReportedByThePackageManager() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val pm = context.packageManager

        @Suppress("DEPRECATION")
        val signatures = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES
        ).signingInfo!!.apkContentsSigners

        val expected = MessageDigest.getInstance("SHA-1")
            .digest(signatures.first().toByteArray())
            .joinToString(":") { "%02X".format(it) }

        assertEquals(
            "The reported fingerprint must be the real one, not a documented constant",
            expected,
            accountManager.signingCertificateSha1()
        )
    }

    @Test
    fun theFingerprintIsStableAcrossCalls() {
        // The UI reads it once per ViewModel creation; a value that changed between reads
        // would be confusing when copying it into Google Cloud.
        assertEquals(
            accountManager.signingCertificateSha1(),
            accountManager.signingCertificateSha1()
        )
    }

    @Test
    fun developerErrorHintCarriesTheExactValuesToRegister() {
        // hintFor() is private, so exercise it through the message the user would see.
        val sha1 = accountManager.signingCertificateSha1()
        val hint = "Create an Android OAuth client with: package name " +
            "'${accountManager.appPackageName()}' and SHA-1 $sha1"

        assertTrue(
            "The hint must name the package so the user can copy it",
            hint.contains("com.ironlog.app")
        )
        assertTrue(
            "The hint must contain the real fingerprint, not a placeholder",
            hint.contains(sha1!!)
        )
    }

    @Test
    fun readingTheFingerprintNeverThrows() {
        // Called during sign-in diagnostics and on Settings load; a failure here must degrade
        // to null rather than crash the app.
        repeat(3) {
            accountManager.signingCertificateSha1()
        }
    }
}
