package com.simats.sehatsethu

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.CountDownTimer
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.Patterns
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.setPadding
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.simats.sehatsethu.roles.admin.AdminActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CreateAccountActivity : BaseActivity() {

    private lateinit var role: Role

    private lateinit var tvRolePill: TextView
    private lateinit var etFullname: EditText
    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var etConfirm: EditText
    private lateinit var btnCreate: AppCompatButton
    private lateinit var tvSignin: TextView
    private lateinit var btnBack: ImageView

    private lateinit var progressOverlay: FrameLayout

    // OTP UI insertion points
    private var otpHostParent: ViewGroup? = null
    private var otpAnchorView: View? = null

    private var otpBlock: LinearLayout? = null
    private var otpEdits: MutableList<EditText> = mutableListOf()
    private var btnSendOtp: MaterialButton? = null
    private var btnVerifyOtp: AppCompatButton? = null
    private var tvResend: TextView? = null
    private var tvOtpSubtitle: TextView? = null
    private var timer: CountDownTimer? = null

    private var otpSent = false
    private var otpVerified = false
    private var otpEmailTarget: String = ""

    // token comes from verify endpoint
    private var signupToken: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_account)
        supportActionBar?.hide()

        role = RoleResolver.resolve(this, savedInstanceState)
        RoleResolver.persist(this, role)

        tvRolePill = findViewById(R.id.tv_role_pill)
        etFullname = findViewById(R.id.et_fullname)
        etEmail = findViewById(R.id.et_email)
        etPassword = findViewById(R.id.et_password)
        etConfirm = findViewById(R.id.et_confirm_password)
        btnCreate = findViewById(R.id.btn_create_account)
        tvSignin = findViewById(R.id.tv_signin)
        btnBack = findViewById(R.id.btn_back)

        tvRolePill.text = getString(R.string.signup_role_pill_format, roleLabel(role))

        makeReadable(etFullname)
        makeReadable(etEmail)
        makeReadable(etPassword)
        makeReadable(etConfirm)

        setupLoadingOverlay()

        btnBack.setOnClickListener { goLoginSameRole() }
        tvSignin.setOnClickListener { goLoginSameRole() }

        btnCreate.isEnabled = false
        btnCreate.alpha = 0.6f
        btnCreate.setOnClickListener { createAccount() }

        addSendOtpButtonInsideEmail()

        etEmail.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val email = etEmail.text?.toString()?.trim().orEmpty()
                if (otpEmailTarget.isNotBlank() && otpEmailTarget != email) resetOtpState()
            }
        })
    }

    override fun onDestroy() {
        timer?.cancel()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(NavKeys.EXTRA_ROLE, role.id)
        super.onSaveInstanceState(outState)
    }

    private fun validateSignupFieldsOrShow(): Triple<String, String, String>? {
        val fullName = etFullname.text?.toString()?.trim().orEmpty()
        val pass = etPassword.text?.toString()?.trim().orEmpty()
        val confirm = etConfirm.text?.toString()?.trim().orEmpty()

        if (fullName.isBlank()) {
            toastBL(getString(R.string.err_fullname_required), isError = true)
            return null
        }
        if (pass.length < 6) {
            toastBL(getString(R.string.err_password_min), isError = true)
            return null
        }
        if (pass != confirm) {
            toastBL(getString(R.string.err_password_mismatch), isError = true)
            return null
        }
        return Triple(fullName, pass, confirm)
    }

    private fun setupLoadingOverlay() {
        val root = findViewById<View>(android.R.id.content) as ViewGroup

        progressOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            setBackgroundColor(Color.TRANSPARENT)
            isClickable = true
            isFocusable = true

            val spinner = CircularProgressIndicator(this@CreateAccountActivity).apply {
                isIndeterminate = true
                indicatorSize = dp(36)
                trackThickness = dp(3)
                setIndicatorColor(Color.parseColor("#059669"))
                trackColor = 0xFFE2E8F0.toInt()
            }

            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER }

            addView(spinner, lp)
        }

        root.addView(
            progressOverlay,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun setLoading(loading: Boolean) {
        if (loading) {
            progressOverlay.visibility = View.VISIBLE
            progressOverlay.animate().cancel()
            progressOverlay.animate().alpha(1f).setDuration(120).start()
        } else {
            progressOverlay.animate().cancel()
            progressOverlay.animate().alpha(0f).setDuration(120).withEndAction {
                progressOverlay.visibility = View.GONE
            }.start()
        }

        etFullname.isEnabled = !loading
        etEmail.isEnabled = !loading && !otpSent && !otpVerified
        etPassword.isEnabled = !loading
        etConfirm.isEnabled = !loading
        tvSignin.isEnabled = !loading
        btnBack.isEnabled = !loading

        btnSendOtp?.isEnabled = !loading && !otpSent && !otpVerified
        btnVerifyOtp?.isEnabled = !loading && otpSent && !otpVerified && isOtpFilled()

        btnCreate.isEnabled = !loading && otpVerified && signupToken.isNotBlank()
        btnCreate.alpha = if (btnCreate.isEnabled) 1f else 0.6f
    }

    private fun toastBL(message: String, isError: Boolean = false) {
        val bg = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(if (isError) 0xFF111827.toInt() else 0xFF0F172A.toInt())
        }

        val tv = TextView(this).apply {
            text = message
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = bg
            maxLines = 3
            gravity = Gravity.CENTER
        }

        Toast(this).apply {
            duration = Toast.LENGTH_SHORT
            view = tv
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, dp(90))
        }.show()
    }

    private fun addSendOtpButtonInsideEmail() {
        val parent = etEmail.parent as? ViewGroup ?: return
        val index = parent.indexOfChild(etEmail)
        val oldLp = etEmail.layoutParams

        parent.removeView(etEmail)

        val wrapper = FrameLayout(this).apply { layoutParams = oldLp }
        wrapper.addView(
            etEmail,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        etEmail.setPadding(etEmail.paddingLeft, etEmail.paddingTop, dp(132), etEmail.paddingBottom)

        val brand = Color.parseColor("#059669")

        val sendBtn = MaterialButton(this).apply {
            text = getString(R.string.otp_send)
            isAllCaps = false
            includeFontPadding = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            minHeight = dp(40)
            minimumHeight = dp(40)
            setPadding(dp(12), dp(2), dp(12), dp(2))
            cornerRadius = dp(20)
            setTextColor(brand)
            strokeWidth = dp(1)
            strokeColor = ColorStateList.valueOf(brand)
            backgroundTintList = ColorStateList.valueOf(Color.WHITE)
            setOnClickListener { sendOtp() }
        }

        val btnLp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(40)).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            marginEnd = dp(10)
        }
        wrapper.addView(sendBtn, btnLp)

        parent.addView(wrapper, index)

        otpHostParent = parent
        otpAnchorView = wrapper
        btnSendOtp = sendBtn
    }

    private fun sendOtp() {
        val email = etEmail.text?.toString()?.trim().orEmpty()

        if (email.isBlank()) {
            toastBL(getString(R.string.err_email_required), isError = true)
            return
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            toastBL(getString(R.string.err_email_invalid), isError = true)
            return
        }

        val fields = validateSignupFieldsOrShow() ?: return
        val (fullName, pass, _) = fields

        otpBlock?.visibility = View.GONE
        enableOtpInputs(false)

        setLoading(true)

        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) {
                AuthApi.registerSendOtp(fullName, email, pass, role)
            }

            setLoading(false)

            val j = res.json
            val ok = res.ok && (j?.optBoolean("ok", false) == true)
            if (!ok) {
                resetOtpState()
                val msg =
                    j?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: j?.optString("message")?.takeIf { it.isNotBlank() }
                        ?: res.errorMessage
                        ?: getString(R.string.otp_send_failed)
                toastBL(msg, isError = true)
                return@launch
            }

            otpSent = true
            otpVerified = false
            otpEmailTarget = email
            signupToken = ""

            btnSendOtp?.visibility = View.GONE
            etEmail.isEnabled = false

            ensureOtpUiBelowEmail(email)
            otpBlock?.visibility = View.VISIBLE
            otpEdits.forEach { it.setText(""); it.isEnabled = true }
            updateVerifyEnabled()

            otpBlock?.post { scrollToView(otpBlock!!) }

            otpEdits.firstOrNull()?.post {
                val first = otpEdits.firstOrNull() ?: return@post
                first.requestFocus()
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(first, InputMethodManager.SHOW_IMPLICIT)
            }

            startResendCountdown()
            toastBL(getString(R.string.otp_sent_toast, email))
        }
    }

    private fun verifyOtp() {
        val email = etEmail.text?.toString()?.trim().orEmpty()

        if (!otpSent || otpEmailTarget.isBlank()) {
            toastBL(getString(R.string.otp_verify_first), isError = true)
            return
        }
        if (email != otpEmailTarget) {
            toastBL(getString(R.string.err_email_changed_resend_otp), isError = true)
            return
        }

        val otp = otpEdits.joinToString("") { it.text?.toString()?.trim().orEmpty() }
        if (otp.length != 6) {
            toastBL(getString(R.string.otp_verify_first), isError = true)
            return
        }

        setLoading(true)
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) { AuthApi.verifyEmailOtp(email, role, otp) }
            setLoading(false)

            val j = res.json
            val ok = res.ok && (j?.optBoolean("ok", false) == true)
            if (!ok) {
                val msg =
                    j?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: j?.optString("message")?.takeIf { it.isNotBlank() }
                        ?: res.errorMessage
                        ?: getString(R.string.otp_send_failed)
                toastBL(msg, isError = true)
                return@launch
            }

            val token = (j?.optString("signup_token") ?: "").trim()
            if (token.isBlank()) {
                toastBL(getString(R.string.otp_send_failed), isError = true)
                resetOtpState()
                return@launch
            }

            otpVerified = true
            signupToken = token

            otpBlock?.visibility = View.GONE
            timer?.cancel()

            btnCreate.isEnabled = true
            btnCreate.alpha = 1f

            toastBL(getString(R.string.otp_verified_create_now))
        }
    }

    private fun createAccount() {
        val email = etEmail.text?.toString()?.trim().orEmpty()

        if (!otpVerified || signupToken.isBlank()) {
            toastBL(getString(R.string.otp_verify_first), isError = true)
            return
        }
        if (email != otpEmailTarget) {
            toastBL(getString(R.string.err_email_changed_resend_otp), isError = true)
            resetOtpState()
            return
        }

        val fields = validateSignupFieldsOrShow() ?: return
        val (fullName, pass, _) = fields

        setLoading(true)
        lifecycleScope.launch {

            // 1) Create user (OTP signup)
            val createRes = withContext(Dispatchers.IO) {
                AuthApi.registerCreateAccount(fullName, email, pass, role, signupToken)
            }

            val createJson = createRes.json
            val createdOk = createRes.ok && (createJson?.optBoolean("ok", false) == true)
            if (!createdOk) {
                setLoading(false)
                val msg =
                    createJson?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: createJson?.optString("message")?.takeIf { it.isNotBlank() }
                        ?: createRes.errorMessage
                        ?: getString(R.string.err_create_account_failed)
                toastBL(msg, isError = true)
                return@launch
            }

            // 2) Auto-login
            val loginRes = withContext(Dispatchers.IO) { AuthApi.login(email, pass, role) }
            val token = loginRes.json?.optString("token")?.trim().orEmpty()

            if (!(loginRes.ok && token.isNotBlank())) {
                setLoading(false)
                toastBL(getString(R.string.account_created_signin), isError = false)
                goLoginSameRole(prefillEmail = email)
                return@launch
            }

            //  Save token/session
            AppPrefs.setToken(this@CreateAccountActivity, token)
            RoleResolver.persist(this@CreateAccountActivity, role)

            //  At signup everyone starts PENDING + profile not completed
            AppPrefs.setAdminVerificationStatus(this@CreateAccountActivity, "PENDING")
            AppPrefs.setAdminVerificationReason(this@CreateAccountActivity, null)
            AppPrefs.setProfileCompleted(this@CreateAccountActivity, false)

            AppPrefs.clearDoctorApplicationNo(this@CreateAccountActivity)
            AppPrefs.clearPharmacistApplicationNo(this@CreateAccountActivity)

            //  Navigate: PATIENT goes to PatientRegistration
            val next = when (role) {
                Role.DOCTOR -> Intent(this@CreateAccountActivity, DoctorRegistrationActivity::class.java)
                Role.PHARMACIST -> Intent(this@CreateAccountActivity, PharmacistRegistrationActivity::class.java)
                Role.PATIENT -> Intent(this@CreateAccountActivity, PatientRegistrationActivity::class.java)
                Role.ADMIN -> Intent(this@CreateAccountActivity, com.simats.sehatsethu.roles.admin.AdminActivity::class.java)
            }.also { RoleResolver.putRole(it, role) }

            setLoading(false)
            goNext(next, finishThis = true)
        }
    }


    private fun resendOtp() {
        if (otpVerified) return
        val email = otpEmailTarget
        if (email.isBlank()) return

        val fields = validateSignupFieldsOrShow() ?: return
        val (fullName, pass, _) = fields

        setLoading(true)
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) {
                AuthApi.registerSendOtp(fullName, email, pass, role)
            }
            setLoading(false)

            val j = res.json
            val ok = res.ok && (j?.optBoolean("ok", false) == true)
            if (!ok) {
                val msg =
                    j?.optString("error")?.takeIf { it.isNotBlank() }
                        ?: j?.optString("message")?.takeIf { it.isNotBlank() }
                        ?: res.errorMessage
                        ?: getString(R.string.otp_resend_failed)
                toastBL(msg, isError = true)
                return@launch
            }

            ensureOtpUiBelowEmail(email)
            otpBlock?.visibility = View.VISIBLE
            otpEdits.forEach { it.setText(""); it.isEnabled = true }
            updateVerifyEnabled()

            startResendCountdown()
            toastBL(getString(R.string.otp_resent_toast, email))
        }
    }

    private fun ensureOtpUiBelowEmail(email: String) {
        if (otpBlock != null) {
            tvOtpSubtitle?.text = getString(R.string.otp_sent_to, email)
            return
        }

        val host = otpHostParent ?: return
        val anchor = otpAnchorView ?: return

        val anchorIndex = host.indexOfChild(anchor)
        if (anchorIndex < 0) return
        val insertIndex = (anchorIndex + 1).coerceAtMost(host.childCount)

        fun blockBg(): GradientDrawable = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(Color.WHITE)
            setStroke(dp(1), 0xFFE2E8F0.toInt())
        }
        fun otpBoxBg(stroke: Int): GradientDrawable = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(Color.WHITE)
            setStroke(dp(2), stroke)
        }

        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = blockBg()
            setPadding(dp(14))
            visibility = View.GONE
        }

        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = dp(20)
            rightMargin = dp(20)
            topMargin = dp(12)
        }

        val title = TextView(this).apply {
            text = getString(R.string.otp_enter_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(0xFF0F172A.toInt())
        }

        val subtitle = TextView(this).apply {
            text = getString(R.string.otp_sent_to, email)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(0xFF64748B.toInt())
        }
        tvOtpSubtitle = subtitle

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val edits = MutableList(6) { idx ->
            EditText(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(54)).apply {
                    if (idx != 0) leftMargin = dp(10)
                }
                background = otpBoxBg(0xFFCBD5E1.toInt())
                gravity = Gravity.CENTER
                inputType = InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(InputFilter.LengthFilter(1))
                textSize = 18f
                setTextColor(0xFF0F172A.toInt())
                setHintTextColor(0xFF94A3B8.toInt())
                hint = "•"
                isEnabled = false
                isFocusableInTouchMode = true
            }
        }

        edits.forEachIndexed { idx, et ->
            et.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (s?.length == 1 && idx < edits.lastIndex) edits[idx + 1].requestFocus()
                    updateVerifyEnabled()
                }
            })

            et.setOnFocusChangeListener { _, hasFocus ->
                val stroke = if (et.isEnabled && hasFocus) Color.parseColor("#059669") else 0xFFCBD5E1.toInt()
                (et.background as? GradientDrawable)?.setStroke(dp(2), stroke)
            }

            et.setOnKeyListener { v, keyCode, event ->
                if (keyCode == KeyEvent.KEYCODE_DEL && event.action == KeyEvent.ACTION_DOWN) {
                    val cur = v as EditText
                    if (cur.text.isNullOrEmpty() && idx > 0) {
                        edits[idx - 1].requestFocus()
                        edits[idx - 1].setSelection(edits[idx - 1].text?.length ?: 0)
                        updateVerifyEnabled()
                        return@setOnKeyListener true
                    }
                }
                false
            }

            row.addView(et)
        }

        val verifyBtn = AppCompatButton(this).apply {
            text = getString(R.string.otp_verify)
            setTextColor(Color.WHITE)
            background = getDrawable(R.drawable.bg_continue_btn)
            isEnabled = false
            alpha = 0.6f
            setOnClickListener { verifyOtp() }
        }

        val resend = TextView(this).apply {
            text = getString(R.string.otp_resend_in, 60)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(dp(8))
            setTextColor(Color.parseColor("#059669"))
            isEnabled = false
            alpha = 0.6f
            setOnClickListener { resendOtp() }
        }

        block.addView(title)
        block.addView(subtitle)
        block.addView(
            row,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10)
            }
        )
        block.addView(
            verifyBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply {
                topMargin = dp(12)
            }
        )
        block.addView(resend)

        host.addView(block, insertIndex, lp)

        otpBlock = block
        otpEdits = edits
        btnVerifyOtp = verifyBtn
        tvResend = resend
    }

    private fun enableOtpInputs(enable: Boolean) {
        otpEdits.forEach { it.isEnabled = enable }
        updateVerifyEnabled()
    }

    private fun isOtpFilled(): Boolean {
        if (otpEdits.size != 6) return false
        return otpEdits.all { (it.text?.toString()?.trim().orEmpty()).length == 1 }
    }

    private fun updateVerifyEnabled() {
        val enable = otpSent && !otpVerified && isOtpFilled()
        btnVerifyOtp?.isEnabled = enable
        btnVerifyOtp?.alpha = if (enable) 1f else 0.6f
    }

    private fun resetOtpState() {
        otpSent = false
        otpVerified = false
        otpEmailTarget = ""
        signupToken = ""

        timer?.cancel()

        otpEdits.forEach { it.setText(""); it.isEnabled = false }
        btnVerifyOtp?.isEnabled = false
        btnVerifyOtp?.alpha = 0.6f

        tvResend?.isEnabled = false
        tvResend?.alpha = 0.6f

        otpBlock?.visibility = View.GONE

        btnSendOtp?.visibility = View.VISIBLE
        btnSendOtp?.isEnabled = true

        etEmail.isEnabled = true

        btnCreate.isEnabled = false
        btnCreate.alpha = 0.6f
    }

    private fun startResendCountdown() {
        tvResend?.isEnabled = false
        tvResend?.alpha = 0.6f
        timer?.cancel()

        timer = object : CountDownTimer(60_000, 1_000) {
            override fun onTick(ms: Long) {
                val sec = (ms / 1000).toInt()
                tvResend?.text = getString(R.string.otp_resend_in, sec)
            }

            override fun onFinish() {
                tvResend?.text = getString(R.string.otp_resend_now)
                tvResend?.isEnabled = true
                tvResend?.alpha = 1f
            }
        }.start()
    }

    private fun scrollToView(target: View) {
        fun findScroll(v: View): android.widget.ScrollView? {
            if (v is android.widget.ScrollView) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    val found = findScroll(v.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }

        val root = findViewById<ViewGroup>(android.R.id.content)
        val scroll = findScroll(root) ?: return

        scroll.post {
            val y = target.top
            scroll.smoothScrollTo(0, y - dp(16))
        }
    }

    private fun goLoginSameRole(prefillEmail: String? = null) {
        val i = RoleResolver.putRole(Intent(this, LoginActivity::class.java), role).apply {
            if (!prefillEmail.isNullOrBlank()) putExtra(LoginActivity.EXTRA_EMAIL_PREFILL, prefillEmail)
        }
        goNext(i, finishThis = true)
    }

    private fun roleLabel(role: Role): String = when (role) {
        Role.PATIENT -> getString(R.string.role_patient)
        Role.DOCTOR -> getString(R.string.role_doctor)
        Role.PHARMACIST -> getString(R.string.role_pharmacist)
        Role.ADMIN -> getString(R.string.role_admin)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun makeReadable(et: EditText) {
        et.setTextColor(0xFF0F172A.toInt())
        et.setHintTextColor(0xFF94A3B8.toInt())
    }
}
