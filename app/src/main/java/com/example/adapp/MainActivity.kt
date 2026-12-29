package com.example.adapp

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.ironsource.mediationsdk.IronSource
import com.ironsource.mediationsdk.adunit.adapter.utility.AdInfo
import com.ironsource.mediationsdk.logger.IronSourceError
import com.ironsource.mediationsdk.model.Placement
import com.ironsource.mediationsdk.sdk.InitializationListener
import com.ironsource.mediationsdk.sdk.LevelPlayRewardedVideoListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private var isAdLoaded = false
    private var isSdkInitialized = false
    private var retryAttempt = 0
    private var cooldownTimer: CountDownTimer? = null
    private val retryHandler = Handler(Looper.getMainLooper())

    private lateinit var tvPoints: TextView
    private lateinit var tvDailyCount: TextView
    private lateinit var tvStatus: TextView
    private lateinit var progressLoading: ProgressBar
    private lateinit var btnShowAd: Button
    private lateinit var btnDailyBonus: Button

    private val prefs by lazy {
        getSharedPreferences("ad_reward_prefs", Context.MODE_PRIVATE)
    }

    private val levelPlayAppKey = "2b02c5fa5"
    private val placementName = "Rewarded_Android"
    private val adminPin = "2026"

    private val cooldownMillis = 30_000L
    private val dayMs = 24 * 60 * 60 * 1000L

    private fun dailyLimit(): Int = prefs.getInt("daily_limit", 10).coerceAtLeast(1)
    private fun adRewardPoints(): Int = prefs.getInt("ad_reward_points", 1).coerceAtLeast(0)
    private fun dailyBonusPoints(): Int = prefs.getInt("daily_bonus_points", 5).coerceAtLeast(0)
    private fun redeemCostPoints(): Int = prefs.getInt("redeem_cost", 100).coerceAtLeast(1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvPoints = findViewById(R.id.tvPoints)
        tvDailyCount = findViewById(R.id.tvDailyCount)
        tvStatus = findViewById(R.id.tvStatus)
        progressLoading = findViewById(R.id.progressLoading)
        btnShowAd = findViewById(R.id.btnShowAd)
        btnDailyBonus = findViewById(R.id.btnDailyBonus)

        syncDailyCounter()
        renderStats()
        setupLevelPlayListeners()
        initLevelPlay()

        tvPoints.setOnLongClickListener {
            showAdminPinDialog()
            true
        }

        btnShowAd.setOnClickListener {
            syncDailyCounter()
            val todayCount = prefs.getInt("ads_today", 0)
            val limit = dailyLimit()
            if (todayCount >= limit) {
                tvStatus.text = "وصلت إلى الحد اليومي ($limit إعلانات)."
                return@setOnClickListener
            }

            val remainingCooldown = getRemainingCooldown()
            if (remainingCooldown > 0L) {
                tvStatus.text = "انتظر ${(remainingCooldown / 1000) + 1} ثانية قبل الإعلان التالي."
                return@setOnClickListener
            }

            if (isAdLoaded || IronSource.isRewardedVideoAvailable()) {
                btnShowAd.isEnabled = false
                isAdLoaded = false
                IronSource.showRewardedVideo(placementName)
            } else {
                progressLoading.visibility = View.VISIBLE
                tvStatus.text = "جاري التحقق من توفر إعلان المكافأة..."
                if (!isSdkInitialized) {
                    initLevelPlay()
                } else {
                    scheduleRetry()
                }
            }
        }

        btnDailyBonus.setOnClickListener {
            val now = System.currentTimeMillis()
            val lastBonus = prefs.getLong("last_daily_bonus", 0L)
            if (now - lastBonus < dayMs) {
                val hoursLeft = ((dayMs - (now - lastBonus)) / (60 * 60 * 1000L)) + 1
                tvStatus.text = "مكافأة اليوم مستلمة. عد بعد ~${hoursLeft} ساعة."
                return@setOnClickListener
            }
            val bonus = dailyBonusPoints()
            prefs.edit().putLong("last_daily_bonus", now).apply()
            addPoints(bonus, "مكافأة دخول يومي")
            tvStatus.text = "تمت إضافة مكافأة الدخول اليومي: +$bonus"
        }

        findViewById<Button>(R.id.btnHistory).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }

        findViewById<Button>(R.id.btnRedeem).setOnClickListener {
            startActivity(Intent(this, RedeemActivity::class.java))
        }
    }

    private fun showAdminPinDialog() {
        val input = EditText(this).apply {
            hint = "أدخل رمز المسؤول"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("دخول المسؤول")
            .setView(input)
            .setPositiveButton("دخول") { _, _ ->
                if (input.text.toString().trim() == adminPin) {
                    showAdminPanelDialog()
                } else {
                    Toast.makeText(this, "رمز المسؤول غير صحيح", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showAdminPanelDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 8)
        }

        fun makeField(label: String, currentValue: Int): EditText {
            container.addView(TextView(this).apply { text = label })
            return EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(currentValue.toString())
                container.addView(this)
            }
        }

        val etPoints = makeField("الرصيد الحالي:", prefs.getInt("points", 0))
        val etDailyLimit = makeField("الحد اليومي للإعلانات:", dailyLimit())
        val etAdReward = makeField("نقاط كل إعلان:", adRewardPoints())
        val etBonus = makeField("مكافأة الدخول اليومي:", dailyBonusPoints())
        val etRedeemCost = makeField("تكلفة الاستبدال:", redeemCostPoints())

        AlertDialog.Builder(this)
            .setTitle("لوحة تحكم المسؤول (محلي)")
            .setView(container)
            .setPositiveButton("حفظ") { _, _ ->
                val newPoints = etPoints.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: prefs.getInt("points", 0)
                val newLimit = etDailyLimit.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: dailyLimit()
                val newAdReward = etAdReward.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: adRewardPoints()
                val newBonus = etBonus.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: dailyBonusPoints()
                val newRedeem = etRedeemCost.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: redeemCostPoints()

                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
                val oldLog = prefs.getString("history_log", "") ?: ""
                val updatedLog = "[$stamp] تعديل مسؤول: الرصيد=$newPoints، الحد=$newLimit، الاستبدال=$newRedeem\n$oldLog"

                prefs.edit()
                    .putInt("points", newPoints)
                    .putInt("daily_limit", newLimit)
                    .putInt("ad_reward_points", newAdReward)
                    .putInt("daily_bonus_points", newBonus)
                    .putInt("redeem_cost", newRedeem)
                    .putString("history_log", updatedLog.take(4000))
                    .apply()

                renderStats()
                tvStatus.text = "تم حفظ إعدادات المسؤول."
            }
            .setNeutralButton("إجراءات المسؤول") { _, _ ->
                val actions = arrayOf("اعتماد التبديلات المعلقة", "تصفير عدّاد اليوم")
                AlertDialog.Builder(this)
                    .setTitle("إجراءات المسؤول")
                    .setItems(actions) { _, which ->
                        if (which == 0) {
                            showAdminSwapApprovalDialog()
                        } else {
                            prefs.edit().putInt("ads_today", 0).putLong("cooldown_until", 0L).apply()
                            btnShowAd.isEnabled = true
                            btnShowAd.text = "مشاهدة إعلان المكافأة"
                            renderStats()
                            tvStatus.text = "تم تصفير عدّاد إعلانات اليوم."
                        }
                    }
                    .show()
            }
            .setNeutralButton("اعتماد الكل") { _, _ ->
                approveAllPendingSwaps { msg ->
                    renderStats()
                    tvStatus.text = msg
                    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun setupLevelPlayListeners() {
        IronSource.setLevelPlayRewardedVideoListener(object : LevelPlayRewardedVideoListener {
            override fun onAdAvailable(adInfo: AdInfo) {
                runOnUiThread {
                    isAdLoaded = true
                    retryAttempt = 0
                    retryHandler.removeCallbacksAndMessages(null)
                    progressLoading.visibility = View.GONE
                    tvStatus.text = "الإعلان جاهز للمشاهدة"
                }
            }

            override fun onAdUnavailable() {
                runOnUiThread {
                    isAdLoaded = false
                    progressLoading.visibility = View.GONE
                    tvStatus.text = "لا يوجد إعلان متاح حالياً. جاري إعادة المحاولة..."
                    scheduleRetry()
                }
            }

            override fun onAdOpened(adInfo: AdInfo) {
                runOnUiThread {
                    isAdLoaded = false
                    progressLoading.visibility = View.GONE
                }
            }

            override fun onAdShowFailed(error: IronSourceError, adInfo: AdInfo) {
                runOnUiThread {
                    btnShowAd.isEnabled = true
                    isAdLoaded = false
                    progressLoading.visibility = View.GONE
                    tvStatus.text = "تعذر عرض الإعلان (${error.errorCode}): ${error.errorMessage}"
                    scheduleRetry()
                }
            }

            override fun onAdClicked(placement: Placement, adInfo: AdInfo) {}

            override fun onAdRewarded(placement: Placement, adInfo: AdInfo) {
                runOnUiThread {
                    val reward = adRewardPoints()
                    addPoints(reward, "إعلان مكافأة (LevelPlay)")
                    prefs.edit().putInt("ads_today", prefs.getInt("ads_today", 0) + 1).apply()
                    renderStats()
                    tvStatus.text = "تمت إضافة المكافأة: +$reward"
                }
            }

            override fun onAdClosed(adInfo: AdInfo) {
                runOnUiThread {
                    startCooldown()
                }
            }
        })
    }

    private fun initLevelPlay() {
        if (levelPlayAppKey.isBlank() || levelPlayAppKey == "YOUR_APP_KEY") {
            progressLoading.visibility = View.GONE
            tvStatus.text = "ضع App Key الخاص بـ LevelPlay في MainActivity.kt"
            return
        }
        if (!isOnline()) {
            progressLoading.visibility = View.GONE
            tvStatus.text = "لا يوجد اتصال بالإنترنت. جاري الانتظار..."
            scheduleRetry()
            return
        }

        progressLoading.visibility = View.VISIBLE
        tvStatus.text = "جاري تهيئة LevelPlay..."

        val userId = prefs.getString("lp_user_id", null) ?: run {
            val generated = java.util.UUID.randomUUID().toString()
            prefs.edit().putString("lp_user_id", generated).apply()
            generated
        }
        IronSource.setUserId(userId)

        IronSource.init(
            this,
            levelPlayAppKey,
            object : InitializationListener {
                override fun onInitializationComplete() {
                    runOnUiThread {
                        isSdkInitialized = true
                        retryAttempt = 0
                        if (IronSource.isRewardedVideoAvailable()) {
                            isAdLoaded = true
                            progressLoading.visibility = View.GONE
                            tvStatus.text = "الإعلان جاهز للمشاهدة"
                        } else {
                            tvStatus.text = "تمت التهيئة. جاري البحث عن إعلان..."
                            scheduleRetry()
                        }
                    }
                }
            },
            IronSource.AD_UNIT.REWARDED_VIDEO
        )
    }

    override fun onResume() {
        super.onResume()
        IronSource.onResume(this)
        syncDailyCounter()
        renderStats()
        if (getRemainingCooldown() > 0L) {
            startCooldown()
        }
        if (isSdkInitialized && IronSource.isRewardedVideoAvailable()) {
            isAdLoaded = true
            progressLoading.visibility = View.GONE
            tvStatus.text = "الإعلان جاهز للمشاهدة"
        }
    }

    override fun onPause() {
        IronSource.onPause(this)
        super.onPause()
    }

    override fun onDestroy() {
        cooldownTimer?.cancel()
        retryHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun currentDayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    private fun syncDailyCounter() {
        val today = currentDayKey()
        val savedDay = prefs.getString("ads_day_key", today)
        if (savedDay != today) {
            prefs.edit()
                .putString("ads_day_key", today)
                .putInt("ads_today", 0)
                .apply()
        }
    }

    private fun getRemainingCooldown(): Long {
        val until = prefs.getLong("cooldown_until", 0L)
        return (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    private fun startCooldown() {
        val target = System.currentTimeMillis() + cooldownMillis
        prefs.edit().putLong("cooldown_until", target).apply()
        cooldownTimer?.cancel()
        btnShowAd.isEnabled = false
        cooldownTimer = object : CountDownTimer(cooldownMillis, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                btnShowAd.text = "انتظر ${(millisUntilFinished / 1000) + 1} ث"
            }

            override fun onFinish() {
                btnShowAd.text = "مشاهدة إعلان المكافأة"
                btnShowAd.isEnabled = true
            }
        }.start()
    }

    private fun addPoints(amount: Int, reason: String) {
        val newTotal = (prefs.getInt("points", 0) + amount).coerceAtLeast(0)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        val oldLog = prefs.getString("history_log", "") ?: ""
        val updatedLog = "[$stamp] $reason: +$amount\n$oldLog"
        prefs.edit()
            .putInt("points", newTotal)
            .putString("history_log", updatedLog.take(4000))
            .apply()
        renderStats()
    }

    private fun renderStats() {
        val points = prefs.getInt("points", 0)
        val todayCount = prefs.getInt("ads_today", 0)
        val usdCents = prefs.getInt("usd_cents", 0)
        val usdText = String.format(java.util.Locale.US, "%.2f", usdCents / 100.0)
        val swapStatus = prefs.getString("last_swap_status", "") ?: ""
        tvPoints.text = if (swapStatus.isNotBlank()) {
            "الرصيد: $points | $$usdText ($swapStatus)"
        } else {
            "الرصيد: $points | $$usdText"
        }
        tvDailyCount.text = "إعلانات اليوم: $todayCount / ${dailyLimit()}"
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun scheduleRetry() {
        retryAttempt = (retryAttempt + 1).coerceAtMost(6)
        val delayMs = if (retryAttempt <= 5) retryAttempt * 8_000L else 30_000L
        retryHandler.removeCallbacksAndMessages(null)
        retryHandler.postDelayed({
            if (!isAdLoaded && !isFinishing && !isDestroyed) {
                if (!isOnline()) {
                    progressLoading.visibility = View.GONE
                    tvStatus.text = "لا يوجد اتصال بالإنترنت. جاري الانتظار..."
                    scheduleRetry()
                    return@postDelayed
                }
                if (!isSdkInitialized) {
                    initLevelPlay()
                } else if (IronSource.isRewardedVideoAvailable()) {
                    isAdLoaded = true
                    progressLoading.visibility = View.GONE
                    tvStatus.text = "الإعلان جاهز للمشاهدة"
                } else {
                    tvStatus.text = "لا يوجد إعلان متاح حالياً. إعادة محاولة..."
                    scheduleRetry()
                }
            }
        }, delayMs)
    }

    private fun showAdminSwapApprovalDialog() {
        val prefs = getSharedPreferences("ad_reward_prefs", android.content.Context.MODE_PRIVATE)
        val pendingRaw = prefs.getString("pending_swaps", "")?.trim().orEmpty()
        val pendingLines = pendingRaw.lines().filter { it.isNotBlank() }

        val summary = if (pendingLines.isEmpty()) {
            "لا توجد طلبات تبديل معلقة حالياً."
        } else {
            "الطلبات المعلقة (${pendingLines.size}):\n" +
                pendingLines.joinToString("\n") { line ->
                    val p = line.split(":")
                    val code = p.getOrElse(0) { "SWP" }
                    val cost = p.getOrElse(1) { "100" }
                    val cents = p.getOrElse(2) { "10" }.toIntOrNull() ?: 10
                    val usd = String.format(java.util.Locale.US, "%.2f", cents / 100.0)
                    "• $code | $cost نقطة -> $$usd"
                }
        }

        val builder = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("اعتماد تبديل النقاط اليدوي")
            .setMessage(summary)
            .setNegativeButton("إغلاق", null)

        if (pendingLines.isNotEmpty()) {
            builder.setPositiveButton("اعتماد أول طلب") { _, _ ->
                approveFirstPendingSwap { msg ->
                    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
                    onResume()
                }
            }
        }
        builder.show()
    }

    private fun approveFirstPendingSwap(onDone: (String) -> Unit) {
        val prefs = getSharedPreferences("ad_reward_prefs", android.content.Context.MODE_PRIVATE)
        val pendingRaw = prefs.getString("pending_swaps", "")?.trim().orEmpty()
        if (pendingRaw.isEmpty()) {
            onDone("لا يوجد طلب تبديل معلق.")
            return
        }

        val lines = pendingRaw.lines().filter { it.isNotBlank() }.toMutableList()
        val first = lines.removeAt(0)
        val parts = first.split(":")
        if (parts.size < 3) {
            onDone("صيغة الطلب غير صالحة.")
            return
        }

        val code = parts[0]
        val cost = parts[1].toIntOrNull() ?: 100
        val addCents = parts[2].toIntOrNull() ?: 10

        val currentPoints = prefs.getInt("points", 0)
        if (currentPoints < cost) {
            onDone("رصيد النقاط لا يكفي لاعتماد $code.")
            return
        }

        val newPoints = currentPoints - cost
        val newCents = prefs.getInt("usd_cents", 0) + addCents
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date())
        val oldLog = prefs.getString("history_log", "") ?: ""
        val usdAdded = String.format(java.util.Locale.US, "%.2f", addCents / 100.0)
        val statusLine = "[$stamp] تم التبديل ($code): -$cost نقطة -> +$$usdAdded"

        prefs.edit()
            .putInt("points", newPoints)
            .putInt("usd_cents", newCents)
            .putString("pending_swaps", lines.joinToString("\n"))
            .putString("last_swap_status", "تم التبديل ($code) +$$usdAdded")
            .putString("history_log", "$statusLine\n$oldLog".take(4000))
            .apply()

        onDone("تم التبديل للطلب $code وإضافة $$usdAdded إلى رصيد الدولار.")
    }

    private fun approveAllPendingSwaps(onDone: (String) -> Unit) {
        val prefs = getSharedPreferences("ad_reward_prefs", android.content.Context.MODE_PRIVATE)
        val pendingRaw = prefs.getString("pending_swaps", "")?.trim().orEmpty()
        if (pendingRaw.isEmpty()) {
            onDone("لا توجد طلبات تبديل معلقة.")
            return
        }

        val lines = pendingRaw.lines().filter { it.isNotBlank() }.toMutableList()
        var currentPoints = prefs.getInt("points", 0)
        var currentCents = prefs.getInt("usd_cents", 0)
        val remaining = mutableListOf<String>()
        val approvedSummaries = mutableListOf<String>()
        var totalDeducted = 0
        var totalAddedCents = 0

        for (line in lines) {
            val parts = line.split(":")
            if (parts.size < 3) {
                remaining.add(line)
                continue
            }
            val code = parts[0]
            val cost = parts[1].toIntOrNull() ?: 100
            val addCents = parts[2].toIntOrNull() ?: 10

            if (currentPoints >= cost) {
                currentPoints -= cost
                currentCents += addCents
                totalDeducted += cost
                totalAddedCents += addCents
                approvedSummaries.add(code)
            } else {
                remaining.add(line)
            }
        }

        if (approvedSummaries.isEmpty()) {
            onDone("رصيد النقاط لا يكفي لاعتماد أي طلب معلق.")
            return
        }

        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date())
        val oldLog = prefs.getString("history_log", "") ?: ""
        val usdAdded = String.format(java.util.Locale.US, "%.2f", totalAddedCents / 100.0)
        val statusLine = "[$stamp] اعتماد جماعي (${approvedSummaries.size} طلب): -$totalDeducted نقطة -> +$$usdAdded"

        prefs.edit()
            .putInt("points", currentPoints)
            .putInt("usd_cents", currentCents)
            .putString("pending_swaps", remaining.joinToString("\n"))
            .putString("last_swap_status", "تم اعتماد ${approvedSummaries.size} طلب (+$$usdAdded)")
            .putString("history_log", "$statusLine\n$oldLog".take(4000))
            .apply()

        val leftNote = if (remaining.isNotEmpty()) " (تبقّى ${remaining.size} طلب)" else ""
        onDone("تم اعتماد ${approvedSummaries.size} طلب وإضافة $$usdAdded$leftNote.")
    }

    private fun createCustomSwapRequest(requestedPoints: Int): String {
        val unitCost = redeemCostPoints().coerceAtLeast(1)
        if (requestedPoints < unitCost || requestedPoints % unitCost != 0) {
            return "أدخل مبلغاً من مضاعفات $unitCost نقطة."
        }
        val currentPoints = prefs.getInt("points", 0)
        if (currentPoints < requestedPoints) {
            return "رصيد النقاط غير كافٍ لطلب $requestedPoints نقطة."
        }
        val units = requestedPoints / unitCost
        val addCents = units * 10
        val code = "SWP-" + (100000..999999).random()
        val existing = prefs.getString("pending_swaps", "")?.trim().orEmpty()
        val newEntry = "$code:$requestedPoints:$addCents"
        val updated = if (existing.isEmpty()) newEntry else "$existing\n$newEntry"

        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date())
        val oldLog = prefs.getString("history_log", "") ?: ""
        val usdText = String.format(java.util.Locale.US, "%.2f", addCents / 100.0)
        val logLine = "[$stamp] طلب تبديل ($code): $requestedPoints نقطة -> $$usdText (قيد المراجعة)"

        prefs.edit()
            .putString("pending_swaps", updated)
            .putString("history_log", "$logLine\n$oldLog".take(4000))
            .apply()
        return "تم إنشاء طلب التبديل $code ($requestedPoints نقطة -> $$usdText)."
    }

    private fun showCustomSwapDialog() {
        val unitCost = redeemCostPoints().coerceAtLeast(1)
        val input = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            hint = "مثال: ${unitCost * 5} (مضاعفات $unitCost)"
            setText(prefs.getInt("points", 0).let { pts ->
                val mult = (pts / unitCost) * unitCost
                if (mult >= unitCost) mult.toString() else unitCost.toString()
            })
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("استبدال رصيد مخصص")
            .setMessage("الرصيد الحالي: ${prefs.getInt("points", 0)} نقطة")
            .setView(input)
            .setPositiveButton("إرسال الطلب") { _, _ ->
                val pts = input.text.toString().trim().toIntOrNull() ?: 0
                val msg = createCustomSwapRequest(pts)
                renderStats()
                tvStatus.text = msg
                android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

}
