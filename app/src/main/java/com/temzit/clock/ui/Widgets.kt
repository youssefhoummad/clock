package com.temzit.clock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.SnapPositionInLayout
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import com.temzit.clock.R
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

/** Follows the system light/dark setting. Set from MainActivity; reads are observed by Compose. */
object Theme {
    var dark by mutableStateOf(false)
}

val Blue = Color(0xFF2F7DF6)
val Page: Color get() = if (Theme.dark) Color(0xFF000000) else Color(0xFFF7F7F7)
val Ink: Color get() = if (Theme.dark) Color(0xFFFFFFFF) else Color(0xFF000000)
val Muted: Color get() = Color(0xFF8E8E93)
val Faint: Color get() = if (Theme.dark) Color(0xFF5A5A5E) else Color(0xFFC4C4C4)
val CardBg: Color get() = if (Theme.dark) Color(0xFF1C1C1E) else Color(0xFFFFFFFF)
val TrackOff: Color get() = if (Theme.dark) Color(0xFF3A3A3C) else Color(0xFFE2E2E2)
val Divider: Color get() = if (Theme.dark) Color(0xFF2C2C2E) else Color(0xFFE5E5E5)

/** True while the screen is visible. Loops that tick a clock check it so they stop in the background. */
@Composable
fun rememberStarted(): Boolean {
    val owner = LocalLifecycleOwner.current
    var started by remember { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) started = true
            if (event == Lifecycle.Event.ON_STOP) started = false
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return started
}

/** Goes up each time the screen comes back to the front; use it as a key to reload data. */
@Composable
fun rememberResumeCount(): Int {
    val owner = LocalLifecycleOwner.current
    var count by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) count++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return count
}

/** Blue-or-grey pill switch. Checked: blue track, thumb on the left. [description] names it for TalkBack. */
@Composable
fun ClockSwitch(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null
) {
    Canvas(
        modifier
            .size(width = 56.dp, height = 32.dp)
            .semantics { if (description != null) contentDescription = description }
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
    ) {
        val h = size.height
        drawRoundRect(
            color = if (checked) Blue else TrackOff,
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2, h / 2)
        )
        val thumbX = if (checked) h / 2 else size.width - h / 2
        drawCircle(color = Color.White, radius = h / 2 - 3.dp.toPx(), center = Offset(thumbX, h / 2))
    }
}

/** Analog clock face drawn on a canvas: ticks, Western numerals, three hands. */
@Composable
fun AnalogClock(hour: Int, minute: Int, second: Int, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2
        val c = center
        drawCircle(color = Color(0x1A000000), radius = r, center = Offset(c.x, c.y + 4.dp.toPx()))
        drawCircle(color = CardBg, radius = r, center = c)
        for (i in 0 until 60) {
            val a = Math.toRadians(i * 6.0 - 90)
            val outer = r * 0.94f
            val inner = if (i % 5 == 0) r * 0.82f else r * 0.89f
            val w = if (i % 5 == 0) 2.5.dp.toPx() else 1.dp.toPx()
            drawLine(
                color = Ink,
                start = Offset(c.x + (cos(a) * inner).toFloat(), c.y + (sin(a) * inner).toFloat()),
                end = Offset(c.x + (cos(a) * outer).toFloat(), c.y + (sin(a) * outer).toFloat()),
                strokeWidth = w
            )
        }
        val paint = android.graphics.Paint().apply {
            // The dial is CardBg, which is near-black in dark mode: the numerals take the same
            // theme colour as the ticks and hands, so they stay readable in both themes.
            color = Ink.toArgb()
            textSize = r * 0.2f
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }
        val baseline = -(paint.ascent() + paint.descent()) / 2
        drawContext.canvas.nativeCanvas.apply {
            for (n in 1..12) {
                val a = Math.toRadians(n * 30.0 - 90)
                val x = c.x + (cos(a) * r * 0.66).toFloat()
                val y = c.y + (sin(a) * r * 0.66).toFloat() + baseline
                drawText(n.toString(), x, y, paint)
            }
        }
        fun hand(angleDeg: Double, length: Float, width: Float, color: Color, tail: Float = 0f) {
            val a = Math.toRadians(angleDeg)
            val end = Offset(c.x + (cos(a) * length).toFloat(), c.y + (sin(a) * length).toFloat())
            val back = Offset(c.x - (cos(a) * tail).toFloat(), c.y - (sin(a) * tail).toFloat())
            drawLine(color, back, end, strokeWidth = width, cap = StrokeCap.Round)
        }
        val hourAngle = ((hour % 12) + minute / 60.0) * 30 - 90
        val minuteAngle = (minute + second / 60.0) * 6 - 90
        val secondAngle = second * 6.0 - 90
        hand(hourAngle, r * 0.5f, 6.dp.toPx(), Ink)
        hand(minuteAngle, r * 0.74f, 4.dp.toPx(), Ink)
        hand(secondAngle, r * 0.8f, 2.dp.toPx(), Blue, tail = r * 0.22f)
        drawCircle(color = Blue, radius = 6.dp.toPx(), center = c)
        drawCircle(color = CardBg, radius = 3.dp.toPx(), center = c)
    }
}

