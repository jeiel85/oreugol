package com.jeiel85.oreugol.ui

import android.content.Context
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.oreugol.R
import com.jeiel85.oreugol.core.Book
import com.jeiel85.oreugol.core.EXAMPLES
import com.jeiel85.oreugol.core.NAMES
import com.jeiel85.oreugol.core.NOTES
import com.jeiel85.oreugol.core.SLOTS
import com.jeiel85.oreugol.core.SPEEDS
import com.jeiel85.oreugol.core.SPEED_NAMES
import com.jeiel85.oreugol.core.STEPS
import com.jeiel85.oreugol.core.around
import kotlin.math.exp

class MainActivity : ComponentActivity() {
    private lateinit var speaker: Speaker
    /** Counts the times the app has gone out of sight: the screen stops the box at each. */
    private var pauses by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        speaker = Speaker()
        volumeControlStream = AudioManager.STREAM_MUSIC
        val kept = getSharedPreferences("play", Context.MODE_PRIVATE)
        // The first time, the first strip already has a tune on it, so that the key has something to play.
        val book = Book(kept.getString("book", "").orEmpty()).apply { if (!kept.contains("book")) strips[0].set(EXAMPLES[0]) }
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        setContent {
            MaterialTheme(lightColorScheme(primary = ROSE, onPrimary = PAPER, surface = PAPER, onSurface = INK)) {
                Table(book, speaker, pauses, save = { kept.edit { putString("book", book.log) } })
            }
        }
    }
    override fun onStop() { speaker.hush(); pauses++; super.onStop() }
    override fun onDestroy() { speaker.release(); super.onDestroy() }
}

/** Where the paper lies while the box stands: its first step a little below the teeth. */
private const val REST = -.75f
private const val RULES = "칸을 누르면 핀이 꽂히고, 다시 누르면 빠져요.\n\n" +
    "열쇠를 누르면 종이가 빗 아래로 지나가요. 핀이 빗살에 닿으면 그 음이 울리고, 끝까지 가면 처음부터 다시 돌아요.\n\n" +
    "가로는 음이에요. 왼쪽이 낮은 도, 오른쪽이 높은 도예요. 빗살을 누르면 그 음을 들어 볼 수 있어요.\n\n" +
    "세로는 차례예요. 번호가 붙은 줄이 한 박이고, 굵은 줄에서 네 박씩 새로 시작해요. 줄 사이 옅은 줄은 반 박이에요.\n\n" +
    "종이는 네 장이고, 장마다 빠르기를 따로 정해요. 상자를 누르면 옛 노래를 지금 종이에 옮겨 놓을 수 있어요."

/**
 * The whole toy: a strip of paper under a comb, pins to set, a key that sets it going.
 * `open`, `began` and `frozen` are asked for by the previews only: a sheet lying open, the box already playing, and time standing still.
 */
