package com.jeiel85.oreugol.core

/*
 * A music box whose pins you set yourself. A strip has STEPS steps, and at each step a place for a pin for each of NOTES notes: a scale from do up to the next do.
 * Played, the strip goes round under the comb, a step at a time, and every pin plucks its tooth; after the last step comes the first again.
 */
const val STEPS = 32
const val NOTES = 8
/** The teeth of the comb, in Hz: C major from the C above middle C, as high as a music box sings. */
val PITCHES = doubleArrayOf(523.25, 587.33, 659.25, 698.46, 783.99, 880.0, 987.77, 1046.5)
val NAMES = listOf("도", "레", "미", "파", "솔", "라", "시", "도")
/** How many steps go by in a second at each speed. Two steps are a beat. */
val SPEEDS = doubleArrayOf(3.0, 4.0, 5.5)
val SPEED_NAMES = listOf("느리게", "보통", "빠르게")
/** A place on the strip that has run past either end, brought back onto it: the strip is a loop. */
fun around(place: Float) = ((place % STEPS) + STEPS) % STEPS
/** How many strips are kept. */
const val SLOTS = 4

class Strip(saved: String = "") {
    /** For each step, a bit for each note that has a pin there. Read by the one who plays while the one who sets pins writes: a pin set in between is heard a turn later at worst. */
    private val pins = IntArray(STEPS)
    /** Which of SPEEDS. */
    @Volatile var speed = 1
        set(value) { field = value.coerceIn(0, SPEEDS.size - 1) }

    init {
        // `speed.` and two letters (base 16) a step. Taken only if it is a whole strip.
        val parts = saved.split(".")
        if (parts.size == 2 && parts[0].toIntOrNull() in SPEEDS.indices && parts[1].length == STEPS * 2 && parts[1].all { it in "0123456789abcdef" }) {
            speed = parts[0].toInt(); for (s in 0 until STEPS) pins[s] = parts[1].substring(s * 2, s * 2 + 2).toInt(16)
        }
    }

    fun has(step: Int, note: Int) = step in 0 until STEPS && note in 0 until NOTES && pins[step] shr note and 1 == 1
    /** The pins of a step, a bit a note. */
    fun at(step: Int) = pins[Math.floorMod(step, STEPS)]
    /** Sets a pin where there is none and takes it out where there is one. Gives whether there is a pin there now. */
    fun toggle(step: Int, note: Int): Boolean {
        if (step !in 0 until STEPS || note !in 0 until NOTES) return false
        pins[step] = pins[step] xor (1 shl note); return has(step, note)
    }
    val count get() = pins.sumOf { Integer.bitCount(it) }
    val bare get() = pins.all { it == 0 }
    fun clear() = pins.fill(0)
    /** Sets the strip to a tune: for each step the notes to pin there (see EXAMPLES). */
    fun set(tune: Tune) { clear(); speed = tune.speed; for ((s, notes) in tune.steps.withIndex()) for (n in notes) if (s < STEPS && n in 0 until NOTES) pins[s] = pins[s] or (1 shl n) }
    val log get() = "$speed." + pins.joinToString("") { it.toString(16).padStart(2, '0') }
}

/** A tune to begin from: its name, its speed, and the notes of each step. */
class Tune(val name: String, val speed: Int, val steps: List<List<Int>>)

/** Writes a tune from letters: a letter a step, `c d e f g a b` the notes from do, `C` the high do, `-` nothing. */
private fun tune(name: String, speed: Int, letters: String) = Tune(name, speed, letters.filter { it != ' ' }.map { c -> "cdefgabC".indexOf(c).let { if (it < 0) emptyList() else listOf(it) } })

/** Old tunes that belong to everyone, each cut to the length of the strip. A beat is two steps. */
val EXAMPLES = listOf(
    tune("작은 별", 1, "c-c-g-g- a-a-g--- f-f-e-e- d-d-c---"),
    tune("환희의 송가", 1, "e-e-f-g- g-f-e-d- c-c-d-e- e--dd---"),
    tune("프레르 자크", 1, "c-d-e-c- c-d-e-c- e-f-g--- e-f-g---"),
)

/** The strips that are kept, and the one on the table. */
class Book(saved: String = "") {
    val strips: List<Strip>
    var current = 0
        set(value) { field = value.coerceIn(0, SLOTS - 1) }

    init {
        // `1;current;` and each strip, with `;` between.
        val parts = saved.split(";")
        val good = parts.size == 2 + SLOTS && parts[0] == "1" && parts[1].toIntOrNull() in 0 until SLOTS
        strips = List(SLOTS) { Strip(if (good) parts[2 + it] else "") }
        if (good) current = parts[1].toInt()
    }
    val strip get() = strips[current]
    val log get() = "1;$current;" + strips.joinToString(";") { it.log }
}
