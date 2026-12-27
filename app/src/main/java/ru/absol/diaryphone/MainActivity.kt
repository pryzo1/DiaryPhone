package ru.absol.diaryphone

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import java.io.PrintWriter
import java.io.StringWriter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = getSharedPreferences("eljur_phone", Context.MODE_PRIVATE)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val writer = StringWriter()
            throwable.printStackTrace(PrintWriter(writer))
            prefs.edit().putString("last_crash", writer.toString().take(4000)).apply()
            previousHandler?.uncaughtException(thread, throwable)
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            DiaryApp()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Ловим редирект после Госуслуг: https://edu.gounn.ru/journal-appredirect-action/?v_token=... */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(DiaryNotifications.EXTRA_UPDATE, false)) {
            intent.removeExtra(DiaryNotifications.EXTRA_UPDATE)
            UpdateBus.open()
        }
        if (intent.hasExtra(DiaryNotifications.EXTRA_TAB) ||
            intent.hasExtra(DiaryNotifications.EXTRA_COMPOSE)
        ) {
            // Extras из статических shortcut-ов могут прийти строкой — разбираем оба варианта.
            val extras = intent.extras
            val tab = when (val raw = extras?.get(DiaryNotifications.EXTRA_TAB)) {
                is Int -> raw
                is String -> raw.toIntOrNull() ?: 0
                else -> 0
            }
            val compose = when (val raw = extras?.get(DiaryNotifications.EXTRA_COMPOSE)) {
                is Boolean -> raw
                is String -> raw.equals("true", ignoreCase = true) || raw == "1"
                is Int -> raw != 0
                else -> false
            }
            val subject = intent.getStringExtra(DiaryNotifications.EXTRA_SUBJECT)
            val day = intent.getStringExtra(DiaryNotifications.EXTRA_DAY)
            intent.removeExtra(DiaryNotifications.EXTRA_TAB)
            intent.removeExtra(DiaryNotifications.EXTRA_SUBJECT)
            intent.removeExtra(DiaryNotifications.EXTRA_COMPOSE)
            intent.removeExtra(DiaryNotifications.EXTRA_DAY)
            NavBus.open(tab, subject, compose, day)
        }
        val data = intent.data ?: return
        val hasToken = !data.getQueryParameter("token").isNullOrBlank() ||
            !data.getQueryParameter("v_token").isNullOrBlank()
        if (hasToken || data.host == "edu.gounn.ru") {
            AuthBus.redirectUri.value = data
        }
    }
}