@Composable
fun Table(book: Book, player: Player, pauses: Int, save: () -> Unit, open: String = "", began: Boolean = false, frozen: Boolean = false) {
    /** Counts the changes to the strips, which the screen cannot see by itself. */
    var edits by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(began) }
    /** The step at the teeth (it may be between two). While the box plays it is where the box is; while it stands, where the paper was pushed to. */
    var top by remember { mutableFloatStateOf(if (began) player.place.coerceAtLeast(0f) else REST) }
    /** "" or the sheet lying open: "rules", "clear", "tunes", or "tune" and the number of the tune that is about to replace the pins. */
    var sheet by remember { mutableStateOf(open) }
    /** When each tooth was last plucked by hand, and the time now while one of them still shivers. */
    val struck = remember { LongArray(NOTES) }
    var strikes by remember { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(0L) }
    // (Read here so that everything below is looked at again after a change: which strip is on the table is not something the screen is told of.)
    val strip = edits.let { book.strip }

    fun stop() { player.stop(); playing = false; top = REST }
    fun strike(note: Int) { player.strike(note); struck[note] = System.nanoTime(); strikes++ }
    LaunchedEffect(pauses) { if (pauses > 0 && playing) { playing = false; top = REST } }
    LaunchedEffect(playing) { if (playing && !frozen) while (true) { withFrameNanos { }; player.place.let { if (it >= 0f) top = it } } }
    LaunchedEffect(strikes) { if (strikes > 0 && !frozen) { val until = System.nanoTime() + 500_000_000L; while (System.nanoTime() < until) withFrameNanos { now = System.nanoTime() } } }

    val key = ImageBitmap.imageResource(R.drawable.key); val box = ImageBitmap.imageResource(R.drawable.box)
    BoxWithConstraints(Modifier.fillMaxSize().background(GROUND).safeDrawingPadding()) {
        val wide = maxWidth > maxHeight * 1.15f
        // (The strip's number is taken out here: a description that only held the book itself would be taken for unchanged when another strip with as many pins is turned to.)
        val count = remember(edits, book.current) { strip.count }; val page = book.current + 1

        val paper: @Composable (Modifier) -> Unit = { m ->
            BoxWithConstraints(m, contentAlignment = Alignment.TopCenter) {
                val across = minOf(maxWidth, 430.dp)
                Box(Modifier.width(across).fillMaxHeight().clipToBounds()
                    .semantics { contentDescription = "종이 $page: 핀 ${count}개"; stateDescription = if (playing) "연주 중" else "멈춤" }) {
                    val d = LocalDensity.current.density
                    val measurer = rememberTextMeasurer()
                    val numbers = remember(d) { List(STEPS / 2) { measurer.measure("${it + 1}", TextStyle(fontSize = 11.sp, fontWeight = if (it % 4 == 0) FontWeight.Bold else FontWeight.Normal)) } }
                    val push = rememberScrollableState { by -> top = around(top - by / (36 * d)); by }
                    Canvas(Modifier.fillMaxSize().scrollable(push, Orientation.Vertical, enabled = !playing)
                        .pointerInput(book.current) {
                            awaitEachGesture {
                                // The place is the one under the finger as it comes down (the paper may be moving). It counts only if the finger lifts where it came down:
                                // a stroke along the paper or across it is no tap.
                                val down = awaitFirstDown(); val spot = Sheet(size.width.toFloat(), size.height.toFloat(), d).pin(down.position, top)
                                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                                if (spot == null || (up.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                                // A pin set while the box stands is heard at once; while it plays, when it comes round.
                                if (strip.toggle(spot.first, spot.second) && !playing) strike(spot.second)
                                edits++; save()
                            }
                        }) {
                        edits; val v = Sheet(size.width, size.height, d)
                        paper(strip, top, if (playing) top else -1f, v, numbers)
                        comb(v, FloatArray(NOTES) { n ->
                            // A tooth shines from the moment its pin passes, or a finger plucks it, and dies away in about a third of a second.
                            val pin = if (playing && strip.has(top.toInt(), n)) exp(-(top - top.toInt()) / SPEEDS[strip.speed] * 9).toFloat() else 0f
                            maxOf(pin, exp(-(now - struck[n]).coerceAtLeast(0L) / 1e9 * 9).toFloat().takeIf { struck[n] != 0L && it > .02f } ?: 0f)
                        })
                    }
                    // The teeth, to pluck by hand, each with its note's name on the plate.
                    Row(Modifier.fillMaxWidth().padding(start = Sheet.MARGIN.dp, end = Sheet.EDGE.dp).height(Sheet.COMB.dp)) {
                        for (n in 0 until NOTES) Box(Modifier.weight(1f).fillMaxHeight()
                            .clickable(remember { MutableInteractionSource() }, null, role = Role.Button) { strike(n) }
                            .semantics { contentDescription = "${if (n == 0) "낮은 도" else if (n == NOTES - 1) "높은 도" else NAMES[n]} 소리 듣기" }) {
                            Text(NAMES[n], Modifier.align(Alignment.TopCenter).padding(top = 4.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = INK.copy(alpha = .85f))
                        }
                    }
                    if (count == 0 && !playing) Text("칸을 눌러 핀을 꽂으세요", Modifier.align(Alignment.Center).padding(top = 60.dp).background(PAPER.copy(alpha = .85f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                        fontSize = 15.sp, color = INK.copy(alpha = .7f))
                }
            }
        }
        val slots: @Composable () -> Unit = {
            for (n in 0 until SLOTS) {
                val chosen = n == book.current; val any = remember(edits, n) { !book.strips[n].bare }
                Box(Modifier.padding(end = 6.dp).size(width = 38.dp, height = 44.dp).clip(RoundedCornerShape(7.dp)).background(if (chosen) PAPER else PAPER.copy(alpha = .35f))
                    .border(if (chosen) 1.8.dp else 1.dp, if (chosen) ROSE else INK.copy(alpha = .25f), RoundedCornerShape(7.dp))
                    .selectable(chosen, role = Role.Tab) { if (!chosen) { if (playing) stop(); book.current = n; top = REST; edits++; save() } }
                    .semantics { contentDescription = "종이 ${n + 1}" + if (any) "" else ", 빈 종이" }, contentAlignment = Alignment.Center) {
                    Text("${n + 1}", fontSize = 16.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal, color = INK.copy(alpha = if (chosen) 1f else .6f))
                    if (any) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(6.dp).background(ROSE, CircleShape))
                }
            }
        }
        val acts: @Composable () -> Unit = {
            Act(Icons.Outlined.DeleteOutline, "핀 모두 빼기", count > 0) { sheet = "clear" }
            Act(Icons.AutoMirrored.Outlined.HelpOutline, "놀이 방법") { sheet = "rules" }
        }
        val tunes: @Composable () -> Unit = {
            Image(box, null, Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { sheet = "tunes" }.semantics { contentDescription = "곡 상자" })
        }
        val speeds: @Composable (Modifier) -> Unit = { m ->
            Row(m.height(40.dp).clip(RoundedCornerShape(20.dp)).background(PAPER.copy(alpha = .6f)).border(1.dp, INK.copy(alpha = .18f), RoundedCornerShape(20.dp))) {
                val speed = remember(edits, book.current) { strip.speed }
                for (n in SPEEDS.indices) Box(Modifier.weight(1f).fillMaxHeight().padding(3.dp).clip(RoundedCornerShape(17.dp)).background(if (n == speed) ROSE else PAPER.copy(alpha = 0f))
                    .selectable(n == speed, role = Role.RadioButton) { strip.speed = n; edits++; save() }, contentAlignment = Alignment.Center) {
                    Text(SPEED_NAMES[n], fontSize = 13.sp, maxLines = 1, color = if (n == speed) PAPER else INK.copy(alpha = .75f), fontWeight = if (n == speed) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        val wind: @Composable () -> Unit = {
            Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
                // (The name is on the thing that is pressed: a name on the box around it would be read apart from the button.)
                Box(Modifier.fillMaxSize().clip(CircleShape).background(PAPER.copy(alpha = .7f)).border(1.dp, INK.copy(alpha = .18f), CircleShape)
                    .clickable(role = Role.Button) { if (playing) stop() else { player.start(strip); top = 0f; playing = true } }
                    .semantics { contentDescription = if (playing) "멈추기" else "연주하기" }, contentAlignment = Alignment.Center) {
                    // The key turns about its stem as the paper goes by, also when the paper is pushed by hand.
                    Image(key, null, Modifier.size(46.dp).graphicsLayer { rotationY = top * 45f; cameraDistance = 14f * density })
                }
                Box(Modifier.align(Alignment.BottomEnd).size(24.dp).background(ROSE, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, null, Modifier.size(16.dp), tint = PAPER)
                }
            }
        }

        if (wide) Row(Modifier.fillMaxSize()) {
            paper(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(236.dp).fillMaxHeight().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { slots() }
                Row(Modifier.padding(top = 4.dp)) { acts() }
                Spacer(Modifier.weight(1f)); speeds(Modifier.fillMaxWidth()); Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { tunes(); Spacer(Modifier.weight(1f)); wind() }
            }
        } else Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) { slots(); Spacer(Modifier.weight(1f)); acts() }
            paper(Modifier.weight(1f).fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                tunes(); speeds(Modifier.weight(1f).padding(horizontal = 10.dp)); wind()
            }
        }

        if (sheet != "") {
            BackHandler { sheet = "" }
            val tune = if (sheet.startsWith("tune") && sheet != "tunes") EXAMPLES[sheet.drop(4).toInt()] else null
            val put = { n: Int -> if (playing) stop(); strip.set(EXAMPLES[n]); top = REST; edits++; save(); sheet = "" }
            Box(Modifier.fillMaxSize().background(INK.copy(alpha = .45f)).pointerInput(Unit) { detectTapGestures { sheet = "" } }, contentAlignment = Alignment.Center) {
                Surface(Modifier.padding(24.dp).widthIn(max = 360.dp).pointerInput(Unit) { detectTapGestures { } }
                    .semantics { paneTitle = when { sheet == "rules" -> "놀이 방법"; sheet == "clear" -> "핀 모두 빼기"; else -> "곡 상자" } }, shape = RoundedCornerShape(22.dp), color = PAPER) {
                    Column(Modifier.padding(start = 22.dp, end = 14.dp, top = 20.dp, bottom = 8.dp)) {
                        when {
                            sheet == "rules" -> {
                                Text("놀이 방법", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = INK)
                                Text(RULES, Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 10.dp, end = 8.dp), fontSize = 14.sp, lineHeight = 21.sp, color = INK.copy(alpha = .9f))
                                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) { TextButton({ sheet = "" }) { Text("닫기") } }
                            }
                            sheet == "tunes" -> {
                                Text("곡 상자", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = INK)
                                Text("고른 곡을 종이 ${book.current + 1}에 옮겨 놓아요.", fontSize = 14.sp, color = INK.copy(alpha = .75f), modifier = Modifier.padding(top = 6.dp, end = 8.dp))
                                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 8.dp, end = 8.dp)) {
                                    EXAMPLES.forEachIndexed { n, t ->
                                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { if (count == 0) put(n) else sheet = "tune$n" }.padding(horizontal = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Text(t.name, Modifier.weight(1f), fontSize = 16.sp, color = INK)
                                            Text("핀 ${t.steps.sumOf { it.size }}개", fontSize = 13.sp, color = INK.copy(alpha = .6f))
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.End) { TextButton({ sheet = "" }) { Text("닫기") } }
                            }
                            else -> {
                                Text(if (tune != null) "‘${tune.name}’ 옮겨 놓기" else "핀을 모두 뺄까요?", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = INK)
                                Text("종이 ${book.current + 1}에 꽂힌 핀 ${count}개가 없어져요. 다른 종이는 그대로예요.", fontSize = 14.sp, color = INK.copy(alpha = .75f), modifier = Modifier.padding(top = 6.dp, end = 8.dp))
                                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.End) {
                                    TextButton({ sheet = if (tune != null) "tunes" else "" }) { Text("그만두기") }
                                    TextButton({ if (tune != null) put(EXAMPLES.indexOf(tune)) else { if (playing) stop(); strip.clear(); top = REST; edits++; save(); sheet = "" } }) { Text(if (tune != null) "옮겨 놓기" else "모두 빼기") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Act(icon: ImageVector, name: String, able: Boolean = true, act: () -> Unit) =
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(able, role = Role.Button, onClick = act).semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(24.dp), tint = INK.copy(alpha = if (able) .8f else .28f))
    }
