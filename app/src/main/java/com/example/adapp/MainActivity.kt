package com.example.adapp

import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

class MainActivity : AppCompatActivity() {

    private var rewardedAd: RewardedAd? = null
    private var isLoadingAd = false
    private var totalPoints = 0

    private lateinit var tvPoints: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnShowAd: Button

    private val prefs by lazy {
        getSharedPreferences("ad_reward_prefs", Context.MODE_PRIVATE)
    }

    private val rewardedAdUnitId = "ca-app-pub-9417659881009068/8548829308"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvPoints = findViewById(R.id.tvPoints)
        tvStatus = findViewById(R.id.tvStatus)
        btnShowAd = findViewById(R.id.btnShowAd)

        totalPoints = prefs.getInt("points", 0)
        renderPoints()

        try {
            MobileAds.initialize(this) {
                loadRewardedAd()
            }
        } catch (e: Exception) {
            tvStatus.text = "خطأ في التهيئة: ${e.localizedMessage ?: "غير معروف"}"
        }

        btnShowAd.setOnClickListener {
            val ad = rewardedAd
            if (ad != null) {
                btnShowAd.isEnabled = false
                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                    override fun onAdDismissedFullScreenContent() {
                        rewardedAd = null
                        btnShowAd.isEnabled = true
                        loadRewardedAd()
                    }

                    override fun onAdFailedToShowFullScreenContent(error: AdError) {
                        rewardedAd = null
                        btnShowAd.isEnabled = true
                        tvStatus.text = "تعذر عرض الإعلان (${error.code}): ${error.message}"
                        loadRewardedAd()
                    }
                }
                ad.show(this) { rewardItem ->
                    addPoints(rewardItem.amount)
                    tvStatus.text = "تمت إضافة المكافأة: +${rewardItem.amount} ${rewardItem.type}"
                }
            } else {
                tvStatus.text = "جاري تحميل الإعلان..."
                loadRewardedAd()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (rewardedAd == null && !isLoadingAd) {
            loadRewardedAd()
        }
    }

    private fun addPoints(amount: Int) {
        val safeAmount = if (amount > 0) amount else 1
        totalPoints += safeAmount
        prefs.edit().putInt("points", totalPoints).apply()
        renderPoints()
    }

    private fun renderPoints() {
        tvPoints.text = "الرصيد: $totalPoints"
    }

    private fun loadRewardedAd() {
        if (isLoadingAd) return
        if (rewardedAdUnitId.isBlank() || rewardedAdUnitId.startsWith("YOUR_")) {
            tvStatus.text = "أدخل معرف وحدة الإعلان الحقيقي أولاً"
            return
        }

        isLoadingAd = true
        tvStatus.text = "جاري تحميل الإعلان..."

        val request = AdRequest.Builder().build()
        RewardedAd.load(this, rewardedAdUnitId, request, object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
                isLoadingAd = false
                rewardedAd = ad
                tvStatus.text = "الإعلان جاهز للمشاهدة"
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                isLoadingAd = false
                rewardedAd = null
                tvStatus.text = "تعذر التحميل (${error.code}): ${error.message}"
            }
        })
    }
}
