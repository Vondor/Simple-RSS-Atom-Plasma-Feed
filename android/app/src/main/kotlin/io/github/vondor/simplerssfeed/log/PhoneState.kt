// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.log

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/** How the phone is just now, as far as it can hold up a refresh. In English, for [RefreshLog]. */
internal class PhoneState(
    context: Context,
) {
    private val app = context.applicationContext
    private val power = app.getSystemService(PowerManager::class.java)
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val activity = app.getSystemService(ActivityManager::class.java)

    /** One line for each part; some phones refuse to say how they are, which costs only that line. */
    fun lines(): List<String> =
        listOf("battery" to ::battery, "limits" to ::limits, "network" to ::network).map { (name, line) ->
            try {
                line()
            } catch (error: RuntimeException) {
                "$name unknown (${error.javaClass.simpleName})"
            }
        }

    private fun battery(): String {
        val battery = app.getSystemService(BatteryManager::class.java)
        val doze =
            when {
                power.isDeviceIdleMode -> "deep"
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && power.isDeviceLightIdleMode -> "light"
                else -> "off"
            }
        return listOf(
            "screen ${onOff(power.isInteractive)}",
            "battery ${battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} %",
            if (battery.isCharging) "charging" else "not charging",
            "battery saver ${onOff(power.isPowerSaveMode)}",
            "doze $doze",
        ).joinToString()
    }

    /** What Android allows the app. */
    private fun limits(): String {
        val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        val data =
            when (connectivity.restrictBackgroundStatus) {
                ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED -> "blocked by data saver"
                ConnectivityManager.RESTRICT_BACKGROUND_STATUS_WHITELISTED -> "allowed despite data saver"
                else -> "allowed"
            }
        return listOf(
            "app ${importance(process.importance)}",
            "battery use ${batteryUse()}",
            "used ${bucket(app.getSystemService(UsageStatsManager::class.java).appStandbyBucket)}",
            "background data $data",
        ).joinToString()
    }

    /** The network this app may use now, which can be none although the phone has one. */
    private fun network(): String {
        val mine = connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities)
        if (mine != null) return "network ${describe(mine)}"
        @Suppress("DEPRECATION") // The new way only tells about later changes.
        val others =
            connectivity.allNetworks
                .mapNotNull(connectivity::getNetworkCapabilities)
                .filter { it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) }
        return if (others.isEmpty()) {
            "network none"
        } else {
            "network none for this app, the phone has ${others.joinToString(" and ", transform = ::describe)}"
        }
    }

    private fun describe(network: NetworkCapabilities): String {
        val works = network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val isFree = network.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val kinds = KINDS.filterKeys(network::hasTransport).values
        return listOf(
            kinds.joinToString("+").ifEmpty { "other" },
            if (works) "working" else "not proven to work",
            if (isFree) "unmetered" else "metered",
        ).joinToString(" ", prefix = "(", postfix = ")")
    }

    private fun batteryUse() =
        when {
            activity.isBackgroundRestricted -> "restricted"
            power.isIgnoringBatteryOptimizations(app.packageName) -> "unrestricted"
            else -> "optimised"
        }

    private fun importance(value: Int) =
        when {
            value <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "in front"
            value <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "visible or at work"
            value <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "at work in the background"
            else -> "asleep in the background"
        } + " ($value)"

    private fun bucket(value: Int) =
        when {
            value <= UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "just now"
            value <= UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "often"
            value <= UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "now and then"
            value <= UsageStatsManager.STANDBY_BUCKET_RARE -> "rarely"
            else -> "hardly ever"
        } + " ($value)"

    private fun onOff(value: Boolean) = if (value) "on" else "off"

    private companion object {
        val KINDS =
            mapOf(
                NetworkCapabilities.TRANSPORT_WIFI to "Wi-Fi",
                NetworkCapabilities.TRANSPORT_CELLULAR to "mobile",
                NetworkCapabilities.TRANSPORT_ETHERNET to "cable",
                NetworkCapabilities.TRANSPORT_VPN to "VPN",
            )
    }
}
