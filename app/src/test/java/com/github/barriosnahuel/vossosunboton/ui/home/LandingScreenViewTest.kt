/*
 * Copyright (c) 2016-2026 Nahuel Barrios. All rights reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 * See LICENSE in the project root for full license information.
 */
package com.github.barriosnahuel.vossosunboton.ui.home

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.github.barriosnahuel.vossosunboton.AbstractRobolectricTest
import com.github.barriosnahuel.vossosunboton.R
import com.github.barriosnahuel.vossosunboton.commons.android.analytics.AnalyticsSource
import com.github.barriosnahuel.vossosunboton.commons.android.analytics.AnalyticsTrackerProvider
import com.github.barriosnahuel.vossosunboton.commons.android.analytics.CanonicalScreenName
import com.github.barriosnahuel.vossosunboton.commons.android.analytics.FakeAnalyticsTracker
import com.github.barriosnahuel.vossosunboton.declareAudioFileBrowser
import com.github.barriosnahuel.vossosunboton.feature.addbutton.AddSoundSource
import com.github.barriosnahuel.vossosunboton.feature.playback.PlaybackState
import com.github.barriosnahuel.vossosunboton.feature.playback.PlayerController
import com.github.barriosnahuel.vossosunboton.feature.playback.PlayerControllerFactory
import com.github.barriosnahuel.vossosunboton.feature.recorder.RecorderDraft
import com.github.barriosnahuel.vossosunboton.feature.recorder.RecorderDraftStoreProvider
import com.github.barriosnahuel.vossosunboton.feature.vault.security.VaultSessionState
import com.github.barriosnahuel.vossosunboton.model.CollectionAccess
import com.github.barriosnahuel.vossosunboton.model.data.local.defaultaudios.PackagedAudios
import com.github.barriosnahuel.vossosunboton.model.data.manager.CollectionsRepository
import com.github.barriosnahuel.vossosunboton.model.data.manager.SoundsRepository
import com.github.barriosnahuel.vossosunboton.testSound
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.io.File

/**
 * What counts as one `screen_view` on Landing, one test per transition: each time the user sees the screen
 * counts, coming back from another app included; a recreate or a mere pause is the same visit. Driven through
 * the real [LandingActivity] with an [ActivityController], because the order Android uses (result or new intent
 * after the start, before the resume) is part of what is under test.
 */
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM])
internal class LandingScreenViewTest : AbstractRobolectricTest() {
    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val fake = FakeAnalyticsTracker()
    private val playbackStateFlow = MutableStateFlow<PlaybackState?>(null)
    private lateinit var originalController: PlayerController
    private lateinit var landing: ActivityController<LandingActivity>

    private val viewModel get() = ViewModelProvider(landing.get())[SoundsViewModel::class.java]

    @Before
    fun setUp() {
        AnalyticsTrackerProvider.setForTest(fake)
        originalController = PlayerControllerFactory.instance
        PlayerControllerFactory.instance =
            mockk(relaxed = true) {
                every { playbackState } returns playbackStateFlow
            }
        // The guide's looping demo would otherwise keep the Compose clock busy past waitForIdle.
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        declareAudioFileBrowser()
        runBlocking {
            SoundsRepository(context).clearForTest()
            CollectionsRepository(context).clearForTest()
            SoundsRepository(context).save(testSound(SOUND_NAME, file = "$SOUND_NAME.mp3"))
        }
    }

    @After
    fun tearDown() {
        landing.pause().stop().destroy()
        VaultSessionState.clearForTest()
        RecorderDraftStoreProvider.setForTest(null)
        PlayerControllerFactory.instance = originalController
        AnalyticsTrackerProvider.setForTest(null)
        runBlocking {
            SoundsRepository(context).clearForTest()
            CollectionsRepository(context).clearForTest()
        }
        unmockkAll()
    }

