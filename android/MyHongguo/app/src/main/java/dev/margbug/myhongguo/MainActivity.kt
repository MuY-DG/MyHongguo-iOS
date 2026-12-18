package dev.margbug.myhongguo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.AppSettings
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.ui.MuYbabyApp

class MainActivity : ComponentActivity() {
    private lateinit var library: WatchLibrary
    private lateinit var settings: AppSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        HongguoApi.init(applicationContext)
        library = WatchLibrary(applicationContext)
        settings = AppSettings(applicationContext)
        setContent {
            MuYbabyApp(library = library, settings = settings)
        }
    }
}
