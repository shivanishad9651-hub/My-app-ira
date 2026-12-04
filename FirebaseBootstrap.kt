package com.example.ai

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

private const val TAG = "FirebaseBootstrap"

object FirebaseBootstrap {
    @Volatile
    private var cachedApp: FirebaseApp? = null

    fun ensureInitialized(context: Context): FirebaseApp? {
        val appContext = context.applicationContext ?: context
        cachedApp?.let { existing ->
            if (FirebaseApp.getApps(appContext).isNotEmpty()) {
                return existing
            }
        }

        synchronized(this) {
            val apps = FirebaseApp.getApps(appContext)
            if (apps.isNotEmpty()) {
                val defaultApp = apps.firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
                    ?: FirebaseApp.getInstance()
                return defaultApp.also { cachedApp = it }
            }

            // 1. Standard google-services.json resource lookup
            val defaultInit = runCatching { FirebaseApp.initializeApp(appContext) }
                .onFailure { Log.w(TAG, "Standard FirebaseApp.initializeApp failed", it) }
                .getOrNull()
            if (defaultInit != null) {
                cachedApp = defaultInit
                Log.d(TAG, "FirebaseApp initialized via default resources (${defaultInit.options.projectId}).")
                return defaultInit
            }

            // 2. Fallback: explicitly read generated google-services string resources using appContext.packageName
            val fallbackOptions = buildOptionsFromPackageResources(appContext)
            if (fallbackOptions != null) {
                val fallbackInit = runCatching {
                    FirebaseApp.initializeApp(appContext, fallbackOptions)
                }.onFailure {
                    Log.e(TAG, "Fallback FirebaseApp.initializeApp(context, options) failed", it)
                }.getOrNull()

                if (fallbackInit != null) {
                    cachedApp = fallbackInit
                    Log.d(TAG, "FirebaseApp initialized via package resource fallback (${fallbackInit.options.projectId}).")
                    return fallbackInit
                }
            } else {
                Log.e(TAG, "google_app_id string resource missing in package ${appContext.packageName}")
            }

            return null
        }
    }

    private fun buildOptionsFromPackageResources(context: Context): FirebaseOptions? {
        val appId = readStringResource(context, "google_app_id")
        val apiKey = readStringResource(context, "google_api_key")
        if (appId.isNullOrBlank() || apiKey.isNullOrBlank()) {
            return null
        }
        return FirebaseOptions.Builder().apply {
            setApplicationId(appId)
            setApiKey(apiKey)
            readStringResource(context, "gcm_defaultSenderId")?.let { setGcmSenderId(it) }
            readStringResource(context, "google_storage_bucket")?.let { setStorageBucket(it) }
            readStringResource(context, "project_id")?.let { setProjectId(it) }
            readStringResource(context, "firebase_database_url")?.let { setDatabaseUrl(it) }
        }.build()
    }

    private fun readStringResource(context: Context, name: String): String? {
        val resId = context.resources.getIdentifier(name, "string", context.packageName)
        if (resId == 0) return null
        return runCatching { context.getString(resId) }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
