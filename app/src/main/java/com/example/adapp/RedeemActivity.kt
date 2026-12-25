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

        fun refresh() {
            tvBalance.text = "الرصيد الحالي: ${prefs.getInt("points", 0)}"
        }
        refresh()

        btnRequest.setOnClickListener {
            val points = prefs.getInt("points", 0)
            if (points < 100) {
                tvResult.text = "رصيدك غير كافٍ (المطلوب 100 نقطة)."
                return@setOnClickListener
            }
            val newBalance = points - 100
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            val oldLog = prefs.getString("history_log", "") ?: ""
            val updatedLog = "[$stamp] طلب استبدال: -100 نقطة\n$oldLog"
            prefs.edit()
                .putInt("points", newBalance)
                .putString("history_log", updatedLog.take(4000))
                .apply()
            refresh()
            tvResult.text = "تم تسجيل طلب الاستبدال محلياً وتحديث الرصيد."
        }
    }
}
