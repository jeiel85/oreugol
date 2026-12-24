package com.jeiel85.oreugol

import com.jeiel85.oreugol.core.Book
import com.jeiel85.oreugol.core.Box
import com.jeiel85.oreugol.core.EXAMPLES
import com.jeiel85.oreugol.core.NAMES
import com.jeiel85.oreugol.core.NOTES
import com.jeiel85.oreugol.core.PITCHES
import com.jeiel85.oreugol.core.SLOTS
import com.jeiel85.oreugol.core.SPEEDS
import com.jeiel85.oreugol.core.SPEED_NAMES
import com.jeiel85.oreugol.core.STEPS
import com.jeiel85.oreugol.core.Strip
import com.jeiel85.oreugol.core.around
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class CoreTest {
    private val rate = 16000  // a slower box than the phone's is enough to count samples by, and quick to make; fast enough to hold every tooth's highest glint
    /** What the box gives for so many samples, asked for in stretches of a given length. */
    private fun heard(box: Box, samples: Int, stretch: Int = 512): ShortArray {
        val all = ShortArray(samples); val part = ShortArray(stretch); var at = 0
        while (at < samples) { val n = minOf(stretch, samples - at); box.render(part, n); part.copyInto(all, at, 0, n); at += n }
        return all
    }
    /** How much of a pitch there is in a stretch of sound (0 none, about 1 nothing but it at full loudness). */
    private fun much(sound: ShortArray, from: Int, to: Int, pitch: Double, rate: Int = this.rate): Double {
        var re = 0.0; var im = 0.0
        for (i in from until to) { val w = 2 * PI * pitch * i / rate; re += sound[i] * cos(w); im += sound[i] * sin(w) }
        return sqrt(re * re + im * im) / (to - from) / 16000
    }
    private fun loudest(sound: ShortArray, from: Int = 0, to: Int = sound.size) = (from until to).maxOf { abs(sound[it].toInt()) }

    @Test fun `pins go in and come out, and the strip is written down and read back`() {
        val s = Strip(); assertTrue(s.bare); assertEquals(0, s.count); assertEquals(1, s.speed); assertEquals("1." + "00".repeat(STEPS), s.log)
        assertTrue(s.toggle(0, 0)); assertTrue(s.toggle(0, 7)); assertTrue(s.toggle(31, 4)); assertTrue(s.has(0, 0) && s.has(0, 7) && s.has(31, 4)); assertFalse(s.has(0, 1)); assertEquals(3, s.count); assertFalse(s.bare)
        assertEquals(0b10000001, s.at(0)); assertEquals(0b10000, s.at(31)); assertEquals(s.at(0), s.at(STEPS)); assertEquals(s.at(31), s.at(-1))
        assertFalse(s.toggle(0, 7)); assertFalse(s.has(0, 7)); assertEquals(2, s.count)
        // Places that are not on the strip hold nothing and take nothing.
        assertFalse(s.toggle(STEPS, 0)); assertFalse(s.toggle(0, NOTES)); assertFalse(s.toggle(-1, 0)); assertFalse(s.has(0, -1)); assertEquals(2, s.count)
        s.speed = 2; val back = Strip(s.log); assertEquals(s.log, back.log); assertEquals(2, back.speed); assertTrue(back.has(0, 0) && back.has(31, 4)); assertEquals(2, back.count)
        s.speed = 9; assertEquals(SPEEDS.size - 1, s.speed); s.speed = -3; assertEquals(0, s.speed)
        s.clear(); assertTrue(s.bare); assertEquals(0, s.speed)
        // Nonsense, a strip too short or too long, letters that are no numbers, a speed there is not: an empty strip at the usual speed.
        for (bad in listOf("", "x", "1.", "1." + "00".repeat(STEPS - 1), "1." + "00".repeat(STEPS + 1), "1." + "0g".repeat(STEPS), "3." + "00".repeat(STEPS), "-1." + "00".repeat(STEPS), "1." + "00".repeat(STEPS) + ".1", "1." + "FF".repeat(STEPS)))
            assertEquals(bad, "1." + "00".repeat(STEPS), Strip(bad).log)
        // The strip is a loop: a place past either end is a place on it.
        assertEquals(0f, around(0f), 0f); assertEquals(31.25f, around(-.75f), 1e-4f); assertEquals(.5f, around(STEPS + .5f), 1e-4f); assertEquals(31f, around(-STEPS - 1f), 1e-4f); assertTrue(around(-1e-9f) < STEPS + 1e-3f)
        assertEquals(NOTES, NAMES.size); assertEquals(NOTES, PITCHES.size); assertEquals(SPEEDS.size, SPEED_NAMES.size); assertTrue(PITCHES.toList().zipWithNext().all { (a, b) -> b > a }); assertEquals(2.0, PITCHES[7] / PITCHES[0], .001)
    }

    @Test fun `the tunes to begin from fit the strip`() {
        assertTrue(EXAMPLES.size >= 3); assertEquals(EXAMPLES.size, EXAMPLES.map { it.name }.toSet().size)
        for (t in EXAMPLES) {
            assertEquals(t.name, STEPS, t.steps.size); assertTrue(t.steps.flatten().all { it in 0 until NOTES }); assertTrue(t.speed in SPEEDS.indices)
            val s = Strip(); s.toggle(5, 5); s.set(t); assertEquals(t.name, t.steps.sumOf { it.size }, s.count); assertTrue(s.count >= 12); assertFalse("what was there before is gone", s.has(5, 5) && 5 !in t.steps[5])
            for (step in 0 until STEPS) for (n in 0 until NOTES) assertEquals(n in t.steps[step], s.has(step, n))
            // They are tunes: a note on the first step, and notes on the beat.
            assertTrue(t.steps[0].isNotEmpty()); assertTrue((0 until STEPS step 2).count { t.steps[it].isNotEmpty() } >= 12)
        }
        // The first is do do sol sol la la sol.
        assertEquals(listOf(0, 0, 4, 4, 5, 5, 4), EXAMPLES[0].steps.flatten().take(7))
    }

    @Test fun `the strips are kept apart, with the one on the table`() {
        val b = Book(); assertEquals(SLOTS, b.strips.size); assertEquals(0, b.current); assertTrue(b.strips.all { it.bare })
        b.strip.toggle(3, 2); b.current = 2; b.strip.set(EXAMPLES[1]); b.strip.speed = 0; b.current = 9; assertEquals(SLOTS - 1, b.current); b.current = 2
        assertEquals(1, b.strips[0].count); assertTrue(b.strips[1].bare); assertEquals(EXAMPLES[1].steps.sumOf { it.size }, b.strips[2].count)
        val back = Book(b.log); assertEquals(b.log, back.log); assertEquals(2, back.current); assertTrue(back.strips[0].has(3, 2)); assertEquals(0, back.strip.speed); assertEquals(b.strips[2].log, back.strip.log)
        val empty = Book().log
        for (bad in listOf("", "x", "2;0;" + empty.drop(4), "1;4;" + empty.drop(4), "1;-1;" + empty.drop(4), empty + ";1." + "00".repeat(STEPS), empty.dropLast(STEPS * 2 + 3))) assertEquals(bad, empty, Book(bad).log)
        // One strip that cannot be read is empty; the others are kept.
        val one = Book(b.log.replace(b.strips[0].log, "junk")); assertTrue(one.strips[0].bare); assertEquals(b.strips[2].log, one.strips[2].log); assertEquals(2, one.current)
    }

    @Test fun `a box that stands is silent, and a tooth plucked by hand is heard at once`() {
        val box = Box(rate); assertFalse(box.playing); assertTrue(box.place < 0f); assertEquals(0, loudest(heard(box, 4000))); assertTrue(box.quiet)
        box.strike(5); assertFalse(box.quiet); heard(box, 0); val a = heard(box, rate * 3); assertTrue("quiet again once it has rung out", box.quiet)
        // It is the la: far more of 880 than of the notes beside it. It begins at once, is loudest at its beginning, and has died away within the time a tooth rings.
        assertTrue(much(a, 0, 2000, PITCHES[5]) > 6 * much(a, 0, 2000, PITCHES[4])); assertTrue(much(a, 0, 2000, PITCHES[5]) > 6 * much(a, 0, 2000, PITCHES[6])); assertTrue(much(a, 0, 2000, PITCHES[5]) > .15)
        assertTrue(loudest(a, 0, 200) > 6000); assertTrue(loudest(a, 0, 2000) > loudest(a, 6000, 8000) * 2); assertEquals(0, loudest(a, (rate * Box.RING).toInt() + 1, a.size))
        assertFalse(box.playing); box.strike(-1); box.strike(NOTES); assertEquals(0, loudest(heard(box, 1000)))
    }

    @Test fun `every pin is plucked at exactly its moment, and the strip goes round`() {
        // (Do and la: a tooth rings with the note an octave above it too, so do and the high do could not be told apart by listening for the high do.)
        val strip = Strip(); strip.toggle(0, 0); strip.toggle(4, 5); val box = Box(rate); val step = (rate / SPEEDS[1]).toInt()   // 4000 samples a step at the usual speed
        box.start(strip); assertTrue(box.playing); val a = heard(box, step * (STEPS + 6))
        // Step 0 at once: do, and no la yet. Nothing new until step 4, then the la exactly there.
        assertTrue(much(a, 0, step, PITCHES[0]) > .15); assertTrue(much(a, 0, step, PITCHES[5]) < .02)
        assertTrue(much(a, 4 * step, 5 * step, PITCHES[5]) > .15); assertTrue("not a sample early", much(a, 4 * step - 800, 4 * step, PITCHES[5]) < .02); assertTrue(abs(a[4 * step].toInt()) < 3000 && loudest(a, 4 * step, 4 * step + 80) > 2000)
        // Between step 6 and the end of the strip the teeth have rung out: silence. Then step 0 comes round again, exactly a strip later.
        assertEquals(0, loudest(a, 4 * step + (rate * Box.RING).toInt() + 1, STEPS * step)); assertTrue(much(a, STEPS * step, (STEPS + 1) * step, PITCHES[0]) > .15); assertTrue(loudest(a, STEPS * step, STEPS * step + 80) > 2000)
        assertTrue(much(a, (STEPS + 4) * step, (STEPS + 5) * step, PITCHES[5]) > .15)
        // Where the strip is: just past step 5 of the second turn now.
        assertEquals(5.999f, box.place, .002f)
        // Stopped, it says so, and what was ringing rings out.
        assertFalse(box.quiet); box.stop(); assertFalse(box.playing); assertFalse("still ringing", box.quiet); val after = heard(box, rate * 3); assertTrue(box.quiet); assertTrue(loudest(after, 0, 500) > 300); assertEquals(0, loudest(after, (rate * Box.RING).toInt(), after.size))
        // Hushed, it is silent from the next sample on, whatever was ringing.
        box.start(strip); heard(box, step / 2); assertFalse(box.quiet); box.hush(); assertTrue(box.quiet); assertFalse(box.playing); assertEquals(0, loudest(heard(box, rate)))
        // Begun again, it begins from the first step.
        box.start(strip); assertEquals(0f, box.place, 0f); assertTrue(much(heard(box, step), 0, step, PITCHES[0]) > .15); assertTrue(box.place in .99f..1f)
    }

    @Test fun `it sounds the same however the stretches are cut, and the speed is the strip's`() {
        fun play(stretch: Int): ShortArray { val s = Strip().apply { set(EXAMPLES[0]) }; val box = Box(rate); box.start(s); return heard(box, rate * 6, stretch) }
        val a = play(512); assertArrayEquals(a, play(1)); assertArrayEquals(a, play(37)); assertArrayEquals(a, play(4096)); assertArrayEquals(a, play(512))
        // Slowly, the second pin (two steps on) comes later; quickly, sooner. Changed while it plays, the speed holds from the next step.
        for (speed in SPEEDS.indices) {
            val s = Strip(); s.toggle(0, 0); s.toggle(2, 5); s.speed = speed; val box = Box(rate); box.start(s); val step = rate / SPEEDS[speed]; val h = heard(box, (step * 4).toInt())
            assertTrue(much(h, (2 * step).toInt(), (3 * step).toInt(), PITCHES[5]) > .15); assertTrue(much(h, (2 * step).toInt() - 800, (2 * step).toInt() - 2, PITCHES[5]) < .02)
        }
        val s = Strip(); s.toggle(0, 0); s.toggle(1, 5); s.toggle(2, 3); val box = Box(rate); box.start(s); heard(box, 100); s.speed = 2
        val h = heard(box, rate * 2 - 100); val first = (rate / SPEEDS[1]).toInt() - 100; val second = first + (rate / SPEEDS[2]).toInt()
        assertTrue(much(h, first, first + 2000, PITCHES[5]) > .15); assertTrue(much(h, second, second + 2000, PITCHES[3]) > .1); assertTrue(much(h, second - 800, second - 2, PITCHES[3]) < .02)
    }

    @Test fun `the first tune, written out as a sound file to listen to where there is no phone`() {
        // (app/build/twinkle.wav: one turn of the strip and the last note ringing out. docs/ keeps a copy.)
        val rate = 22050; val strip = Strip().apply { set(EXAMPLES[0]) }; val box = Box(rate); box.start(strip)
        val turn = heard(box, (rate * STEPS / SPEEDS[strip.speed]).toInt()); box.stop(); val sound = turn + heard(box, (rate * Box.RING).toInt())
        assertTrue(loudest(sound) in 8000..32000); assertEquals(0, sound.last().toInt())
        // Do at the beginning, sol two beats in, la two beats after that: do do sol sol la la sol.
        val step = (rate / SPEEDS[strip.speed]).toInt()
        assertTrue(much(sound, 0, step, PITCHES[0], rate) > .1); assertTrue(much(sound, 4 * step, 5 * step, PITCHES[4], rate) > .1); assertTrue(much(sound, 8 * step, 9 * step, PITCHES[5], rate) > .1)
        val bytes = java.nio.ByteBuffer.allocate(44 + sound.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + sound.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(sound.size * 2)
        for (x in sound) bytes.putShort(x)
        java.io.File("build").mkdirs(); java.io.File("build/twinkle.wav").writeBytes(bytes.array())
    }

    @Test fun `a pin set while it plays is heard when it comes round, and many teeth at once are not cut off`() {
        val strip = Strip(); val box = Box(rate); val step = (rate / SPEEDS[1]).toInt(); box.start(strip); assertEquals(0, loudest(heard(box, step * 3)))
        strip.toggle(5, 2); val a = heard(box, step * 4); assertEquals(0, loudest(a, 0, 2 * step)); assertTrue(much(a, 2 * step, 3 * step, PITCHES[2]) > .15)
        strip.toggle(5, 2); assertEquals(0, loudest(heard(box, step * STEPS + step, 4096), step * STEPS - (rate * 2.4).toInt().coerceAtMost(step * 20), step * STEPS))
        // Every tooth at every step: loud, but never past what a sample can hold, and still all eight notes
        // (each listened for within one step: a tooth plucked anew begins its wave anew, so over many steps its waves would not add up).
        val full = Strip(); for (s in 0 until STEPS) for (n in 0 until NOTES) full.toggle(s, n)
        val loud = Box(rate); loud.start(full); val h = heard(loud, rate * 4); assertTrue("loudest ${loudest(h)}", loudest(h) in 20000..32000)
        for (n in 0 until NOTES) assertTrue("note $n: ${much(h, 8 * step, 9 * step, PITCHES[n])}", much(h, 8 * step, 9 * step, PITCHES[n]) > .01)
        full.speed = 2; assertTrue(loudest(heard(loud, rate * 2)) in 20000..32000)
        // The same tooth plucked again while it rings does not pile up: one tooth, one voice.
        val again = Strip(); for (s in 0 until STEPS) again.toggle(s, 3); val one = Box(rate); one.start(again); val g = heard(one, rate * 5)
        assertTrue(loudest(g, rate * 4, rate * 5) <= loudest(g, 0, step) + 200)
    }
}
