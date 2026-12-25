/*
 * Copyright (c) 2016-2026 Nahuel Barrios. All rights reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 * See LICENSE in the project root for full license information.
 */
package com.github.barriosnahuel.vossosunboton.ui.home

import android.content.ComponentName
import android.content.Context
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.github.barriosnahuel.vossosunboton.AbstractRobolectricTest
import com.github.barriosnahuel.vossosunboton.R
import com.github.barriosnahuel.vossosunboton.model.Sound
import com.github.barriosnahuel.vossosunboton.testSound
import com.github.barriosnahuel.vossosunboton.ui.theme.AppTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

/** The Vault button at the bottom of [SearchOverlay] stays clear of the navigation bar and the keyboard. */
internal class SearchOverlayInsetsTest : AbstractRobolectricTest() {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val vaultButton
        get() =
            composeTestRule.onNode(
                hasText(composeTestRule.activity.getString(R.string.app_search_vault_cta)) and
                    SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick),
            )

    @Test
    fun `the Vault button sits above the navigation bar while the keyboard is closed`() {
        var unlocks = 0
        givenSearchOverlay(onUnlockVault = { unlocks++ })

        dispatchInsets(navigationBar = NAVIGATION_BAR_PX, keyboard = 0)

        assertThat(spaceBelowVaultButton()).isAtLeast(NAVIGATION_BAR_PX)
        vaultButton.performClick()
        assertThat(unlocks).isEqualTo(1)
    }

    @Test
    fun `the Vault button sits right above the keyboard while it is open`() {
        givenSearchOverlay()
        dispatchInsets(navigationBar = 0, keyboard = 0)
        val spaceWithoutInsets = spaceBelowVaultButton()

        // The keyboard's height already includes the navigation bar it covers, so the two must not add up.
        dispatchInsets(navigationBar = NAVIGATION_BAR_PX, keyboard = KEYBOARD_PX)

        assertThat(spaceBelowVaultButton()).isEqualTo(spaceWithoutInsets + KEYBOARD_PX)
    }

    @Test
    fun `the last result can be scrolled fully above the Vault button`() {
        val sounds = List(RESULTS) { testSound(name = "result $it", file = "/audio/$it.mp3") }
        givenSearchOverlay(query = "result", results = sounds)
        dispatchInsets(navigationBar = NAVIGATION_BAR_PX, keyboard = 0)

        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(RESULTS - 1)

        val list = composeTestRule.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot
        composeTestRule.onNodeWithText("result ${RESULTS - 1}").assertIsDisplayed()
        assertThat(list.bottom).isAtMost(vaultButton.fetchSemanticsNode().boundsInRoot.top)
    }

    @Suppress("DEPRECATION") // Deprecated from API 30, where it is no longer needed; older versions still rely on it.
    @Test
    fun `the home screen asks for adjustResize so the keyboard height reaches Compose before Android 11`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val landing = context.packageManager.getActivityInfo(ComponentName(context, LandingActivity::class.java), 0)

        assertThat(landing.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
            .isEqualTo(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    private fun givenSearchOverlay(
        query: String = "",
        results: List<Sound> = emptyList(),
        onUnlockVault: () -> Unit = {},
    ) {
        composeTestRule.runOnUiThread { composeTestRule.activity.enableEdgeToEdge() }
        composeTestRule.setContent {
            AppTheme {
                SearchOverlay(
                    query = query,
                    results = results,
                    isSearchPending = false,
                    playbackProgress = null,
                    pausedProgress = emptyMap(),
                    soundDurations = emptyMap(),
                    onQueryChange = {},
                    onClose = {},
                    onPlayClick = {},
                    onSeek = {},
                    onShareClick = {},
                    onPinClick = {},
                    onDelete = {},
                    showVaultUnlockCta = true,
                    onUnlockVault = onUnlockVault,
                )
            }
        }
    }

    private fun dispatchInsets(
        navigationBar: Int,
        keyboard: Int,
    ) {
        composeTestRule.runOnUiThread {
            val insets =
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navigationBar))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
                    .setVisible(WindowInsetsCompat.Type.ime(), keyboard > 0)
                    .build()
            ViewCompat.dispatchApplyWindowInsets(composeTestRule.activity.findViewById<View>(android.R.id.content), insets)
        }
        composeTestRule.waitForIdle()
    }

    private fun spaceBelowVaultButton(): Int {
        val screen = composeTestRule.onRoot().fetchSemanticsNode().boundsInRoot
        return (screen.bottom - vaultButton.fetchSemanticsNode().boundsInRoot.bottom).toInt()
    }

    private companion object {
        const val NAVIGATION_BAR_PX = 48
        const val KEYBOARD_PX = 200
        const val RESULTS = 20
    }
}
