package com.simats.sehatsethu.roles.patient

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.simats.sehatsethu.BaseActivity
import com.simats.sehatsethu.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class PaymentActivity : BaseActivity() {

    companion object {
        const val EXTRA_AMOUNT_INR = "amountInr"
        const val EXTRA_DOCTOR_NAME = "doctorName"
        const val EXTRA_DATE = "date"
        const val EXTRA_TIME = "time"
        const val EXTRA_CONSULT_TYPE = "consultTypeLabel"

        const val EXTRA_PAYMENT_ID = "paymentId"
        const val EXTRA_PAYMENT_METHOD = "paymentMethod"
    }

    private enum class Method { UPI, CARD, NETBANKING }

    private var amountInr: Long = 0L
    private var selectedMethod: Method = Method.UPI

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_payment)
        supportActionBar?.hide()

        amountInr = intent.getLongExtra(EXTRA_AMOUNT_INR, 0L).coerceAtLeast(0L)
        val doctorName = intent.getStringExtra(EXTRA_DOCTOR_NAME).orEmpty()
        val date = intent.getStringExtra(EXTRA_DATE).orEmpty()
        val time = intent.getStringExtra(EXTRA_TIME).orEmpty()
        val consultTypeLabel = intent.getStringExtra(EXTRA_CONSULT_TYPE).orEmpty()

        findViewById<ImageView>(R.id.ivBack).setOnClickListener { finish() }

        findViewById<TextView>(R.id.tvTitle).text = getString(R.string.payment_title)
        findViewById<TextView>(R.id.tvAmount).text = formatInr(amountInr)
        findViewById<TextView>(R.id.tvSecure).text = getString(R.string.secure_payment_note)

        val details = buildString {
            if (doctorName.isNotBlank()) append(doctorName).append(" • ")
            if (consultTypeLabel.isNotBlank()) append(consultTypeLabel).append(" • ")
            if (date.isNotBlank()) append(date).append(" • ")
            if (time.isNotBlank()) append(time)
        }.trim().trimEnd('•').trim()

        findViewById<TextView>(R.id.tvSummary).text =
            if (details.isNotBlank()) details else getString(R.string.appointment_summary)

        val rowUpi = findViewById<View>(R.id.rowUpi)
        val rowCard = findViewById<View>(R.id.rowCard)
        val rowNet = findViewById<View>(R.id.rowNetbanking)

        rowUpi.setOnClickListener { select(Method.UPI) }
        rowCard.setOnClickListener { select(Method.CARD) }
        rowNet.setOnClickListener { select(Method.NETBANKING) }

        select(Method.UPI)

        val btnPay = findViewById<MaterialButton>(R.id.btnPay)
        btnPay.text = getString(R.string.pay_button_amount, formatInr(amountInr))
        btnPay.setOnClickListener { onPayClicked() }
    }

    private fun select(m: Method) {
        selectedMethod = m

        val rowUpi = findViewById<View>(R.id.rowUpi)
        val rowCard = findViewById<View>(R.id.rowCard)
        val rowNet = findViewById<View>(R.id.rowNetbanking)

        val ckUpi = findViewById<ImageView>(R.id.ivCheckUpi)
        val ckCard = findViewById<ImageView>(R.id.ivCheckCard)
        val ckNet = findViewById<ImageView>(R.id.ivCheckNet)

        rowUpi.setBackgroundResource(if (m == Method.UPI) R.drawable.bg_pay_method_selected else R.drawable.bg_pay_method_unselected)
        rowCard.setBackgroundResource(if (m == Method.CARD) R.drawable.bg_pay_method_selected else R.drawable.bg_pay_method_unselected)
        rowNet.setBackgroundResource(if (m == Method.NETBANKING) R.drawable.bg_pay_method_selected else R.drawable.bg_pay_method_unselected)

        ckUpi.isVisible = (m == Method.UPI)
        ckCard.isVisible = (m == Method.CARD)
        ckNet.isVisible = (m == Method.NETBANKING)

        // Show relevant input panel
        findViewById<View>(R.id.panelUpi).isVisible = (m == Method.UPI)
        findViewById<View>(R.id.panelCard).isVisible = (m == Method.CARD)
        findViewById<View>(R.id.panelNet).isVisible = (m == Method.NETBANKING)
    }

    private fun onPayClicked() {
        if (amountInr <= 0L) {
            // nothing to pay, return success safely
            finishOk("PAY-FREE-${System.currentTimeMillis()}", methodName())
            return
        }

        if (!validate()) return

        val btnPay = findViewById<MaterialButton>(R.id.btnPay)
        val overlay = findViewById<View>(R.id.loadingOverlay)

        btnPay.isEnabled = false
        overlay.isVisible = true

        lifecycleScope.launch {
            // Simulated processing (replace with real gateway later)
            delay(900)

            overlay.isVisible = false
            btnPay.isEnabled = true

            vibrateSuccess()
            val pid = "PAY-${System.currentTimeMillis()}"
            Toast.makeText(this@PaymentActivity, getString(R.string.payment_success), Toast.LENGTH_SHORT).show()
            finishOk(pid, methodName())
        }
    }

    private fun validate(): Boolean {
        return when (selectedMethod) {
            Method.UPI -> {
                val et = findViewById<EditText>(R.id.etUpi)
                val v = et.text?.toString()?.trim().orEmpty()
                if (v.isBlank() || !v.contains("@")) {
                    et.error = getString(R.string.enter_valid_upi)
                    false
                } else true
            }
            Method.CARD -> {
                val card = findViewById<EditText>(R.id.etCardNumber).text?.toString()?.replace(" ", "")?.trim().orEmpty()
                val name = findViewById<EditText>(R.id.etCardName).text?.toString()?.trim().orEmpty()
                val exp = findViewById<EditText>(R.id.etCardExpiry).text?.toString()?.trim().orEmpty()
                val cvv = findViewById<EditText>(R.id.etCardCvv).text?.toString()?.trim().orEmpty()

                if (card.length < 12) {
                    findViewById<EditText>(R.id.etCardNumber).error = getString(R.string.enter_valid_card)
                    return false
                }
                if (name.length < 2) {
                    findViewById<EditText>(R.id.etCardName).error = getString(R.string.enter_card_name)
                    return false
                }
                if (!exp.matches(Regex("""\d{2}/\d{2}"""))) {
                    findViewById<EditText>(R.id.etCardExpiry).error = getString(R.string.enter_valid_expiry)
                    return false
                }
                if (cvv.length < 3) {
                    findViewById<EditText>(R.id.etCardCvv).error = getString(R.string.enter_valid_cvv)
                    return false
                }
                true
            }
            Method.NETBANKING -> {
                val bank = findViewById<EditText>(R.id.etBank).text?.toString()?.trim().orEmpty()
                if (bank.length < 2) {
                    findViewById<EditText>(R.id.etBank).error = getString(R.string.enter_bank_name)
                    false
                } else true
            }
        }
    }

    private fun finishOk(paymentId: String, method: String) {
        val data = Intent()
        data.putExtra(EXTRA_PAYMENT_ID, paymentId)
        data.putExtra(EXTRA_PAYMENT_METHOD, method)
        setResult(RESULT_OK, data)
        finish()
    }

    private fun methodName(): String {
        return when (selectedMethod) {
            Method.UPI -> "UPI"
            Method.CARD -> "CARD"
            Method.NETBANKING -> "NETBANKING"
        }
    }

    private fun formatInr(amount: Long): String = "₹$amount"

    private fun vibrateSuccess() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(60, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
                @Suppress("DEPRECATION")
                v.vibrate(60)
            }
        } catch (_: Throwable) {}
    }
}
