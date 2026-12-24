package com.jeiel85.oreugol.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import com.jeiel85.oreugol.core.NOTES
import com.jeiel85.oreugol.core.STEPS
import com.jeiel85.oreugol.core.Strip
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

val GROUND = Color(0xFFF3E3D7)
val INK = Color(0xFF4A342B)
val PAPER = Color(0xFFFFF9EE)
val ROSE = Color(0xFFB5574B)
private val BRASS = Color(0xFFD1A94E)
private val BRASS_LIGHT = Color(0xFFF2DC95)
private val BRASS_DARK = Color(0xFF94732B)
/** A colour a note, from do up to the high do. */
val TONES = listOf(Color(0xFFE2685A), Color(0xFFEE9A48), Color(0xFFE3BE3C), Color(0xFF7BB96B), Color(0xFF4BAFA2), Color(0xFF5896D2), Color(0xFF7C7FCE), Color(0xFFD56FA3))

/** Where things are on the paper, in pixels: `d` is how many pixels a dp is. */
class Sheet(val w: Float, val h: Float, val d: Float) {
    /** How tall a step is; where the tips of the comb's teeth are (the step there is the one that sounds); where the first note's column begins, and how wide a column is. */
    val row = 36 * d
    val line = COMB * d
    val left = MARGIN * d
    val col = (w - (MARGIN + EDGE) * d) / NOTES
    fun x(note: Int) = left + col * (note + .5f)
    /** Where step `k` is when step `top` is at the teeth. `k` may run past either end of the strip: it goes round. */
    fun y(k: Int, top: Float) = line + (k - top) * row
    /** The lower edge of the comb's plate at `x`: the teeth for low notes are the long ones. */
    fun plate(x: Float) = (28 + 18 * ((x - x(0)) / (x(NOTES - 1) - x(0))).coerceIn(-.2f, 1.2f)) * d
    /** The pin place a touch is on, as step (which may be past either end: it goes round) and note, or null beside the columns or under the comb. */
    fun pin(at: Offset, top: Float): Pair<Int, Int>? {
        if (at.x < left || at.x >= left + col * NOTES || at.y < line + row * .1f) return null
        return Math.floorMod(Math.round(top + (at.y - line) / row), STEPS) to ((at.x - left) / col).toInt().coerceIn(0, NOTES - 1)
    }
    companion object {
        /** In dp: how tall the comb is, the margin the beats are numbered in, and the margin on the other side. */
        const val COMB = 66
        const val MARGIN = 30
        const val EDGE = 12
    }
}

/**
 * The paper with its pins, as it lies under the comb with step `top` at the teeth. `ringing` is the step that has just been plucked and how long ago, as a part of a step
 * (or less than 0 when the strip stands). `numbers` are the beats' numbers, set once.
 */
