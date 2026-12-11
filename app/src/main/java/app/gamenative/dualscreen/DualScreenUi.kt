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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP ->
                if (down) focus.intValue = (focus.intValue - 1).coerceAtLeast(0)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN ->
                if (down) focus.intValue = (focus.intValue + 1).coerceAtMost(maxOf(0, all.size - 1))
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                if (first) all.getOrNull(focus.intValue)?.onClick?.invoke()
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BACK ->
                if (first) onClose()
            else -> return@DualKeyHandler false
        }
        true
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
    Column(Modifier.fillMaxSize().background(DualColors.Background)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, color = DualColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(summary, color = DualColors.TextMuted, fontSize = 13.sp)
            }
            Button(
                onClick = onClose,
                colors = ButtonDefaults.buttonColors(containerColor = DualColors.Accent, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 26.dp),
                modifier = Modifier.height(44.dp),
            ) {
                Text(stringResource(R.string.dualdeck_done), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            var index = 0
            sections.forEach { section ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        section.title.uppercase(),
                        color = DualColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                    )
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
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OptionChip(option: DualOption, focused: Boolean) {
    val shape = RoundedCornerShape(50)
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) { if (focused) runCatching { bringIntoView.bringIntoView() } }
    Row(
        Modifier
            .bringIntoViewRequester(bringIntoView)
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (option.selected) DualColors.Accent.copy(alpha = 0.22f) else DualColors.Surface)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = when {
                    focused -> Color.White
                    option.selected -> DualColors.Accent
                    else -> DualColors.Border
                },
                shape = shape,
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
                tint = if (option.selected) DualColors.Accent else DualColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            option.label,
            color = if (option.selected) DualColors.TextPrimary else DualColors.TextMuted,
            fontSize = 15.sp,
            fontWeight = if (option.selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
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
            KeyEvent.KEYCODE_BUTTON_L1 -> onSelect((selected - 1 + count) % count)
            KeyEvent.KEYCODE_BUTTON_R1 -> onSelect((selected + 1) % count)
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
    Column(
        Modifier.fillMaxSize().background(DualColors.Background).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = onBack,
                border = BorderStroke(1.dp, DualColors.Border),
                contentPadding = PaddingValues(start = 10.dp, end = 18.dp),
                modifier = Modifier.height(44.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = DualColors.TextPrimary)
                Text(stringResource(R.string.dualdeck_library_back), color = DualColors.TextPrimary, fontSize = 15.sp)
            }
            Text(
                title,
                color = DualColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text("L1 / R1", color = DualColors.TextMuted, fontSize = 12.sp)
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (sections.size > 6) 4 else 3),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            itemsIndexed(sections) { index, section ->
                SectionTile(section, selected = index == selected) { onSelect(index) }
            }
        }
    }
}

@Composable
private fun SectionTile(section: DualSection, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.15f)
            .clip(shape)
            .background(if (selected) section.tint.copy(alpha = 0.18f) else DualColors.Surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) section.tint else DualColors.Border, shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(section.tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(section.icon, contentDescription = null, tint = section.tint, modifier = Modifier.size(28.dp))
        }
        Text(
            section.title,
            color = if (selected) DualColors.TextPrimary else DualColors.TextMuted,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(140.dp),
        )
    }
}
