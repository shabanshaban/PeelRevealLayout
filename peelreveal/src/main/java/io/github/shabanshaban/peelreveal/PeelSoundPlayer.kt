package io.github.shabanshaban.peelreveal

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.SystemClock
import kotlin.math.exp
import kotlin.math.sqrt

/** Optional UI sound. Never requests audio focus or retains a View/Activity. Main-thread only. */
internal class PeelSoundPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var bank: SoundBank? = null
    private var streamId = 0
    private var level = 0f
    private var rate = 0.8f
    private var fade: ValueAnimator? = null
    private var nextPolicyCheckMs = 0L
    private var audible = false

    fun setActive(active: Boolean, resourceId: Int = R.raw.peel_rustle) {
        if (bank != null && (!active || bank?.resourceId != resourceId)) {
            stop()
            bank?.let { SoundBank.release(it) }
            bank = null
        }
        if (active && bank == null) bank = SoundBank.acquire(appContext, resourceId)
    }

    fun motion(speedDpPerSecond: Float, maxVolume: Float, seconds: Float) {
        val sound = bank ?: return
        if (speedDpPerSecond < 6f || maxVolume <= 0f) {
            fadeOut()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now >= nextPolicyCheckMs) {
            nextPolicyCheckMs = now + 150L
            audible = audioManager?.let {
                it.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
                    it.getStreamVolume(AudioManager.STREAM_SYSTEM) > 0
            } ?: false
        }
        if (!audible) {
            stop()
            return
        }
        if (!sound.ready) return
        cancelFade()
        val intensity = sqrt((speedDpPerSecond / 1000f).coerceIn(0f, 1f))
        val blend = 1f - exp(-seconds / 0.025f)
        level += ((0.12f + intensity * 0.88f) * maxVolume - level) * blend
        rate += ((0.75f + intensity * 0.65f) - rate) * blend
        if (streamId == 0) {
            // Loading never starts playback by itself: a later motion frame must request it.
            streamId = sound.pool.play(sound.sampleId, 0f, 0f, 1, -1, rate)
            level = 0f
            return // The following motion frame fades in from silence.
        }
        if (streamId != 0) {
            sound.pool.setVolume(streamId, level, level)
            sound.pool.setRate(streamId, rate)
        }
    }

    fun fadeOut() {
        if (streamId == 0 || fade != null) return
        val sound = bank ?: return
        val fadingStream = streamId
        val nextFade = ValueAnimator.ofFloat(level, 0f).apply {
            duration = 55L
            addUpdateListener {
                level = it.animatedValue as Float
                sound.pool.setVolume(fadingStream, level, level)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (fade !== animation) return
                    fade = null
                    stop()
                }
            })
        }
        fade = nextFade
        nextFade.start()
    }

    fun stop() {
        cancelFade()
        if (streamId != 0) bank?.pool?.stop(streamId)
        streamId = 0
        level = 0f
        rate = 0.8f
    }

    private fun cancelFade() {
        fade?.let {
            it.removeAllUpdateListeners()
            it.removeAllListeners()
            it.cancel()
        }
        fade = null
    }

    private class SoundBank private constructor(val pool: SoundPool, val resourceId: Int) {
        var sampleId = 0
        @Volatile var ready = false
        @Volatile private var released = false
        private var references = 0

        companion object {
            private val shared = mutableMapOf<Int, SoundBank>()

            fun acquire(context: Context, resourceId: Int): SoundBank? {
                val bank = shared[resourceId] ?: create(context, resourceId) ?: return null
                bank.references++
                return bank
            }

            private fun create(context: Context, resourceId: Int): SoundBank? {
                val pool = try {
                    SoundPool.Builder()
                        .setMaxStreams(2)
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build(),
                        )
                        .build()
                } catch (_: RuntimeException) {
                    return null
                }
                return try {
                    SoundBank(pool, resourceId).also { created ->
                        pool.setOnLoadCompleteListener { _, sample, status ->
                            if (!created.released && sample == created.sampleId) created.ready = status == 0
                        }
                        created.sampleId = pool.load(context, resourceId, 1)
                        shared[resourceId] = created
                    }
                } catch (_: RuntimeException) {
                    pool.release()
                    null // Sound is optional; a device audio failure must not break peeling.
                }
            }

            fun release(bank: SoundBank) {
                bank.references--
                if (bank.references == 0) {
                    bank.released = true
                    bank.ready = false
                    bank.pool.release()
                    if (shared[bank.resourceId] === bank) shared.remove(bank.resourceId)
                }
            }
        }
    }
}
