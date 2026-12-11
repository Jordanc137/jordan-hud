// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Jordan Raul Brena Bautista
// Part of JORDAN HUD — an open-source holographic Android launcher.
// See LICENSE for terms and TRADEMARK.md for brand/name usage.

package com.jordan.jarvislauncher

import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

/**
 * Home screen (launcher) activity.
 *
 * Wires together the animated [HudView] home screen and the [CircularAppDial]
 * app selector, and owns device integrations: battery level, network status,
 * the flashlight, favorites, usage-based prediction and live app refresh.
 *
 * The launcher requests no INTERNET permission and sends nothing off-device:
 * favorites, usage counts and the display name live only in local
 * SharedPreferences.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var hudView: HudView
    private lateinit var appDial: CircularAppDial
    private lateinit var drawerScrim: FrameLayout
    private lateinit var openDrawerButton: View
    private lateinit var searchBox: EditText
    private lateinit var networkStatus: TextView
    private lateinit var flashlightButton: FrameLayout
    private lateinit var flashlightIcon: ImageView
    private lateinit var favoritesDock: LinearLayout

    private var drawerOpen = false
    private var allApps: List<AppInfo> = emptyList()

    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
    private val cameraManager by lazy { getSystemService(Context.CAMERA_SERVICE) as CameraManager }
    private var torchCameraId: String? = null
    private var torchOn = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            intent ?: return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            if (level >= 0 && scale > 0) {
                val pct = (level * 100) / scale
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL
                hudView.setBattery(pct, charging)
            }
        }
    }

    // Detects when an app is installed, removed or updated so the list can be
    // refreshed automatically. Without this, an app installed after the
    // launcher was already running would not appear until it was force-stopped.
    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        hudView = findViewById(R.id.hudView)
        appDial = findViewById(R.id.appDial)
        drawerScrim = findViewById(R.id.drawerScrim)
        openDrawerButton = findViewById(R.id.openDrawerButton)
        searchBox = findViewById(R.id.searchBox)
        networkStatus = findViewById(R.id.networkStatus)
        flashlightButton = findViewById(R.id.flashlightButton)
        flashlightIcon = findViewById(R.id.flashlightIcon)
        favoritesDock = findViewById(R.id.favoritesDock)

        hudView.setUserName(loadUserName())
        // Long-press anywhere on the home screen to personalize the name shown
        // in the greeting and system labels.
        hudView.setOnLongClickListener {
            promptForUserName()
            true
        }

        allApps = loadLaunchableApps()
        appDial.onAppTap = { app -> launchApp(app) }
        appDial.onAppLongPress = { app -> onAppLongPressed(app) }
        appDial.setApps(allApps)

        openDrawerButton.setOnClickListener { openDrawer() }
        drawerScrim.setOnClickListener { closeDrawer() }

        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyQuery()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        initTorch()
        flashlightButton.setOnClickListener { toggleTorch() }

        renderFavoritesDock()
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val packageFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiver(packageChangeReceiver, packageFilter)
        // In case something was installed/removed while the launcher was paused
        // (e.g. returning from the Play Store or a sideloaded APK).
        refreshApps()
        hudView.resume()
        updateNetworkStatus()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: IllegalArgumentException) {
            // receiver was not registered; ignore
        }
        try {
            unregisterReceiver(packageChangeReceiver)
        } catch (_: IllegalArgumentException) {
            // receiver was not registered; ignore
        }
        // Fully stops redrawing the rings when the launcher is no longer
        // visible (for example, when another app is opened). This is what
        // prevents extra battery drain in the background.
        hudView.pause()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (drawerOpen) {
            closeDrawer()
        }
        // We do not finish the activity: this is the home screen.
    }

    // ---------- Display name ----------

    private fun loadUserName(): String =
        prefs.getString(KEY_USER_NAME, DEFAULT_USER_NAME)?.takeIf { it.isNotBlank() } ?: DEFAULT_USER_NAME

    /** Small dialog to set the name shown in the greeting and system labels. */
    private fun promptForUserName() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            setText(loadUserName())
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("Operator name")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                val finalName = if (name.isEmpty()) DEFAULT_USER_NAME else name
                prefs.edit().putString(KEY_USER_NAME, finalName).apply()
                hudView.setUserName(finalName)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openDrawer() {
        drawerOpen = true
        drawerScrim.visibility = View.VISIBLE
        searchBox.setText("")
        applyQuery()
    }

    private fun closeDrawer() {
        drawerOpen = false
        drawerScrim.visibility = View.GONE
    }

    private fun launchApp(app: AppInfo) {
        val intent = Intent().apply {
            setClassName(app.packageName, app.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
            recordLaunch(app)
            closeDrawer()
        } catch (_: Exception) {
            // If the app no longer exists or cannot be opened, do nothing.
        }
    }

    private fun onAppLongPressed(app: AppInfo) {
        val added = toggleFavorite(app)
        val msg = if (added) "${app.label} added to favorites" else "${app.label} removed from favorites"
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /** Re-reads installed apps and updates the dial and the dock. */
    private fun refreshApps() {
        allApps = loadLaunchableApps()
        applyQuery()
        renderFavoritesDock()
    }

    // ---------- Search and prediction ----------

    private val usagePrefs by lazy { getSharedPreferences(USAGE_PREFS, MODE_PRIVATE) }

    private fun usageCount(app: AppInfo): Int = usagePrefs.getInt(appKey(app), 0)

    private fun recordLaunch(app: AppInfo) {
        usagePrefs.edit().putInt(appKey(app), usageCount(app) + 1).apply()
    }

    /** Lowercase and strip accents so "camara" matches "Cámara". */
    private fun normalize(text: String): String =
        java.text.Normalizer.normalize(text.trim().lowercase(Locale.getDefault()), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

    /**
     * Ranks results by how well they match: first apps that start with the
     * query, then apps with a word that starts with it, then apps that contain
     * it, and finally apps that match by internal package name (e.g. "whats").
     * Ties are broken by how often the app is used.
     */
    private fun rankApps(query: String): List<AppInfo> {
        return allApps.mapNotNull { app ->
            val label = normalize(app.label)
            val score = when {
                label.startsWith(query) -> 0
                label.split(' ', '-', '_', '.').any { it.startsWith(query) } -> 1
                label.contains(query) -> 2
                app.packageName.lowercase(Locale.ROOT).contains(query) -> 3
                else -> return@mapNotNull null
            }
            Triple(app, score, usageCount(app))
        }
            .sortedWith(compareBy<Triple<AppInfo, Int, Int>> { it.second }.thenByDescending { it.third })
            .map { it.first }
    }

    /**
     * Applies the current search text to the dial. With no text, the dial opens
     * with the most-used app already selected (prediction).
     */
    private fun applyQuery() {
        val query = normalize(searchBox.text?.toString().orEmpty())
        if (query.isEmpty()) {
            val mostUsed = allApps.indices.maxByOrNull { usageCount(allApps[it]) } ?: 0
            val focus = if (allApps.isNotEmpty() && usageCount(allApps[mostUsed]) > 0) mostUsed else 0
            appDial.setApps(allApps, focus)
        } else {
            appDial.setApps(rankApps(query), 0)
        }
    }

    private fun loadLaunchableApps(): List<AppInfo> {
        val pm = packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolved = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
        return resolved
            .filter { it.activityInfo.packageName != packageName }
            .map { info ->
                AppInfo(
                    label = info.loadLabel(pm).toString(),
                    packageName = info.activityInfo.packageName,
                    activityName = info.activityInfo.name,
                    icon = info.loadIcon(pm)
                )
            }
            .distinctBy { "${it.packageName}/${it.activityName}" }
            .sortedBy { it.label.lowercase() }
    }

    // ---------- Favorites (dock) ----------

    private fun appKey(app: AppInfo) = "${app.packageName}/${app.activityName}"

    private fun loadFavoriteKeys(): List<String> =
        prefs.getString(KEY_FAVORITES, "")
            ?.split(",")
            ?.filter { it.isNotBlank() }
            ?: emptyList()

    private fun saveFavoriteKeys(keys: List<String>) {
        prefs.edit().putString(KEY_FAVORITES, keys.joinToString(",")).apply()
    }

    /** Adds or removes a favorite. Returns true if it ended up added. */
    private fun toggleFavorite(app: AppInfo): Boolean {
        val key = appKey(app)
        val keys = loadFavoriteKeys().toMutableList()
        val added: Boolean
        if (keys.contains(key)) {
            keys.remove(key)
            added = false
        } else {
            keys.add(key)
            if (keys.size > MAX_FAVORITES) keys.removeAt(0)
            added = true
        }
        saveFavoriteKeys(keys)
        renderFavoritesDock()
        return added
    }

    private fun renderFavoritesDock() {
        favoritesDock.removeAllViews()
        val byKey = allApps.associateBy { appKey(it) }
        val favoriteApps = loadFavoriteKeys().mapNotNull { byKey[it] }

        for (app in favoriteApps) {
            val itemView = layoutInflater.inflate(R.layout.item_dock, favoritesDock, false)
            val icon = itemView.findViewById<ImageView>(R.id.dockIcon)
            icon.setImageDrawable(app.icon)
            itemView.setOnClickListener { launchApp(app) }
            itemView.setOnLongClickListener {
                onAppLongPressed(app)
                true
            }
            favoritesDock.addView(itemView)
        }
    }

    // ---------- Network indicator ----------

    private fun updateNetworkStatus() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork
        val caps = network?.let { cm.getNetworkCapabilities(it) }
        val label = when {
            caps == null -> "NO SIGNAL"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WI-FI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "MOBILE DATA"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETHERNET"
            else -> "NO SIGNAL"
        }
        networkStatus.text = label
    }

    // ---------- Flashlight ----------

    private fun initTorch() {
        torchCameraId = try {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
        if (torchCameraId == null) {
            flashlightButton.visibility = View.GONE
        }
    }

    private fun toggleTorch() {
        val id = torchCameraId ?: return
        val newState = !torchOn
        try {
            cameraManager.setTorchMode(id, newState)
            torchOn = newState
            flashlightButton.setBackgroundResource(
                if (torchOn) R.drawable.bg_hud_icon_button_active else R.drawable.bg_hud_icon_button
            )
        } catch (_: Exception) {
            // If another app is using the camera, ignore the error.
        }
    }

    private companion object {
        const val PREFS = "jordan_hud_prefs"
        const val USAGE_PREFS = "jordan_hud_usage"
        const val KEY_USER_NAME = "user_name"
        const val KEY_FAVORITES = "favorites"
        const val DEFAULT_USER_NAME = "OPERATOR"
        const val MAX_FAVORITES = 6
    }
}
