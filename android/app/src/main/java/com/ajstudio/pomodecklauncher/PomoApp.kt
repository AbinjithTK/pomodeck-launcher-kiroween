package com.ajstudio.pomodecklauncher

import android.app.Application
import com.ajstudio.pomodecklauncher.ai.HybridAi
import kotlinx.coroutines.launch
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

class PomoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Firebase is initialised from local.properties values (see app/build.gradle.kts).
        // Without them the launcher still works; only AI features report "not set up".
        if (BuildConfig.FB_PROJECT_ID.isNotBlank() && BuildConfig.FB_APP_ID.isNotBlank()) {
            val options = FirebaseOptions.Builder()
                .setProjectId(BuildConfig.FB_PROJECT_ID)
                .setApplicationId(BuildConfig.FB_APP_ID)
                .setApiKey(BuildConfig.FB_API_KEY)
                .build()
            FirebaseApp.initializeApp(this, options)
            // Debug provider: the token appears in logcat and must be registered in
            // Firebase console > App Check > Manage debug tokens. Accepted for submissions.
            Firebase.appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
            HybridAi.configured = true
            HybridAi.appContext = applicationContext
            // Routing values from Remote Config, fetched once in the background. Defaults apply until then.
            com.ajstudio.pomodecklauncher.ai.AiConfig.start()
            if (com.ajstudio.pomodecklauncher.ai.AiDiag.on) kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                com.ajstudio.pomodecklauncher.ai.AiDiag.rowCounts(this@PomoApp); kotlinx.coroutines.delay(4_000); HybridAi.diagProbe()
            }
        }
        // Pomo's animated face. If the native library fails to load, PomoFace falls back to a circle.
        runCatching { app.rive.runtime.kotlin.core.Rive.init(this) }
        // Local agents every 6 hours. Nothing they read leaves the phone.
        com.ajstudio.pomodecklauncher.agents.AgentRunner.schedule(this)
        // Quiet check-ins: rules only, at most a few runs a day, skipped without Usage Access.
        com.ajstudio.pomodecklauncher.data.CheckIns.schedule(this)
        // Waits in "Working on" tasks pick up again after a reboot or a cleared app.
        com.ajstudio.pomodecklauncher.data.TaskScheduler.ensure(this)
    }
}
