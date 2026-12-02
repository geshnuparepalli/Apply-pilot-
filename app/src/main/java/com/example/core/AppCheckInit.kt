package com.example.core

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val APP_CHECK_META_PREFS = "applypilot_appcheck_meta"
private const val KEY_HAS_HARNESS_DEBUG_TOKEN = "has_harness_debug_token"

@Volatile
private var installedProviderKey: String? = null

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val siteKey = resolveRecaptchaSiteKey(context)

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            val metaPrefs = context.getSharedPreferences(APP_CHECK_META_PREFS, Context.MODE_PRIVATE)

            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // CRITICAL: synchronous commit() before installing DebugAppCheckProviderFactory
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                metaPrefs.edit()
                    .putBoolean(KEY_HAS_HARNESS_DEBUG_TOKEN, true)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
                if (installedProviderKey != "debug:$debugToken") {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                    installedProviderKey = "debug:$debugToken"
                    Log.d(TAG, "DebugAppCheckProviderFactory installed.")
                }
            } else if (metaPrefs.getBoolean(KEY_HAS_HARNESS_DEBUG_TOKEN, false)) {
                if (installedProviderKey != "harness_debug") {
                    Log.d(TAG, "Using previously injected harness debug token.")
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                    installedProviderKey = "harness_debug"
                }
            } else if (!siteKey.isNullOrBlank()) {
                // Physical device / sideloaded debug APK without an injected harness debug token:
                // use reCAPTCHA Enterprise and avoid re-installing across Activity recreations.
                if (installedProviderKey != "recaptcha:$siteKey") {
                    val appCheck = FirebaseAppCheck.getInstance()
                    appCheck.installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    installedProviderKey = "recaptcha:$siteKey"
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed for debug build without intent token.")
                    // Warm up reCAPTCHA Enterprise client early in the background
                    appCheck.getAppCheckToken(false)
                        .addOnFailureListener { err ->
                            Log.w(TAG, "Initial App Check warmup failed: ${err.localizedMessage}", err)
                        }
                }
            } else {
                Log.w(TAG, "No debug token found in Intent extra and no recaptcha_site_key available.")
                if (installedProviderKey != "debug_fallback") {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        DebugAppCheckProviderFactory.getInstance()
                    )
                    installedProviderKey = "debug_fallback"
                    Log.d(TAG, "DebugAppCheckProviderFactory installed.")
                }
            }
        } else {
            if (!siteKey.isNullOrBlank()) {
                if (installedProviderKey != "recaptcha:$siteKey") {
                    val appCheck = FirebaseAppCheck.getInstance()
                    appCheck.installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    installedProviderKey = "recaptcha:$siteKey"
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                    appCheck.getAppCheckToken(false)
                        .addOnFailureListener { err ->
                            Log.w(TAG, "Initial release App Check warmup failed: ${err.localizedMessage}", err)
                        }
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found or blank in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return context.getString(resId).takeIf { it.isNotBlank() }
}
