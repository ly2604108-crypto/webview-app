package com.example.adapp

import android.content.Context
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class HistoryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        val prefs = getSharedPreferences("ad_reward_prefs", Context.MODE_PRIVATE)
        val log = prefs.getString("history_log", "") ?: ""
        val tvHistory = findViewById<TextView>(R.id.tvHistory)
        tvHistory.text = if (log.isBlank()) "لا توجد عمليات مسجلة بعد." else log
    }
}
