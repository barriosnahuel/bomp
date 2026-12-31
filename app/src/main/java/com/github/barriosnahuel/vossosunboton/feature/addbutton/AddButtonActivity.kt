/*
 * Copyright (c) 2016-2026 Nahuel Barrios. All rights reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 * See LICENSE in the project root for full license information.
 */
package com.github.barriosnahuel.vossosunboton.feature.addbutton

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.autoSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import com.github.barriosnahuel.vossosunboton.R
import com.github.barriosnahuel.vossosunboton.commons.android.analytics.CanonicalScreenName
import com.github.barriosnahuel.vossosunboton.ui.ReportScreen
import com.github.barriosnahuel.vossosunboton.ui.ScreenView
import com.github.barriosnahuel.vossosunboton.ui.theme.AppTheme

/**
 * Share-sheet trampoline: the only entry point left on this Activity is the external `ACTION_SEND`
 * intent carrying an audio MIME type (ADR 0024 D4). Every internal creation/edit flow is a destination
 * in Landing's graph now.
 *
 * It stays an Activity because the share contract is a task-level guarantee that no destination inside
 * Landing's task can honor: `excludeFromRecents` (no ghost entry in Recents) and `finish()` returning
 * the user to the app they shared from — not into a Bomp tab. It delegates to the same
 * [AddButtonScreen] the graph's naming destination hosts, so naming, validation and save keep one
 * implementation, not two.
 *
 * FragmentActivity (vs ComponentActivity) is required so the tagging UI can fire BiometricPrompt when
 * the user assigns the shared audio to a private collection.
 */
class AddButtonActivity : FragmentActivity() {
    // Which share is on screen. Each one is a distinct visit for screen_view, even when it carries the very
    // same audio. Saved, so that a rotation keeps the visit instead of starting over at the first share.
    private var intentSequence = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        intentSequence = savedInstanceState?.getInt(STATE_INTENT_SEQUENCE) ?: 0
        handleIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_INTENT_SEQUENCE, intentSequence)
    }

    // singleTask + a second ACTION_SEND from the share sheet arriving while a previous share is still
    // being named: the most recent user intent wins, and the in-progress state is discarded by reading
    // the new intent and recomposing setContent.
    public override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentSequence++
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        val visit = intentSequence
        val uri: Uri? = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        if (uri == null) {
            Toast.makeText(this, R.string.app_addbutton_missing_parameter_error, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        setContent {
            AppTheme {
                // Saveable like the sheet: a rebuilt app must know it is open on its first frame. The explicit
                // saver copies the value; the default one saves this same state, which ReportSheet clears on the
                // way out.
                var isSheetOpen by rememberSaveable(stateSaver = autoSaver()) { mutableStateOf(false) }
                ReportScreen(
                    screen = ScreenView(CanonicalScreenName.ADD_SOUND, source = AddSoundSource.SHARE),
                    visitKey = visit,
                    covered = isSheetOpen,
                )
                AddButtonScreen(
                    context = this,
                    mode = AddButtonMode.Create(uri),
                    source = AddSoundSource.SHARE,
                    // finish() rather than a graph pop is the whole point of the trampoline: it returns
                    // the user to the app they shared from, leaving Bomp where it was.
                    onSaved = { finish() },
                    onNavigateUp = { finish() },
                    onSheetChange = { isSheetOpen = it },
                )
            }
        }
    }

    private companion object {
        const val STATE_INTENT_SEQUENCE = "intent_sequence"
    }
}
