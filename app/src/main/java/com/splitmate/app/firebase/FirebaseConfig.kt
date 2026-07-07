package com.splitmate.app.firebase

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

/**
 * Firebase is OPTIONAL. Fill in the four values below from your Firebase
 * console (see FIREBASE-SETUP.md in the project root) and rebuild — that
 * enables the Chats page and push notifications. Until then the app works
 * exactly as before and the Chats tab shows setup instructions.
 *
 * We initialize Firebase manually (instead of the google-services plugin)
 * so the project still BUILDS AND RUNS with the placeholders untouched.
 */
object FirebaseConfig {

    // ---- PASTE YOUR VALUES HERE (Firebase console -> Project settings) ----
    private const val PROJECT_ID = "PASTE_PROJECT_ID"          // e.g. splitmate-4a1b2
    private const val APPLICATION_ID = "PASTE_APP_ID"          // e.g. 1:8393...:android:ab12cd34
    private const val API_KEY = "PASTE_API_KEY"                // e.g. AIzaSy...
    private const val SENDER_ID = "PASTE_SENDER_ID"            // e.g. 839305300263 (project number)
    // -----------------------------------------------------------------------

    val isConfigured: Boolean
        get() = !PROJECT_ID.startsWith("PASTE") &&
            !APPLICATION_ID.startsWith("PASTE") &&
            !API_KEY.startsWith("PASTE") &&
            !SENDER_ID.startsWith("PASTE")

    /** Safe to call always; does nothing until the values above are filled. */
    fun init(context: Context) {
        if (!isConfigured) return
        if (FirebaseApp.getApps(context).isNotEmpty()) return
        val options = FirebaseOptions.Builder()
            .setProjectId(PROJECT_ID)
            .setApplicationId(APPLICATION_ID)
            .setApiKey(API_KEY)
            .setGcmSenderId(SENDER_ID)
            .build()
        runCatching { FirebaseApp.initializeApp(context, options) }
    }
}