    @Test
    fun `opening the app counts the tab once`() {
        openLanding()

        assertThat(screens()).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `a screen that has not resumed yet is not counted`() {
        landing =
            Robolectric
                .buildActivity(LandingActivity::class.java)
                .create()
                .start()
                .visible()
        composeTestRule.waitForIdle()
        assertThat(screens()).isEmpty()

        val _ = landing.resume()
        composeTestRule.waitForIdle()

        assertThat(screens()).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `coming back from another app counts the visible tab again`() {
        openLanding()

        assertThat(screensDuring { leaveAndComeBack() }).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `leaving the app renews its intent, or Firebase drops the view of the same screen on return`() {
        // The fake tracker cannot show the drop: it happens inside Firebase, which compares Intent instances.
        openLanding()
        val before = landing.get().intent

        leaveAndComeBack()

        assertThat(landing.get().intent).isNotSameInstanceAs(before)
        assertThat(landing.get().intent.filterEquals(before)).isTrue()
    }

    @Test
    fun `something that only pauses the app does not count the tab again`() {
        openLanding()

        val counted =
            screensDuring {
                val _ = landing.pause()
                shadowOf(Looper.getMainLooper()).idle()
                val _ = landing.resume()
            }

        assertThat(counted).isEmpty()
    }

    @Test
    fun `a recreate does not count the tab again`() {
        openLanding()

        assertThat(screensDuring { recreate() }).isEmpty()
    }

    @Test
    fun `coming back after a recreate counts the tab again`() {
        openLanding()
        recreate()

        assertThat(screensDuring { leaveAndComeBack() }).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `coming back with search open counts search only`() {
        openLanding()
        viewModel.showSearch()
        composeTestRule.waitForIdle()

        assertThat(screensDuring { leaveAndComeBack() }).containsExactly(CanonicalScreenName.SEARCH_SOUND)
    }

    @Test
    fun `coming back with About open counts About only`() {
        openLanding()
        tapDescription(R.string.app_overflow_menu)
        tapText(R.string.app_about)

        assertThat(screensDuring { leaveAndComeBack() }).containsExactly(CanonicalScreenName.ABOUT)
    }

    @Test
    fun `the recorder counts on open, on return and never after a recreate`() {
        openLanding()

        assertThat(screensDuring { openRecorder() }).containsExactly(CanonicalScreenName.RECORD_SOUND)
        assertThat(screensDuring { leaveAndComeBack() }).containsExactly(CanonicalScreenName.RECORD_SOUND)
        assertThat(screensDuring { recreate() }).isEmpty()
    }

    @Test
    fun `closing the recorder counts the tab the user sees again`() {
        openLanding()
        openRecorder()

        assertThat(screensDuring { pressBack() }).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `naming an existing audio counts on open, on return and never after a recreate`() {
        openLanding()

        assertThat(screensDuring { openEdit() }).containsExactly(CanonicalScreenName.EDIT_SOUND)
        assertThat(screensDuring { leaveAndComeBack() }).containsExactly(CanonicalScreenName.EDIT_SOUND)
        assertThat(screensDuring { recreate() }).isEmpty()
    }

    @Test
    fun `immersive listen counts on open, on return and never after a recreate`() {
        openLanding()
        openVaultWithTheAudio()

        assertThat(screensDuring { tapDescription(R.string.app_play) }).containsExactly(CanonicalScreenName.VAULT_LISTEN)
        assertThat(screensDuring { leaveAndComeBack() }).containsExactly(CanonicalScreenName.VAULT_LISTEN)
        assertThat(screensDuring { recreate() }).isEmpty()
        assertThat(screensDuring { pressBack() }).containsExactly(CanonicalScreenName.VAULT)
    }

    @Test
    fun `coming back with the Hub open does not count the tab under it until the Hub closes`() {
        openLanding()
        tapDescription(R.string.app_hub_fab_description)

        assertThat(screensDuring { leaveAndComeBack() }).isEmpty()
        assertThat(screensDuring { closeHub() }).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `opening and closing the Hub is the same visit to the tab`() {
        openLanding()

        val counted =
            screensDuring {
                tapDescription(R.string.app_hub_fab_description)
                closeHub()
            }

        assertThat(counted).isEmpty()
    }

    @Test
    fun `coming back with the new collection sheet open counts the sheet, not the tab under it`() {
        openLanding()
        viewModel.requestCreateCollection(CollectionAccess.PUBLIC, AnalyticsSource.MANAGE)
        composeTestRule.waitForIdle()

        assertThat(screensDuring { leaveAndComeBack() }).containsExactly(CanonicalScreenName.COLLECTION_CREATE)
        assertThat(screensDuring { recreate() }).isEmpty()
        assertThat(screensDuring { viewModel.dismissCollectionSheet() }).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `coming back with the add to collection sheet open does not count the tab under it`() {
        openLanding()
        viewModel.requestAssignCollections(
            viewModel.library.value
                .first { it.name == SOUND_NAME }
                .id,
        )
        composeTestRule.waitForIdle()

        assertThat(screensDuring { leaveAndComeBack() }).isEmpty()
        assertThat(screensDuring { viewModel.dismissAssignCollections() }).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `picking an audio in the file browser counts naming and not the guide again`() {
        openLanding()
        openGuide()

        val counted = screensDuring { answerTheFileBrowser(Uri.parse("content://test/picked.mp3")) }

        assertThat(counted).containsExactly(CanonicalScreenName.ADD_SOUND)
        assertThat(fake.screens.last().extras["source"]).isEqualTo(AddSoundSource.IMPORT)
    }

    @Test
    fun `leaving the file browser without an audio counts the guide again`() {
        openLanding()
        openGuide()

        assertThat(screensDuring { answerTheFileBrowser(null) }).containsExactly(CanonicalScreenName.BRING_GUIDE)
    }

    @Test
    fun `a link that brings the user back counts the tab it opens, not the screen it replaces`() {
        openLanding()
        openRecorder()

        val counted =
            screensDuring {
                leave()
                val _ = landing.restart().start()
                val _ = landing.newIntent(Intent(Intent.ACTION_VIEW, Uri.parse("push-me://open/home")))
                val _ = landing.resume()
            }

        assertThat(counted).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `opening the app from a link counts only the tab it opens`() {
        // Bundled audios exist only in signed builds, and without them the link falls back to My Bomps.
        mockkStatic(PackagedAudios::class)
        every { PackagedAudios.get(any()) } returns listOf(testSound("Bundled"))
        val link = Intent(context, LandingActivity::class.java).setData(Uri.parse("push-me://open/explore"))

        openLanding(link)

        assertThat(screens()).containsExactly(CanonicalScreenName.EXPLORE_SOUNDS)
    }

    @Test
    fun `going from the Hub to the recorder does not count the tab in between`() {
        openLanding()
        tapDescription(R.string.app_hub_fab_description)
        leaveAndComeBack()
        composeTestRule.waitForIdle()

        assertThat(screensDuring { tapText(R.string.app_hub_record) }).containsExactly(CanonicalScreenName.RECORD_SOUND)
    }

    @Test
    fun `the question about a pending take does not count the tab behind it`() {
        RecorderDraftStoreProvider.setForTest(
            mockk(relaxed = true) {
                every { draft } returns flowOf(null)
                coEvery { current() } returns RecorderDraft(File("take.m4a"), durationMs = 1_000)
            },
        )
        openLanding()
        tapDescription(R.string.app_hub_fab_description)
        leaveAndComeBack()
        composeTestRule.waitForIdle()

        assertThat(screensDuring { tapText(R.string.app_hub_record) }).isEmpty()
        assertThat(screensDuring { tapText(R.string.app_recorder_draft_guard_record_new) })
            .containsExactly(CanonicalScreenName.RECORD_SOUND)
    }

    @Test
    fun `coming back with the license sheet open does not count About until the sheet closes`() {
        openLanding()
        tapDescription(R.string.app_overflow_menu)
        tapText(R.string.app_about)
        composeTestRule.onNodeWithText(context.getString(R.string.app_about_license)).performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertThat(screensDuring { leaveAndComeBack() }).isEmpty()
        assertThat(screensDuring { composeTestRule.dismissSheetWithBack() }).containsExactly(CanonicalScreenName.ABOUT)
    }

    @Test
    fun `an app killed in the background with the license sheet open does not count About until the sheet closes`() {
        openLanding()
        tapDescription(R.string.app_overflow_menu)
        tapText(R.string.app_about)
        composeTestRule.onNodeWithText(context.getString(R.string.app_about_license)).performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertThat(screensDuring { comeBackAfterProcessDeath() }).isEmpty()
        assertThat(screensDuring { composeTestRule.dismissSheetWithBack() }).containsExactly(CanonicalScreenName.ABOUT)
    }

    @Test
    fun `an app killed while editing an audio that is gone does not count the edit screen`() {
        openLanding()
        openEdit()

        val counted =
            screensDuring {
                comeBackAfterProcessDeath { SoundsRepository(context).clearForTest() }
                composeTestRule.waitUntil(INITIAL_LOAD_TIMEOUT_MS) { viewModel.isInitialLoadComplete.value }
            }

        assertThat(counted).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `an app killed with a sheet over an audio that is gone keeps counting the other screens`() {
        openLanding()
        openEdit()
        openNewCollectionSheet()

        val counted =
            screensDuring {
                comeBackAfterProcessDeath { SoundsRepository(context).clearForTest() }
                composeTestRule.waitUntil(INITIAL_LOAD_TIMEOUT_MS) { viewModel.isInitialLoadComplete.value }
                composeTestRule.waitForIdle()
                composeTestRule.selectTab(AppTab.VAULT)
            }

        assertThat(counted).containsExactly(CanonicalScreenName.MY_SOUNDS, CanonicalScreenName.VAULT).inOrder()
    }

    @Test
    fun `an app killed with a sheet open counts the tab when a link replaces that screen`() {
        openLanding()
        openEdit()
        openNewCollectionSheet()

        val counted =
            screensDuring {
                val state = Bundle()
                val _ =
                    landing
                        .pause()
                        .stop()
                        .saveInstanceState(state)
                        .destroy()
                landing = Robolectric.buildActivity(LandingActivity::class.java).create(state)
                val _ = landing.newIntent(Intent(Intent.ACTION_VIEW, Uri.parse("push-me://open/home")))
                val _ =
                    landing
                        .start()
                        .postCreate(null)
                        .resume()
                        .visible()
            }

        assertThat(counted).containsExactly(CanonicalScreenName.MY_SOUNDS)
    }

    @Test
    fun `an app killed while editing an audio counts the edit screen on return`() {
        openLanding()
        openEdit()

        val counted =
            screensDuring {
                comeBackAfterProcessDeath()
                composeTestRule.waitUntil(INITIAL_LOAD_TIMEOUT_MS) { viewModel.isInitialLoadComplete.value }
            }

        assertThat(counted).containsExactly(CanonicalScreenName.EDIT_SOUND)
    }

    private fun openLanding(intent: Intent? = null) {
        landing = Robolectric.buildActivity(LandingActivity::class.java, intent).setup()
        composeTestRule.waitUntil(INITIAL_LOAD_TIMEOUT_MS) {
            viewModel.isInitialLoadComplete.value && viewModel.library.value.any { it.name == SOUND_NAME }
        }
        composeTestRule.waitForIdle()
    }

    private fun leave() {
        val _ = landing.pause().stop()
        // Not waitForIdle: with no resumed window it waits out a 2 s timeout, and nothing composes meanwhile.
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun leaveAndComeBack() {
        leave()
        val _ = landing.restart().start().resume()
    }

    /** A new process gets the saved state and nothing else: every ViewModel starts over. */
    private fun comeBackAfterProcessDeath(meanwhile: suspend () -> Unit = {}) {
        val state = Bundle()
        val _ =
            landing
                .pause()
                .stop()
                .saveInstanceState(state)
                .destroy()
        runBlocking { meanwhile() }
        landing = Robolectric.buildActivity(LandingActivity::class.java).setup(state)
        composeTestRule.waitForIdle()
    }

    private fun recreate() {
        val _ = landing.recreate()
        composeTestRule.waitForIdle()
    }

    private fun closeHub() {
        composeTestRule.dismissSheetWithBack()
        composeTestRule.onNodeWithText(context.getString(R.string.app_hub_title)).assertDoesNotExist()
    }

    private fun openRecorder() {
        tapDescription(R.string.app_hub_fab_description)
        tapText(R.string.app_hub_record)
    }

    private fun openGuide() {
        tapDescription(R.string.app_hub_fab_description)
        tapText(R.string.app_hub_bring)
    }

    private fun openEdit() {
        composeTestRule.onNodeWithText(SOUND_NAME).performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        tapText(R.string.app_vault_card_overflow_rename)
    }

    private fun openNewCollectionSheet() {
        composeTestRule
            .onNodeWithText(context.getString(R.string.app_addbutton_collections_new_chip))
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()
    }

    private fun openVaultWithTheAudio() {
        val id =
            viewModel.library.value
                .first { it.name == SOUND_NAME }
                .id
        runBlocking {
            val collections = CollectionsRepository(context)
            // Reading the flow once seeds the system collection before addAudio.
            val _ = collections.collections.first()
            collections.addAudio(CollectionsRepository.BAUL_SYSTEM_ID, id)
        }
        VaultSessionState.markVaultOpen()
        composeTestRule.selectTab(AppTab.VAULT)
        composeTestRule.waitUntil(INITIAL_LOAD_TIMEOUT_MS) { viewModel.vaultAudios.value.isNotEmpty() }
        composeTestRule.waitForIdle()
    }

    /** The system's order for a closed file browser: stop, start, result, resume. */
    private fun answerTheFileBrowser(picked: Uri?) {
        tapText(R.string.app_hub_files_cta)
        val request = shadowOf(landing.get()).nextStartedActivityForResult
        leave()
        val _ = landing.restart().start()
        shadowOf(landing.get()).receiveResult(
            request.intent,
            if (picked == null) Activity.RESULT_CANCELED else Activity.RESULT_OK,
            picked?.let { Intent().setData(it) },
        )
        val _ = landing.resume()
    }

    private fun pressBack() {
        landing.get().onBackPressedDispatcher.onBackPressed()
        composeTestRule.waitForIdle()
    }

    private fun tapText(res: Int) {
        composeTestRule.onNodeWithText(context.getString(res)).performClick()
        composeTestRule.waitForIdle()
    }

    private fun tapDescription(res: Int) {
        composeTestRule.onNodeWithContentDescription(context.getString(res)).performClick()
        composeTestRule.waitForIdle()
    }

    private fun screens(): List<String> = fake.screens.map { it.name }

    /** The `screen_view` names that [step] adds, in order. */
    private fun screensDuring(step: () -> Unit): List<String> {
        val before = fake.screens.size
        step()
        composeTestRule.waitForIdle()
        return screens().drop(before)
    }

    private companion object {
        const val SOUND_NAME = "Existing Bomp"
    }
}
