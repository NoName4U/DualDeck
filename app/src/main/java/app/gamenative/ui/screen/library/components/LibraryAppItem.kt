package app.gamenative.ui.screen.library.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import app.gamenative.R
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.filled.Folder
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import app.gamenative.data.GameSource
import app.gamenative.data.LibraryItem
import app.gamenative.ui.enums.PaneType
import app.gamenative.ui.icons.Amazon
import app.gamenative.ui.icons.Ea
import app.gamenative.ui.icons.Steam
import app.gamenative.ui.icons.Ubisoft
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon

/**
 * Library app item that displays a game in either list or grid view.
 *
 * This is the main entry point for displaying library items. It delegates to:
 * - [ListViewCard] for list view (PaneType.LIST)
 * - [GridViewCard] for grid views (PaneType.GRID_HERO, PaneType.GRID_CAPSULE)
 */
@Composable
internal fun AppItem(
    modifier: Modifier = Modifier,
    appInfo: LibraryItem,
    onClick: () -> Unit,
    paneType: PaneType = PaneType.LIST,
    onFocus: () -> Unit = {},
    isRefreshing: Boolean = false,
    imageRefreshCounter: Long = 0L,
    showFocusGlow: Boolean = true,
    enableFocusScale: Boolean = true,
    showTitle: Boolean = true,
    skewTilt: Boolean = false,
    fillSize: Boolean = false,
    poseModifier: Modifier? = null,
    coverAspect: Float? = null,
    coverIndex: Int? = null,
    themedCover: Boolean = true,
    focusedOverride: Boolean? = null,
) {
    val context = LocalContext.current
    var hideText by remember { mutableStateOf(true) }
    var alpha by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(paneType) {
        hideText = true
        alpha = 1f
    }

    LaunchedEffect(imageRefreshCounter) {
        if (paneType != PaneType.LIST) {
            hideText = true
            alpha = 1f
        }
    }

    var isFocused by remember { mutableStateOf(false) }

    // More subtle scale for list view, slightly larger for grid views
    val targetScale = when {
        !enableFocusScale || !isFocused -> 1f
        paneType == PaneType.LIST -> 1.015f
        else -> 1.03f
    }

    val scale by if (enableFocusScale) {
        animateFloatAsState(
            targetValue = targetScale,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
            label = "focusScale",
        )
    } else {
        rememberUpdatedState(1f)
    }

    when (paneType) {
        PaneType.LIST -> ListViewCard(
            modifier = modifier,
            appInfo = appInfo,
            onClick = onClick,
            onFocus = onFocus,
            isFocused = isFocused,
            onFocusChanged = { isFocused = it },
            isRefreshing = isRefreshing,
            context = context,
        )

        else -> GridViewCard(
            modifier = modifier,
            appInfo = appInfo,
            onClick = onClick,
            onFocus = onFocus,
            isFocused = isFocused,
            onFocusChanged = { isFocused = it },
            scale = scale,
            paneType = paneType,
            imageRefreshCounter = imageRefreshCounter,
            hideText = hideText,
            imageAlpha = alpha,
            onImageLoadFailed = {
                hideText = false
                alpha = 0.1f
            },
            onImageLoaded = {
                hideText = true
                alpha = 1f
            },
            showFocusGlow = showFocusGlow,
            context = context,
            showTitle = showTitle,
            skewTilt = skewTilt,
            fillSize = fillSize,
            poseModifier = poseModifier,
            coverAspect = coverAspect,
            coverIndex = coverIndex,
            themedCover = themedCover,
            focusedOverride = focusedOverride,
        )
    }
}

@Composable
fun GameSourceIcon(
    gameSource: GameSource,
    modifier: Modifier = Modifier,
    iconSize: Int = 12,
    alignmentBoxSize: Int = 20,
) {
    Box(
        modifier = modifier.size(alignmentBoxSize.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        val (painter, description) = when (gameSource) {
            GameSource.STEAM -> rememberVectorPainter(Icons.Filled.Steam) to "Steam"
            GameSource.CUSTOM_GAME -> rememberVectorPainter(Icons.Filled.Folder) to "Custom Game"
            GameSource.GOG -> painterResource(R.drawable.ic_gog) to "Gog"
            GameSource.EPIC -> painterResource(R.drawable.ic_epic) to "Epic"
            GameSource.AMAZON -> rememberVectorPainter(Icons.Filled.Amazon) to "Amazon"
            GameSource.EA -> rememberVectorPainter(Icons.Filled.Ea) to "EA"
            GameSource.UBISOFT -> rememberVectorPainter(Icons.Filled.Ubisoft) to "Ubisoft"
        }
        Icon(painter = painter, contentDescription = description, modifier = Modifier.size(iconSize.dp).alpha(0.7f))
    }
}
