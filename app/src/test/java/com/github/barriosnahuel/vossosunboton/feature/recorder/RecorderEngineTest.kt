/*
 * Copyright (c) 2016-2026 Nahuel Barrios. All rights reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 * See LICENSE in the project root for full license information.
 */
package com.github.barriosnahuel.vossosunboton.feature.recorder

import android.app.Application
import android.media.MediaRecorder
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.github.barriosnahuel.vossosunboton.AbstractRobolectricTest
import com.github.barriosnahuel.vossosunboton.commons.android.error.Tracker
import com.google.common.truth.Truth.assertThat
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowMediaRecorder
import java.io.File

/** Drives the real engine over a [MediaRecorder] whose teardown fails, which a healthy device never shows. */
@Config(sdk = [Build.VERSION_CODES.VANILLA_ICE_CREAM], shadows = [FailingTeardownMediaRecorder::class])
internal class RecorderEngineTest : AbstractRobolectricTest() {
    @Before
    fun setUp() {
        FailingTeardownMediaRecorder.failOnReset = false
        FailingTeardownMediaRecorder.failOnRelease = false
        FailingTeardownMediaRecorder.releaseCalls = 0
    }

    @Test
    fun `a recorder that can't be reset still releases the microphone and is reported`() {
        FailingTeardownMediaRecorder.failOnReset = true

        givenARecordingEngine().release()

        assertThat(FailingTeardownMediaRecorder.releaseCalls).isEqualTo(1)
        verify { Tracker.track(match { it.message == "Recorder could not be reset" }) }
    }

    @Test
    fun `a microphone that can't be released is reported`() {
        FailingTeardownMediaRecorder.failOnRelease = true

        givenARecordingEngine().release()

        verify { Tracker.track(match { it.message == "Recorder could not release the microphone" }) }
    }

    @Test
    fun `a clean release reports nothing`() {
        givenARecordingEngine().release()

        assertThat(FailingTeardownMediaRecorder.releaseCalls).isEqualTo(1)
        verify(exactly = 0) { Tracker.track(any()) }
    }

    private fun givenARecordingEngine(): RecorderEngine {
        val application = ApplicationProvider.getApplicationContext<Application>()
        return RecorderEngine.create(application).also { it.start(File(application.cacheDir, "clip.m4a")) }
    }
}

@Implements(MediaRecorder::class)
internal class FailingTeardownMediaRecorder : ShadowMediaRecorder() {
    @Implementation
    public override fun reset() {
        check(!failOnReset) { "simulated" }
        super.reset()
    }

    @Implementation
    public override fun release() {
        releaseCalls++
        check(!failOnRelease) { "simulated" }
        super.release()
    }

    companion object {
        var failOnReset = false
        var failOnRelease = false
        var releaseCalls = 0
    }
}
