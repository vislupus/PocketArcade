package com.vislupus.pocketarcade

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.vislupus.pocketarcade.data.local.ArcadeDb
import com.vislupus.pocketarcade.data.repository.PrefsStore
import com.vislupus.pocketarcade.data.repository.SqliteDataStore
import com.vislupus.pocketarcade.engine.ArcadeApp
import com.vislupus.pocketarcade.platform.AndroidHost
import com.vislupus.pocketarcade.platform.GameView
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Single activity. Wires the platform services into the platform-independent [ArcadeApp] and
 * forwards lifecycle, back presses and configuration changes. It is not recreated on rotation,
 * theme or font-scale changes (see the manifest), so the screen stack survives them.
 */
class MainActivity : Activity() {
    private lateinit var view: GameView
    private lateinit var host: AndroidHost
    private lateinit var io: ExecutorService
    private lateinit var worker: ExecutorService
    private var db: ArcadeDb? = null
    private var arcade: ArcadeApp? = null
    // Typed as Any so that devices below Android 13 never have to resolve the callback class.
    private var backCallback: Any? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        io = Executors.newSingleThreadExecutor()
        worker = Executors.newSingleThreadExecutor()
        val database = ArcadeDb(this)
        db = database
        val store = SqliteDataStore(database, io)
        val prefs = PrefsStore(getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE))
        host = AndroidHost(this, prefs, store, worker, readVersionName())
        host.languageChanged()

        view = GameView(this)
        view.contentDescription = host.texts.get(R.string.a11y_game_area)
        host.view = view
        setContentView(view)
        setupEdgeToEdge()

        // Records and saved games are read off the main thread; the first screen appears when ready.
        val main = Handler(Looper.getMainLooper())
        io.execute {
            val loaded = try {
                store.load()
            } catch (e: android.database.SQLException) {
                null // Unreadable database: start with empty records rather than crash; nothing is deleted.
            }
            main.post {
                if (isDestroyed) return@post
                if (loaded != null) store.adopt(loaded)
                val app = ArcadeApp(host)
                arcade = app
                app.start()
                view.app = app
                applySystemBarStyle()
            }
        }

        if (Build.VERSION.SDK_INT >= 33) {
            val cb = OnBackInvokedCallback { handleBack() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
            backCallback = cb
        }
    }

    private fun readVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
        ""
    }

    /** Draw behind the system bars; the screens keep their content inside the reported insets. */
    private fun setupEdgeToEdge() {
        val w = window
        if (Build.VERSION.SDK_INT >= 28) {
            val lp = w.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            w.attributes = lp
        }
        if (Build.VERSION.SDK_INT >= 30) {
            @Suppress("DEPRECATION")
            w.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        if (Build.VERSION.SDK_INT < 35) {
            // Android 15+ makes the bars transparent on its own; these calls are for older versions.
            @Suppress("DEPRECATION")
            w.statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            w.navigationBarColor = Color.TRANSPARENT
        }
        applySystemBarStyle()
    }

    /** Dark icons on the light theme, light icons on the dark theme. */
    private fun applySystemBarStyle() {
        val light = arcade?.ui?.pal?.dark == false
        val w = window
        if (Build.VERSION.SDK_INT >= 30) {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            w.insetsController?.setSystemBarsAppearance(if (light) mask else 0, mask)
        } else {
            @Suppress("DEPRECATION")
            run {
                var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                if (light) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                w.decorView.systemUiVisibility = flags
            }
        }
    }

    private fun handleBack() {
        val app = arcade
        if (app == null || !app.back()) finish()
        applySystemBarStyle()
    }

    @Deprecated("Used on Android 12 and older; newer versions use the back callback registered in onCreate.")
    override fun onBackPressed() {
        handleBack()
    }

    override fun onResume() {
        super.onResume()
        view.resetClock()
        applySystemBarStyle()
        view.invalidate()
    }

    override fun onPause() {
        // Saved states are queued to SQLite here, before the process can be stopped.
        arcade?.pause()
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        host.languageChanged()
        view.contentDescription = host.texts.get(R.string.a11y_game_area)
        arcade?.appearanceChanged()
        applySystemBarStyle()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBarStyle()
    }

    override fun onDestroy() {
        host.destroyed = true
        host.view = null
        val cb = backCallback
        if (cb != null && Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb as OnBackInvokedCallback)
        }
        worker.shutdownNow()
        // Let queued writes finish, then close the database on the same thread.
        val database = db
        io.execute { database?.close() }
        io.shutdown()
        super.onDestroy()
    }

    private companion object {
        const val PREFS_NAME = "settings"
    }
}
