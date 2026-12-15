package app.gamenative.ui.component.topbar

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import app.gamenative.ui.component.RingIconButton

@Composable
fun BackButton(onClick: () -> Unit) {
    RingIconButton(
        onClick = onClick,
        content = {
            Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Navigate Back")
        },
    )
}

