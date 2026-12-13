package com.geckolens.util

import android.content.Context
import android.media.AudioManager
import android.media.AudioAttributes
import android.media.SoundPool
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.geckolens.R

object FeedbackEngine {
    enum class Cue(val pattern: LongArray, val tone: Int, val duration: Int) {
        SAFE(longArrayOf(0, 40), ToneGenerator.TONE_PROP_ACK, 180),
        CAUTION(longArrayOf(0, 65, 85, 65), ToneGenerator.TONE_PROP_BEEP2, 240),
        HIGH_RISK(longArrayOf(0, 130, 70, 170), ToneGenerator.TONE_PROP_NACK, 330),
        SUCCESS(longArrayOf(0, 45, 55, 90), ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 280),
    }

    enum class Reaction(val resource: Int) {
        CURIOUS(R.raw.pip_curious), WARNING(R.raw.pip_warning), CHEER(R.raw.pip_celebrate)
    }

    private var pool: SoundPool? = null
    private var samples = emptyMap<Reaction, Int>()
    private var stream = 0
    private fun preferences(context: Context) = context.getSharedPreferences("pip", Context.MODE_PRIVATE)
    fun voiceEnabled(context: Context) = preferences(context).getBoolean("voice", true)
    fun enableVoice(context: Context, enabled: Boolean) {
        preferences(context).edit().putBoolean("voice", enabled).apply()
        if (enabled) react(context, Reaction.CURIOUS) else silence()
    }

    fun start(context: Context) {
        val audio = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        ).build()
        pool = audio
        samples = Reaction.entries.associateWith { audio.load(context, it.resource, 1) }
    }

    fun stop() {
        pool?.release()
        pool = null
        samples = emptyMap()
        stream = 0
    }

    fun silence() {
        if (stream != 0) pool?.stop(stream)
        stream = 0
    }

    fun react(context: Context, reaction: Reaction) {
        if (!voiceEnabled(context) || context.getSystemService(AudioManager::class.java)?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val sample = samples[reaction] ?: return
        stream = pool?.play(sample, .55f, .55f, 1, 0, 1f) ?: 0
    }

    @Suppress("DEPRECATION")
    fun play(context: Context, cue: Cue, warning: Boolean = false) {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else context.getSystemService(Vibrator::class.java)
        vibrator?.takeIf { it.hasVibrator() }?.vibrate(VibrationEffect.createWaveform(cue.pattern, -1))
        silence()
        if (warning && voiceEnabled(context)) return react(context, Reaction.WARNING)
        val generator = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 45) }.getOrNull() ?: return
        generator.startTone(cue.tone, cue.duration)
        Handler(Looper.getMainLooper()).postDelayed({ generator.release() }, cue.duration + 60L)
    }
}
