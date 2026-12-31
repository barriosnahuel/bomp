/*
 * Copyright (c) 2016-2026 Nahuel Barrios. All rights reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 * See LICENSE in the project root for full license information.
 */
package com.github.barriosnahuel.vossosunboton.feature.addbutton

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.barriosnahuel.vossosunboton.AbstractRobolectricTest
import com.github.barriosnahuel.vossosunboton.R
import com.github.barriosnahuel.vossosunboton.commons.android.analytics.AnalyticsTrackerProvider
import com.github.barriosnahuel.vossosunboton.commons.android.analytics.CanonicalScreenName
import com.github.barriosnahuel.vossosunboton.commons.android.analytics.FakeAnalyticsTracker
import com.github.barriosnahuel.vossosunboton.model.Sound
import com.github.barriosnahuel.vossosunboton.model.SoundSource
import com.github.barriosnahuel.vossosunboton.ui.home.dismissSheetWithBack
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/**
 * Activity-level contract for [AddButtonActivity], now the share-sheet trampoline only (ADR 0024 D4):
 * an external `ACTION_SEND` carrying an audio [Uri] in `Intent.EXTRA_STREAM` opens a Create flow, and
 * anything without that stream is rejected with a toast + `finish()` instead of stranding the user on
 * an empty screen. A second share dispatched to the live instance via `onNewIntent` always wins — even
 * when it carries the very same audio — because each intent is a fresh user intent that must re-emit
 * `screen_view` (the `intentSequence` contract). Every internal creation/edit flow lives in Landing's
 * graph and is covered there.
 *
 * Uses [Robolectric.buildActivity] (not `ActivityScenario`) because the Activity mutates
 * `Activity.getIntent()` via `setIntent(...)` inside `onNewIntent`. `ActivityScenario` matches
 * lifecycle callbacks against the launching intent to track which Activity it controls, and
 * silently drops events once the live intent diverges — `scenario.close()` then waits forever
 * for a DESTROYED transition that no longer reaches it. The lower-level controller has no such
 * coupling and lets us drive the lifecycle deterministically.
 */
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM])
internal class AddButtonTrampolineTest : AbstractRobolectricTest() {
    // screen_view fires from the composition (see ReportScreen), so screen asserts must
    // flush the pending frame first: waitForIdle after every launch/newIntent.
    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private lateinit var fake: FakeAnalyticsTracker
    private lateinit var feature: FakeAddButtonFeature
    private var controller: ActivityController<AddButtonActivity>? = null

    @Before
    fun setUp() {
        fake = FakeAnalyticsTracker()
        AnalyticsTrackerProvider.setForTest(fake)
        feature = FakeAddButtonFeature()
        AddButtonFeatureProvider.setForTest(feature)
    }

    @After
    fun tearDown() {
        controller?.let { val _ = runCatching { it.pause().stop().destroy() } }
        controller = null
        AnalyticsTrackerProvider.setForTest(null)
        AddButtonFeatureProvider.setForTest(null)
    }

    @Test
    fun `an incoming share reaches RESUMED and logs add_sound tagged as a share`() {
        val activity = launch(shareIntent(SAMPLE_URI))

        assertThat(activity.lifecycle.currentState).isEqualTo(Lifecycle.State.RESUMED)
        val addScreen =
            fake.screens.lastOrNull { it.name == CanonicalScreenName.ADD_SOUND }
                ?: error("The share did not log ADD_SOUND. Recorded: ${fake.screens.map { it.name }}")
        assertThat(addScreen.extras["source"]).isEqualTo(AddSoundSource.SHARE)
    }

