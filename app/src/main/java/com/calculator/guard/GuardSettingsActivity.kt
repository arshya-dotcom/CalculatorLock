package com.calculator.guard

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.TextView

class GuardSettingsActivity : Activity() {

    private lateinit var statusView: TextView
    private lateinit var lockView: TextView
    private lateinit var toggleButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_guard)

        statusView = findViewById(R.id.serviceStatus)
        lockView = findViewById(R.id.lockStatus)
        toggleButton = findViewById(R.id.toggleLock)

        findViewById<Button>(R.id.openAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        toggleButton.setOnClickListener {
            Prefs.setLocked(this, !Prefs.isLocked(this))
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val enabled = isGuardServiceEnabled()
        statusView.text = getString(if (enabled) R.string.service_on else R.string.service_off)

        val locked = Prefs.isLocked(this)
        lockView.text = getString(if (locked) R.string.lock_on else R.string.lock_off)
        toggleButton.text = getString(if (locked) R.string.unlock_button else R.string.lock_button)
    }

    private fun isGuardServiceEnabled(): Boolean {
        val manager = getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            ?: return false
        val services = manager.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        )
        return services.any {
            val info = it.resolveInfo?.serviceInfo ?: return@any false
            info.packageName == packageName && info.name == InstallGuardService::class.java.name
        }
    }
}