/** Vertical wheel picker that snaps to the centre row. Values are indices into [items]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WheelPicker(
    items: List<String>,
    selected: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 52.dp
) {
    val density = LocalDensity.current
    val itemPx = with(density) { itemHeight.toPx() }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selected)
    val current by remember {
        derivedStateOf {
            val f = listState.firstVisibleItemIndex
            val off = listState.firstVisibleItemScrollOffset
            clampIndex(f + if (off > itemPx / 2) 1 else 0, items.size)
        }
    }
    val context = LocalContext.current
    val view = LocalView.current
    val ticker = remember(view, context) { WheelTicker(view, context) }
    // Tick each time the centre row changes while the member is moving the wheel.
    LaunchedEffect(current) {
        if (listState.isScrollInProgress) ticker.tick()
    }
    LaunchedEffect(listState.isScrollInProgress) {
        if (!listState.isScrollInProgress) {
            if (listState.firstVisibleItemScrollOffset != 0) listState.animateScrollToItem(current)
            if (current != selected) onSelected(current)
        }
    }
    LaunchedEffect(selected) {
        if (current != selected && !listState.isScrollInProgress) listState.scrollToItem(selected)
    }
    // Momentum fling that decelerates after the finger lifts, then eases onto the centre row.
    val fling = rememberSnapFlingBehavior(
        SnapLayoutInfoProvider(listState, SnapPositionInLayout.CenterToCenter)
    )
    LazyColumn(
        state = listState,
        modifier = modifier.height(itemHeight * 5),
        horizontalAlignment = Alignment.CenterHorizontally,
        flingBehavior = fling
    ) {
        items(items.size + 4) { idx ->
            if (idx < 2 || idx >= items.size + 2) {
                Spacer(Modifier.height(itemHeight).fillMaxWidth())
            } else {
                val v = idx - 2
                val isSel = v == current
                Box(
                    Modifier.height(itemHeight).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = items[v],
                        style = TextStyle(
                            fontSize = if (isSel) 40.sp else 24.sp,
                            fontWeight = if (isSel) FontWeight.Medium else FontWeight.Normal,
                            textAlign = TextAlign.Center
                        ),
                        color = if (isSel) Ink else Faint
                    )
                }
            }
        }
    }
}

/** Rounded white card used for list rows. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .background(CardBg, RoundedCornerShape(18.dp))
    ) { content() }
}

/** Large round blue-on-white action button (play/pause), as in the design. */
@Composable
fun PillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    content: @Composable () -> Unit
) {
    Box(
        modifier
            .size(width = 176.dp, height = 64.dp)
            .background(CardBg, RoundedCornerShape(50))
            .semantics { if (description != null) contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Small round white button (lap, reset, add). [elevation] lifts it off the page as a floating one. */
@Composable
fun RoundButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    elevation: Dp = 0.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier
            .size(64.dp)
            .shadow(elevation, RoundedCornerShape(50))
            .background(CardBg, RoundedCornerShape(50))
            .semantics { if (description != null) contentDescription = description }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Glyphs drawn with canvas so they match the design without extra icon assets. */
@Composable
fun Glyph(kind: String, color: Color, modifier: Modifier = Modifier.size(24.dp), filled: Boolean = false) {
    val res = glyphRes(kind, filled)
    if (res != 0) {
        Image(
            painter = painterResource(res),
            contentDescription = null,
            colorFilter = ColorFilter.tint(color),
            modifier = modifier,
        )
    }
}

private fun glyphRes(kind: String, filled: Boolean): Int = when (kind) {
    "alarm" -> if (filled) R.drawable.ic_glyph_alarm_filled else R.drawable.ic_glyph_alarm
    "world" -> if (filled) R.drawable.ic_glyph_world_filled else R.drawable.ic_glyph_world
    "stopwatch" -> if (filled) R.drawable.ic_glyph_stopwatch_filled else R.drawable.ic_glyph_stopwatch
    "timer" -> if (filled) R.drawable.ic_glyph_timer_filled else R.drawable.ic_glyph_timer
    "play" -> if (filled) R.drawable.ic_glyph_play_filled else R.drawable.ic_glyph_play
    "pause" -> if (filled) R.drawable.ic_glyph_pause_filled else R.drawable.ic_glyph_pause
    "plus" -> R.drawable.ic_glyph_plus
    "close" -> R.drawable.ic_glyph_close
    "check" -> R.drawable.ic_glyph_check
    "dots" -> R.drawable.ic_glyph_dots
    "back" -> R.drawable.ic_glyph_back
    "chevron" -> R.drawable.ic_glyph_chevron
    "selector" -> R.drawable.ic_glyph_selector
    "lap" -> R.drawable.ic_glyph_lap
    "reset" -> R.drawable.ic_glyph_reset
    "trash" -> R.drawable.ic_glyph_trash
    else -> 0
}

