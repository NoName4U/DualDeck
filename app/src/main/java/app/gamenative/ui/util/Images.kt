package app.gamenative.ui.util

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.gamenative.R
import app.gamenative.ui.theme.PluviaTheme
import com.skydoves.landscapist.ImageOptions
import com.skydoves.landscapist.coil.CoilImage
import com.skydoves.landscapist.coil.CoilImageState

@Composable
internal fun ListItemImage(
    modifier: Modifier = Modifier,
    imageModifier: Modifier = Modifier.clip(CircleShape),
    contentDescription: String? = null,
    size: Dp = 40.dp,
    contentScale: ContentScale = ContentScale.Fit,
    image: () -> Any?,
    onFailure: () -> Unit = {},
    onSuccess: (() -> Unit)? = null,
) {
    CoilImage(
        modifier = modifier
            .size(size)
            .then(imageModifier),
        imageModel = image,
        imageOptions = ImageOptions(
            contentScale = contentScale,
            contentDescription = contentDescription,
        ),
        onImageStateChanged = { state ->
            if (state is CoilImageState.Success) onSuccess?.invoke()
        },
        loading = {
            CircularProgressIndicator(modifier = Modifier.wrapContentSize(), color = PluviaTheme.progressColor)
        },
        failure = {
            onFailure()
            Icon(Icons.Filled.QuestionMark, null)
        },
        previewPlaceholder = painterResource(R.drawable.ic_logo_color),
    )
}

@Composable
internal fun SteamIconImage(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    size: Dp = 40.dp,
    image: () -> Any?,
) {
    CoilImage(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp)),
        imageModel = image,
        imageOptions = ImageOptions(
            contentScale = ContentScale.Crop,
            contentDescription = contentDescription,
        ),
        loading = {
            CircularProgressIndicator(color = PluviaTheme.progressColor)
        },
        failure = {
            Icon(Icons.Default.AccountCircle, null)
        },
        previewPlaceholder = painterResource(R.drawable.ic_logo_color),
    )
}

