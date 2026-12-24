package com.jeiel85.oreugol.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The sound of the box, made a sample at a time: `render` gives the next stretch of what is heard while a strip goes round, so that every pin is plucked at exactly its moment
 * however the stretches are cut. Nothing here knows of the phone's sound: the one who plays asks for stretches and hands them on.
 * One thread renders; `strike`, `start` and `stop` may come from another (they wait for a stretch to be done).
 */
class Box(val rate: Int = 44100) {
    /** A tooth plucked, for each note: what it sounds like from the pluck until it has died away. Made once. */
    private val teeth = Array(NOTES) { note ->
        val pitch = PITCHES[note]
        FloatArray((rate * RING).toInt()) { i ->
            val t = i.toDouble() / rate
            // A steel tooth: its own note, ringing long; the note above it, fainter; and a high glint that is gone at once. The first two thousandths of a second it swells, the last tenth it fades to nothing.
            ((sin(2 * PI * pitch * t) * exp(-2.6 * t) + .26 * sin(2 * PI * 2 * pitch * t) * exp(-4.2 * t) + .16 * sin(2 * PI * 6.27 * pitch * t) * exp(-16 * t)) *
                (t / .002).coerceAtMost(1.0) * ((RING - t) / .1).coerceIn(0.0, 1.0)).toFloat()
        }
    }
    /** The teeth that are ringing: which note, and how far into its ring each is. */
    private val ringing = IntArray(VOICES)
    private val into = IntArray(VOICES) { -1 }
    private var strip: Strip? = null
    /** The step that is plucked next, how many samples until then, and how many samples the step now under the comb has been there. */
    private var next = 0
    private var until = 0.0
    private var since = 0
    /** Where the strip is, for the eye: the step under the comb and how far towards the next one, e.g. 4.25; less than 0 while it stands. */
    @Volatile var place = -1f; private set
    /** Whether there is nothing to hear and nothing coming: the strip stands and every tooth has rung out. The one who plays need not ask for more until that changes. */
    @Volatile var quiet = true; private set

    /** The strip begins to go round from its first step. */
    @Synchronized fun start(strip: Strip) { this.strip = strip; next = 0; until = 0.0; since = 0; place = 0f; quiet = false }
    /** It stops. What is ringing rings out. */
    @Synchronized fun stop() { strip = null; place = -1f }
    /** It stops and every tooth is stilled at once: for when the app goes out of sight. */
    @Synchronized fun hush() { strip = null; place = -1f; into.fill(-1); quiet = true }
    val playing get() = place >= 0f
    /** A tooth plucked by hand, heard at once. */
    @Synchronized fun strike(note: Int) { if (note in 0 until NOTES) { pluck(note); quiet = false } }

    private fun pluck(note: Int) {
        // A tooth that is still ringing is plucked anew; otherwise a free place is taken, or the one that has rung the longest.
        val v = (0 until VOICES).firstOrNull { into[it] >= 0 && ringing[it] == note } ?: (0 until VOICES).firstOrNull { into[it] < 0 } ?: (0 until VOICES).maxByOrNull { into[it] }!!
        ringing[v] = note; into[v] = 0
    }

    /** The next `n` samples into `out` (from its beginning). */
    @Synchronized fun render(out: ShortArray, n: Int = out.size) {
        val length = teeth[0].size
        for (i in 0 until n) {
            val s = strip
            if (s != null) {
                if (until <= 0.0) { val pins = s.at(next); for (note in 0 until NOTES) if (pins shr note and 1 == 1) pluck(note); next = (next + 1) % STEPS; until += rate / SPEEDS[s.speed]; since = 0 }
                until -= 1.0; since++
            }
            var sum = 0f
            for (v in 0 until VOICES) { val at = into[v]; if (at < 0) continue; sum += teeth[ringing[v]][at]; into[v] = if (at + 1 < length) at + 1 else -1 }
            // Many teeth at once are pressed together softly instead of being cut off at the loudest the phone can say.
            val x = sum * GAIN; out[i] = (x / (1f + abs(x)) * 32000f).roundToInt().toShort()
        }
        val s = strip
        if (s != null) place = Math.floorMod(next - 1, STEPS) + (since / (rate / SPEEDS[s.speed])).toFloat().coerceIn(0f, .999f)
        quiet = s == null && into.all { it < 0 }
    }

    companion object {
        /** Seconds a tooth rings; how many can ring at once (each note has one tooth); how loud one tooth is, 1 being all the way. */
        const val RING = 2.4
        const val VOICES = NOTES
        const val GAIN = .5f
    }
}
