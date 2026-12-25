/*
 * Copyright (c) 2016-2026 Nahuel Barrios. All rights reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 * See LICENSE in the project root for full license information.
 */
package com.github.barriosnahuel.vossosunboton

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Filter decisions of [shouldReportToCrashlytics] against synthetic violation stacks. The JankStats cases pin the
 * matcher to the single static-init frame that reflects a hidden platform field, so violations raised by our own
 * frame listeners (invoked from JankStats callbacks) keep crashing the debug build. The DataStore, TraceCompat,
 * TypefaceCompat and tracing stacks are the ones Android 9 (API 28) reports on launch and on the first playback.
 */
class StrictModeConfiguratorTest {
    private fun violation(vararg frames: Pair<String, String>): Throwable =
        RuntimeException("synthetic violation").apply {
            stackTrace = frames.map { (cls, method) -> StackTraceElement(cls, method, "Synthetic.kt", 1) }.toTypedArray()
        }

    @Test
    fun `JankStats reading the hidden Choreographer frame-time field during static init is not reported`() {
        val jankStatsHiddenFieldRead =
            violation(
                "android.os.StrictMode" to "lambda\$static\$1",
                "java.lang.Class" to "getDeclaredField",
                "androidx.metrics.performance.DelegatingOnPreDrawListener" to "<clinit>",
                "androidx.metrics.performance.JankStatsApi16Impl" to "getExpectedFrameDuration",
                "androidx.metrics.performance.JankStatsApi24Impl" to "getExpectedFrameDuration",
            )

        assertThat(shouldReportToCrashlytics(jankStatsHiddenFieldRead)).isFalse()
    }

    @Test
    fun `a violation raised by our listener inside a JankStats frame callback is still reported`() {
        val ownCodeInsideJankStatsCallback =
            violation(
                "android.os.StrictMode\$AndroidBlockGuardPolicy" to "onReadFromDisk",
                "com.github.barriosnahuel.vossosunboton.JankStatsLogger" to "onFrame",
                "androidx.metrics.performance.JankStatsBaseImpl" to "logFrameData",
                "androidx.metrics.performance.JankStatsApi24Impl" to "frameMetricsAvailableListenerDelegate\$lambda\$0",
                "androidx.metrics.performance.DelegatingFrameMetricsListener" to "onFrameMetricsAvailable",
            )

        assertThat(shouldReportToCrashlytics(ownCodeInsideJankStatsCallback)).isTrue()
    }

    @Test
    fun `a violation raised from the JankStats pre-draw listener outside its static init is still reported`() {
        val preDrawCallback =
            violation(
                "android.os.StrictMode\$AndroidBlockGuardPolicy" to "onReadFromDisk",
                "androidx.metrics.performance.DelegatingOnPreDrawListener" to "onPreDraw",
            )

        assertThat(shouldReportToCrashlytics(preDrawCallback)).isTrue()
    }

    @Test
    fun `DataStore reading the hidden Buffer address field during static init is not reported`() {
        val dataStoreHiddenFieldRead =
            violation(
                "android.os.StrictMode" to "lambda\$static\$1",
                "java.lang.Class" to "getDeclaredField",
                "androidx.datastore.preferences.protobuf.UnsafeUtil" to "field",
                "androidx.datastore.preferences.protobuf.UnsafeUtil" to "bufferAddressField",
                "androidx.datastore.preferences.protobuf.UnsafeUtil" to "<clinit>",
                "androidx.datastore.preferences.protobuf.UnsafeUtil" to "getUnsafe",
                "androidx.datastore.preferences.protobuf.MessageSchema" to "<clinit>",
            )

        assertThat(shouldReportToCrashlytics(dataStoreHiddenFieldRead)).isFalse()
    }

