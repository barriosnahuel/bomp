/*
 * Copyright (c) 2016-2026 Nahuel Barrios. All rights reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 * See LICENSE in the project root for full license information.
 */
package com.github.barriosnahuel.vossosunboton.ui

/** A screen as `screen_view` reports it: a `CanonicalScreenName` literal, plus `source` where it has one. */
internal data class ScreenView(
    val name: String,
    val source: String? = null,
)
