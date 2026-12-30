package com.calculator.guard

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.widget.TextView
import android.widget.Toast
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

class MainActivity : Activity() {

    private lateinit var resultView: TextView
    private lateinit var expressionView: TextView

    private var display = "0"
    private var accumulator: Double? = null
    private var pendingOp: Char? = null
    private var freshOperand = true
    private var justEvaluated = false

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        resultView = findViewById(R.id.result)
        expressionView = findViewById(R.id.expression)

        val keyIds = listOf(
            R.id.key0, R.id.key1, R.id.key2, R.id.key3, R.id.key4,
            R.id.key5, R.id.key6, R.id.key7, R.id.key8, R.id.key9,
            R.id.keyDot, R.id.keyClear, R.id.keyBack,
            R.id.keyPlus, R.id.keyMinus, R.id.keyMul, R.id.keyDiv, R.id.keyEq
        )
        for (id in keyIds) {
            findViewById<View>(id).setOnClickListener { v -> onKey(v) }
        }

        resultView.setOnLongClickListener {
            startActivity(Intent(this, GuardSettingsActivity::class.java))
            true
        }

        render()

        if (Prefs.isLocked(this) && StoreVpnManager.isPrepared(this)) {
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
        }
    }

    private fun onKey(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        val key = v.tag as? String ?: return
        when (key) {
            "0", "1", "2", "3", "4", "5", "6", "7", "8", "9" -> onDigit(key[0])
            "." -> onDot()
            "C" -> resetAll()
            "B" -> onBackspace()
            "+", "-", "×", "÷" -> onOperator(key[0])
            "=" -> onEquals()
        }
        render()
    }

    private fun onDigit(d: Char) {
        if (display == ERROR) resetAll()
        if (justEvaluated) {
            display = d.toString()
            accumulator = null
            pendingOp = null
            freshOperand = false
            justEvaluated = false
            return
        }
        if (freshOperand) {
            display = d.toString()
            freshOperand = false
            return
        }
        if (display == "0") {
            display = d.toString()
        } else if (display.length < 15) {
            display += d
        }
    }

    private fun onDot() {
        if (display == ERROR) resetAll()
        if (justEvaluated) {
            display = "0."
            accumulator = null
            pendingOp = null
            freshOperand = false
            justEvaluated = false
            return
        }
        if (freshOperand) {
            display = "0."
            freshOperand = false
            return
        }
        if (!display.contains('.')) {
            display += "."
        }
    }

    private fun onBackspace() {
        if (display == ERROR) {
            resetAll()
            return
        }
        if (justEvaluated) {
            resetAll()
            return
        }
        if (freshOperand) return
        display = if (display.length <= 1) "0" else display.dropLast(1)
    }

    private fun onOperator(op: Char) {
        if (display == ERROR) return
        val value = display.toDoubleOrNull() ?: return
        if (pendingOp != null && !freshOperand) {
            val result = compute(accumulator ?: 0.0, value, pendingOp!!)
            if (result.isNaN() || result.isInfinite()) {
                display = ERROR
                accumulator = null
                pendingOp = null
                freshOperand = true
                justEvaluated = true
                return
            }
            accumulator = result
            display = format(result)
        } else {
            accumulator = value
        }
        pendingOp = op
        freshOperand = true
        justEvaluated = false
    }

    private fun onEquals() {
        if (display == ERROR) {
            resetAll()
            return
        }
        if (pendingOp == null) {
            if (!justEvaluated && !freshOperand && display == SECRET_CODE) {
                toggleGuard()
            }
            freshOperand = true
            justEvaluated = true
            return
        }
        val value = display.toDoubleOrNull() ?: return
        val result = compute(accumulator ?: 0.0, value, pendingOp!!)
        display = format(result)
        accumulator = null
        pendingOp = null
        freshOperand = true
        justEvaluated = true
    }

    private fun toggleGuard() {
        val wasLocked = Prefs.isLocked(this)
        if (!wasLocked && !isGuardServiceEnabled()) {
            Toast.makeText(this, R.string.service_off, Toast.LENGTH_LONG).show()
            startActivity(Intent(this, GuardSettingsActivity::class.java))
            return
        }

        Prefs.setLocked(this, !wasLocked)
        if (wasLocked) {
            StoreVpnManager.stop(this)
            Toast.makeText(this, R.string.guard_unlocked_toast, Toast.LENGTH_SHORT).show()
            // Verify shortly after that the VPN is really gone; stop it again
            // if the system restarted the service in the meantime.
            handler.postDelayed({
                if (!Prefs.isLocked(this) && StoreVpnManager.isBlockingActive()) {
                    StoreVpnManager.stop(this)
                }
            }, 600L)
        } else {
            requestStoreBlock()
            Toast.makeText(this, R.string.guard_locked_toast, Toast.LENGTH_SHORT).show()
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

    private fun resetAll() {
        display = "0"
        accumulator = null
        pendingOp = null
        freshOperand = true
        justEvaluated = false
    }

    private fun compute(a: Double, b: Double, op: Char): Double = when (op) {
        '+' -> a + b
        '-' -> a - b
        '×' -> a * b
        '÷' -> if (b == 0.0) Double.NaN else a / b
        else -> b
    }

    private fun format(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return ERROR
        val bd = BigDecimal(v)
            .round(MathContext(12, RoundingMode.HALF_UP))
            .stripTrailingZeros()
        val plain = bd.toPlainString()
        return if (plain.length <= 16) plain else bd.toString()
    }

    private fun render() {
        resultView.text = display
        val acc = accumulator
        expressionView.text =
            if (pendingOp != null && acc != null && !acc.isNaN() && !acc.isInfinite()) {
                format(acc) + " " + pendingOp
            } else {
                ""
            }
    }

    companion object {
        private const val SECRET_CODE = "1390"
        private const val ERROR = "Error"
        private const val REQUEST_VPN = 1001
    }
}
