package com.vova.autopilot

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Хранилище правил и журнала.
 * Файлы лежат в getExternalFilesDir => /sdcard/Android/data/com.vova.autopilot/files/,
 * туда ПК-админка может класть rules.json через adb push, а журнал забирать через adb pull.
 */
object RuleStore {

    private const val RULES_FILE = "rules.json"
    private const val LOG_FILE = "log.txt"
    private const val MAX_LOG_LINES = 300

    fun dir(context: Context): File {
        val d = context.getExternalFilesDir(null) ?: context.filesDir
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun rulesFile(context: Context): File = File(dir(context), RULES_FILE)
    fun logFile(context: Context): File = File(dir(context), LOG_FILE)

    fun load(context: Context): Config {
        val f = rulesFile(context)
        if (!f.exists()) {
            writeDefault(context)
        }
        return try {
            RuleParser.parse(f.readText())
        } catch (e: Exception) {
            log(context, "Ошибка чтения правил: ${e.message}")
            Config(enabled = true, rules = emptyList())
        }
    }

    private fun writeDefault(context: Context) {
        val sample = """
        {
          "enabled": true,
          "rules": [
            {
              "id": "night",
              "name": "Ночной режим 23:00",
              "enabled": true,
              "trigger": { "type": "time", "hour": 23, "minute": 0, "days": [1,2,3,4,5,6,7] },
              "action": { "type": "dnd", "mode": "on" }
            },
            {
              "id": "morning",
              "name": "Утро 07:30 — обычный звук",
              "enabled": true,
              "trigger": { "type": "time", "hour": 7, "minute": 30, "days": [1,2,3,4,5] },
              "action": { "type": "dnd", "mode": "off" }
            },
            {
              "id": "lowbat",
              "name": "Батарея < 15% — уведомить",
              "enabled": true,
              "trigger": { "type": "battery_below", "level": 15 },
              "action": { "type": "notify", "text": "Батарея ниже 15%!" }
            }
          ]
        }
        """.trimIndent()
        try {
            rulesFile(context).writeText(sample)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun log(context: Context, message: String) {
        try {
            val ts = SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault()).format(Date())
            val f = logFile(context)
            val lines = if (f.exists()) f.readLines().toMutableList() else mutableListOf()
            lines.add("[$ts] $message")
            while (lines.size > MAX_LOG_LINES) lines.removeAt(0)
            f.writeText(lines.joinToString("\n"))
        } catch (_: Exception) {
        }
    }
}
