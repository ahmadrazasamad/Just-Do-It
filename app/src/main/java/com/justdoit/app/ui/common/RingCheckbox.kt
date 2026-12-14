package com.justdoit.app.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.justdoit.app.ui.logo.LogoPaths
import com.justdoit.app.ui.logo.LogoShapes
import com.justdoit.app.ui.theme.JustDoItTheme

/**
 * The task checkbox, echoing the logo: an empty circle, which turns into the logo's ring and
 * check mark when ticked. 48dp touch target, 26dp drawing. With [onCheckedChange] null it's
 * only a picture, for a row that is itself the checkbox (the row then carries the label).
 */
@Composable
fun RingCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val progress by animateFloatAsState(if (checked) 1f else 0f, tween(220), label = "check")
    val outline = MaterialTheme.colorScheme.outline
    val colors = JustDoItTheme.brandColors
    Box(
        modifier
            .size(48.dp)
            .then(
                if (onCheckedChange == null) {
                    Modifier
                } else {
                    Modifier
                        .toggleable(
                            value = checked,
                            onValueChange = onCheckedChange,
                            role = Role.Checkbox,
                            interactionSource = null,
                            indication = ripple(bounded = false, radius = 22.dp),
                        )
                        .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(26.dp)) {
            val radius = size.minDimension / 2f
            // Empty circle, fading out as the logo comes in.
            if (progress < 1f) {
                drawCircle(
                    color = outline.copy(alpha = 1f - progress),
                    radius = radius - 1.dp.toPx(),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
            if (progress > 0f) {
                val grow = 0.7f + 0.3f * progress
                withTransform({ scale(grow, grow, pivot = center) }) {
                    scale(size.width / LogoPaths.ICON_SIZE, pivot = Offset.Zero) {
                        drawPath(LogoShapes.ring, colors.logoRing, alpha = progress)
                        drawPath(LogoShapes.mark, colors.logoMark, alpha = progress)
                    }
                }
            }
        }
    }
}
