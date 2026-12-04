package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = IraApplication::class)
class ExampleRobolectricTest {

    @Test
    fun `app name and default firebase app initialize cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Ira", context.getString(R.string.app_name))

        val apps = FirebaseApp.getApps(context)
        assertFalse("FirebaseApp should be initialized by IraApplication", apps.isEmpty())

        val defaultApp = FirebaseApp.getInstance()
        assertNotNull(defaultApp)
        assertEquals("ira-454be", defaultApp.options.projectId)
        assertEquals("1:497468511543:android:b2e92976000b662af576b2", defaultApp.options.applicationId)

        // Verify Firebase.ai resolves cleanly without Default FirebaseApp error
        val ai = Firebase.ai
        assertNotNull(ai)
    }
}
