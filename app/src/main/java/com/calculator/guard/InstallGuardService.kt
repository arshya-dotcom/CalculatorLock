package com.calculator.guard

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class InstallGuardService : AccessibilityService() {

    private var lastActionAt = 0L
    private var attempts = 0
    private var visited = 0
    private var pendingMarketPackage: String? = null
    private var pendingMarketUntil = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val pendingMarketCheck = object : Runnable {
        override fun run() {
            val pkg = pendingMarketPackage ?: return
            if (SystemClock.uptimeMillis() >= pendingMarketUntil) {
                val rootPackage = rootInActiveWindow?.packageName?.toString()?.lowercase()
                if (rootPackage == pkg) performGlobalAction(GLOBAL_ACTION_BACK)
                clearPendingMarketInstall()
                return
            }
            if (!tryCancelPendingMarketInstall()) handler.postDelayed(this, 100L)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!Prefs.isLocked(this)) return

        val type = event.eventType
        val pkg = event.packageName?.toString() ?: return
        if (!isInstallerPackage(pkg)) return

        if (isMarketPackage(pkg) &&
            type == AccessibilityEvent.TYPE_VIEW_CLICKED &&
            isInstallAction(event)
        ) {
            pendingMarketPackage = pkg.lowercase()
            pendingMarketUntil = SystemClock.uptimeMillis() + MARKET_CANCEL_WINDOW_MS
            attempts = 0
            handler.removeCallbacks(pendingMarketCheck)
            if (!tryCancelPendingMarketInstall()) {
                blockInstaller()
                handler.postDelayed(pendingMarketCheck, 100L)
            }
            return
        }

        if (isMarketPackage(pkg) && pendingMarketPackage == pkg.lowercase()) {
            if (tryCancelPendingMarketInstall()) return
        }

        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val maxAttempts = if (isMarketPackage(pkg)) 30 else 6
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            attempts = 0
        } else {
            if (attempts >= maxAttempts) return
        }

        val now = SystemClock.uptimeMillis()
        if (now - lastActionAt < 200) return
        lastActionAt = now
        attempts++

        blockInstaller()
    }

    override fun onInterrupt() {}

    private fun isInstallerPackage(pkg: String): Boolean {
        val normalized = pkg.lowercase()
        return normalized.contains("installer") ||
            isPermissionControllerPackage(normalized) ||
            isMarketPackage(normalized)
    }

    private fun isPermissionControllerPackage(pkg: String): Boolean =
        pkg.lowercase().contains("permissioncontroller")

    private fun isMarketPackage(pkg: String): Boolean =
        pkg.lowercase() in MARKET_PACKAGES

    private fun isInstallAction(event: AccessibilityEvent): Boolean {
        val text = (event.text.joinToString(" ") + " " +
            (event.contentDescription?.toString() ?: ""))
            .replace("\u200c", "")
            .lowercase()
        if (text.contains("uninstall") || text.contains("حذف") || text.contains("卸载")) {
            return false
        }
        return text.contains("install") || text.contains("نصب") ||
            text.contains("بهروزرسانی") || text.contains("بروزرسانی") ||
            text.contains("update") || text.contains("download") ||
            text.contains("دانلود") || text.contains("دریافت")
    }

    private fun tryCancelPendingMarketInstall(): Boolean {
        val pkg = pendingMarketPackage ?: return false
        if (SystemClock.uptimeMillis() >= pendingMarketUntil) return false
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString()?.lowercase() != pkg) return false

        visited = 0
        val cancel = findCancel(root, 0) ?: return false
        if (!click(cancel)) return false
        clearPendingMarketInstall()
        return true
    }

    private fun clearPendingMarketInstall() {
        pendingMarketPackage = null
        pendingMarketUntil = 0L
        handler.removeCallbacks(pendingMarketCheck)
    }

    private fun blockInstaller() {
        val root = rootInActiveWindow ?: return
        val rootPkg = root.packageName?.toString() ?: return
        if (!isInstallerPackage(rootPkg)) return

        val isMarket = isMarketPackage(rootPkg)
        val requiresCancel = isMarket || isPermissionControllerPackage(rootPkg)
        visited = 0
        val scan = ScanResult()
        scanTexts(root, scan, 0)
        if (scan.uninstall && !isMarket) return
        if (!scan.install) return

        visited = 0
        val cancel = findCancel(root, 0)
        if (requiresCancel && cancel == null) return
        if (cancel != null && click(cancel)) {
            if (isMarket) clearPendingMarketInstall()
            return
        }

        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private class ScanResult {
        var install = false
        var uninstall = false
    }

    private fun scanTexts(node: AccessibilityNodeInfo, result: ScanResult, depth: Int) {
        if (depth > 50 || visited > 800) return
        visited++

        val text = ((node.text?.toString() ?: "") + " " +
            (node.contentDescription?.toString() ?: ""))
            .replace("\u200c", "")
            .lowercase()

        if (text.isNotBlank()) {
            val isUninstall = text.contains("uninstall") ||
                text.contains("حذف") ||
                text.contains("卸载")
            if (isUninstall) result.uninstall = true
            val isInstall = !isUninstall && (
                text.contains("install") ||
                    text.contains("نصب") ||
                    text.contains("بهروزرسانی") ||
                    text.contains("بروزرسانی") ||
                    text.contains("update") ||
                    text.contains("download") ||
                    text.contains("دانلود") ||
                    text.contains("دریافت")
                )
            if (isInstall) result.install = true
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            scanTexts(child, result, depth + 1)
        }
    }

    private fun findCancel(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 50 || visited > 800) return null
        visited++

        val id = node.viewIdResourceName
        if (id != null) {
            if (id.endsWith("/cancel_button") ||
                id.endsWith("/button2") ||
                id == "android:id/button2"
            ) {
                if (node.isVisibleToUser) return node
            }
        }

        val text = (node.text?.toString() ?: "")
            .replace("\u200c", "")
            .trim()
            .lowercase()
        val description = (node.contentDescription?.toString() ?: "")
            .replace("\u200c", "")
            .trim()
            .lowercase()
        if (node.isVisibleToUser && (text in CANCEL_TEXTS || description in CANCEL_TEXTS)) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findCancel(child, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun click(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var hops = 0
        while (current != null && hops < 4) {
            if (current.isClickable && current.isEnabled) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            hops++
        }
        return false
    }

    companion object {
        private const val MARKET_CANCEL_WINDOW_MS = 5_000L

        private val MARKET_PACKAGES = setOf(
            "ir.mservices.market",
            "com.farsitel.bazaar",
            "com.android.vending"
        )

        private val CANCEL_TEXTS = setOf(
            "cancel",
            "cancel download",
            "cancel install",
            "cancel update",
            "انصراف",
            "لغو",
            "لغو دانلود",
            "لغو نصب",
            "لغو دریافت",
            "بازگشت",
            "خیر",
            "no",
            "don't install",
            "do not install",
            "don't install app",
            "إلغاء",
            "الغاء"
        )
    }
}