    @Test
    fun `a disk read of ours that goes through DataStore is still reported`() {
        val ownCodeCallingDataStore =
            violation(
                "android.os.StrictMode\$AndroidBlockGuardPolicy" to "onReadFromDisk",
                "androidx.datastore.preferences.protobuf.UnsafeUtil" to "getObject",
                "androidx.datastore.preferences.protobuf.GeneratedMessageLite" to "parseFrom",
                "androidx.datastore.preferences.core.PreferencesFileSerializer" to "readFrom",
                "com.github.barriosnahuel.vossosunboton.model.SoundsRepository" to "load",
            )

        assertThat(shouldReportToCrashlytics(ownCodeCallingDataStore)).isTrue()
    }

    @Test
    fun `TraceCompat looking up hidden Trace methods during static init is not reported`() {
        val traceCompatHiddenMethodLookup =
            violation(
                "android.os.StrictMode" to "lambda\$static\$1",
                "java.lang.Class" to "getDeclaredMethodInternal",
                "java.lang.Class" to "getMethod",
                "androidx.core.os.TraceCompat" to "<clinit>",
                "androidx.core.os.TraceCompat" to "beginSection",
                "androidx.emoji2.text.EmojiCompatInitializer\$LoadEmojiCompatRunnable" to "run",
            )

        assertThat(shouldReportToCrashlytics(traceCompatHiddenMethodLookup)).isFalse()
    }

    @Test
    fun `TypefaceCompat looking up hidden FontFamily methods while it is created is not reported`() {
        val typefaceCompatHiddenMethodLookup =
            violation(
                "android.os.StrictMode" to "lambda\$static\$1",
                "java.lang.Class" to "getDeclaredMethodInternal",
                "androidx.core.graphics.TypefaceCompatApi28Impl" to "obtainCreateFromFamiliesWithDefaultMethod",
                "androidx.core.graphics.TypefaceCompatApi26Impl" to "<init>",
                "androidx.core.graphics.TypefaceCompatApi28Impl" to "<init>",
                "androidx.core.graphics.TypefaceCompat" to "<clinit>",
            )

        assertThat(shouldReportToCrashlytics(typefaceCompatHiddenMethodLookup)).isFalse()
    }

    @Test
    fun `a violation raised while androidx loads a font outside that lookup is still reported`() {
        val fontFileRead =
            violation(
                "android.os.StrictMode\$AndroidBlockGuardPolicy" to "onReadFromDisk",
                "androidx.core.graphics.TypefaceCompatApi26Impl" to "createFromFontInfo",
                "androidx.core.graphics.TypefaceCompat" to "createFromFontInfo",
            )

        assertThat(shouldReportToCrashlytics(fontFileRead)).isTrue()
    }

    @Test
    fun `androidx tracing looking up hidden Trace methods for the tap-to-sound span is not reported`() {
        listOf("beginAsyncSection" to "beginTapToSoundSpan", "endAsyncSection" to "endTapToSoundSpan").forEach { (section, caller) ->
            val tracingHiddenMethodLookup =
                violation(
                    "android.os.StrictMode" to "lambda\$static\$1",
                    "java.lang.Class" to "getDeclaredMethodInternal",
                    "java.lang.Class" to "getMethod",
                    "androidx.tracing.Trace" to "${section}Fallback",
                    "androidx.tracing.Trace" to section,
                    "com.github.barriosnahuel.vossosunboton.ui.home.SoundsViewModel" to caller,
                )

            assertThat(shouldReportToCrashlytics(tracingHiddenMethodLookup)).isFalse()
        }
    }

    @Test
    fun `a violation that crosses the tracing classes outside those lookups is still reported`() {
        listOf("androidx.core.os.TraceCompat", "androidx.tracing.Trace").forEach { tracingClass ->
            val outsideTheLookup =
                violation(
                    "android.os.StrictMode\$AndroidBlockGuardPolicy" to "onReadFromDisk",
                    tracingClass to "beginSection",
                )

            assertThat(shouldReportToCrashlytics(outsideTheLookup)).isTrue()
        }
    }
}
