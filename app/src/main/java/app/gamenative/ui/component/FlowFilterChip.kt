package app.gamenative.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun FlowFilterChip(
    modifier: Modifier = Modifier,
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable (() -> Unit),
    leadingIcon: @Composable (() -> Unit),
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(16.dp)
    val chipModifier = Modifier
        .padding(end = 8.dp)
        .then(modifier)
        .focusRing(interactionSource, shape, width = 2.dp)
    if (selected) {
        Button(
            modifier = chipModifier,
            onClick = onClick,
            shape = shape,
            interactionSource = interactionSource,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            contentPadding = PaddingValues(16.dp)
        ) {
            leadingIcon()
            Spacer(modifier = Modifier.width(8.dp))
            label()
        }
    } else {
        OutlinedButton(
            modifier = chipModifier,
            onClick = onClick,
            shape = shape,
            interactionSource = interactionSource,
            border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.primary
            ),
            contentPadding = PaddingValues(16.dp)
        ) {
            leadingIcon()
            Spacer(modifier = Modifier.width(8.dp))
            label()
        }
    }
}
