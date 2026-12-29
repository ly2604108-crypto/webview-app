package com.example.adapp

import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RedeemActivity : AppCompatActivity() {

    private val botToken = "9240926568:AAE3sKuuMsrAlyBXaX3Fk921r4x5QiA5jv4"
    private val adminChatId = "1690473026"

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
            val currentPoints = prefs.getInt("points", 0)
            tvBalance.text = "الرصيد الحالي: $currentPoints (الاستبدال: $cost)"
            btnRequest.text = "تسجيل طلب استبدال ($cost نقطة)"
        }

        refresh()

        btnRequest.setOnClickListener {
            val cost = redeemCost()
            val points = prefs.getInt("points", 0)
            if (points < cost) {
                tvResult.text = "رصيدك لا يكفي لإتمام الطلب ($cost نقطة)."
                return@setOnClickListener
            }

            val reqCode = "LOC-${System.currentTimeMillis().toString().takeLast(6)}"
            val newBalance = (points - cost).coerceAtLeast(0)
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            val oldLog = prefs.getString("history_log", "") ?: ""
            val updatedLog = "[$stamp] طلب استبدال ($reqCode): -$cost نقطة\n$oldLog"

            prefs.edit()
                .putInt("points", newBalance)
                .putString("history_log", updatedLog.take(4000))
                .apply()

            refresh()
            tvResult.text = "تم تسجيل طلب الاستبدال محلياً ($reqCode) وتحديث الرصيد."
            sendTelegramRedeemAlert(reqCode, points, cost, newBalance)
        }
    }

    private fun sendTelegramRedeemAlert(
        code: String,
        balanceBefore: Int,
        cost: Int,
        balanceAfter: Int
    ) {
        Thread {
            try {
                val message = """
                    🔔 طلب استبدال جديد
                    الرمز: $code
                    الرصيد قبل: $balanceBefore
                    التكلفة: $cost
                    الرصيد بعد: $balanceAfter
                """.trimIndent()

                val url = URL("https://api.telegram.org/bot$botToken/sendMessage")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                }

                val body = "chat_id=" + URLEncoder.encode(adminChatId, "UTF-8") +
                    "&text=" + URLEncoder.encode(message, "UTF-8")

                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                conn.inputStream.use { it.readBytes() }
                conn.disconnect()
            } catch (_: Exception) {
                // يبقى الطلب محفوظاً محلياً حتى لو انقطع الإنترنت
            }
        }.start()
    }
}
