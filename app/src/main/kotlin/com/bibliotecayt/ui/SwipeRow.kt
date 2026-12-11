package com.bibliotecayt.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bibliotecayt.App
import com.bibliotecayt.data.Playlists
import com.bibliotecayt.data.Radios
import com.bibliotecayt.data.Remote
import com.bibliotecayt.data.Saver
import com.bibliotecayt.data.Store
import com.bibliotecayt.data.SwipeAct
import com.bibliotecayt.data.SwipeCtx
import com.bibliotecayt.data.swipeActionFor
import com.bibliotecayt.data.toast
import com.bibliotecayt.player.PlayerController
import kotlinx.coroutines.launch

/** Qué sabe la fila sobre sí misma para que las acciones de deslizar puedan hacer lo suyo. */
class SwipeTarget(
    val remote: Remote,
    val downloaded: Boolean,
    val inList: Boolean = false,
    val onRemoveFromList: (() -> Unit)? = null,
    val onSelect: (() -> Unit)? = null,
    val onAddToPlaylist: () -> Unit
) {
    val ctx get() = SwipeCtx(inList = inList, canSelect = onSelect != null, downloaded = downloaded, hasVideoId = remote.id.length == 11)
}

private fun swipeIcon(id: String) = when (id) {
    "next" -> Icons.Default.QueuePlayNext
    "queue" -> Icons.Default.QueueMusic
    "playlist" -> Icons.Default.PlaylistAdd
    "like" -> Icons.Default.Favorite
    "download" -> Icons.Default.Download
    "removeFromList" -> Icons.Default.RemoveCircleOutline
    "radio" -> Icons.Default.Radio
    "select" -> Icons.Default.Checklist
    "share" -> Icons.Default.Share
    "dislike" -> Icons.Default.ThumbDown
    else -> Icons.Default.Close
}

/** Hace lo que corresponde a la acción elegida. */
fun runSwipeAction(id: String, t: SwipeTarget, ctx: Context) {
    val r = t.remote
    when (id) {
        "next" -> { PlayerController.playNextRemote(r); toast("Se reproduce a continuación") }
        "queue" -> { PlayerController.enqueue(r); toast("Agregada a la cola") }
        "playlist" -> t.onAddToPlaylist()
        "like" -> {
            val was = r.id in Store.likedIds.value
            App.scope.launch { Playlists.toggleLike(r) }
            toast(if (was) "Quitada de Favoritas" else "Agregada a Favoritas")
        }
        "download" -> Saver.save(r)
        "removeFromList" -> t.onRemoveFromList?.invoke()
        "radio" -> Radios.startSong(r.id, r.title, r.artist)
        "select" -> t.onSelect?.invoke()
        "share" -> shareText(ctx, r.url)
        "dislike" -> dislikeSong(r.id, r.title)
    }
}

/**
 * Envuelve una fila para que deslizarla haga la acción elegida en Ajustes (cada lado la suya, o ninguna).
 * Si la acción elegida no sirve en esa fila (por ejemplo "Quitar de esta lista" fuera de una lista), ese lado no se desliza.
 * La fila vuelve sola a su lugar: la acción se hace, pero la canción sigue ahí (salvo que la acción sea quitarla).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeActionRow(target: SwipeTarget, enabled: Boolean = true, content: @Composable () -> Unit) {
    val st = App.settings
    val right = if (st.swipeEnabled && enabled) swipeActionFor(st.swipeRight, target.ctx) else SwipeAct.NONE
    val left = if (st.swipeEnabled && enabled) swipeActionFor(st.swipeLeft, target.ctx) else SwipeAct.NONE
    if (right == SwipeAct.NONE && left == SwipeAct.NONE) { content(); return }

    val ctx = LocalContext.current
    val t by rememberUpdatedState(target)
    val rightNow by rememberUpdatedState(right)
    val leftNow by rememberUpdatedState(left)
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        val act = when (value) { SwipeToDismissBoxValue.StartToEnd -> rightNow; SwipeToDismissBoxValue.EndToStart -> leftNow; else -> SwipeAct.NONE }
        if (act != SwipeAct.NONE) { Haptics.fire("swipe", "click"); runSwipeAction(act, t, ctx) }
        false                                   // la fila vuelve a su lugar
    })
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = right != SwipeAct.NONE,
        enableDismissFromEndToStart = left != SwipeAct.NONE,
        backgroundContent = {
            val dir = state.dismissDirection
            val act = when (dir) { SwipeToDismissBoxValue.StartToEnd -> right; SwipeToDismissBoxValue.EndToStart -> left; else -> SwipeAct.NONE }
            if (act != SwipeAct.NONE) Row(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (dir == SwipeToDismissBoxValue.StartToEnd) Arrangement.Start else Arrangement.End
            ) {
                if (dir == SwipeToDismissBoxValue.StartToEnd) {
                    Icon(swipeIcon(act), null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(v(SwipeAct.label(act)), Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
                } else {
                    Text(v(SwipeAct.label(act)), Modifier.padding(end = 12.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelLarge)
                    Icon(swipeIcon(act), null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    ) { content() }
}
