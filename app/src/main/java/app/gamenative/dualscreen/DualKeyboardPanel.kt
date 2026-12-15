package app.gamenative.dualscreen

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val KeyShape = RoundedCornerShape(11.dp)
private val PillShape = RoundedCornerShape(50)
private val AccentBrush = Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent, DualAccents.AccentDeep))

/**
 * The bottom screen's keyboard, in the HOME menu's look: a glossy toolbar with a preview of the
 * field, tile keys, and a bottom bar with Delete, the pages and Enter. It covers the bottom screen
 * while a top-screen field wants a keyboard. The blinking ring is the controller's highlight.
 */
@Composable
internal fun DualKeyboardPanel(modifier: Modifier = Modifier) {
    val session by DualKeyboard.session.collectAsState()
    val hidden by DualKeyboard.hidden.collectAsState()
    val current = session ?: return
    if (hidden) {
        // Hidden while the field is still active: a tab to bring it back.
        Box(modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.BottomEnd) {
            Pill("⌨ " + stringResource(R.string.dualdeck_keyboard_show), Modifier, accent = true) {
                DualKeyboard.reveal()
            }
        }
        return
    }

    val palette = LocalDualPalette.current
    val page by DualKeyboard.page.collectAsState()
    val shift by DualKeyboard.shift.collectAsState()
    val focus by DualKeyboard.focus.collectAsState()
    val ringShown by DualKeyboard.ringShown.collectAsState()
    val ring = if (ringShown) rememberBlink() else null
    val ringAt = { row: Int, slot: Int -> if (focus.row == row && focus.slot == slot) ring else null }

    Column(
        modifier
            .fillMaxSize()
            .dualStripes(palette)
            // Taps between keys stay here instead of reaching the screen underneath.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        // Toolbar: move the cursor, see the field, put the keyboard away.
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .glossyBar(palette)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToolKey("◀", repeat = true) { DualKeyboard.cursorLeft() }
            FieldPreview(current, Modifier.weight(1f))
            ToolKey("▶", repeat = true) { DualKeyboard.cursorRight() }
            ToolKey("⌄") { DualKeyboard.hide() }
        }

        // The keys: four rows of tiles.
        val rows = DualKeyboardLayout.rows(page)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            for (row in 0 until DualKeyboardLayout.BAR_ROW) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rows[row].forEachIndexed { slot, place ->
                        val key = place.key
                        if (key == null) {
                            Spacer(Modifier.weight(place.weight))
                            return@forEachIndexed
                        }
                        val label = when (key) {
                            is DualKey.Text -> if (page == DualKeyboardPage.LETTERS) {
                                DualKeyboardLayout.keyText(key.char, shift)
                            } else {
                                key.char.toString()
                            }
                            DualKey.Shift -> if (shift == DualShift.LOCKED) "⇪" else "⇧"
                            DualKey.Space -> stringResource(R.string.dualdeck_keyboard_space)
                            else -> ""
                        }
                        Tile(
                            label = label,
                            fontSize = if (key == DualKey.Space) 15.sp else 22.sp,
                            modifier = Modifier.weight(place.weight).fillMaxHeight(),
                            lit = key == DualKey.Shift && shift != DualShift.OFF,
                            ring = ringAt(row, slot),
                        ) { DualKeyboard.press(key) }
                    }
                }
            }
        }

        // Bottom bar: Delete, the pages, Enter, as on the library's Details / Play bar.
        val bar = DualKeyboardLayout.BAR_ROW
        Row(
            Modifier
                .fillMaxWidth()
                .height(58.dp)
                .glossyBar(palette, lineOnTop = true)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            rows[bar].forEachIndexed { slot, place ->
                when (val key = place.key) {
                    DualKey.Delete -> Pill(
                        "⌫ " + stringResource(R.string.dualdeck_keyboard_delete),
                        Modifier.width(130.dp),
                        repeat = true,
                        ring = ringAt(bar, slot),
                    ) { DualKeyboard.press(key) }
                    DualKey.Enter -> Pill(
                        stringResource(R.string.dualdeck_keyboard_enter) + " ⏎",
                        Modifier.width(130.dp),
                        accent = true,
                        ring = ringAt(bar, slot),
                    ) { DualKeyboard.press(key) }
                    else -> Unit
                }
                // The page switch sits between Delete and Enter, as one pill.
                if (slot == 0) PageSwitch(page, rows[bar]) { ringAt(bar, it) }
            }
        }
    }
}

