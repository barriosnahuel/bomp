/*
 * Copyright (c) 2016-2026 Nahuel Barrios. All rights reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 * See LICENSE in the project root for full license information.
 */
package com.github.barriosnahuel.vossosunboton.feature.vault.security

import android.app.KeyguardManager
import android.os.Build.VERSION
import android.os.Build.VERSION_CODES
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import com.github.barriosnahuel.vossosunboton.AbstractRobolectricTest
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Runs [BiometricGate] against the real androidx library, which rejects some authenticator
 * combinations depending on the Android version. A mocked [BiometricManager] cannot catch that.
 */
internal class BiometricGateSdkBoundaryTest : AbstractRobolectricTest() {
    /** OWASP MASVS-AUTH-2 / CWE-287 (a device with a screen lock is never reported as unprotected). */
    @Test
    @Config(sdk = [VERSION_CODES.P, VERSION_CODES.Q]) // sdk-boundary: strong biometric + screen lock is unsupported on 28-29
    fun `a device with a screen lock is AVAILABLE on Android 9 and 10`() {
        assertThat(BiometricGate(activityWithScreenLock(secure = true)).status()).isEqualTo(BiometricGateStatus.AVAILABLE)
    }

    /** OWASP MASVS-AUTH-2 / CWE-287 (a device without a screen lock is never reported as protected). */
    @Test
    @Config(sdk = [VERSION_CODES.P, VERSION_CODES.Q]) // sdk-boundary: strong biometric + screen lock is unsupported on 28-29
    fun `a device without a screen lock is not protected on Android 9 and 10`() {
        assertThat(BiometricGate(activityWithScreenLock(secure = false)).status().isProtected).isFalse()
    }

    /** OWASP MASVS-AUTH-2 / CWE-287 (the prompt accepts the screen lock on 28-29 without weakening other versions). */
    @Test
    @Config(sdk = [VERSION_CODES.N, VERSION_CODES.P, VERSION_CODES.Q, VERSION_CODES.R]) // sdk-boundary: weak biometric only on 28-29
    fun `the prompt launches with authenticators the Android version supports`() {
        val shownInfo = slot<BiometricPrompt.PromptInfo>()
        val prompt = mockk<BiometricPrompt> { every { authenticate(capture(shownInfo)) } returns Unit }
        val gate =
            BiometricGate(
                activity = mockk<FragmentActivity>(relaxed = true),
                biometricManager = mockk<BiometricManager>(),
                promptFactory = { _, _ -> prompt },
            )

        gate.requestUnlock(title = "t", subtitle = "s") {}

        val isAndroid9Or10 = VERSION.SDK_INT in VERSION_CODES.P..VERSION_CODES.Q
        val biometric = if (isAndroid9Or10) BIOMETRIC_WEAK else BIOMETRIC_STRONG
        assertThat(shownInfo.captured.allowedAuthenticators).isEqualTo(biometric or DEVICE_CREDENTIAL)
    }

    private fun activityWithScreenLock(secure: Boolean): FragmentActivity {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).get()
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        shadowOf(keyguard).setIsDeviceSecure(secure)
        return activity
    }
}
