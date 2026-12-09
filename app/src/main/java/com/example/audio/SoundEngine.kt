package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Offline procedural audio synthesizer using Android AudioTrack.
 * Generates sonar pings, footsteps, water splashes, alert cues, and chimes with zero external audio assets.
 */
class SoundEngine {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

  @Volatile var isMuted: Boolean = false

  @Volatile private var pingSamples: ShortArray? = null
  @Volatile private var footstepSamples: ShortArray? = null
  @Volatile private var splashSamples: ShortArray? = null
  @Volatile private var wadeSamples: ShortArray? = null
  @Volatile private var suspiciousSamples: ShortArray? = null
  @Volatile private var alertSamples: ShortArray? = null
  @Volatile private var winSamples: ShortArray? = null
  @Volatile private var loseSamples: ShortArray? = null
  @Volatile private var shardSamples: ShortArray? = null
  @Volatile private var unlockSamples: ShortArray? = null

  init {
    scope.launch {
      pingSamples = synthesizePing()
      footstepSamples = synthesizeFootstep()
      splashSamples = synthesizeSplash()
      wadeSamples = synthesizeGentleWade()
      suspiciousSamples = synthesizeSuspiciousCue()
      alertSamples = synthesizeAlertCue()
      winSamples = synthesizeWinChime()
      loseSamples = synthesizeLoseDrop()
      shardSamples = synthesizeShardChime()
      unlockSamples = synthesizePortalUnlock()
    }
  }

  fun playPing() = playSamples(pingSamples)

  fun playFootstep() = playSamples(footstepSamples)

  fun playSplash() = playSamples(splashSamples)

  fun playGentleWade() = playSamples(wadeSamples)

  fun playSuspicious() = playSamples(suspiciousSamples)

  fun playAlert() = playSamples(alertSamples)

  fun playWin() = playSamples(winSamples)

  fun playLose() = playSamples(loseSamples)

  fun playShardCollect() = playSamples(shardSamples)

  fun playPortalUnlock() = playSamples(unlockSamples)

  private fun playSamples(samples: ShortArray?) {
    if (isMuted || samples == null) return
    scope.launch {
      runCatching {
        val byteCount = samples.size * 2
        val attributes =
          AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format =
          AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track =
          AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setBufferSizeInBytes(byteCount)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(samples, 0, samples.size)
        track.setNotificationMarkerPosition(samples.size)
        track.setPlaybackPositionUpdateListener(
          object : AudioTrack.OnPlaybackPositionUpdateListener {
            override fun onMarkerReached(t: AudioTrack) {
              runCatching {
                t.stop()
                t.release()
              }
            }

            override fun onPeriodicNotification(t: AudioTrack) = Unit
          }
        )
        track.play()
      }
    }
  }