/** The ABC / 123 / #+= pill in the middle of the bottom bar. */
@Composable
private fun PageSwitch(page: DualKeyboardPage, bar: List<DualKeySlot>, ringAt: (Int) -> Color?) {
    val palette = LocalDualPalette.current
    Row(
        Modifier
            .height(40.dp)
            .clip(PillShape)
            .background(palette.inset)
            .border(1.dp, palette.insetBorder, PillShape)
            .padding(3.dp),
    ) {
        bar.forEachIndexed { slot, place ->
            val key = place.key as? DualKey.Page ?: return@forEachIndexed
            val on = key.page == page
            val ring = ringAt(slot)
            Box(
                Modifier
                    .width(62.dp)
                    .fillMaxHeight()
                    .clip(PillShape)
                    .then(if (on) Modifier.background(AccentBrush).gloss(0.6f) else Modifier)
                    .then(if (ring != null) Modifier.border(3.dp, ring, PillShape) else Modifier)
                    .pressable { DualKeyboard.press(key) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    key.page.label,
                    color = if (on) Color.White else palette.muted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** The field's text around the cursor, so you can see what you're typing without looking up. */
@Composable
private fun FieldPreview(session: DualKeyboard.Session, modifier: Modifier) {
    val palette = LocalDualPalette.current
    val edits by DualKeyboard.edits.collectAsState()
    var around by remember(session) { mutableStateOf("" to "") }
    // Edits made here refresh at once; the field can also change from the top screen, so keep looking.
    LaunchedEffect(session, edits) {
        while (true) {
            around = DualKeyboard.textAroundCursor()
            delay(250)
        }
    }
    val password = remember(session) { DualKeyboardLayout.isPassword(session.editorInfo.inputType) }
    val show = { text: String -> if (password) "•".repeat(text.length) else text }
    val caret by rememberInfiniteTransition(label = "caret").animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(530, easing = LinearEasing), RepeatMode.Reverse),
        label = "caretAlpha",
    )
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier
            .height(38.dp)
            .clip(shape)
            .background(palette.inset)
            .border(1.dp, palette.insetBorder, shape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (password) {
            Text(
                stringResource(R.string.dualdeck_keyboard_password),
                color = palette.muted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        val (before, after) = around
        if (before.isEmpty() && after.isEmpty()) {
            Box(Modifier.width(2.dp).height(20.dp).alpha(caret).background(DualAccents.Accent))
            Text(
                stringResource(R.string.dualdeck_keyboard_hint),
                color = palette.muted,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp),
            )
        } else {
            // Keep the cursor in view: the end of what's before it, the start of what's after.
            Text(
                show(before.substringAfterLast('\n').takeLast(34)),
                color = palette.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Box(Modifier.width(2.dp).height(20.dp).alpha(caret).background(DualAccents.Accent))
            Text(
                show(after.substringBefore('\n')),
                color = palette.text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/** A key tile, like the library's chiclets. [lit] keys (shift while on) are purple. */
@Composable
private fun Tile(
    label: String,
    fontSize: TextUnit,
    modifier: Modifier,
    lit: Boolean,
    ring: Color?,
    onPress: () -> Unit,
) {
    val palette = LocalDualPalette.current
    Box(
        modifier
            .then(
                if (lit) {
                    Modifier.clip(KeyShape).background(AccentBrush).gloss(0.7f)
                } else {
                    Modifier.chiclet(palette, KeyShape)
                },
            )
            .then(if (ring != null) Modifier.border(3.dp, ring, KeyShape) else Modifier)
            .pressable(onPress = onPress),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (lit) Color.White else palette.text,
            fontSize = fontSize,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
    }
}

/** A small square toolbar button, like the library toolbar's icons. */
@Composable
private fun ToolKey(label: String, repeat: Boolean = false, onPress: () -> Unit) {
    val palette = LocalDualPalette.current
    Box(
        Modifier
            .size(38.dp)
            .chiclet(palette, KeyShape)
            .pressable(repeat, onPress),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = palette.icon, fontSize = 17.sp, fontWeight = FontWeight.Black)
    }
}

/** A rounded button for the bottom bar: plain, or purple for the main action. */
@Composable
private fun Pill(
    label: String,
    modifier: Modifier,
    accent: Boolean = false,
    repeat: Boolean = false,
    ring: Color? = null,
    onPress: () -> Unit,
) {
    val palette = LocalDualPalette.current
    Box(
        modifier
            .height(40.dp)
            .then(
                if (accent) {
                    Modifier
                        .clip(PillShape)
                        .background(AccentBrush)
                        .border(1.dp, DualAccents.AccentDeep, PillShape)
                        .gloss(0.8f)
                } else {
                    Modifier.chiclet(palette, PillShape)
                },
            )
            .then(if (ring != null) Modifier.border(3.dp, ring, PillShape) else Modifier)
            .pressable(repeat, onPress)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (accent) Color.White else palette.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
        )
    }
}

/**
 * Reacts on touch-down so fast typing keeps up; [repeat] keys keep going while held. Touching a
 * key hides the controller's ring until the controller is used again.
 */
@Composable
private fun Modifier.pressable(repeat: Boolean = false, onPress: () -> Unit): Modifier {
    val action by rememberUpdatedState(onPress)
    var pressed by remember { mutableStateOf(false) }
    return this
        .then(if (pressed) Modifier.background(Color.Black.copy(alpha = 0.12f)) else Modifier)
        .pointerInput(repeat) {
            detectTapGestures(
                onPress = {
                    pressed = true
                    DualKeyboard.ringShown.value = false
                    coroutineScope {
                        val job = launch {
                            action()
                            if (repeat) {
                                delay(400)
                                while (true) {
                                    action()
                                    delay(55)
                                }
                            }
                        }
                        tryAwaitRelease()
                        job.cancel()
                    }
                    pressed = false
                },
            )
        }
}
