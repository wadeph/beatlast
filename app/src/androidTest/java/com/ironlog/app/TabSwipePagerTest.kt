package com.ironlog.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TabSwipePagerTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun swipingLeftAndRightSwitchesBetweenTrainProgressAndMe() {
        lateinit var pagerState: PagerState
        rule.setContent {
            pagerState = rememberPagerState(
                initialPage = Tab.TRAIN.ordinal,
                pageCount = { Tab.entries.size }
            )
            TabSwipePager(pagerState = pagerState, userScrollEnabled = true) { tab ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("page-${tab.name.lowercase()}")
                ) {
                    Text("Content ${tab.label}")
                }
            }
        }

        rule.onNodeWithText("Content Train").assertIsDisplayed()
        rule.runOnIdle { assertEquals(Tab.TRAIN.ordinal, pagerState.currentPage) }

        // Train -> Progress -> Me
        rule.onNodeWithTag("tab-pager").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(Tab.PROGRESS.ordinal, pagerState.currentPage) }
        rule.onNodeWithText("Content Progress").assertIsDisplayed()

        rule.onNodeWithTag("tab-pager").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(Tab.ME.ordinal, pagerState.currentPage) }
        rule.onNodeWithText("Content Me").assertIsDisplayed()

        // Me -> Progress -> Train
        rule.onNodeWithTag("tab-pager").performTouchInput { swipeRight() }
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(Tab.PROGRESS.ordinal, pagerState.currentPage) }
        rule.onNodeWithText("Content Progress").assertIsDisplayed()

        rule.onNodeWithTag("tab-pager").performTouchInput { swipeRight() }
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(Tab.TRAIN.ordinal, pagerState.currentPage) }
        rule.onNodeWithText("Content Train").assertIsDisplayed()
    }

    @Test
    fun swipingDoesNotSwitchTabsWhenUserScrollIsDisabled() {
        lateinit var pagerState: PagerState
        rule.setContent {
            pagerState = rememberPagerState(
                initialPage = Tab.PROGRESS.ordinal,
                pageCount = { Tab.entries.size }
            )
            TabSwipePager(pagerState = pagerState, userScrollEnabled = false) { tab ->
                Text("Content ${tab.label}")
            }
        }

        rule.onNodeWithText("Content Progress").assertIsDisplayed()
        rule.onNodeWithTag("tab-pager").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(Tab.PROGRESS.ordinal, pagerState.currentPage) }

        rule.onNodeWithTag("tab-pager").performTouchInput { swipeRight() }
        rule.waitForIdle()
        rule.runOnIdle { assertEquals(Tab.PROGRESS.ordinal, pagerState.currentPage) }
    }
}
