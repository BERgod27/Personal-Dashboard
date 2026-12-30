package com.bergod27.day

import android.app.Application
import com.bergod27.day.core.Api
import com.bergod27.day.core.Dashboard
import com.bergod27.day.core.Exercises
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DayApp : Application() {
    /** Lives as long as the app, so a save goes on when the screen is closed. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var dashboard: Dashboard
        private set

    override fun onCreate() {
        super.onCreate()
        dashboard = Dashboard(File(filesDir, "account"), Api(BuildConfig.SERVER), scope)
        scope.launch {
            dashboard.open()
            Exercises.all   // reading the library takes a moment: better now than when Workouts opens
        }
    }
}
