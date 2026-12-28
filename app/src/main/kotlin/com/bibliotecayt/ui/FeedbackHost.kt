package com.bibliotecayt.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.bibliotecayt.data.Feedback
import kotlinx.coroutines.delay

/** Icono que aparece con un rebote y se desvanece (❤️ / cola). Liviano: un solo icono, solo mientras se ve. */
@Composable
fun BoxScope.FeedbackHost() {
    val pop by Feedback.current.collectAsState()
    var shown by remember { mutableStateOf(pop) }
    if (pop != null) shown = pop
    pop?.let { p -> LaunchedEffect(p.id) { delay(animMs(Feedback.SHOW_MS.toInt()).toLong().coerceAtLeast(250L)); Feedback.clear(p.id) } }

    AnimatedVisibility(
        visible = pop != null,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 190.dp),
        enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium), initialScale = 0.3f) + fadeIn(tween(120)),
        exit = fadeOut(tween(260)) + scaleOut(tween(260), targetScale = 1.25f)
    ) {
        val kind = shown?.kind ?: Feedback.Kind.HEART
        Icon(
            when (kind) { Feedback.Kind.HEART -> Icons.Default.Favorite; Feedback.Kind.QUEUE -> Icons.Default.QueueMusic; Feedback.Kind.NEXT -> Icons.Default.QueuePlayNext },
            null, Modifier.size(64.dp),
            tint = if (kind == Feedback.Kind.HEART) Color(0xFFE5484D) else MaterialTheme.colorScheme.primary
        )
    }
}