    @Test
    fun `a share arriving while a previous one is open re-emits screen_view for the new audio`() {
        // Two consecutive shares without finishing the first. Each share is a fresh user intent, so
        // analytics must record both and Activity.getIntent() must reflect the most recent URI —
        // otherwise a "stuck on the first share" bug could hide here.
        val activity = launch(shareIntent(SAMPLE_URI))
        assertThat(fake.screens.count { it.name == CanonicalScreenName.ADD_SOUND }).isEqualTo(1)

        controller!!.newIntent(shareIntent(OTHER_URI))
        composeTestRule.waitForIdle()

        assertThat(fake.screens.count { it.name == CanonicalScreenName.ADD_SOUND }).isEqualTo(2)
        assertThat(activity.intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
            .isEqualTo(OTHER_URI)
    }

    @Test
    fun `a share arriving with the same audio re-emits screen_view`() {
        // Re-sharing the exact same file is still a fresh user intent: the screen must re-emit
        // even though (mode, source) are structurally identical to the live composition's.
        launch(shareIntent(SAMPLE_URI))
        assertThat(fake.screens.count { it.name == CanonicalScreenName.ADD_SOUND }).isEqualTo(1)

        controller!!.newIntent(shareIntent(SAMPLE_URI))
        composeTestRule.waitForIdle()

        assertThat(fake.screens.count { it.name == CanonicalScreenName.ADD_SOUND }).isEqualTo(2)
    }

    @Test
    fun `coming back from another app counts the naming screen again`() {
        val _ = launch(shareIntent(SAMPLE_URI))

        leaveAndComeBack()

        assertThat(addSoundViews()).isEqualTo(2)
    }

    @Test
    fun `something that only pauses the naming screen does not count it again`() {
        val _ = launch(shareIntent(SAMPLE_URI))

        val _ = controller!!.pause()
        shadowOf(Looper.getMainLooper()).idle()
        val _ = controller!!.resume()
        composeTestRule.waitForIdle()

        assertThat(addSoundViews()).isEqualTo(1)
    }

    @Test
    fun `rotating does not count the naming screen again`() {
        val _ = launch(shareIntent(SAMPLE_URI))

        rotate()

        assertThat(addSoundViews()).isEqualTo(1)
    }

    @Test
    fun `rotating after a second share does not count it again, and a third share still counts`() {
        val _ = launch(shareIntent(SAMPLE_URI))
        val _ = controller!!.newIntent(shareIntent(OTHER_URI))
        composeTestRule.waitForIdle()
        assertThat(addSoundViews()).isEqualTo(2)

        rotate()
        assertThat(addSoundViews()).isEqualTo(2)

        val _ = controller!!.newIntent(shareIntent(OTHER_URI))
        composeTestRule.waitForIdle()
        assertThat(addSoundViews()).isEqualTo(3)
    }

    @Test
    fun `a share arriving while the naming screen is in the background counts once`() {
        // Android delivers the new intent after the start and before the resume: the user never sees the
        // audio it replaces.
        val _ = launch(shareIntent(SAMPLE_URI))

        val _ = controller!!.pause().stop()
        shadowOf(Looper.getMainLooper()).idle()
        val _ = controller!!.restart().start()
        val _ = controller!!.newIntent(shareIntent(OTHER_URI))
        val _ = controller!!.resume()
        composeTestRule.waitForIdle()

        assertThat(addSoundViews()).isEqualTo(2)
    }

    @Test
    fun `coming back with the new collection sheet open does not count naming until the sheet closes`() {
        val _ = launch(shareIntent(SAMPLE_URI))
        composeTestRule
            .onNodeWithText(context.getString(R.string.app_addbutton_collections_new_chip))
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        leaveAndComeBack()
        assertThat(addSoundViews()).isEqualTo(1)

        composeTestRule.dismissSheetWithBack()
        assertThat(addSoundViews()).isEqualTo(2)
    }

    @Test
    fun `an app killed in the background with the new collection sheet open does not count naming until the sheet closes`() {
        val _ = launch(shareIntent(SAMPLE_URI))
        composeTestRule
            .onNodeWithText(context.getString(R.string.app_addbutton_collections_new_chip))
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        val state = Bundle()
        val _ =
            controller!!
                .pause()
                .stop()
                .saveInstanceState(state)
                .destroy()
        controller = Robolectric.buildActivity(AddButtonActivity::class.java, shareIntent(SAMPLE_URI)).setup(state)
        composeTestRule.waitForIdle()
        assertThat(addSoundViews()).isEqualTo(1)

        composeTestRule.dismissSheetWithBack()
        assertThat(addSoundViews()).isEqualTo(2)
    }

    @Test
    fun `a share with no audio finishes the trampoline`() {
        // The trampoline's only input is the shared stream. Without it there is nothing to name, so it
        // toasts and gets out of the way rather than showing an empty naming form.
        val activity = launch(Intent(context, AddButtonActivity::class.java))

        assertThat(activity.isFinishing).isTrue()
        assertThat(fake.screens.map { it.name }).doesNotContain(CanonicalScreenName.ADD_SOUND)
    }

    @Test
    fun `a malformed onNewIntent finishes the trampoline even while a share is being named`() {
        // The most recent intent always wins, including a malformed one. Without this, a buggy
        // share-receiver caller could leave the user stuck on a stale naming screen with no way back
        // to the app they shared from. Toast + finish is consistent with onCreate.
        val activity = launch(shareIntent(SAMPLE_URI))

        controller!!.newIntent(Intent(context, AddButtonActivity::class.java))
        composeTestRule.waitForIdle()

        assertThat(activity.isFinishing).isTrue()
    }

    /**
     * Build, attach and resume an [AddButtonActivity] with [intent]. Stashed in `controller` so
     * `@After` can drive it to DESTROYED, releasing the Looper-shared resources between tests.
     */
    private fun launch(intent: Intent): AddButtonActivity {
        val newController = Robolectric.buildActivity(AddButtonActivity::class.java, intent)
        controller = newController
        val activity =
            newController
                .create()
                .start()
                .resume()
                // Attach the view hierarchy: without visible() the composition never gets a frame,
                // so the screen_view LaunchedEffect would not run.
                .visible()
                .get()
        composeTestRule.waitForIdle()
        return activity
    }

    private fun addSoundViews(): Int = fake.screens.count { it.name == CanonicalScreenName.ADD_SOUND }

    private fun leaveAndComeBack() {
        val _ = controller!!.pause().stop()
        shadowOf(Looper.getMainLooper()).idle()
        val _ = controller!!.restart().start().resume()
        composeTestRule.waitForIdle()
    }

    private fun rotate() {
        val _ = controller!!.recreate()
        composeTestRule.waitForIdle()
    }

    private fun shareIntent(uri: Uri): Intent =
        Intent(context, AddButtonActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, uri)
        }

    /**
     * Test double for [AddButtonFeature]. Same pattern as `AddButtonScreenAnalyticsTest` — returns
     * already-completed deferreds so the Compose tree does not race with the test.
     */
    private class FakeAddButtonFeature : AddButtonFeature {
        override fun saveNewButtonAsync(
            context: Context,
            name: String,
            uri: String,
            publicCollectionIds: Set<String>,
            privateCollectionIds: Set<String>,
            source: SoundSource,
        ): Deferred<Int> = CompletableDeferred(0)

        override fun renameButtonAsync(
            context: Context,
            sound: Sound,
            newName: String,
        ): Deferred<Unit> = CompletableDeferred(Unit)
    }

    private companion object {
        val SAMPLE_URI: Uri = Uri.parse("content://test/audio.mp3")
        val OTHER_URI: Uri = Uri.parse("content://test/other.mp3")
    }
}
