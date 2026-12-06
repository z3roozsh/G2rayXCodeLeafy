package com.g2ray.client.vpn

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.net.TrafficStats
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.g2ray.client.G2RayApplication
import kotlinx.coroutines.delay
import kotlin.math.abs

internal class InstagramDeviceAcceptance {
    private val ui = InstrumentationRegistry.getInstrumentation().uiAutomation

    suspend fun measure(context: Context, report: (String) -> Unit) {
        require(Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            "Instagram comparison uses the Android 14+ per-user stop-app command"
        }
        requireInstagramRoute(context)
        val budgetMiB = InstrumentationRegistry.getArguments().getString("instagramBudgetMiB")?.let {
            requireNotNull(it.toLongOrNull()) { "instagramBudgetMiB must be an integer" }
        } ?: DEFAULT_MOBILE_BUDGET_MIB
        require(budgetMiB in DEFAULT_MOBILE_BUDGET_MIB..144L)
        val maxMobileBytes = budgetMiB * 1024 * 1024
        val baseline = mobileBytes()
        val network = requireNotNull(SocketProtector.underlyingNetworks.value)
        fun checkWindow() {
            check(SocketProtector.underlyingNetworks.value == network) { "Physical network changed during Instagram comparison" }
            val consumed = mobileBytes() - baseline
            check(consumed >= 0L) { "Mobile-data counters reset during the comparison" }
            check(consumed <= maxMobileBytes) { "Instagram comparison reached its mobile-data budget" }
        }
        val serviceInfo = ui.serviceInfo
        val originalFlags = serviceInfo.flags
        try {
            serviceInfo.flags = originalFlags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            ui.serviceInfo = serviceInfo
            stopInstagram()
            open()
            val home = waitFor { tree -> tree.any { it.id == "feed_tab" } }
            require(home.isNotEmpty()) { "No signed-in Instagram feed was visible" }
            tap(home.first { it.id == "feed_tab" }.bounds)
            for (sample in 1..2) {
                val before = waitFor(::checkWindow) { tree -> tree.any { it.id == "row_feed_photo_profile_name" } }
                require(before.isNotEmpty()) { "No feed post was visible before refresh" }
                val container = requireNotNull(before.firstOrNull { it.id == "refreshable_container" })
                val beforeIdentity = postIdentity(before)
                val started = SystemClock.elapsedRealtime()
                swipe(container.bounds, up = false)
                var refreshIndicatorSeen = false
                val after = waitFor(::checkWindow) { tree ->
                    val refreshing = tree.any { it.refreshing }
                    refreshIndicatorSeen = refreshIndicatorSeen || refreshing
                    val identity = postIdentity(tree)
                    !refreshing && identity != null && (refreshIndicatorSeen || identity != beforeIdentity)
                }
                val changed = after.isNotEmpty() && postIdentity(after) != beforeIdentity
                report("event=instagram_feed sample=$sample " +
                    "outcome=${if (changed) "new_post" else if (after.isNotEmpty()) "refresh_finished_same_post" else "unconfirmed"} " +
                    "elapsed_ms=${SystemClock.elapsedRealtime() - started} refresh_indicator=$refreshIndicatorSeen")
                delay(600L)
            }

            val clips = requireNotNull(instagramNodes().firstOrNull { it.id == "clips_tab" }) { "Reels tab unavailable" }
            val dimensions = context.resources.displayMetrics
            val surface = Rect(0, 0, dimensions.widthPixels, clips.bounds.top)
            check(surface.width() > 0 && surface.height() > 0)
            for (sample in 1..3) {
                checkWindow()
                val started = SystemClock.elapsedRealtime()
                if (sample == 1) tap(clips.bounds) else swipe(surface, up = true)
                val motion = observeReelMotion(started, ::checkWindow)
                report("event=instagram_reel sample=$sample outcome=${if (motion != null) "motion_observed" else "unconfirmed"} " +
                    "first_motion_ms=${motion ?: -1L}")
                delay(1_100L)
            }
            checkWindow()
            report("event=instagram_comparison_complete mobile_bytes=${mobileBytes() - baseline} " +
                "includes_other_apps=true feed_samples=2 reel_samples=3")
        } finally {
            stopInstagram()
            serviceInfo.flags = originalFlags
            ui.serviceInfo = serviceInfo
            report("event=instagram_mobile_budget used_bytes=${runCatching { mobileBytes() - baseline }.getOrDefault(-1L)} " +
                "cap_bytes=$maxMobileBytes includes_other_apps=true")
        }
    }

    private fun requireInstagramRoute(context: Context) {
        val app = context.applicationContext as G2RayApplication
        val policy = VpnEnginePreferences(app.secureStore).getRoutingPolicy()
        require(PACKAGE !in policy.excludedPackages && policy.bypassDomains.isEmpty() && policy.activeRules.isEmpty()) {
            "The saved rules may bypass Instagram; leave them untouched and do not attribute this run to a tunnel."
        }
    }

