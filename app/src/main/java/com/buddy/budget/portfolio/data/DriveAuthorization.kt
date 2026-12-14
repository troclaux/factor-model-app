package com.buddy.budget.portfolio.data

import android.content.Context
import android.content.Intent
import com.buddy.budget.i18n.tr
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import java.io.IOException
import java.util.concurrent.ExecutionException

/**
 * Read-only access to Google Drive through Google Play services, which recognizes the app by its package name and
 * signature: there is no client ID or secret, and the short-lived token is asked for on every sync instead of stored.
 * The calls block, so use them off the main thread.
 */
class DriveAuthorization(context: Context) {

    private val client = Identity.getAuthorizationClient(context)

    /** Holds an access token, or a pending intent with Google's consent screen when access was not granted yet. */
    fun authorize(): AuthorizationResult =
        await { client.authorize(AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(READ_ONLY))).build()) }

    /** Forgets a token Drive rejected, so the next one is new. */
    fun forget(token: String) {
        await { client.clearToken(ClearTokenRequest.builder().setToken(token).build()) }
    }

    /** Throws when the consent screen ended without access. */
    fun checkConsent(answer: Intent?) {
        try {
            client.getAuthorizationResultFromIntent(answer)
        } catch (exception: ApiException) {
            throw explained(exception)
        }
    }

    private fun <Value> await(task: () -> Task<Value>): Value = try {
        Tasks.await(task())
    } catch (exception: ExecutionException) {
        throw (exception.cause as? ApiException)?.let(::explained) ?: exception
    }

    private fun explained(exception: ApiException): Exception = when (exception.statusCode) {
        CommonStatusCodes.NETWORK_ERROR -> IOException(exception)
        CommonStatusCodes.CANCELED -> IllegalStateException(tr("Access to Google Drive was not granted."), exception)
        else -> IllegalStateException(
            tr("Google did not authorize the app (code %d). Check the package name and SHA-1 of its Android client in Google Cloud, and the account chosen.").format(exception.statusCode),
            exception,
        )
    }

    private companion object {
        const val READ_ONLY = "https://www.googleapis.com/auth/drive.readonly"
    }
}
