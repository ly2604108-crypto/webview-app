package com.example.adapp

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

class MainActivity : AppCompatActivity() {

    private var rewardedAd: RewardedAd? = null
    private lateinit var tvStatus: TextView
    private lateinit var btnShowAd: Button

    private val testAdUnitId = "ca-app-pub-3940256099942544/5224354917"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        btnShowAd = findViewById(R.id.btnShowAd)

        MobileAds.initialize(this) {}
        loadRewardedAd()

        btnShowAd.setOnClickListener {
            val ad = rewardedAd
            if (ad != null) {
                ad.show(this) { rewardItem ->
                    tvStatus.text = "تمت المشاهدة: ${rewardItem.amount} ${rewardItem.type}"
                    rewardedAd = null
                    loadRewardedAd()
                }
            } else {
                tvStatus.text = "جاري تحميل الإعلان..."
                loadRewardedAd()
            }
        }
    }

    private fun loadRewardedAd() {
        val request = AdRequest.Builder().build()
        RewardedAd.load(this, testAdUnitId, request, object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
                rewardedAd = ad
                tvStatus.text = "الإعلان جاهز للمشاهدة"
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                rewardedAd = null
                tvStatus.text = "تعذر التحميل: ${error.message}"
            }
        })
    }
}
