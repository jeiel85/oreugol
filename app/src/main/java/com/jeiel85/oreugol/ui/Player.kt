package com.jeiel85.oreugol.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Process
import android.util.Log
import com.jeiel85.oreugol.core.Box
import com.jeiel85.oreugol.core.SPEEDS
import com.jeiel85.oreugol.core.STEPS
import com.jeiel85.oreugol.core.Strip
import com.jeiel85.oreugol.core.around
import kotlin.concurrent.thread

/** What the screen asks of the one who plays. The screen knows only this, so that it can be drawn where nothing can sound (the previews). */
interface Player {
    /** Where the strip is under the comb as it is heard now (the step, and how far towards the next), or less than 0 while it stands. */
    val place: Float
    fun start(strip: Strip)
    fun stop()
    /** A tooth plucked by hand. */
    fun strike(note: Int)
}

/** Hands what the box makes on to the phone, a hundredth of a second at a time, on a thread of its own; and sleeps while there is nothing to hear. */
class Speaker : Player {
    private val box = Box(RATE)
    private val wake = Object()
    @Volatile private var alive = true
    /** How long what is handed on waits before it is heard, in seconds: what is seen is held back by as much, so that the comb is where the sound is. */
    @Volatile private var behind = 0.0
    @Volatile private var strip: Strip? = null
    @Volatile private var begun = 0L
    /** Set when the phone gave no way to play, or took it away: the strip then goes round by the clock, without a sound, so that the toy does not stand dead. */
    @Volatile private var mute = false

    private val thread = thread(name = "box") {
        // Sound first, so that it does not stutter while the screen is busy. A phone that will not have it still plays.
        try { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) } catch (e: RuntimeException) { Log.w("Oreugol", "the sound thread keeps its usual priority", e) }
        try {
            val least = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val bytes = maxOf(least, RATE / 12 * 2)   // room for a twelfth of a second, or what the phone needs at least
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(bytes).setTransferMode(AudioTrack.MODE_STREAM).build()
            // What is handed on waits in the track's own room, and then about a twentieth of a second more in the phone.
            behind = track.bufferSizeInFrames.toDouble() / RATE + .05
            val part = ShortArray(RATE / 100)
            try {
                while (alive) {
                    // Nothing to hear and nothing coming: the phone's sound is let go until a tooth is plucked or the strip is set going.
                    if (box.quiet) {
                        track.pause(); track.flush()
                        synchronized(wake) { while (alive && box.quiet) wake.wait() }
                        if (!alive) break
                        track.play()
                    }
                    box.render(part)
                    val written = track.write(part, 0, part.size)   // waits while the phone still has enough to say
                    if (written < 0) { Log.w("Oreugol", "no sound: the phone stopped taking it ($written)"); mute = true; break }
                }
            } finally { track.release() }
        } catch (e: RuntimeException) { Log.w("Oreugol", "no sound: the phone gave no way to play", e); mute = true }
    }

    override val place: Float get() {
        val s = strip ?: return -1f
        if (mute) return around(((System.nanoTime() - begun) / 1e9 * SPEEDS[s.speed]).toFloat())
        val heard = box.place
        if (heard < 0f) return -1f
        // Held back by what is still waiting to be heard; in the first moment after the start, the first step.
        val at = heard - behind * SPEEDS[s.speed]
        // Before the first step is heard, the strip stands at its beginning (not at the end of a turn it has not made).
        return if (at < 0 && (System.nanoTime() - begun) / 1e9 < STEPS / SPEEDS[s.speed] / 2) 0f else around(at.toFloat())
    }
    override fun start(strip: Strip) { this.strip = strip; begun = System.nanoTime(); box.start(strip); synchronized(wake) { wake.notifyAll() } }
    override fun stop() { box.stop(); strip = null }
    /** Stops, and what is still ringing with it. */
    fun hush() { box.hush(); strip = null }
    override fun strike(note: Int) { box.strike(note); synchronized(wake) { wake.notifyAll() } }
    fun release() { alive = false; synchronized(wake) { wake.notifyAll() }; thread.join(500) }

    private companion object { const val RATE = 44100 }
}
