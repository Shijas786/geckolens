package com.geckolens.util

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.geckolens.data.RiskLevel

object FeedbackEngine {
    enum class Cue(val pattern: LongArray, val tone: Int, val duration: Int) {
        SAFE(longArrayOf(0, 40), ToneGenerator.TONE_PROP_ACK, 180),
        CAUTION(longArrayOf(0, 65, 85, 65), ToneGenerator.TONE_PROP_BEEP2, 240),
        HIGH_RISK(longArrayOf(0, 130, 70, 170), ToneGenerator.TONE_PROP_NACK, 330),
        SUCCESS(longArrayOf(0, 45, 55, 90), ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 280),
    }

    fun play(context: Context, risk: RiskLevel) = play(context, Cue.valueOf(risk.name))

    @Suppress("DEPRECATION")
    fun play(context: Context, cue: Cue) {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else context.getSystemService(Vibrator::class.java)
        vibrator?.takeIf { it.hasVibrator() }?.vibrate(VibrationEffect.createWaveform(cue.pattern, -1))
        val generator = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 45) }.getOrNull() ?: return
        generator.startTone(cue.tone, cue.duration)
        Handler(Looper.getMainLooper()).postDelayed({ generator.release() }, cue.duration + 60L)
    }
}
