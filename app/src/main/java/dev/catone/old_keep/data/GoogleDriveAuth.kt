package dev.catone.old_keep.data

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.services.drive.DriveScopes

/**
 * Handles Google Drive authentication.
 */
object GoogleDriveAuth {

    /**
     * Get Google Sign-In options for Drive App Data access.
     */
    fun getGoogleSignInOptions(): GoogleSignInOptions {
        return GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestScopes(Scope(DriveScopes.DRIVE_APPDATA))
            .requestIdToken("544481412671-c53tv6atihdid2n1h8urqksm19r1a2dh.apps.googleusercontent.com")
            .requestEmail()
            .build()
    }

    /**
     * Get Google Sign-In client.
     */
    fun getGoogleSignInClient(context: Context): GoogleSignInClient {
        val gso = getGoogleSignInOptions()
        return GoogleSignIn.getClient(context, gso)
    }

    /**
     * Get sign-in intent.
     */
    fun getSignInIntent(context: Context): Intent {
        return getGoogleSignInClient(context).signInIntent
    }

    /**
     * Sign out.
     */
    fun signOut(context: Context) {
        getGoogleSignInClient(context).signOut()
    }

    /**
     * Revoke access.
     */
    fun revokeAccess(context: Context) {
        getGoogleSignInClient(context).revokeAccess()
    }

    /**
     * Check if user is currently signed in.
     */
    fun isSignedIn(context: Context): Boolean {
        val account = GoogleSignIn.getLastSignedInAccount(context)
        return account != null
    }

    /**
     * Get the current account name (email).
     */
    fun getAccountName(context: Context): String? {
        val account = GoogleSignIn.getLastSignedInAccount(context)
        return account?.email
    }

    /**
     * Create GoogleAccountCredential from signed-in account.
     */
    fun createCredential(context: Context): GoogleAccountCredential? {
        val account = GoogleSignIn.getLastSignedInAccount(context) ?: return null
        val credential = GoogleAccountCredential.usingOAuth2(
            context,
            listOf(DriveScopes.DRIVE_APPDATA)
        )
        credential.selectedAccount = account.account ?: return null
        return credential
    }
}
