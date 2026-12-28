package com.calculator.guard

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class InstallGuardService : AccessibilityService() {

    private var lastActionAt = 0L
    private var attempts = 0
    private var visited = 0

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (!Prefs.isLocked(this)) return

        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val pkg = event.packageName?.toString() ?: return
        if (!isInstallerPackage(pkg)) return

        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            attempts = 0
        } else {
            if (attempts >= 6) return
        }

        val now = SystemClock.uptimeMillis()
        if (now - lastActionAt < 200) return
        lastActionAt = now
        attempts++

        blockInstaller()
    }

    override fun onInterrupt() {}

    private fun isInstallerPackage(pkg: String): Boolean =
        pkg.lowercase().contains("packageinstaller")

    private fun blockInstaller() {
        val root = rootInActiveWindow ?: return
        val rootPkg = root.packageName?.toString() ?: return
        if (!isInstallerPackage(rootPkg)) return

        visited = 0
        val scan = ScanResult()
        scanTexts(root, scan, 0)
        if (scan.uninstall) return
        if (!scan.install) return

        visited = 0
        val cancel = findCancel(root, 0)
        if (cancel != null && click(cancel)) return

        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    private class ScanResult {
        var install = false
        var uninstall = false
    }

    private fun scanTexts(node: AccessibilityNodeInfo, result: ScanResult, depth: Int) {
        if (depth > 50 || visited > 800 || result.uninstall) return
        visited++

        val text = ((node.text?.toString() ?: "") + " " +
            (node.contentDescription?.toString() ?: "")).lowercase()

        if (text.isNotBlank()) {
            val isUninstall = text.contains("uninstall") ||
                text.contains("حذف") ||
                text.contains("卸载")
            if (isUninstall) {
                result.uninstall = true
                return
            }
            val isInstall = text.contains("install") ||
                text.contains("نصب") ||
                text.contains("بهروزرسانی") ||
                text.contains("update")
            if (isInstall) result.install = true
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            scanTexts(child, result, depth + 1)
            if (result.uninstall) return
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

        val text = node.text?.toString()?.trim()?.lowercase()
        if (!text.isNullOrEmpty() && text in CANCEL_TEXTS && node.isVisibleToUser) {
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
        private val CANCEL_TEXTS = setOf(
            "cancel",
            "انصراف",
            "لغو",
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
