package com.example.offlineime

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View

/** One application-scoped settings listener; no preference reads on touch DOWN. */
internal class KeyFeedback {
    companion object {
        private val PULSE_MS: LongArray = longArrayOf(0, 8, 11, 15)
        private val AMPLITUDES: IntArray = intArrayOf(0, 95, 150, 210)
        private val CLICK_SCALES: FloatArray = floatArrayOf(0f, 0.35f, 0.60f, 0.90f)
        private var instance: KeyFeedback? = null

        @JvmStatic
        @Synchronized
        fun get(context: Context): KeyFeedback {
            if (instance == null) instance = KeyFeedback(context.applicationContext)
            return requireNotNull(instance)
        }
    }

    @Volatile private var hapticLevel: Int = 0
    @Volatile private var soundVolume: Float = 0f
    @Volatile private var lastPressAt: Long = 0L
    private val preferences: SharedPreferences
    private val audioManager: AudioManager?
    private val vibrator: Vibrator?
    // All effect creation and vibrator IPC take place on this worker.
    private var worker: Handler? = null
    private var effects: Array<VibrationEffect?>? = null
    private val listener: SharedPreferences.OnSharedPreferenceChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (
                key == null ||
                    ("haptic" == key) ||
                    ("sound" == key) ||
                    ("haptic_strength" == key) ||
                    key in listOf("sound_volume", "vibration_enabled", "audio_enabled", "sound_type")
            )
                reload()
        }

    private constructor(context: Context) {
        preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        audioManager = (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
        vibrator = (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
        reload()
        preferences.registerOnSharedPreferenceChangeListener(listener)
    }

    private fun reload() {
        val haptic =
            preferences
                .getString(
                    "haptic_strength",
                    (if (preferences.getBoolean("haptic", true)) "standard" else "off"),
                )
                .orEmpty()
        hapticLevel =
            (if (!preferences.getBoolean("vibration_enabled", haptic != "off")) 0
            else (if ("light" == haptic) 1 else (if ("strong" == haptic) 3 else 2)))
        val sound =
            preferences
                .getString(
                    "sound_volume",
                    (if (preferences.getBoolean("sound", false)) "medium" else "off"),
                )
                .orEmpty()
        soundVolume =
            (if (!preferences.getBoolean("audio_enabled", sound != "off")) 0f else if ("low" == sound) 0.25f
            else (if ("medium" == sound) 0.55f else (if ("high" == sound) 1f else 0.55f)))
    }

    fun press(view: View) {
        lastPressAt = android.os.SystemClock.uptimeMillis()
        view.setSoundEffectsEnabled(false)
        if (hapticLevel == 0 && soundVolume == 0f) return
        if (worker == null) {
            val thread = HandlerThread("ime-key-feedback")
            thread.start()
            worker = Handler(thread.getLooper())
            worker?.post(this::createEffects)
        }
        worker?.post(this::playFeedback)
    }

    private fun createEffects() {
        if (vibrator == null || !vibrator.hasVibrator()) return
        val effects = arrayOfNulls<VibrationEffect>(PULSE_MS.size).also { effects = it }
        val amplitude: Boolean = vibrator.hasAmplitudeControl()
        val click: Boolean =
            Build.VERSION.SDK_INT >= 30 &&
                vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
        for (level in 1 until effects.size) {
            if (Build.VERSION.SDK_INT >= 30 && click) {
                effects[level] =
                    VibrationEffect.startComposition()
                        .addPrimitive(
                            VibrationEffect.Composition.PRIMITIVE_CLICK,
                            CLICK_SCALES[level],
                        )
                        .compose()
            } else {
                effects[level] =
                    VibrationEffect.createOneShot(
                        PULSE_MS[level],
                        (if (amplitude) AMPLITUDES[level] else VibrationEffect.DEFAULT_AMPLITUDE),
                    )
            }
        }
    }

    private fun playFeedback() {
        val level: Int = hapticLevel
        if (level > 0) effects?.get(level)?.let { vibrator?.vibrate(it) }
        val volume: Float = soundVolume
        if (volume > 0 && audioManager != null)
            audioManager.playSoundEffect(when (preferences.getString("sound_type","click")) {
                "key" -> AudioManager.FX_KEYPRESS_STANDARD
                "return" -> AudioManager.FX_KEYPRESS_RETURN
                else -> AudioManager.FX_KEY_CLICK
            }, volume)
    }

    fun quietFor(milliseconds: Long): Boolean =
        android.os.SystemClock.uptimeMillis() - lastPressAt >= milliseconds
}
