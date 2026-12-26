package com.example.adapp

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsLoadOptions
import java.util.UUID
import com.unity3d.ads.UnityAdsShowOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private var isAdLoaded = false
    private var isLoadingAd = false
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

    // استبدل هذه القيم بمعرّفات Unity Ads الخاصة بك
    private val unityGameId = "800559516"
    private val placementId = "Rewarded_Android"
    private val testMode = false

    private val dailyLimit = 10
    private val cooldownMillis = 30_000L
    private val dayMs = 24 * 60 * 60 * 1000L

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
        initUnityAds()

        btnShowAd.setOnClickListener {
            syncDailyCounter()
            val todayCount = prefs.getInt("ads_today", 0)
            if (todayCount >= dailyLimit) {
                tvStatus.text = "وصلت إلى الحد اليومي ($dailyLimit إعلانات)."
                return@setOnClickListener
            }

            val remainingCooldown = getRemainingCooldown()
            if (remainingCooldown > 0L) {
                tvStatus.text = "انتظر ${(remainingCooldown / 1000) + 1} ثانية قبل الإعلان التالي."
                return@setOnClickListener
            }

            if (isAdLoaded) {
                btnShowAd.isEnabled = false
                isAdLoaded = false
                UnityAds.show(this, placementId, UnityAdsShowOptions(), object : IUnityAdsShowListener {
                    override fun onUnityAdsShowFailure(placement: String, error: UnityAds.UnityAdsShowError, message: String) {
                        runOnUiThread {
                            btnShowAd.isEnabled = true
                            tvStatus.text = "تعذر عرض الإعلان (${error.name}): $message"
                            loadRewardedAd()
                        }
                    }

                    override fun onUnityAdsShowStart(placement: String) {}
                    override fun onUnityAdsShowClick(placement: String) {}

                    override fun onUnityAdsShowComplete(placement: String, state: UnityAds.UnityAdsShowCompletionState) {
                        runOnUiThread {
                            if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) {
                                addPoints(1, "إعلان مكافأة (Unity Ads)")
                                prefs.edit().putInt("ads_today", prefs.getInt("ads_today", 0) + 1).apply()
                                renderStats()
                                tvStatus.text = "تمت إضافة المكافأة: +1"
                            } else {
                                tvStatus.text = "لم يكتمل الإعلان لذلك لم تُضف نقطة."
                            }
                            startCooldown()
                            loadRewardedAd()
                        }
                    }
                })
            } else {
                loadRewardedAd()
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
            prefs.edit().putLong("last_daily_bonus", now).apply()
            addPoints(5, "مكافأة دخول يومي")
            tvStatus.text = "تمت إضافة مكافأة الدخول اليومي: +5"
        }

        findViewById<Button>(R.id.btnHistory).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }

        findViewById<Button>(R.id.btnRedeem).setOnClickListener {
            startActivity(Intent(this, RedeemActivity::class.java))
        }
    }

    private fun initUnityAds() {
        if (unityGameId == "YOUR_UNITY_GAME_ID") {
            tvStatus.text = "ضع Game ID الخاص بـ Unity Ads في MainActivity.kt"
            return
        }
        if (!isOnline()) {
            tvStatus.text = "لا يوجد اتصال بالإنترنت. جاري الانتظار..."
            scheduleRetry()
            return
        }

        progressLoading.visibility = View.VISIBLE
        tvStatus.text = "جاري تهيئة Unity Ads..."

        UnityAds.initialize(this, unityGameId, testMode, object : IUnityAdsInitializationListener {
            override fun onInitializationComplete() {
                runOnUiThread {
                    retryAttempt = 0
                    loadRewardedAd()
                }
            }

            override fun onInitializationFailed(error: UnityAds.UnityAdsInitializationError, message: String) {
                runOnUiThread {
                    progressLoading.visibility = View.GONE
                    tvStatus.text = "فشل التهيئة (${error.name}): $message"
                    scheduleRetry()
                }
            }
        })
    }

    private fun loadRewardedAd() {
        if (unityGameId == "YOUR_UNITY_GAME_ID" || isLoadingAd) return
        if (!isOnline()) {
            tvStatus.text = "لا يوجد اتصال بالإنترنت. جاري الانتظار..."
            scheduleRetry()
            return
        }

        isLoadingAd = true
        isAdLoaded = false
        progressLoading.visibility = View.VISIBLE
        tvStatus.text = "جاري تحميل إعلان Unity Ads..."
        retryHandler.removeCallbacksAndMessages(null)
        retryHandler.postDelayed({
            if (isLoadingAd && !isAdLoaded) {
                isLoadingAd = false
                progressLoading.visibility = View.GONE
                tvStatus.text = "انتهت مهلة التحميل. جاري إعادة المحاولة..."
                scheduleRetry()
            }
        }, 20_000L)

        val loadOptions = UnityAdsLoadOptions().apply {
            setObjectId(UUID.randomUUID().toString())
        }
        UnityAds.load(placementId, loadOptions, object : IUnityAdsLoadListener {
            override fun onUnityAdsAdLoaded(placement: String) {
                runOnUiThread {
                    isLoadingAd = false
                    isAdLoaded = true
                    retryAttempt = 0
                    progressLoading.visibility = View.GONE
                    tvStatus.text = "الإعلان جاهز للمشاهدة"
                }
            }

            override fun onUnityAdsFailedToLoad(placement: String, error: UnityAds.UnityAdsLoadError, message: String) {
                runOnUiThread {
                    isLoadingAd = false
                    isAdLoaded = false
                    progressLoading.visibility = View.GONE
                    tvStatus.text = "تعذر التحميل (${error.name}): $message"
                    scheduleRetry()
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        syncDailyCounter()
        renderStats()
        if (getRemainingCooldown() > 0L) {
            startCooldown()
        }
        if (!isAdLoaded && !isLoadingAd && UnityAds.isInitialized) {
            loadRewardedAd()
        }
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
        val newTotal = prefs.getInt("points", 0) + amount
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
        tvPoints.text = "الرصيد: $points"
        tvDailyCount.text = "إعلانات اليوم: $todayCount / $dailyLimit"
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun scheduleRetry() {
        retryAttempt = (retryAttempt + 1).coerceAtMost(5)
        val delayMs = retryAttempt * 8_000L
        retryHandler.removeCallbacksAndMessages(null)
        retryHandler.postDelayed({
            if (!isAdLoaded && !isLoadingAd) {
                if (UnityAds.isInitialized) loadRewardedAd() else initUnityAds()
            }
        }, delayMs)
    }
}