  private fun synthesizePing(): ShortArray {
    val duration = 0.42f
    val count = (SAMPLE_RATE * duration).toInt()
    return ShortArray(count) { i ->
      val t = i.toFloat() / SAMPLE_RATE
      val env = exp(-9.5f * t)
      val fundamental = sin(2.0 * PI * 1160.0 * t)
      val harmonic = sin(2.0 * PI * 2320.0 * t) * 0.25
      ((fundamental + harmonic) * env * 0.45 * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private fun synthesizeFootstep(): ShortArray {
    val duration = 0.065f
    val count = (SAMPLE_RATE * duration).toInt()
    return ShortArray(count) { i ->
      val t = i.toFloat() / SAMPLE_RATE
      val env = exp(-55f * t)
      val thud = sin(2.0 * PI * (135.0 - 65.0 * (t / duration)) * t)
      (thud * env * 0.22 * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private fun synthesizeSplash(): ShortArray {
    val duration = 0.34f
    val count = (SAMPLE_RATE * duration).toInt()
    val rng = Random(42)
    var lp = 0f
    return ShortArray(count) { i ->
      val t = i.toFloat() / SAMPLE_RATE
      val env = exp(-9.0f * t)
      val white = rng.nextFloat() * 2f - 1f
      // Band-limited liquid splash burst + low droplet plop
      lp = lp * 0.72f + white * 0.28f
      val plop = sin(2.0 * PI * (280.0 + 420.0 * t) * t) * exp(-16f * t) * 0.35
      ((lp * 0.75 + plop) * env * 0.55 * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private fun synthesizeGentleWade(): ShortArray {
    val duration = 0.12f
    val count = (SAMPLE_RATE * duration).toInt()
    val rng = Random(7)
    var lp = 0f
    return ShortArray(count) { i ->
      val t = i.toFloat() / SAMPLE_RATE
      val env = exp(-26f * t)
      val white = rng.nextFloat() * 2f - 1f
      lp = lp * 0.85f + white * 0.15f
      (lp * env * 0.22 * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private fun synthesizeSuspiciousCue(): ShortArray {
    val duration = 0.24f
    val count = (SAMPLE_RATE * duration).toInt()
    return ShortArray(count) { i ->
      val t = i.toFloat() / SAMPLE_RATE
      val freq = if (t < 0.11f) 520.0 else 680.0
      val localT = if (t < 0.11f) t else t - 0.11f
      val env = exp(-18f * localT)
      (sin(2.0 * PI * freq * t) * env * 0.35 * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private fun synthesizeAlertCue(): ShortArray {
    val duration = 0.32f
    val count = (SAMPLE_RATE * duration).toInt()
    return ShortArray(count) { i ->
      val t = i.toFloat() / SAMPLE_RATE
      val pulse = if ((t * 16f).toInt() % 2 == 0) 1.0 else 0.35
      val env = exp(-5f * t)
      val tone = sin(2.0 * PI * 880.0 * t) + sin(2.0 * PI * 1320.0 * t) * 0.4
      (tone * pulse * env * 0.38 * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private fun synthesizeWinChime(): ShortArray {
    val duration = 0.55f
    val count = (SAMPLE_RATE * duration).toInt()
    val notes = doubleArrayOf(587.33, 880.0, 1174.66)
    return ShortArray(count) { i ->
      val t = i.toFloat() / SAMPLE_RATE
      val idx = ((t / duration) * notes.size).toInt().coerceIn(0, notes.lastIndex)
      val localT = t - idx * (duration / notes.size)
      val env = exp(-7f * localT)
      (sin(2.0 * PI * notes[idx] * t) * env * 0.38 * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private fun synthesizeLoseDrop(): ShortArray {
    val duration = 0.45f
    val count = (SAMPLE_RATE * duration).toInt()
    return ShortArray(count) { i ->
      val t = i.toFloat() / SAMPLE_RATE
      val freq = 320.0 - 210.0 * (t / duration)
      val env = exp(-5.5f * t)
      (sin(2.0 * PI * freq * t) * env * 0.45 * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private fun synthesizeShardChime(): ShortArray {
    val duration = 0.28f
    val count = (SAMPLE_RATE * duration).toInt()
    return ShortArray(count) { i ->
      val t = i.toFloat() / SAMPLE_RATE
      val freq = if (t < 0.12f) 987.77 else 1318.51
      val env = exp(-12f * (if (t < 0.12f) t else t - 0.12f))
      (sin(2.0 * PI * freq * t) * env * 0.36 * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private fun synthesizePortalUnlock(): ShortArray {
    val duration = 0.44f
    val count = (SAMPLE_RATE * duration).toInt()
    val notes = doubleArrayOf(523.25, 783.99, 1046.50, 1567.98)
    return ShortArray(count) { i ->
      val t = i.toFloat() / SAMPLE_RATE
      val idx = ((t / duration) * notes.size).toInt().coerceIn(0, notes.lastIndex)
      val localT = t - idx * (duration / notes.size)
      val env = exp(-8f * localT)
      (sin(2.0 * PI * notes[idx] * t) * env * 0.36 * Short.MAX_VALUE).toInt().toShort()
    }
  }

  private companion object {
    const val SAMPLE_RATE = 22050
  }
}
