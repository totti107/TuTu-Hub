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
import com.arena.tv.ui.theme.focusOutline
import kotlinx.coroutines.launch

/** Jumps a list one screenful up or down. */
suspend fun LazyListState.page(down: Boolean) {
    val shown = layoutInfo.visibleItemsInfo.size.coerceAtLeast(2) - 1
    val target = (firstVisibleItemIndex + if (down) shown else -shown).coerceIn(0, (layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
    animateScrollToItem(target)
}

/**
 * Slim page-up / page-down control for long lists: ▲ and ▼ buttons for the remote (one screenful per press),
 * and a thumb you can drag on touch screens. Hidden when everything fits on screen.
 */
@Composable
fun PageScroller(state: LazyListState, modifier: Modifier = Modifier) {
    val total by remember { derivedStateOf { state.layoutInfo.totalItemsCount } }
    val shown by remember { derivedStateOf { state.layoutInfo.visibleItemsInfo.size } }
    if (total <= shown || total == 0) return
    val scope = rememberCoroutineScope()
    val frac by remember { derivedStateOf { if (total <= 1) 0f else state.firstVisibleItemIndex.toFloat() / (total - shown).coerceAtLeast(1) } }
    var trackH by remember { mutableIntStateOf(1) }
    val density = LocalDensity.current
    Column(modifier.width(34.dp).fillMaxHeight().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PageButton(Icons.Rounded.KeyboardArrowUp, "Page up") { scope.launch { state.page(false) } }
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
            Box(Modifier.offset(y = y).width(8.dp).height(thumb).clip(CircleShape).background(Color(0x99FFFFFF)))
        }
        PageButton(Icons.Rounded.KeyboardArrowDown, "Page down") { scope.launch { state.page(true) } }
    }
}

@Composable
private fun PageButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x1FFFFFFF)).focusOutline(RoundedCornerShape(10.dp))
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}
