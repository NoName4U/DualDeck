package app.gamenative.dualscreen

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.gamenative.PluviaApp
import app.gamenative.R
import app.gamenative.events.AndroidEvent
import kotlinx.coroutines.flow.MutableStateFlow

/** DualDeck's colors, shared by every dual-screen surface. */
internal object DualColors {
    // OLED: true black, so unlit pixels stay off.
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF111318)
    val SurfaceRaised = Color(0xFF1A1D26)
    val Border = Color(0xFF2B3140)
    val Accent = Color(0xFF6C63F0)
    val TextPrimary = Color(0xFFF2F4F6)
    val TextMuted = Color(0xFFA3ACB7)
}

/**
 * The bottom screen's content. A screen on top puts its controls on the bottom screen with
 * [BottomScreenContent]; with nothing there, the bottom screen shows the library (or, away
 * from the library, a way back to it).
 */
object DualBottom {
    // A StateFlow, not Compose state: the bottom screen is a separate window, and flows reach it
    // right away (snapshot writes from the top screen only showed up on its next redraw).
    internal val content = MutableStateFlow<(@Composable () -> Unit)?>(null)

    /** True while a second screen is up to show it. */
    fun isShown(): Boolean = DualScreenLibrary.secondScreenShown.value
}

/** Shows [content] on the bottom screen while this is in composition. */
@Composable
fun BottomScreenContent(content: @Composable () -> Unit) {
    val latest by rememberUpdatedState(content)
    DisposableEffect(Unit) {
        val slot: @Composable () -> Unit = { latest() }
        DualBottom.content.value = slot
        onDispose {
            if (DualBottom.content.value === slot) DualBottom.content.value = null
        }
    }
}

/** Listens to controller keys while in composition. [onKey] returns true for keys it used. */
@Composable
fun DualKeyHandler(enabled: Boolean = true, onKey: (KeyEvent) -> Boolean) {
    val latest by rememberUpdatedState(onKey)
    val isEnabled by rememberUpdatedState(enabled)
    DisposableEffect(Unit) {
        val listener: (AndroidEvent.KeyEvent) -> Boolean = { if (isEnabled) latest(it.event) else false }
        PluviaApp.events.on<AndroidEvent.KeyEvent, Boolean>(listener)
        onDispose { PluviaApp.events.off<AndroidEvent.KeyEvent, Boolean>(listener) }
    }
}

// ---------------------------------------------------------------------------------------------
// Options (filters and sort) on the bottom screen
// ---------------------------------------------------------------------------------------------

