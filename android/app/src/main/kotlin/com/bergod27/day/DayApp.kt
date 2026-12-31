package com.bergod27.day

import android.app.Application
import android.net.http.HttpResponseCache
import com.bergod27.day.core.Api
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.Exercises
import com.bergod27.day.core.Tutor
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DayApp : Application() {
    /** Lives as long as the app, so a save goes on when the screen is closed. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var dashboard: Dashboard
        private set
    lateinit var tutor: Tutor
        private set
    private lateinit var model: LocalModel

    override fun onCreate() {
        super.onCreate()
        dashboard = Dashboard(File(filesDir, "account"), Api(BuildConfig.SERVER), scope)
        model = LocalModel(this, scope)
        tutor = Tutor(dashboard, model, scope)
        model.look()   // for a download that went on while the app was closed
        scope.launch {
            dashboard.open()
            Exercises.all   // reading the library takes a moment: better now than when Workouts opens
            // The pictures of the news stay on the phone for as long as their papers allow. Without room for that, they come from the network each time.
            try { HttpResponseCache.install(File(cacheDir, "http"), 30L shl 20) } catch (e: IOException) { }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) model.hidden()
    }
}
