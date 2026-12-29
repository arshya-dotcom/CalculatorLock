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
import android.widget.Toast

class GuardSettingsActivity : Activity() {

    private lateinit var statusView: TextView
    private lateinit var lockView: TextView
    private lateinit var toggleButton: Button
    private lateinit var vpnStatusView: TextView
    private lateinit var vpnButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_guard)

        statusView = findViewById(R.id.serviceStatus)
        lockView = findViewById(R.id.lockStatus)
        toggleButton = findViewById(R.id.toggleLock)
        vpnStatusView = findViewById(R.id.vpnStatus)
        vpnButton = findViewById(R.id.vpnButton)

        findViewById<Button>(R.id.openAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        toggleButton.setOnClickListener {
            val locked = !Prefs.isLocked(this)
            Prefs.setLocked(this, locked)
            if (locked) {
                requestStoreBlock()
            } else {
                StoreVpnManager.stop(this)
            }
            refresh()
        }
        vpnButton.setOnClickListener {
            if (StoreVpnManager.isPrepared(this)) {
                if (!StoreVpnManager.start(this)) {
                    Toast.makeText(this, R.string.vpn_permission_denied, Toast.LENGTH_LONG).show()
                }
            } else {
                requestStoreBlock()
            }
            refresh()
        }
    }

    private fun requestStoreBlock() {
        val prepare = StoreVpnManager.prepareIntent(this)
        if (prepare != null) {
            startActivityForResult(prepare, REQUEST_VPN)
        } else {
            StoreVpnManager.start(this)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_VPN) {
            if (resultCode == RESULT_OK) {
                StoreVpnManager.start(this)
            } else {
                Toast.makeText(this, R.string.vpn_permission_denied, Toast.LENGTH_LONG).show()
            }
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

        val prepared = StoreVpnManager.isPrepared(this)
        vpnStatusView.text = when {
            !prepared -> getString(R.string.vpn_no_permission)
            StoreVpnManager.isBlockingActive() -> getString(R.string.vpn_on)
            else -> getString(R.string.vpn_off)
        }
        vpnButton.text = getString(
            if (prepared) R.string.vpn_enable_button else R.string.vpn_grant_button
        )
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

    companion object {
        private const val REQUEST_VPN = 1002
    }
}
