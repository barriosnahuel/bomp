/*
 * Copyright (c) 2016-2026 Nahuel Barrios. All rights reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 * See LICENSE in the project root for full license information.
 */
package com.github.barriosnahuel.vossosunboton

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.StrictMode
import com.github.barriosnahuel.vossosunboton.commons.android.error.Trackable
import java.util.concurrent.Executors

internal object StrictModeConfigurator {
    fun initializeWithDefaults(trackable: Trackable) {
        setupThreadPolicy(trackable)
        setupVirtualMachinePolicy(trackable)
    }
}

private fun setupThreadPolicy(trackable: Trackable) {
    val threadPolicyBuilder =
        StrictMode.ThreadPolicy
            .Builder()
            .detectAll()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        threadPolicyBuilder.penaltyListener(Executors.newSingleThreadExecutor()) { violation ->
            reportViolation(trackable, violation)
        }
    }

    StrictMode.setThreadPolicy(threadPolicyBuilder.build())
}

private fun setupVirtualMachinePolicy(trackable: Trackable) {
    val vmPolicyBuilder =
        StrictMode.VmPolicy
            .Builder()
            .detectAll()

    // detectNonSdkApiUsage() is intentionally NOT in detectAll() upstream (opt-in only). Add it back so we keep
    // visibility on greylist API hits (Firebase reflection, Compose dispatchOnScrollChanged, etc. — all filtered
    // via KNOWN_THIRD_PARTY_VIOLATIONS).
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        vmPolicyBuilder.detectNonSdkApiUsage()
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        vmPolicyBuilder.penaltyListener(Executors.newSingleThreadExecutor()) { violation ->
            reportViolation(trackable, violation)
        }
    }

    StrictMode.setVmPolicy(vmPolicyBuilder.build())
}

/**
 * Single decision point for both ThreadPolicy and VmPolicy violations:
 *  - filtered third-party noise → silent (not in logcat, not in Crashlytics)
 *  - everything else → a single non-fatal via `Tracker.track` (one logcat line under the `Tracker` tag with
 *    "Tracking error to Firebase Crashlytics: StrictMode: <ViolationClass>" and the stacktrace inline,
 *    plus the Crashlytics dashboard entry), AND a process kill so the dev cannot miss it during local runs.
 *
 * The "StrictMode" identifier travels in the wrapper exception's message (see [StrictModeException]) so
 * `adb logcat | grep StrictMode` finds violations without needing a dedicated logcat tag.
 *
 * `penaltyLog()` and `penaltyDeath()` are intentionally NOT set on the builders. `penaltyDeath()` would fire
 * before `penaltyListener` and bypass our filter, killing the process on every Compose scroll / Espresso
 * reflection / framework finalizer. The kill happens here, after the filter, so only genuinely unknown
 * violations crash the app. The trade-off: a new SDK / framework version that introduces a previously unseen
 * third-party violation will break debug runs and the instrumented suite until a matcher is added — by design.
 *
 * The kill is dispatched to the main thread because `penaltyListener` runs on a background executor whose
 * default uncaught-exception handler swallows throws. The main looper rethrows to the system handler, which
 * terminates the process.
 */
private fun reportViolation(
    trackable: Trackable,
    violation: Throwable,
) {
    if (!shouldReportToCrashlytics(violation)) return
    trackable.track(StrictModeException(violation))
    Handler(Looper.getMainLooper()).post { throw StrictModeException(violation) }
}

/**
 * Decide whether a StrictMode violation is worth surfacing. Returns `false` for known third-party violations
 * triaged in the Fase 0 audit (push-me-backlog/backlog/readme.md). The list is intentionally narrow: any violation
 * not matched here flows to logcat + Crashlytics so genuine new regressions still raise a flag.
 *
 * Disk-read / slow-call violations from Firebase init are not on this list because they are prevented at the
 * call-site via `StrictMode.allowThreadDiskReads()` in `AnalyticsTrackerProvider.createTracker`.
 */
internal fun shouldReportToCrashlytics(violation: Throwable): Boolean {
    val frames = violation.stackTrace
    return KNOWN_THIRD_PARTY_VIOLATIONS.none { matcher ->
        frames.any { frame -> matcher.matches(frame) }
    }
}

/**
 * Match a stack frame by class-name prefix, method name, or file name (any combination — at least one is
 * required). Multiple fields AND together. `methodNameContains` covers cases where a class prefix would
 * over-match (e.g. `android.os.StrictMode` itself, which appears in every violation). `fileNameContains`
 * covers GMS Dynamite-loaded modules whose class names are obfuscated (`m7.*`) but whose loader/module
 * identifier is encoded in the `StackTraceElement.fileName` field.
 */
