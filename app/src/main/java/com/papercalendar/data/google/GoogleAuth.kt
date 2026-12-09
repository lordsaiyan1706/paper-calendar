package com.papercalendar.data.google

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Google Identity Services authorization for read-only Calendar access.
 *
 * GIS' AuthorizationClient returns a short-lived access token and caches the user's grant;
 * calling [authorize] again later (e.g. from the sync worker) returns a fresh token silently
 * as long as the grant is still valid. No refresh token or client secret ever lives on the
 * device. When the grant is gone (revoked, password change, account removed) the result
 * carries a PendingIntent and we surface a gentle "reconnect" state instead.
 */
class GoogleAuth(private val context: Context, private val http: OkHttpClient) {

    sealed interface Outcome {
        data class Authorized(val accessToken: String, val email: String?) : Outcome
        /** User interaction is required – launch this from an Activity. */
        data class NeedsConsent(val pendingIntent: PendingIntent) : Outcome
        data class Failed(val error: Throwable) : Outcome
    }

    private val client get() = Identity.getAuthorizationClient(context)

    private val request: AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(SCOPES.map(::Scope))
        .build()

    suspend fun authorize(): Outcome = try {
        toOutcome(client.authorize(request).await())
    } catch (t: Throwable) {
        Outcome.Failed(t)
    }

    /** Completes the consent flow launched from [Outcome.NeedsConsent]. */
    fun completeConsent(data: Intent?): Outcome = try {
        toOutcome(client.getAuthorizationResultFromIntent(data))
    } catch (t: Throwable) {
        Outcome.Failed(t)
    }

    private fun toOutcome(result: AuthorizationResult): Outcome {
        val pi = result.pendingIntent
        val token = result.accessToken
        return when {
            result.hasResolution() && pi != null -> Outcome.NeedsConsent(pi)
            token != null -> Outcome.Authorized(token, result.toGoogleSignInAccount()?.email)
            else -> Outcome.Failed(IllegalStateException("No access token returned"))
        }
    }

    /** Drops a token Google rejected so the next [authorize] mints a new one. */
    suspend fun invalidate(token: String) = withContext(Dispatchers.IO) {
        runCatching { GoogleAuthUtil.clearToken(context, token) }
    }

    /** Revokes the grant entirely ("Disconnect"). Best effort: local state is cleared regardless. */
    suspend fun revoke() = withContext(Dispatchers.IO) {
        val outcome = authorizeSilentlyOrNull() ?: return@withContext
        runCatching {
            http.newCall(
                Request.Builder().url("https://oauth2.googleapis.com/revoke")
                    .post(FormBody.Builder().add("token", outcome).build()).build()
            ).execute().close()
        }
        invalidate(outcome)
    }

    private suspend fun authorizeSilentlyOrNull(): String? =
        (authorize() as? Outcome.Authorized)?.accessToken

    companion object {
        /** Narrow read-only scopes: list calendars and read their events. Nothing is ever written. */
        val SCOPES = listOf(
            "https://www.googleapis.com/auth/calendar.calendarlist.readonly",
            "https://www.googleapis.com/auth/calendar.events.readonly",
        )
    }
}
