package com.arena.tv.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** CH+ / CH− page through a list and never carry the focus out of it (onto the buttons above). */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.test.ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PageKeysTest {
    @get:Rule val rule = createComposeRule()

    private fun setUp() = rule.setContent {
        Column {
            Box(Modifier.size(40.dp).testTag("refresh").focusable())
            val state = rememberLazyListState()
            val pager = rememberListPager(state)
            LazyColumn(Modifier.height(300.dp).pageKeys(pager), state = state) {
                // A search box at the top of the list (not a page target), like the category list.
                item(key = "search") { Box(Modifier.fillMaxWidth().height(50.dp).testTag("search").focusable()) }
                items(40, key = { it }) { i -> Box(Modifier.fillMaxWidth().height(50.dp).pagerItem(pager, i).testTag("item$i").focusable()) }
            }
        }
    }

    private fun press(key: Key) { rule.onRoot().performKeyInput { pressKey(key) }; rule.waitForIdle() }

    @Test fun pageUpNearTheTopStopsOnTheFirstItem() {
        setUp()
        rule.onNodeWithTag("item2").requestFocus()
        press(Key.ChannelUp)
        rule.onNodeWithTag("item0").assertIsFocused()
        press(Key.ChannelUp) // again at the top: stays
        rule.onNodeWithTag("item0").assertIsFocused()
    }

    @Test fun pageDownMovesAScreenfulAndBackUp() {
        setUp()
        rule.onNodeWithTag("item0").requestFocus()
        press(Key.ChannelDown)
        rule.onNodeWithTag("item5").assertIsFocused() // 6 rows fit: one page = 5 steps
        press(Key.ChannelUp)
        press(Key.ChannelUp)
        rule.onNodeWithTag("item0").assertIsFocused()
    }

    @Test fun pageDownAtTheEndStopsOnTheLastItem() {
        setUp()
        rule.onNodeWithTag("item0").requestFocus()
        val seen = mutableListOf<String>()
        repeat(12) {
            press(Key.ChannelDown)
            seen += rule.onAllNodes(androidx.compose.ui.test.isFocused()).fetchSemanticsNodes()
                .mapNotNull { n -> n.config.find { e -> e.key == androidx.compose.ui.semantics.SemanticsProperties.TestTag }?.value?.toString() }.joinToString()
        }
        println("PAGES: $seen")
        rule.onNodeWithTag("item39").assertIsFocused()
    }
}