private data class KnownThirdPartyViolation(
    val library: String,
    val classNamePrefix: String? = null,
    val methodNameContains: String? = null,
    val fileNameContains: String? = null,
) {
    init {
        require(classNamePrefix != null || methodNameContains != null || fileNameContains != null) {
            "$library matcher must set at least one of classNamePrefix, methodNameContains, fileNameContains"
        }
    }

    fun matches(frame: StackTraceElement): Boolean {
        if (classNamePrefix != null && !frame.className.startsWith(classNamePrefix)) return false
        if (methodNameContains != null && methodNameContains !in frame.methodName) return false
        if (fileNameContains != null && fileNameContains !in (frame.fileName ?: "")) return false
        return true
    }
}

private val KNOWN_THIRD_PARTY_VIOLATIONS =
    listOf(
        // Firebase Analytics (play-services-measurement) reflects Ldalvik/system/VMStack;->getStackClass2()
        // during init via the auto-registered Firebase ContentProvider. NonSdkApi greylist hit, no public AOSP /
        // Firebase tracker found as of 2026-05. This matcher covers the embedded fallback path used when
        // Play Services serves the SDK from the app's own classes (typical on AOSP emulators / stripped GMS).
        KnownThirdPartyViolation(
            library = "Firebase Analytics (embedded)",
            classNamePrefix = "com.google.android.gms.internal.measurement",
        ),
        // Media3 ExoPlayer's renderer/codec internals hit greylist (NonSdkApi) APIs when a listen
        // session starts (ADR 0022). Reproduced on device the first time ExoPlayer prepares a
        // stream; the violation's top app-code frame is androidx.media3 code, not ours.
        KnownThirdPartyViolation(
            library = "Media3 ExoPlayer",
            classNamePrefix = "androidx.media3.",
        ),
        // Same logical SDK as above, delivered via GMS Dynamite on real devices with Play Services. The
        // dynamic module ships obfuscated class names (m7.apj, m7.api, ...) so a classNamePrefix match would
        // either be unsafe (`m7.` is too generic) or break on every Play Services revision. The Dynamite
        // module identifier is encoded in StackTraceElement.fileName as the literal
        // "com.google.android.gms.dynamite_measurementdynamite@<hash>@<version> (<build>)" — we anchor on
        // the unique module-id prefix up to the first `@` to ignore version/build drift while still rejecting
        // any future homonym package (e.g. an app-defined `dynamite_measurement`).
        KnownThirdPartyViolation(
            library = "Firebase Analytics (GMS Dynamite)",
            fileNameContains = "com.google.android.gms.dynamite_measurementdynamite@",
        ),
        // Firebase Datatransport (CCT) opens untagged HTTP connections via OkHttp to upload Analytics events.
        // Not actionable from app code. Before switching to detectAll() the original configurator deliberately
        // excluded detectUntaggedSockets() for the same reason.
        KnownThirdPartyViolation(
            classNamePrefix = "com.google.android.datatransport",
            library = "Firebase Datatransport CCT (untagged sockets)",
        ),
        // Firebase Crashlytics fetches its settings endpoint over HTTP at startup; the request opens an untagged
        // socket via the platform OkHttp shim (`com.android.okhttp.*`). Same root cause as the Datatransport
        // matcher above but with a different observable top-of-app-frame, depending on which Firebase product
        // wins the race to send first on a given run.
        KnownThirdPartyViolation(
            classNamePrefix = "com.google.firebase",
            library = "Firebase Crashlytics / FCM (untagged sockets)",
        ),
        // Jetpack Compose UI 1.11.0 (BOM 2026.04.01) reflects Landroid/view/ViewTreeObserver;->dispatchOnScrollChanged()
        // on every scroll. No fix mentioned in Compose UI 1.9.x → 1.11.x release notes, no public tracker found
        // as of 2026-05. Re-evaluate when bumping the BOM.
        KnownThirdPartyViolation(
            classNamePrefix = "androidx.compose.ui.platform.AndroidComposeView",
            library = "Jetpack Compose UI",
        ),
        // Espresso reflects MessageQueue and InputManager methods to drive UI automation. Only fires during
        // connectedDebugAndroidTest — never in builds shipped to users — but the test JVM shares this configurator,
        // so it pollutes Crashlytics during local test runs unless filtered.
        KnownThirdPartyViolation(
            classNamePrefix = "androidx.test.espresso",
            library = "Espresso (androidTest only)",
        ),
        // Android framework finalizer leak: SurfaceControl.finalize() reports an unreleased InsetsSourceControl
        // during window teardown on certain API levels. Reproduced from `enableEdgeToEdge()` which we use in
        // LandingActivity and AddButtonActivity — the controls are owned by the framework, not by us.
        KnownThirdPartyViolation(
            classNamePrefix = "android.view.SurfaceControl",
            library = "Android framework (InsetsSourceControl finalize)",
        ),
        // Android framework triggers detectExplicitGc on every Activity teardown:
        // ActivityThread.performDestroyActivity → StrictMode.decrementExpectedActivityCount →
        // System.runFinalization → Runtime.gc. The framework hits its own detector. Match by method name
        // because the class prefix `android.os.StrictMode` appears in every violation's stack and would
        // silence the entire policy.
        KnownThirdPartyViolation(
            classNamePrefix = "android.os.StrictMode",
            library = "Android framework (Activity destroy GC)",
            methodNameContains = "decrementExpectedActivityCount",
        ),
        // JankStats (androidx.metrics.performance, debug-only) reflects the hidden
        // Landroid/view/Choreographer;->mLastFrameTimeNanos:J in DelegatingOnPreDrawListener's static init on
        // API 24-30 (API 31+ reads FrameMetrics instead); detectNonSdkApiUsage reports it on API 28-30. Anchored
        // on `<clinit>` only: our JankStatsLogger / FrozenFrameGate run inside JankStats callbacks, so a
        // package-wide prefix would silence our own violations on every API level.
        KnownThirdPartyViolation(
            classNamePrefix = "androidx.metrics.performance.DelegatingOnPreDrawListener",
            library = "JankStats (hidden Choreographer field, API 28-30)",
            methodNameContains = "<clinit>",
        ),
        // DataStore's bundled protobuf reflects the hidden Ljava/nio/Buffer;->address:J in UnsafeUtil's static init,
        // the first time a preferences file is read or written. Android 9 allows the read but reports it.
        KnownThirdPartyViolation(
            classNamePrefix = "androidx.datastore.preferences.protobuf.UnsafeUtil",
            library = "DataStore (protobuf, hidden Buffer.address field)",
            methodNameContains = "<clinit>",
        ),
        // androidx.core looks up the hidden android.os.Trace async methods in TraceCompat's static init; EmojiCompat's
        // initializer triggers it on launch. Seen on Android 9.
        KnownThirdPartyViolation(
            classNamePrefix = "androidx.core.os.TraceCompat",
            library = "androidx.core TraceCompat (hidden Trace methods)",
            methodNameContains = "<clinit>",
        ),
        // androidx.tracing looks up the same hidden Trace methods below API 29, on the first async section: our
        // tap-to-sound span. The call-site uses the library's public API, so there is nothing to fix on our side.
        KnownThirdPartyViolation(
            classNamePrefix = "androidx.tracing.Trace",
            library = "androidx.tracing (hidden Trace methods, API < 29)",
            methodNameContains = "AsyncSectionFallback",
        ),
        // androidx.core looks up hidden FontFamily / Typeface methods while creating its font loader; the API 28
        // loader extends this class. Anchored on the constructor so font file reads are still reported.
        KnownThirdPartyViolation(
            classNamePrefix = "androidx.core.graphics.TypefaceCompatApi26Impl",
            library = "androidx.core TypefaceCompat (hidden FontFamily methods)",
            methodNameContains = "<init>",
        ),
        // Firebase Crashlytics' settings fetch (HttpGetRequest → HttpEngine.unzip → GzipSource → Inflater)
        // leaks the underlying Inflater because the platform OkHttp shim (`com.android.okhttp.*`) does not
        // close it deterministically. The leaked Inflater is detected later by CloseGuard during finalization,
        // so the observable primary stack is just `Inflater.finalize` → `FinalizerDaemon`; the Firebase /
        // okhttp frames live only in the `Caused by` chain, which the existing `com.google.firebase` matcher
        // does not reach. Anchoring on `java.util.zip.Inflater.finalize` is precise: no app code finalizes
        // Inflater on its own (and shouldn't — production code uses `use {}` / `try-finally`), so this matcher
        // does not silence any in-house leak. Reproduces on develop @ 16577cb on Android 14 API 34 AVD.
        KnownThirdPartyViolation(
            classNamePrefix = "java.util.zip.Inflater",
            library = "Android platform OkHttp Inflater finalize (Firebase Crashlytics settings fetch)",
            methodNameContains = "finalize",
        ),
    )

/**
 * Wraps a raw `android.os.strictmode.Violation` so the message starts with `"StrictMode: <ViolationClass>"`.
 * That prefix becomes the searchable identifier in logcat (`adb logcat | grep StrictMode`) and in Crashlytics,
 * since the wrapper `Tracker.track` logs `throwable.message`. The original violation is preserved as `cause`,
 * so the full stacktrace remains intact for debugging.
 */
private class StrictModeException(
    violation: Throwable,
) : RuntimeException("StrictMode: ${violation.javaClass.simpleName}", violation)
