package app.gamenative.dualscreen

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The top of a game's page on two screens, 3DS-style: the game's screenshots and videos in a
 * floating glossy card on the left, and its name and actions on the right, over the stripes.
 */
@Composable
fun DualGameHero(
    title: String,
    subtitle: String,
    pageLabel: String?,
    onFullscreen: (() -> Unit)?,
    media: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalDualPalette.current
    val float by rememberInfiniteTransition(label = "heroFloat").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "heroFloatValue",
    )
    val shape = RoundedCornerShape(22.dp)
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 24.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Box(Modifier.weight(0.54f), contentAlignment = Alignment.TopCenter) {
                // Floor glow under the floating card.
                Box(
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = 1f - 0.3f * float }
                        .drawBehind {
                            val y = size.height + 6.dp.toPx()
                            drawOval(
                                Brush.radialGradient(
                                    listOf(DualAccents.Accent.copy(alpha = 0.28f), Color.Transparent),
                                    center = Offset(size.width / 2, y),
                                    radius = size.width * 0.45f,
                                ),
                                topLeft = Offset(size.width * 0.05f, y - 14.dp.toPx()),
                                size = androidx.compose.ui.geometry.Size(size.width * 0.9f, 28.dp.toPx()),
                            )
                        },
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .graphicsLayer { translationY = -5.dp.toPx() * float }
                        .shadow(18.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                        .clip(shape)
                        .background(palette.tileMid)
                        .border(1.5.dp, Color.White.copy(alpha = if (palette.isDark) 0.14f else 0.6f), shape),
                ) {
                    media()
                    Box(Modifier.fillMaxSize().gloss(0.7f))
                    Row(
                        Modifier.align(Alignment.TopEnd).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (pageLabel != null) {
                            Box(
                                Modifier
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(pageLabel, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        if (onFullscreen != null) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .clickable(onClick = onFullscreen),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Filled.Fullscreen, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
            Column(Modifier.weight(0.46f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    title,
                    color = palette.text,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(subtitle, color = palette.muted, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Spacer(Modifier.height(14.dp))
                actions()
            }
        }
        DottedDivider(Modifier.padding(horizontal = 28.dp))
    }
}

/** The page's background on two screens: the 3DS stripes. */
@Composable
fun Modifier.dualPageBackground(): Modifier = dualStripes(LocalDualPalette.current)

/** The 3DS gloss, for callers outside this package. */
fun glossModifier(): Modifier = Modifier.gloss(0.7f)

/** A glossy 3DS-style icon button; [focused] gives it the blinking violet ring. */
@Composable
fun DualIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, contentDescription: String?, focused: Boolean, modifier: Modifier = Modifier) {
    val palette = LocalDualPalette.current
    val ring = rememberBlink()
    Box(
        modifier
            .size(60.dp)
            .then(if (focused) Modifier.border(3.dp, ring, RoundedCornerShape(19.dp)) else Modifier)
            .padding(4.dp)
            .chiclet(palette, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = palette.icon, modifier = Modifier.size(24.dp))
    }
}
