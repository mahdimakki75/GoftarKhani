package com.example.data.cloud

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "Auth"

/** Safely unwraps Compose ContextThemeWrapper containers to find the host Activity. */
tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** Reactive flow of current FirebaseAuth user (null when signed out). */
fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

/**
 * Silent auto sign-in using GetGoogleIdOption (one option per GetCredentialRequest).
 * Never blocks offline use if no previously authorized account exists.
 */
fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: (FirebaseUser?) -> Unit,
    onUnauthenticated: () -> Unit
) {
    val existing = Firebase.auth.currentUser
    if (existing != null) {
        onAuthSuccess(existing)
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                onAuthSuccess(authResult.user)
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

/**
 * Interactive Google Sign-In flow via Jetpack Credential Manager (`GetSignInWithGoogleOption`).
 * One credential option per request for responsive bottom sheet behavior on API 36.
 */
fun launchInteractiveGoogleSignIn(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onAuthSuccess: (FirebaseUser?) -> Unit,
    onAuthCancelled: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val activity = context.findActivity() ?: run {
        onAuthError("پنجرهٔ فعال برای ورود با حساب گوگل یافت نشد.")
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("تنظیمات ورود با گوگل یافت نشد (default_web_client_id).")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val authResult = Firebase.auth.signInWithCredential(
                    GoogleAuthProvider.getCredential(token, null)
                ).await()
                onAuthSuccess(authResult.user)
            } else {
                onAuthError("نوع اعتبار دریافت‌شده از گوگل پشتیبانی نمی‌شود.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w(TAG, "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Google Sign-In failed", e)
            onAuthError(formatGoogleAuthError(e))
        }
    }
}

/**
 * Converts cryptic Google/Firebase Auth failures (such as raw HTML HTTP 403 responses from
 * identitytoolkit when accessed without a VPN) into clear, actionable Persian messages.
 */
internal fun formatGoogleAuthError(error: Throwable): String {
    val raw = listOfNotNull(error.message, error.localizedMessage, error.cause?.message)
        .joinToString(" ")
    val low = raw.lowercase()
    return when {
        low.contains("403") ||
            low.contains("forbidden") ||
            low.contains("<!doctype html") ||
            low.contains("verifyassertion") ||
            low.contains("identitytoolkit") -> {
            "اتصال به سرویس‌های گوگل محدود شده است (خطای ۴۰۳).\n" +
                "لطفاً برای ورود به حساب جیمیل و همچنین استفاده از تب هوش مصنوعی، یک فیلترشکن مناسب برای سرویس‌های گوگل روی گوشی خود فعال کنید و دوباره تلاش کنید."
        }
        low.contains("network") ||
            low.contains("unable to resolve host") ||
            low.contains("timeout") ||
            low.contains("connection") -> {
            "ارتباط با سرورهای گوگل برقرار نشد. لطفاً اینترنت و فیلترشکن مناسب برای سرویس‌های گوگل را بررسی کرده و دوباره تلاش کنید."
        }
        raw.contains("<html", ignoreCase = true) || raw.length > 260 -> {
            "ورود با حساب گوگل ناموفق بود. لطفاً فیلترشکن مناسب برای سرویس‌های گوگل را فعال کرده و دوباره امتحان کنید."
        }
        raw.isNotBlank() -> raw.trim()
        else -> "ورود با حساب گوگل ناموفق بود. لطفاً اتصال اینترنت و فیلترشکن را بررسی کنید."
    }
}

/**
 * Safely clears Credential Manager state and signs out inside NonCancellable
 * so UI teardown does not race into PERMISSION_DENIED errors.
 */
fun signOutFromGoogle(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onBeforeSignOut: suspend () -> Unit = {},
    onComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                onBeforeSignOut()
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onComplete()
            }
        }
    }
}
