package app.gamenative.dualscreen

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import app.gamenative.R
import app.gamenative.data.LibraryItem

/**
 * The top screen while searching: a search box, then the games that match as banners (the
 * bottom screen shows the same games as tiles). While typing, the keyboard takes the buttons;
 * D-pad down or the keyboard's search key moves to the results, where the controller drives
 * the bottom grid as usual and Y goes back to typing.
 */
@Composable
fun DualSearchTop(
    query: String,
    onQuery: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    DualThemeProvider { SearchContent(query, onQuery, modifier) }
}

@Composable
private fun SearchContent(query: String, onQuery: (String) -> Unit, modifier: Modifier) {
    val palette = LocalDualPalette.current
    val items by DualScreenLibrary.items.collectAsState()
    val focusedIndex by DualScreenLibrary.focusedIndex.collectAsState()
    val typing by DualScreenLibrary.searchTyping.collectAsState()
    val tabLabel by DualScreenLibrary.tabLabel.collectAsState()
    val total by DualScreenLibrary.totalCount.collectAsState()
    val games = DualScreenLibrary.games(items)
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val blink = rememberBlink()

    val browse = {
        keyboard?.hide()
        focusManager.clearFocus(force = true)
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
        DualScreenLibrary.searchFocusRequests.collect {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }
    DisposableEffect(Unit) {
        onDispose { DualScreenLibrary.searchTyping.value = false }
    }

    BoxWithConstraints(modifier.fillMaxSize().dualStripes(palette)) {
        val u = min(maxWidth / 960f, maxHeight / 540f)
        Column(Modifier.fillMaxSize()) {
            DualStatusBar(tabLabel, u)
            Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = u * 28, vertical = u * 14)) {
                // Badge and search box.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(u * 48)
                            .clip(RoundedCornerShape(u * 14))
                            .background(Brush.verticalGradient(listOf(DualAccents.AccentLight, DualAccents.Accent, DualAccents.AccentDeep)))
                            .gloss(0.7f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White, modifier = Modifier.size(u * 28))
                    }
                    Spacer(Modifier.width(u * 14))
                    val shape = RoundedCornerShape(50)
                    Box(
                        Modifier
                            .weight(1f)
                            .then(if (typing) Modifier.border(u * 3, blink, shape) else Modifier)
                            .padding(u * 3)
                            .chiclet(palette, shape)
                            .padding(horizontal = u * 22, vertical = u * 10),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                stringResource(R.string.dualdeck_search_placeholder),
                                color = palette.muted,
                                fontSize = (u.value * 20).sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQuery,
                            singleLine = true,
                            textStyle = TextStyle(color = palette.text, fontSize = (u.value * 20).sp, fontWeight = FontWeight.ExtraBold),
                            cursorBrush = SolidColor(DualAccents.AccentLight),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { browse() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .onFocusChanged { DualScreenLibrary.searchTyping.value = it.isFocused }
                                .onPreviewKeyEvent { e ->
                                    val down = e.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                                    when (e.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            if (down && games.isNotEmpty()) browse()
                                            true
                                        }
                                        else -> false
                                    }
                                },
                        )
                    }
                    Spacer(Modifier.width(u * 16))
                    Text(
                        pluralStringCount(total),
                        color = DualAccents.AccentLight,
                        fontSize = (u.value * 20).sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                Spacer(Modifier.height(u * 12))
                DottedDivider()
                Spacer(Modifier.height(u * 12))

                // Results.
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    if (games.isEmpty()) {
                        Box(
                            Modifier.fillMaxSize().clip(RoundedCornerShape(u * 16)).background(palette.inset),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (query.isBlank()) {
                                    stringResource(R.string.dualdeck_search_empty, tabLabel)
                                } else {
                                    stringResource(R.string.dualdeck_search_no_match, query.trim())
                                },
                                color = palette.muted,
                                fontSize = (u.value * 18).sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else {
                        val focused = focusedIndex.coerceIn(0, games.size - 1)
                        val page = focused / PAGE
                        Column(verticalArrangement = Arrangement.spacedBy(u * 10)) {
                            games.drop(page * PAGE).take(PAGE).chunked(COLUMNS).forEachIndexed { r, row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(u * 10)) {
                                    row.forEachIndexed { c, game ->
                                        val index = page * PAGE + r * COLUMNS + c
                                        ResultTile(game, u, index == focused && !typing, blink, Modifier.weight(1f))
                                    }
                                    repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(u * 10))
                // The highlighted game and the buttons.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (typing) "" else games.getOrNull(focusedIndex)?.name.orEmpty(),
                        color = palette.text,
                        fontSize = (u.value * 17).sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(if (typing) R.string.dualdeck_search_keys_typing else R.string.dualdeck_search_keys_browse),
                        color = palette.muted,
                        fontSize = (u.value * 15).sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun pluralStringCount(count: Int): String =
    androidx.compose.ui.res.pluralStringResource(R.plurals.dualdeck_search_found, count, count)

@Composable
private fun ResultTile(game: LibraryItem, u: Dp, focused: Boolean, blink: Color, modifier: Modifier) {
    val palette = LocalDualPalette.current
    val shape = RoundedCornerShape(u * 12)
    Box(
        modifier
            .then(if (focused) Modifier.border(u * 3, blink, RoundedCornerShape(u * 15)) else Modifier)
            .padding(u * 3)
            .aspectRatio(460f / 215f)
            .clip(shape)
            .background(palette.tileMid)
            .border(u * 1.5f, palette.tileBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        BannerOrName(game, u * 200)
    }
}

private const val COLUMNS = 4
private const val PAGE = COLUMNS * 3
