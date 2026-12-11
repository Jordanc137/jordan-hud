// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Jordan Raul Brena Bautista
// Part of JORDAN HUD - an open-source holographic Android launcher.
// See LICENSE for terms and TRADEMARK.md for brand/name usage.

package com.jordan.jarvislauncher

import android.graphics.drawable.Drawable

data class AppInfo(
    val label: String,
    val packageName: String,
    val activityName: String,
    val icon: Drawable
)
