package com.arena.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.composed
import kotlinx.coroutines.launch

/** Jumps a list one screenful up or down. */
suspend fun LazyListState.page(down: Boolean) {
    val shown = layoutInfo.visibleItemsInfo.size.coerceAtLeast(2) - 1
    val target = (firstVisibleItemIndex + if (down) shown else -shown).coerceIn(0, (layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
    animateScrollToItem(target)
}

/**
 * Remote: CH+ / CH− (or Page up / down) on any item of the list jumps one screenful, keeping the focus on an item there.
 * Put it on the list itself (or a box around it).
 */
fun Modifier.pageKeys(state: LazyListState): Modifier = composed {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    // Whether the focus is still inside this list (updated right away as the focus moves).
    val inside = remember { booleanArrayOf(false) }
    onFocusChanged { inside[0] = it.hasFocus }.onPreviewKeyEvent { e ->
        val up = e.key == Key.ChannelUp || e.key == Key.PageUp
        val down = e.key == Key.ChannelDown || e.key == Key.PageDown
        if (!up && !down) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown) {
            val n = state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(2) - 1
            val dir = if (down) FocusDirection.Down else FocusDirection.Up
            for (i in 0 until n) {
                if (!focus.moveFocus(dir)) break
                // Went past the first / last item (onto the buttons above): step back and stop there.
                if (!inside[0]) { focus.moveFocus(if (down) FocusDirection.Up else FocusDirection.Down); break }
            }
        }
        true
    }
}

/**
 * Slim page-up / page-down bar for long lists. Remote: move onto it (it sits between the lists) and press ▲ / ▼ to jump a
 * screenful at a time; ◀ ▶ leave it. Touch: tap the arrows or drag the handle. Hidden when everything fits on screen.
 */
@Composable
fun PageScroller(state: LazyListState, modifier: Modifier = Modifier) {
    val total by remember { derivedStateOf { state.layoutInfo.totalItemsCount } }
    val shown by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.size } }
    if (total <= shown || total == 0) return
    val scope = rememberCoroutineScope()
    val frac by remember { derivedStateOf { if (total <= 1) 0f else state.firstVisibleItemIndex.toFloat() / (total - shown).coerceAtLeast(1) } }
    var trackH by remember { mutableIntStateOf(1) }
    var focused by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    Column(modifier.width(34.dp).fillMaxHeight().padding(vertical = 6.dp).clip(RoundedCornerShape(12.dp))
        .background(if (focused) Color(0x33FFFFFF) else Color.Transparent)
        .then(if (focused) Modifier.border(2.dp, Color.White, RoundedCornerShape(12.dp)) else Modifier)
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
            when (e.key) {
                Key.DirectionUp, Key.ChannelUp, Key.PageUp -> { scope.launch { state.page(false) }; true }
                Key.DirectionDown, Key.ChannelDown, Key.PageDown -> { scope.launch { state.page(true) }; true }
                else -> false
            }
        }
        .focusable(),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PageButton(Icons.Rounded.KeyboardArrowUp, "Page up", focused) { scope.launch { state.page(false) } }
        Box(Modifier.weight(1f).width(14.dp).onSizeChanged { trackH = it.height.coerceAtLeast(1) }
            .pointerInput(total, shown) {
                detectVerticalDragGestures { change, _ ->
                    val f = (change.position.y / trackH).coerceIn(0f, 1f)
                    scope.launch { state.scrollToItem((f * (total - 1)).toInt()) }
                }
            }, contentAlignment = Alignment.TopCenter) {
            Box(Modifier.width(4.dp).fillMaxHeight().clip(CircleShape).background(Color(0x22FFFFFF)))
            val thumb = 36.dp
            val y = with(density) { ((trackH - thumb.toPx()) * frac.coerceIn(0f, 1f)).toDp() }
            Box(Modifier.offset(y = y).width(8.dp).height(thumb).clip(CircleShape).background(if (focused) Color.White else Color(0x99FFFFFF)))
        }
        PageButton(Icons.Rounded.KeyboardArrowDown, "Page down", focused) { scope.launch { state.page(true) } }
    }
}

@Composable
private fun PageButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    // Touch only: the remote uses the whole bar (▲ / ▼ while it's selected).
    Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(if (active) Color.White else Color(0x1FFFFFFF))
        .focusProperties { canFocus = false }.clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (active) Color.Black else Color.White, modifier = Modifier.size(22.dp))
    }
}
