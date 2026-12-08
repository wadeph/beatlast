package com.ironlog.app

import android.accounts.Account
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.util.Log
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.ironlog.app.sync.drive.GoogleDriveBackend
import java.security.MessageDigest

/**
 * Outcome of a sign-in attempt, so the UI can explain a failure instead of silently falling
 * back to "Not connected".
 */
sealed interface SignInResult {

    data class Connected(val email: String) : SignInResult

    data object Cancelled : SignInResult

    /**
     * @param statusCode the Google Play services status code, e.g. 10 = DEVELOPER_ERROR
     * @param hint what the user can do about it
     */
    data class Failed(
        val statusCode: Int?,
        val message: String,
        val hint: String
    ) : SignInResult
}

/**
 * Google account handling for Drive sync.
 *
 * The sign-in requests only the `drive.appdata` scope, so the app can read and write the
 * hidden folder it owns and nothing else in the user's Drive.
 */
class GoogleAccountManager(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun options(): GoogleSignInOptions =
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(GoogleDriveBackend.SCOPE_APPDATA_SHORT))
            .build()

    fun signInIntent(): Intent = GoogleSignIn.getClient(context, options()).signInIntent

    /** Returns the signed-in account only when it still holds the appdata scope. */
    fun currentAccount(): Account? {
        val account = GoogleSignIn.getLastSignedInAccount(context) ?: return null
        if (!GoogleSignIn.hasPermissions(account, Scope(GoogleDriveBackend.SCOPE_APPDATA_SHORT))) {
            return null
        }
        return account.account
    }

    fun currentEmail(): String? = currentAccount()?.name

    /** The package name Google Cloud needs, read from the installed app rather than hardcoded. */
    fun appPackageName(): String = context.packageName

    /**
     * SHA-1 of the certificate this APK is actually signed with, as colon-separated upper-case
     * hex — exactly the form Google Cloud Console asks for.
     *
     * Read from the installed package rather than documented, so a re-signed build (for example
     * a release certificate) reports its own fingerprint instead of a stale one. Returns null
     * if the signature cannot be read, which must never break sign-in itself.
     */
    fun signingCertificateSha1(): String? = try {
        val signature = signingCertificates().firstOrNull()
        if (signature == null) {
            Log.w(TAG, "No signing certificate found for ${appPackageName()}")
            null
        } else {
            MessageDigest.getInstance("SHA-1")
                .digest(signature.toByteArray())
                .joinToString(":") { byte -> "%02X".format(byte) }
        }
    } catch (e: Exception) {
        Log.w(TAG, "Could not read signing certificate", e)
        null
    }

    @Suppress("DEPRECATION")
    private fun signingCertificates(): Array<Signature> {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(appPackageName(), PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            when {
                signingInfo == null -> emptyArray()
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners
                else -> signingInfo.signingCertificateHistory
            }
        } else {
            pm.getPackageInfo(appPackageName(), PackageManager.GET_SIGNATURES).signatures
                ?: emptyArray()
        }
    }

    /**
     * Reads the result of the sign-in activity.
     *
     * Never swallows a failure: a wrong package name or signing certificate makes Play
     * services reject the sign-in, and the user needs to see why.
     */
    fun handleSignInResult(data: Intent?): SignInResult {
        if (data == null) return SignInResult.Cancelled

        return try {
            val account: GoogleSignInAccount = GoogleSignIn
                .getSignedInAccountFromIntent(data)
                .getResult(ApiException::class.java)

            val androidAccount = account.account
                ?: return SignInResult.Failed(
                    statusCode = null,
                    message = "Google returned no account for that selection.",
                    hint = "Try connecting again and pick a different account."
                )

            if (!GoogleSignIn.hasPermissions(
                    account,
                    Scope(GoogleDriveBackend.SCOPE_APPDATA_SHORT)
                )
            ) {
                return SignInResult.Failed(
                    statusCode = null,
                    message = "The account was chosen but Drive access was not granted.",
                    hint = "Connect again and accept the Drive permission request."
                )
            }

            SignInResult.Connected(androidAccount.name ?: "Connected account")
        } catch (e: ApiException) {
            Log.w(TAG, "Sign-in failed with status ${e.statusCode}", e)
            SignInResult.Failed(
                statusCode = e.statusCode,
                message = "Google sign-in failed (status ${e.statusCode}: ${describe(e.statusCode)}).",
                hint = hintFor(e.statusCode)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Sign-in failed", e)
            SignInResult.Failed(
                statusCode = null,
                message = "Google sign-in failed: ${e.message ?: e::class.java.simpleName}",
                hint = "Check your internet connection and try again."
            )
        }
    }

    private fun describe(statusCode: Int): String = when (statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR -> "developer error"
        CommonStatusCodes.SIGN_IN_REQUIRED -> "sign-in required"
        CommonStatusCodes.NETWORK_ERROR -> "network error"
        CommonStatusCodes.INTERNAL_ERROR -> "internal error"
        CommonStatusCodes.INVALID_ACCOUNT -> "invalid account"
        12501 -> "cancelled"
        12500 -> "sign-in failed"
        else -> "code $statusCode"
    }

    private fun hintFor(statusCode: Int): String = when (statusCode) {
        CommonStatusCodes.DEVELOPER_ERROR -> {
            // Spell out the exact pair Google matches on, so the user can paste it straight
            // into Google Cloud Console instead of digging through the README.
            val sha1 = signingCertificateSha1()
            val base = "This app's package name and signing certificate are not registered in " +
                "Google Cloud. Create an Android OAuth client with:"
            if (sha1 == null) {
                "$base package name '${appPackageName()}' and this build's SHA-1 fingerprint " +
                    "(see README section 3)."
            } else {
                "$base package name '${appPackageName()}' and SHA-1 $sha1 (see README section 3)."
            }
        }

        CommonStatusCodes.NETWORK_ERROR ->
            "Check your internet connection and try again."

        else -> "Try connecting again. If it keeps failing, check the OAuth client " +
            "configuration in Google Cloud (README section 3)."
    }

    fun signOut() {
        GoogleSignIn.getClient(context, options()).signOut()
        prefs.edit().remove(KEY_EMAIL).apply()
    }

    fun rememberEmail(email: String?) {
        prefs.edit().putString(KEY_EMAIL, email).apply()
    }

    fun rememberedEmail(): String? = prefs.getString(KEY_EMAIL, null)

    companion object {
        private const val TAG = "IronLogAuth"
        private const val PREFS = "ironlog-account"
        private const val KEY_EMAIL = "email"
    }
}
