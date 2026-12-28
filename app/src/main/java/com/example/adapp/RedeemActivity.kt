package com.example.adapp

import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RedeemActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_redeem)

        val prefs = getSharedPreferences("ad_reward_prefs", Context.MODE_PRIVATE)
        val tvBalance = findViewById<TextView>(R.id.tvRedeemBalance)
        val btnRequest = findViewById<Button>(R.id.btnRequestRedeem)
        val tvResult = findViewById<TextView>(R.id.tvRedeemResult)

        fun redeemCost(): Int = prefs.getInt("redeem_cost", 100).coerceAtLeast(1)

        fun refresh() {
            val cost = redeemCost()
            tvBalance.text = "الرصيد الحالي: ${prefs.getInt("points", 0)} (الاستبدال: $cost)"
        }
        refresh()

        btnRequest.setOnClickListener {
            val cost = redeemCost()
            val points = prefs.getInt("points", 0)
            if (points < cost) {
                tvResult.text = "رصيدك غير كافٍ (المطلوب $cost نقطة)."
                return@setOnClickListener
            }

            val reqCode = "LOC-${System.currentTimeMillis().toString().takeLast(6)}"
            val newBalance = (points - cost).coerceAtLeast(0)
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            val oldLog = prefs.getString("history_log", "") ?: ""
            val updatedLog = "[$stamp] استبدال ($reqCode): -$cost نقطة\n$oldLog"

            prefs.edit()
                .putInt("points", newBalance)
                .putString("history_log", updatedLog.take(4000))
                .apply()

            refresh()
            tvResult.text = "تم تسجيل طلب الاستبدال محلياً ($reqCode) وتحديث الرصيد."
        }
    }
}
