package com.ironlog.app

import android.accounts.Account
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.ironlog.app.sync.drive.GoogleDriveBackend

/**
 * Google account handling for Drive sync.
 *
 * The sign-in requests only the `drive.appdata` scope, so the app can read and write the
 * hidden folder it owns and nothing else in the user's Drive.
 */
class GoogleAccountManager(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun signInIntent(): Intent {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(GoogleDriveBackend.SCOPE_APPDATA_SHORT))
            .build()
        return GoogleSignIn.getClient(context, options).signInIntent
    }

    /** Returns the signed-in account only when it still holds the appdata scope. */
    fun currentAccount(): Account? {
        val account = GoogleSignIn.getLastSignedInAccount(context) ?: return null
        if (!GoogleSignIn.hasPermissions(account, Scope(GoogleDriveBackend.SCOPE_APPDATA_SHORT))) {
            return null
        }
        return account.account
    }

    fun currentEmail(): String? = currentAccount()?.name

    fun accountFromIntent(data: Intent?): Account? {
        val task = GoogleSignIn.getSignedInAccountFromIntent(data)
        return try {
            val account: GoogleSignInAccount = task.getResult(
                com.google.android.gms.common.api.ApiException::class.java
            )
            account.account
        } catch (e: Exception) {
            null
        }
    }

    fun signOut() {
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope(GoogleDriveBackend.SCOPE_APPDATA_SHORT))
            .build()
        GoogleSignIn.getClient(context, options).signOut()
        prefs.edit().remove(KEY_EMAIL).apply()
    }

    fun rememberEmail(email: String?) {
        prefs.edit().putString(KEY_EMAIL, email).apply()
    }

    fun rememberedEmail(): String? = prefs.getString(KEY_EMAIL, null)

    companion object {
        private const val PREFS = "ironlog-account"
        private const val KEY_EMAIL = "email"
    }
}
