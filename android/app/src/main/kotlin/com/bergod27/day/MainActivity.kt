package com.bergod27.day

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    private val app get() = application as DayApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = dark, navigationBarStyle = dark)
        setContent { DayTheme { DayScreen(app.dashboard, app.tutor) } }
    }

    override fun onStop() {
        super.onStop()   // by now the screen has saved what was being typed
        if (app.dashboard.state.value.unsent) SendJob.schedule(this)
    }
}