/** One choice on the bottom-screen options page. */
class DualOption(
    val label: String,
    val icon: ImageVector?,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/** A titled group of [DualOption]s. */
class DualOptionSection(val title: String, val options: List<DualOption>)

/**
 * Library options for two screens: the choices fill the bottom touch screen while the top
 * screen keeps showing the library, so each change shows up there at once. The D-pad moves
 * between choices, A picks one, B or Select closes.
 */
@Composable
fun DualOptionsHost(
    title: String,
    summary: String,
    sections: List<DualOptionSection>,
    onClose: () -> Unit,
) {
    val focus = remember { mutableIntStateOf(0) }
    val all = sections.flatMap { it.options }
    if (focus.intValue >= all.size) focus.intValue = maxOf(0, all.size - 1)

    BackHandler(onBack = onClose)
    DualKeyHandler { event ->
        val down = event.action == KeyEvent.ACTION_DOWN
        val first = down && event.repeatCount == 0
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP -> if (down) {
                val next = (focus.intValue - 1).coerceAtLeast(0)
                if (next != focus.intValue) DualSounds.nav()
                focus.intValue = next
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN -> if (down) {
                val next = (focus.intValue + 1).coerceAtMost(maxOf(0, all.size - 1))
                if (next != focus.intValue) DualSounds.nav()
                focus.intValue = next
            }
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                if (first) all.getOrNull(focus.intValue)?.onClick?.invoke()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BACK ->
                if (first) onClose()
            else -> return@DualKeyHandler false
        }
        true
    }

    // The top screen shows the current setup and the games it gives.
    val focused = all.getOrNull(focus.intValue)
    val info = DualOptionsTopInfo(
        title = title,
        summary = summary,
        rows = sections.map { section ->
            DualOptionsTopInfo.Row(
                title = section.title,
                picked = section.options.filter { it.selected }.map { it.label },
                focused = focused != null && section.options.any { it === focused },
            )
        },
        focusedLabel = focused?.label.orEmpty(),
        focusedSelected = focused?.selected == true,
    )
    SideEffect { DualScreenLibrary.optionsTop.value = info }
    DisposableEffect(Unit) {
        onDispose { DualScreenLibrary.optionsTop.value = null }
    }

    BottomScreenContent {
        DualOptionsPane(title, summary, sections, focus.intValue, onClose)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DualOptionsPane(
    title: String,
    summary: String,
    sections: List<DualOptionSection>,
    focusedIndex: Int,
    onClose: () -> Unit,
) {
    val palette = LocalDualPalette.current
    Column(Modifier.fillMaxSize().dualStripes(palette)) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).glossyBar(palette).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = palette.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text(summary, color = palette.muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            var index = 0
            sections.forEachIndexed { sectionIndex, section ->
                if (sectionIndex > 0) DottedDivider()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(section.title, color = palette.muted, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        section.options.forEach { option ->
                            OptionChip(option, focused = index == focusedIndex)
                            index++
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        CloseBar(stringResource(R.string.dualdeck_close), onClose)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OptionChip(option: DualOption, focused: Boolean) {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(50)
    val blink = rememberBlink()
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) { if (focused) runCatching { bringIntoView.bringIntoView() } }
    Box(
        Modifier
            .bringIntoViewRequester(bringIntoView)
            .then(if (focused) Modifier.border(3.dp, blink, shape).padding(4.dp) else Modifier.padding(4.dp)),
    ) {
        Row(
            Modifier
                .heightIn(min = 42.dp)
                .then(
                    if (option.selected) {
                        Modifier
                            .clip(shape)
                            .background(Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent, DualAccents.AccentDeep)))
                            .gloss(0.6f)
                    } else {
                        Modifier.chiclet(palette, shape)
                    },
                )
                .clickable(onClick = option.onClick)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val icon = if (option.selected) Icons.Filled.Check else option.icon
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (option.selected) Color.White else palette.muted,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                option.label,
                color = if (option.selected) Color.White else palette.text,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Sections on the bottom screen (Settings and the like)
// ---------------------------------------------------------------------------------------------

/** One section of a dual-screen page: its button on the bottom screen. */
class DualSection(val title: String, val icon: ImageVector, val tint: Color)

/**
 * A page split across the screens: big section buttons on the bottom screen, and the chosen
 * section's content on the top screen. L1/R1 also switch sections.
 */
@Composable
fun DualSectionsHost(
    title: String,
    sections: List<DualSection>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val count = sections.size
    DualKeyHandler { event ->
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) {
            return@DualKeyHandler event.keyCode == KeyEvent.KEYCODE_BUTTON_L1 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R1
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_L1 -> { DualSounds.nav(); onSelect((selected - 1 + count) % count) }
            KeyEvent.KEYCODE_BUTTON_R1 -> { DualSounds.nav(); onSelect((selected + 1) % count) }
            else -> return@DualKeyHandler false
        }
        true
    }
    BottomScreenContent {
        DualSectionsPane(title, sections, selected, onSelect, onBack)
    }
}

@Composable
private fun DualSectionsPane(
    title: String,
    sections: List<DualSection>,
    selected: Int,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalDualPalette.current
    Column(Modifier.fillMaxSize().dualStripes(palette)) {
        Row(
            Modifier.fillMaxWidth().height(52.dp).glossyBar(palette).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, color = palette.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Text("L  ‹  ›  R", color = palette.muted, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            itemsIndexed(sections) { index, section ->
                SectionTile(section, selected = index == selected) {
                    if (index != selected) DualSounds.nav()
                    onSelect(index)
                }
            }
        }
        CloseBar(stringResource(R.string.dualdeck_close), onBack)
    }
}

/** A chunky glossy 3DS-style button with a colored badge. */
@Composable
private fun SectionTile(section: DualSection, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalDualPalette.current
    val blink = rememberBlink()
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .then(if (selected) Modifier.border(3.5.dp, blink, RoundedCornerShape(24.dp)) else Modifier)
            .padding(5.dp),
    ) {
        Row(
            Modifier
                .fillMaxSize()
                .chiclet(palette, shape)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent, DualAccents.AccentDeep)))
                    .gloss(0.7f),
                contentAlignment = Alignment.Center,
            ) {
                Icon(section.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Text(
                section.title,
                color = palette.text,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
