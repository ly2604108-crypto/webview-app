package com.example.adapp

import android.content.Context
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class RedeemActivity : AppCompatActivity() {

    private val botToken = "9240926568:AAE3sKuuMsrAlyBXaX3Fk921r4x5QiA5jv4"
    private val adminChatId = "1690473026"
    private val minWithdrawUsd = 50.0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_redeem)

        val prefs = getSharedPreferences("ad_reward_prefs", Context.MODE_PRIVATE)
        val tvBalance = findViewById<TextView>(R.id.tvRedeemBalance)
        val btnRequest = findViewById<Button>(R.id.btnRequestRedeem)
        val tvResult = findViewById<TextView>(R.id.tvRedeemResult)

        // اختياري في XML: إذا أضفت حقل رقم الفيزا وزر السحب اليدوي
        val etVisa = findViewById<EditText?>(
            resources.getIdentifier("etVisaCard", "id", packageName)
        )
        val btnWithdraw = findViewById<Button?>(
            resources.getIdentifier("btnWithdrawVisa", "id", packageName)
        )

        fun redeemCost(): Int = prefs.getInt("redeem_cost", 100).coerceAtLeast(1)

        fun getUsdBalance(): Double {
            val cents = prefs.getInt("usd_cents", 0)
            return cents / 100.0
        }

        fun setUsdBalance(dollars: Double) {
            val cents = (dollars * 100.0).roundToInt().coerceAtLeast(0)
            prefs.edit().putInt("usd_cents", cents).apply()
        }

        fun pointsToUsd(points: Int): Double = (points / 100.0) * 0.1

        fun refresh() {
            val cost = redeemCost()
            val points = prefs.getInt("points", 0)
            val usd = getUsdBalance()
            val usdFormatted = String.format(Locale.US, "%.2f", usd)
            val approxUsd = String.format(Locale.US, "%.2f", pointsToUsd(points))

            tvBalance.text =
                "النقاط: $points (~$$approxUsd) | رصيد الدولار: $$usdFormatted | الحد الأدنى للسحب: $$${String.format(Locale.US, "%.2f", minWithdrawUsd)}"
            btnRequest.text = "طلب تبديل يدوي ($cost نقطة)"
            btnWithdraw?.text = "طلب سحب فيزا (الحد $$${String.format(Locale.US, "%.2f", minWithdrawUsd)})"
        }

        refresh()

        // 1. طلب تبديل نقاط إلى دولار (يُعتمد يدوياً من لوحة المسؤول)
        btnRequest.setOnClickListener {
            val cost = redeemCost()
            val points = prefs.getInt("points", 0)
            if (points < cost) {
                tvResult.text = "رصيد النقاط لا يكفي للتبديل (المطلوب: $cost نقطة)."
                return@setOnClickListener
            }

            val reqCode = "SWP-${System.currentTimeMillis().toString().takeLast(6)}"
            val convertedUsd = pointsToUsd(cost)
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())

            val pendingList = prefs.getString("pending_swaps", "") ?: ""
            val newPending = "$reqCode:$cost:${(convertedUsd * 100).roundToInt()}\n$pendingList"

            val oldLog = prefs.getString("history_log", "") ?: ""
            val logEntry = "[$stamp] طلب تبديل ($reqCode): $cost نقطة -> $${String.format(Locale.US, "%.2f", convertedUsd)} (قيد المراجعة)"

            prefs.edit()
                .putString("pending_swaps", newPending.take(4000))
                .putString("last_swap_code", reqCode)
                .putString("history_log", "$logEntry\n$oldLog".take(4000))
                .apply()

            tvResult.text = "تم إرسال طلب التبديل ($reqCode) بانتظار اعتماد المسؤول."
            sendTelegramAlert(
                """
                🔄 طلب تبديل نقاط يدوي
                الرمز: $reqCode
                النقاط الحالية: $points
                المطلوب تبديله: $cost نقطة
                القيمة المتوقعة: $${String.format(Locale.US, "%.2f", convertedUsd)}
                الحالة: قيد المراجعة (اعتمد من لوحة المسؤول)
                """.trimIndent()
            )
        }

        // 2. طلب سحب يدوي عبر فيزا عند بلوغ $50.00
        btnWithdraw?.setOnClickListener {
            val usd = getUsdBalance()
            if (usd < minWithdrawUsd) {
                tvResult.text = "الحد الأدنى للسحب عبر فيزا هو $50.00 (رصيدك الحالي: $${String.format(Locale.US, "%.2f", usd)})."
                return@setOnClickListener
            }

            val visaRef = etVisa?.text?.toString()?.trim().orEmpty()
            if (visaRef.length < 4) {
                tvResult.text = "أدخل رقم بطاقة فيزا أو بيانات التحويل اليدوي أولاً."
                return@setOnClickListener
            }

            val wCode = "VISA-${System.currentTimeMillis().toString().takeLast(6)}"
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
            val oldLog = prefs.getString("history_log", "") ?: ""
            val logEntry = "[$stamp] طلب سحب فيزا ($wCode): $${String.format(Locale.US, "%.2f", usd)} (قيد التنفيذ اليدوي)"

            prefs.edit()
                .putString("history_log", "$logEntry\n$oldLog".take(4000))
                .apply()

            tvResult.text = "تم تسجيل طلب السحب اليدوي ($wCode) عبر فيزا."
            sendTelegramAlert(
                """
                💳 طلب سحب يدوي عبر فيزا
                الرمز: $wCode
                المبلغ: $${String.format(Locale.US, "%.2f", usd)}
                بيانات البطاقة/المرجع: $visaRef
                """.trimIndent()
            )
        }
    }

    private fun sendTelegramAlert(message: String) {
        Thread {
            try {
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
                // يبقى السجل محفوظاً محلياً حتى لو انقطع الإنترنت
            }
        }.start()
    }
}
