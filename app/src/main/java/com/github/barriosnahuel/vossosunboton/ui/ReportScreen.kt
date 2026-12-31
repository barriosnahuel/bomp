/*
 * Copyright (c) 2016-2026 Nahuel Barrios. All rights reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 * See LICENSE in the project root for full license information.
 */
package com.github.barriosnahuel.vossosunboton.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.barriosnahuel.vossosunboton.commons.android.analytics.AnalyticsTrackerProvider

/**
 * Logs `screen_view` each time the user sees [screen], coming back from another app included. One visit lasts
 * until the screen stops or is replaced: a recreate (rotation, theme) or a mere pause (a permission dialog)
 * is the same visit.
 *
 * Call it from what decides which screen shows, under the Activity's own lifecycle — never inside a
 * `NavDisplay` entry, which composes the screen underneath during a back gesture the user may cancel.
 *
 * [visitKey] tells two visits to an equal [screen] apart. While [covered] (a bottom sheet on top) a new visit
 * is not counted; it counts when the sheet closes. A visit already counted is not counted again.
 * [isCurrent] is asked right before logging: an effect that ran earlier in the same frame (a link opening
 * another tab) may already have replaced [screen], and the next composition reports the new one.
 */
@Composable
internal fun ReportScreen(
    screen: ScreenView,
    visitKey: Any = screen,
    covered: Boolean = false,
    isCurrent: () -> Boolean = { true },
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val counted = viewModel { CountedVisits() }.keys
    var resumes by remember { mutableIntStateOf(0) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (activity?.isChangingConfigurations != true) {
            counted -= visitKey
            // Firebase drops a screen_view equal to the last one when the same Activity resumes with the same
            // Intent instance, which is every return except a tap on the app icon. A copy makes it a new visit.
            activity?.intent?.let { activity.intent = Intent(it) }
        }
    }
    DisposableEffect(visitKey) {
        onDispose { if (activity?.isChangingConfigurations != true) counted -= visitKey }
    }
    // An effect keyed on the resume, not the resume callback itself: a picker result or a new intent changes
    // the screen right before the resume, and only the next composition knows which one the user gets to see.
    LaunchedEffect(visitKey, covered, resumes) {
        val seen = !covered && isCurrent() && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (seen && counted.add(visitKey)) {
            val extras = screen.source?.let { Bundle().apply { putString("source", it) } }
            AnalyticsTrackerProvider.get(context.applicationContext).logScreen(screen.name, extras)
        }
    }
}

/**
 * Tells the host of a screen that one of the screen's own sheets [isOpen], so that the host can report it as
 * covered. Takes it back when the screen leaves with the sheet still open.
 */
@Composable
internal fun ReportSheet(
    isOpen: Boolean,
    onSheetChange: (Boolean) -> Unit,
) {
    DisposableEffect(isOpen) {
        onSheetChange(isOpen)
        onDispose { onSheetChange(false) }
    }
}

/** The visits already logged. A ViewModel because it must outlive a recreate, and nothing longer than that. */
private class CountedVisits : ViewModel() {
    val keys = mutableSetOf<Any>()
}
