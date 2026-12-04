package com.example

import android.app.Application
import android.util.Log
import com.example.ai.FirebaseBootstrap

private const val TAG = "IraApplication"

class IraApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize Default FirebaseApp at application startup before any Activity, ViewModel, or AI usage.
        // App Check is configured in MainActivity.onCreate(intent) to preserve the launch Intent debug token.
        val app = FirebaseBootstrap.ensureInitialized(this)
        if (app == null) {
            Log.e(TAG, "Failed to initialize Default FirebaseApp at startup; verify app/google-services.json.")
        } else {
            Log.d(TAG, "Default FirebaseApp ready at startup: projectId=${app.options.projectId}")
        }
    }
}
