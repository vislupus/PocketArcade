package com.vislupus.pocketarcade.platform

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings as SystemSettings
import android.view.HapticFeedbackConstants
import android.view.View
import com.vislupus.pocketarcade.config.AppConfig
import com.vislupus.pocketarcade.data.repository.SqliteDataStore
import com.vislupus.pocketarcade.engine.DataStore
import com.vislupus.pocketarcade.engine.Host
import com.vislupus.pocketarcade.engine.Job
import com.vislupus.pocketarcade.engine.PrefStore
import com.vislupus.pocketarcade.engine.Texts
import java.util.Locale
import java.util.concurrent.ExecutorService

/** Android implementation of [Host]: resources, preferences, SQLite, haptics and threads. */
class AndroidHost(
    private val context: Context,
    override val prefs: PrefStore,
    private val store: SqliteDataStore,
    private val worker: ExecutorService,
    override val versionName: String,
) : Host {
    private val main = Handler(Looper.getMainLooper())
    private var res: Resources = context.resources

    private val vibrator: Vibrator? = run {
        val v = if (Build.VERSION.SDK_INT >= 31) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (v != null && v.hasVibrator()) v else null
    }
    var view: View? = null

    /** Set when the activity is destroyed so late background results are dropped. */
    @Volatile
    var destroyed = false

    override val data: DataStore get() = store

    override val texts: Texts = object : Texts {
        override fun get(id: Int): String = res.getString(id)
        override fun format(id: Int, vararg args: Any): String = res.getString(id, *args)
    }

    override val density: Float get() = context.resources.displayMetrics.density
    override val fontScale: Float get() = context.resources.configuration.fontScale

    override val systemDark: Boolean
        get() = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    override val animationsEnabled: Boolean
        get() = SystemSettings.Global.getFloat(context.contentResolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

    /**
     * Button ticks use the view's haptic feedback, which follows the system "touch feedback"
     * switch. Game events (a cleared square, a hit, a finished game) drive the vibrator directly,
     * because many phones ship with touch feedback off or barely noticeable and the events would
     * then never be felt. The in-app Vibration setting switches both off.
     */
    override fun haptic(kind: Int) {
        if (kind == Host.HAPTIC_TICK) {
            view?.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            return
        }
        val vib = vibrator
        if (vib != null) {
            try {
                val effect = when (kind) {
                    Host.HAPTIC_STRONG -> VibrationEffect.createOneShot(AppConfig.HAPTIC_STRONG_MS, VibrationEffect.DEFAULT_AMPLITUDE)
                    Host.HAPTIC_REJECT -> VibrationEffect.createWaveform(REJECT_PATTERN, -1)
                    else -> VibrationEffect.createOneShot(AppConfig.HAPTIC_CONFIRM_MS, VibrationEffect.DEFAULT_AMPLITUDE)
                }
                vib.vibrate(effect)
                return
            } catch (e: RuntimeException) {
                // Fall through to the view feedback: a vendor vibrator service must never crash a game.
            }
        }
        val constant = when (kind) {
            Host.HAPTIC_CONFIRM -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            Host.HAPTIC_REJECT -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            else -> HapticFeedbackConstants.LONG_PRESS
        }
        view?.performHapticFeedback(constant)
    }

    override fun invalidate() {
        view?.invalidate()
    }

    override fun invalidateAfter(ms: Long) {
        view?.postInvalidateDelayed(ms.coerceIn(0, 60_000))
    }

    override fun uptimeMs(): Long = SystemClock.uptimeMillis()

    override fun <T> runAsync(work: () -> T, done: (T) -> Unit): Job {
        val job = object : Job {
            @Volatile
            var cancelled = false
            override fun cancel() {
                cancelled = true
            }
        }
        worker.execute {
            if (job.cancelled || destroyed) return@execute
            val result = work()
            main.post { if (!job.cancelled && !destroyed) done(result) }
        }
        return job
    }

    /** Rebuilds the localized resources from the language preference (0 system, 1 en, 2 bg). */
    override fun languageChanged() {
        val choice = prefs.getInt("language", AppConfig.DEFAULT_LANGUAGE)
        res = if (choice == 1 || choice == 2) {
            val config = Configuration(context.resources.configuration)
            config.setLocale(Locale.forLanguageTag(if (choice == 2) "bg" else "en"))
            context.createConfigurationContext(config).resources
        } else {
            context.resources
        }
    }

    private companion object {
        /** Two short buzzes: start delay, on, off, on (milliseconds). */
        val REJECT_PATTERN = longArrayOf(0, 28, 50, 28)
    }
}
