package app.gamenative.dualscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The bottom screen's keyboard, shown over whatever is there while a top-screen field wants one. */
@Composable
internal fun DualKeyboardPanel(modifier: Modifier = Modifier) {
    val session by DualKeyboard.session.collectAsState()
    val hidden by DualKeyboard.hidden.collectAsState()
    val current = session ?: return
    if (hidden) {
        // Hidden while the field is still active: a tab to bring it back.
        Box(modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.BottomEnd) {
            Row(Modifier.height(44.dp)) {
                Key("⌨ Keyboard", 44.dp, Modifier.padding(0.dp), accent = true) { DualKeyboard.reveal() }
            }
        }
        return
    }

    val palette = LocalDualPalette.current
    var page by remember(current) { mutableStateOf(current.startPage) }
    var shift by remember(current) { mutableStateOf(DualShift.OFF) }
    val info = current.editorInfo
    val enterLabel = remember(current) { DualKeyboardLayout.enterLabel(info.inputType, info.imeOptions) }

    // Any tap on the backdrop stays here instead of reaching the screen underneath.
    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.BottomCenter,
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
                .glossyBar(palette, lineOnTop = true)
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            val gap = 5.dp
            val rowHeight = (maxHeight - gap * 5) / 5
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                // Top strip: a reminder of where the text goes, and the hide key.
                Row(
                    Modifier.fillMaxWidth().height(rowHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Typing on the top screen",
                        color = palette.muted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                    Key("◀", rowHeight, Modifier.weight(0.16f), repeat = true) { DualKeyboard.cursorLeft() }
                    Spacer(Modifier.weight(0.02f))
                    Key("▶", rowHeight, Modifier.weight(0.16f), repeat = true) { DualKeyboard.cursorRight() }
                    Spacer(Modifier.weight(0.02f))
                    Key("Hide ⌄", rowHeight, Modifier.weight(0.24f)) { DualKeyboard.hide() }
                }

                val rows = DualKeyboardLayout.rows(page)
                rows.forEachIndexed { index, chars ->
                    Row(
                        Modifier.fillMaxWidth().height(rowHeight),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        val last = index == rows.lastIndex
                        if (last) {
                            when (page) {
                                DualKeyboardPage.LETTERS -> Key(
                                    label = if (shift == DualShift.LOCKED) "⇪" else "⇧",
                                    height = rowHeight,
                                    modifier = Modifier.weight(1.5f),
                                    lit = shift != DualShift.OFF,
                                ) { shift = DualKeyboardLayout.nextShift(shift) }
                                DualKeyboardPage.SYMBOLS -> Key("1/2", rowHeight, Modifier.weight(1.5f)) {
                                    page = DualKeyboardPage.MORE_SYMBOLS
                                }
                                DualKeyboardPage.MORE_SYMBOLS -> Key("2/2", rowHeight, Modifier.weight(1.5f)) {
                                    page = DualKeyboardPage.SYMBOLS
                                }
                            }
                        } else if (index == 1 && chars.length < rows[0].length) {
                            Spacer(Modifier.weight(0.5f))
                        }
                        chars.forEach { char ->
                            val text = if (page == DualKeyboardPage.LETTERS) {
                                DualKeyboardLayout.keyText(char, shift)
                            } else {
                                char.toString()
                            }
                            Key(text, rowHeight, Modifier.weight(1f)) {
                                DualKeyboard.type(text)
                                shift = DualKeyboardLayout.afterKey(shift)
                            }
                        }
                        if (last) {
                            Key("⌫", rowHeight, Modifier.weight(1.5f), repeat = true) { DualKeyboard.backspace() }
                        } else if (index == 1 && chars.length < rows[0].length) {
                            Spacer(Modifier.weight(0.5f))
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().height(rowHeight),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    Key(
                        label = if (page == DualKeyboardPage.LETTERS) "?123" else "ABC",
                        height = rowHeight,
                        modifier = Modifier.weight(1.5f),
                    ) {
                        page = if (page == DualKeyboardPage.LETTERS) DualKeyboardPage.SYMBOLS else DualKeyboardPage.LETTERS
                    }
                    Key(",", rowHeight, Modifier.weight(1f)) { DualKeyboard.type(",") }
                    Key("space", rowHeight, Modifier.weight(4.5f)) { DualKeyboard.type(" ") }
                    Key(".", rowHeight, Modifier.weight(1f)) { DualKeyboard.type(".") }
                    Key(enterLabel, rowHeight, Modifier.weight(2f), accent = true) { DualKeyboard.enter() }
                }
            }
        }
    }
}

/** One key. Reacts on touch-down so fast typing keeps up; [repeat] keys keep going while held. */
@Composable
private fun RowScope.Key(
    label: String,
    height: Dp,
    modifier: Modifier = Modifier,
    repeat: Boolean = false,
    lit: Boolean = false,
    accent: Boolean = false,
    onPress: () -> Unit,
) {
    val palette = LocalDualPalette.current
    val action by rememberUpdatedState(onPress)
    var pressed by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .fillMaxHeight()
            .then(
                if (accent || lit) {
                    Modifier
                        .background(DualColors.Accent.copy(alpha = if (pressed) 0.7f else 1f), shape)
                } else {
                    Modifier.chiclet(palette, shape)
                },
            )
            .then(if (pressed && !accent && !lit) Modifier.background(palette.tileHighlight, shape) else Modifier)
            .pointerInput(repeat) {
                detectTapGestures(
                    onPress = {
                        pressed = true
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
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (accent || lit) Color.White else palette.text,
            fontSize = if (label.length > 2) 15.sp else (height.value * 0.42f).coerceIn(16f, 26f).sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

