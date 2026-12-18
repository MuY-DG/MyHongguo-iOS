package dev.margbug.myhongguo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.margbug.myhongguo.bridge.HongguoApi
import dev.margbug.myhongguo.data.AppSettings
import dev.margbug.myhongguo.data.AppStores
import dev.margbug.myhongguo.data.CrashReporter
import dev.margbug.myhongguo.data.WatchLibrary
import dev.margbug.myhongguo.ui.MuYbabyApp

class MainActivity : ComponentActivity() {
    private lateinit var library: WatchLibrary
    private lateinit var settings: AppSettings
    private lateinit var stores: AppStores

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashReporter.install(applicationContext)
        enableEdgeToEdge()
        HongguoApi.init(applicationContext)
        library = WatchLibrary(applicationContext)
        settings = AppSettings(applicationContext)
        stores = AppStores(applicationContext)
        setContent {
            MuYbabyApp(
                library = library,
                settings = settings,
                stores = stores,
            )
        }
    }
}
