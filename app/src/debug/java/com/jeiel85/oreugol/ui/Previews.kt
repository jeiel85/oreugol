package com.jeiel85.oreugol.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.jeiel85.oreugol.core.Book
import com.jeiel85.oreugol.core.EXAMPLES
import com.jeiel85.oreugol.core.Strip

/** The screens as pictures, for looking at them without a device: `android preview render` draws each of these. Nothing sounds and time stands still in all of them. */
@Composable
private fun Screen(book: () -> Book, open: String = "", at: Float = -1f) {
    val player = remember { object : Player { override val place = at; override fun start(strip: Strip) {}; override fun stop() {}; override fun strike(note: Int) {} } }
    MaterialTheme(lightColorScheme(primary = ROSE, onPrimary = PAPER, surface = PAPER, onSurface = INK)) {
        Table(remember { book() }, player, 0, {}, open, began = at >= 0f, frozen = true)
    }
}

/** As it is the first time: the first strip holds a tune and the others are empty. */
private fun first() = Book().apply { strips[0].set(EXAMPLES[0]) }
/** Some time in: two tunes, a strip with chords of the player's own, and the third strip on the table. */
private fun mine() = first().apply {
    strips[1].set(EXAMPLES[1]); current = 2; strip.speed = 2
    for ((s, notes) in listOf(0 to listOf(0, 2, 4), 2 to listOf(7), 3 to listOf(6), 4 to listOf(5, 2), 6 to listOf(4), 8 to listOf(3, 5, 0), 10 to listOf(7), 11 to listOf(5), 12 to listOf(4, 1), 14 to listOf(2), 16 to listOf(0, 4, 7)))
        for (n in notes) strip.toggle(s, n)
}

@Preview(name = "first", widthDp = 360, heightDp = 760) @Composable private fun First() = Screen(::first)
@Preview(name = "playing", widthDp = 360, heightDp = 760) @Composable private fun Playing() = Screen(::first, at = 12.1f)
@Preview(name = "mine", widthDp = 360, heightDp = 760) @Composable private fun Mine() = Screen(::mine, at = 4.3f)
@Preview(name = "empty", widthDp = 360, heightDp = 760) @Composable private fun Empty() = Screen({ first().apply { current = 3 } })
@Preview(name = "tunes", widthDp = 360, heightDp = 760) @Composable private fun Tunes() = Screen(::mine, open = "tunes")
@Preview(name = "replace", widthDp = 360, heightDp = 760) @Composable private fun Replace() = Screen(::mine, open = "tune2")
@Preview(name = "clear", widthDp = 360, heightDp = 760) @Composable private fun Clear() = Screen(::first, open = "clear")
@Preview(name = "rules", widthDp = 360, heightDp = 760) @Composable private fun Rules() = Screen(::first, open = "rules")
@Preview(name = "wide", widthDp = 800, heightDp = 380) @Composable private fun Wide() = Screen(::mine, at = 8.05f)
@Preview(name = "small", widthDp = 320, heightDp = 480) @Composable private fun Small() = Screen(::first)