    private fun open() {
        val output = shell("am start -W --user current -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PACKAGE/.activity.MainTabActivity")
        check(output.lineSequence().any { it.trim() == "Status: ok" }) { "Instagram did not launch" }
    }

    private fun stopInstagram() {
        shell("am stop-app --user current $PACKAGE")
    }

    private suspend fun waitFor(checkWindow: () -> Unit = {}, predicate: (List<Node>) -> Boolean): List<Node> {
        val started = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - started < 12_000L) {
            checkWindow()
            instagramNodes().takeIf(predicate)?.let { return it }
            delay(250)
        }
        return emptyList()
    }

    private fun postIdentity(tree: List<Node>): Int? =
        tree.firstOrNull { it.id == "row_feed_photo_profile_name" }?.identity

    private fun tap(bounds: Rect) {
        check(!bounds.isEmpty)
        shell("input tap ${bounds.centerX()} ${bounds.centerY()}")
    }

    private fun swipe(bounds: Rect, up: Boolean) {
        val x = bounds.centerX()
        val upper = bounds.top + bounds.height() * 20 / 100
        val lower = bounds.top + bounds.height() * 71 / 100
        val (from, to) = if (up) lower to upper else upper to lower
        shell("input swipe $x $from $x $to 350")
    }

    private suspend fun observeReelMotion(started: Long, checkWindow: () -> Unit): Long? {
        // Ignore the swipe animation. Sample the video interior, not changing
        // controls, comments, or the notification bar. Nothing is saved.
        delay(600L)
        var previous: IntArray? = null
        var firstMotion: Long? = null
        var movingPairs = 0
        while (SystemClock.elapsedRealtime() - started < 10_000L) {
            checkWindow()
            val nodes = instagramNodes()
            val isReels = nodes.any {
                it.id == "clips_tab" && it.selected ||
                    (it.id.startsWith("clips_") && it.id.endsWith("_container") && it.bounds.height() > 350)
            } && nodes.none { it.id == "row_feed_photo_profile_name" }
            if (isReels) {
                val image = ui.takeScreenshot()
                val frame = image?.let(::sampleVideoRegion)
                val last = previous
                if (frame != null && last != null &&
                    frame.indices.count { abs(frame[it] - last[it]) > 24 } >= 16
                ) {
                    if (firstMotion == null) firstMotion = SystemClock.elapsedRealtime() - started
                    if (++movingPairs >= 2) return firstMotion
                } else {
                    firstMotion = null
                    movingPairs = 0
                }
                previous = frame
            } else {
                previous = null
                firstMotion = null
                movingPairs = 0
            }
            delay(400L)
        }
        return null
    }

    private fun sampleVideoRegion(screenshot: Bitmap): IntArray? {
        var readable: Bitmap? = null
        return try {
            val pixels = if (screenshot.config == Bitmap.Config.HARDWARE) {
                screenshot.copy(Bitmap.Config.ARGB_8888, false).also { readable = it } ?: return null
            } else screenshot
            IntArray(144) { index ->
                val x = pixels.width * (22 + index % 12 * 4) / 100
                val y = pixels.height * (24 + index / 12 * 3) / 100
                val rgb = pixels.getPixel(x, y)
                (Color.red(rgb) * 3 + Color.green(rgb) * 6 + Color.blue(rgb)) / 10
            }
        } finally {
            readable?.recycle()
            screenshot.recycle()
        }
    }

    private fun mobileBytes(): Long {
        val rx = TrafficStats.getMobileRxBytes()
        val tx = TrafficStats.getMobileTxBytes()
        check(rx >= 0 && tx >= 0) { "Mobile counters are unavailable" }
        return rx + tx
    }

    private fun instagramNodes(): List<Node> {
        val root = ui.rootInActiveWindow ?: return emptyList()
        if (root.packageName?.toString() != PACKAGE) return emptyList()
        return buildList {
            fun visit(source: AccessibilityNodeInfo, depth: Int) {
                if (depth > 35 || size >= 350) return
                if (source.isVisibleToUser) {
                    val bounds = Rect().also(source::getBoundsInScreen)
                    val id = source.viewIdResourceName?.substringAfterLast('/').orEmpty()
                    val identity = if (id == "row_feed_photo_profile_name")
                        (source.text ?: source.contentDescription)?.toString()?.hashCode() else null
                    add(Node(id, bounds, identity, source.isSelected,
                        id.contains("refresh") && (id.contains("spinner") || id.contains("progress"))))
                }
                repeat(source.childCount) { source.getChild(it)?.let { child -> visit(child, depth + 1) } }
            }
            visit(root, 0)
        }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private data class Node(
        val id: String, val bounds: Rect, val identity: Int?, val selected: Boolean, val refreshing: Boolean
    )

    private companion object {
        const val PACKAGE = "com.instagram.android"
        const val DEFAULT_MOBILE_BUDGET_MIB = 36L
    }
}