fun DrawScope.paper(strip: Strip, top: Float, ringing: Float, v: Sheet, numbers: List<TextLayoutResult>) {
    val d = v.d
    drawRect(PAPER)
    for (n in 0 until NOTES) drawLine(INK.copy(alpha = .1f), Offset(v.x(n), 0f), Offset(v.x(n), v.h), d)
    val pin = min(v.col, v.row) * .34f
    for (k in ceil(top - v.line / v.row - 1).toInt()..floor(top + (v.h - v.line) / v.row + 1).toInt()) {
        val s = Math.floorMod(k, STEPS); val y = v.y(k, top)
        // What has passed the teeth is faint: it has been played.
        val seen = if (y < v.line - v.row * .3f) .35f else 1f
        // A heavy line begins each four beats, a line each beat; the half beat between two beats has a faint one.
        drawLine(INK.copy(alpha = (if (s % 8 == 0) .5f else if (s % 2 == 0) .26f else .1f) * seen), Offset(v.left - 6 * d, y), Offset(v.w - 5 * d, y), (if (s % 8 == 0) 2f else 1.2f) * d)
        if (s % 2 == 0) numbers[s / 2].let { drawText(it, INK.copy(alpha = (if (s % 8 == 0) .8f else .45f) * seen), Offset((v.left - 6 * d - it.size.width) / 2, y - it.size.height / 2)) }
        // Where the paper is joined into a loop: the first step comes after the last.
        if (s == 0) drawLine(ROSE.copy(alpha = .55f * seen), Offset(0f, y - v.row / 2), Offset(v.w, y - v.row / 2), 1.4f * d, pathEffect = PathEffect.dashPathEffect(floatArrayOf(7 * d, 5 * d)))
        for (n in 0 until NOTES) {
            val at = Offset(v.x(n), y)
            if (!strip.has(s, n)) { drawCircle(INK.copy(alpha = .2f * seen), 1.7f * d, at); continue }
            if (ringing >= 0 && s == ringing.toInt()) (ringing - s).let { drawCircle(TONES[n].copy(alpha = (1 - it) * .5f), pin * (1.15f + it * 1.3f), at, style = Stroke(2 * d)) }
            drawCircle(lerp(TONES[n], Color.Black, .22f).copy(alpha = seen), pin, at)
            drawCircle(TONES[n].copy(alpha = seen), pin - 1.4f * d, at)
            drawCircle(Color.White.copy(alpha = .4f * seen), pin * .3f, at + Offset(-pin * .3f, -pin * .32f))
        }
    }
    drawLine(INK.copy(alpha = .16f), Offset(.5f * d, 0f), Offset(.5f * d, v.h), d); drawLine(INK.copy(alpha = .16f), Offset(v.w - .5f * d, 0f), Offset(v.w - .5f * d, v.h), d)
}

/** The comb over the paper: a brass plate and a tooth a note, the long ones for the low notes. `glow` says how freshly each tooth was plucked (1 just now, 0 at rest): it shines and shivers. */
fun DrawScope.comb(v: Sheet, glow: FloatArray) {
    val d = v.d
    // The plate's shadow on the paper, then the teeth, then the plate over their roots.
    drawPath(Path().apply { moveTo(0f, 0f); lineTo(v.w, 0f); lineTo(v.w, v.plate(v.w) + 4 * d); lineTo(0f, v.plate(0f) + 4 * d); close() }, INK.copy(alpha = .13f))
    for (n in 0 until NOTES) {
        val g = glow[n]; val wide = v.col * .44f
        val x = v.x(n) + sin(g * 26f) * g * 2.2f * d; val from = v.plate(v.x(n)) - 3 * d; val to = v.line + 3 * d
        drawRoundRect(BRASS_DARK, Offset(x - wide / 2, from), Size(wide, to - from), CornerRadius(3.2f * d))
        drawRoundRect(Brush.horizontalGradient(listOf(lerp(BRASS, Color.White, g * .55f), lerp(BRASS_LIGHT, Color.White, g * .7f), lerp(BRASS, Color.White, g * .45f)), x - wide / 2, x + wide / 2),
            Offset(x - wide / 2 + d, from), Size(wide - 2 * d, to - from - d), CornerRadius(2.6f * d))
    }
    val plate = Path().apply { moveTo(0f, 0f); lineTo(v.w, 0f); lineTo(v.w, v.plate(v.w)); lineTo(0f, v.plate(0f)); close() }
    drawPath(plate, Brush.verticalGradient(listOf(BRASS_LIGHT, BRASS), 0f, 46 * d))
    drawPath(plate, BRASS_DARK, style = Stroke(1.2f * d))
    drawLine(Color.White.copy(alpha = .55f), Offset(2 * d, 1.6f * d), Offset(v.w - 2 * d, 1.6f * d), 1.2f * d)
    // A rivet at either end holds the plate.
    for (x in listOf(13 * d, v.w - 6.5f * d)) { drawCircle(BRASS_DARK.copy(alpha = .8f), 2.8f * d, Offset(x, 10 * d)); drawCircle(BRASS_LIGHT, 1.7f * d, Offset(x - .4f * d, 9.6f * d)) }
}
