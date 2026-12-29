package com.bibliotecayt.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Row

/**
 * «Seguir»: siempre el mismo botón, del mismo tamaño. Al seguir se RELLENA (el color se llena con una transición y rebota apenas)
 * y aparece una tilde; al dejar de seguir vuelve a ser solo contorno. Los colores y el rebote se omiten con animaciones apagadas.
 */
@Composable
fun FollowButton(following: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (following) scheme.primary else Color.Transparent, tween(animMs(220)), label = "followFill")
    val content by animateColorAsState(if (following) scheme.onPrimary else scheme.primary, tween(animMs(220)), label = "followText")
    val border by animateColorAsState(if (following) scheme.primary else scheme.outline, tween(animMs(220)), label = "followBorder")
    val scale = remember { Animatable(1f) }
    LaunchedEffect(following) {
        if (following && animMs(100) > 0) {
            scale.snapTo(0.92f)
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
    Button(
        onClick = onClick,
        modifier = modifier.height(32.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = content),
        border = BorderStroke(1.dp, border),
        elevation = null
    ) {
        Row(horizontalArrangement = Arrangement.Center) {
            AnimatedVisibility(following, enter = expandHorizontally(tween(animMs(180))), exit = shrinkHorizontally(tween(animMs(140)))) {
                Row { Icon(Icons.Default.Check, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)) }
            }
            Text(if (following) "Siguiendo" else "Seguir", style = MaterialTheme.typography.labelLarge)
        }
    }
}
