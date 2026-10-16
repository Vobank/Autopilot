package com.vova.autopilot

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.vova.autopilot.receivers.AlarmReceiver
import java.util.Calendar

object RuleEngine {

    const val EXTRA_RULE_ID = "rule_id"
    private const val PREFS = "autopilot_state"

    /**
     * Обработка событий (не по времени).
     * intArg — уровень батареи; strArg — SSID (wifi) или имя устройства (bluetooth).
     */
    fun onEvent(context: Context, eventType: String, intArg: Int = -1, strArg: String = "") {
        val cfg = RuleStore.load(context)
        if (!cfg.enabled) return
        for (rule in cfg.rules) {
            if (!rule.enabled) continue
            if (!withinWindow(rule)) continue
            val t = rule.trigger
            val fire = when (t.type) {
                "battery_below" -> eventType == "battery" && batteryBelow(context, rule, intArg)
                "battery_above" -> eventType == "battery" && batteryAbove(context, rule, intArg)
                "wifi_connected" -> eventType == "wifi_connected" &&
                    (t.ssid.isBlank() || t.ssid.equals(strArg, true))
                "wifi_disconnected" -> eventType == "wifi_disconnected"
                "bluetooth_connected" -> eventType == "bluetooth_connected" &&
                    (t.device.isBlank() || strArg.contains(t.device, true))
                "bluetooth_disconnected" -> eventType == "bluetooth_disconnected" &&
                    (t.device.isBlank() || strArg.contains(t.device, true))
                else -> t.type == eventType
            }
            // для батарейных правил действие уже вызвано внутри проверки (чтобы учесть fired-state)
            if (fire && t.type != "battery_below" && t.type != "battery_above") {
                Actions.runAll(context, rule.actions, rule.name)
            }
        }
    }

    private fun withinWindow(rule: Rule): Boolean {
        if (rule.fromHour < 0 || rule.toHour < 0) return true
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (rule.fromHour <= rule.toHour) h in rule.fromHour..rule.toHour
        else h >= rule.fromHour || h <= rule.toHour
    }

    private fun batteryBelow(context: Context, rule: Rule, level: Int): Boolean {
        if (level < 0) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "firedlo_" + rule.id
        val fired = prefs.getBoolean(key, false)
        val th = rule.trigger.level
        if (level <= th && !fired) {
            Actions.runAll(context, rule.actions, rule.name)
            prefs.edit().putBoolean(key, true).apply()
        } else if (level > th + 3 && fired) {
            prefs.edit().putBoolean(key, false).apply()
        }
        return false
    }

    private fun batteryAbove(context: Context, rule: Rule, level: Int): Boolean {
        if (level < 0) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "firedhi_" + rule.id
        val fired = prefs.getBoolean(key, false)
        val th = rule.trigger.level
        if (level >= th && !fired) {
            Actions.runAll(context, rule.actions, rule.name)
            prefs.edit().putBoolean(key, true).apply()
        } else if (level < th - 3 && fired) {
            prefs.edit().putBoolean(key, false).apply()
        }
        return false
    }

    // ---- Планирование правил по времени ----
    fun scheduleAll(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val cfg = RuleStore.load(context)
        for (rule in cfg.rules) {
            if (rule.trigger.type != "time") continue
            if (!rule.enabled || !cfg.enabled) {
                cancelRule(context, am, rule.id)
                continue
            }
            scheduleRule(context, am, rule)
        }
    }

    fun scheduleRule(context: Context, am: AlarmManager, rule: Rule) {
        val next = nextTriggerMillis(rule.trigger) ?: return
        val pi = alarmPendingIntent(context, rule.id)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setWindow(AlarmManager.RTC_WAKEUP, next, 60_000L, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi)
            }
        } catch (e: SecurityException) {
            am.setWindow(AlarmManager.RTC_WAKEUP, next, 60_000L, pi)
        }
    }

    fun onAlarmFired(context: Context, ruleId: String) {
        val cfg = RuleStore.load(context)
        val rule = cfg.rules.firstOrNull { it.id == ruleId } ?: return
        if (cfg.enabled && rule.enabled) {
            Actions.runAll(context, rule.actions, rule.name)
        }
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        scheduleRule(context, am, rule)
    }

    private fun cancelRule(context: Context, am: AlarmManager, ruleId: String) {
        am.cancel(alarmPendingIntent(context, ruleId))
    }

    private fun alarmPendingIntent(context: Context, ruleId: String): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_RULE_ID, ruleId)
            action = "autopilot.alarm.$ruleId"
        }
        return PendingIntent.getBroadcast(
            context, ruleId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun nextTriggerMillis(t: Trigger): Long? {
        if (t.days.isEmpty()) return null
        val now = Calendar.getInstance()
        for (offset in 0..7) {
            val c = Calendar.getInstance()
            c.add(Calendar.DAY_OF_YEAR, offset)
            c.set(Calendar.HOUR_OF_DAY, t.hour)
            c.set(Calendar.MINUTE, t.minute)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            val iso = isoDayOfWeek(c)
            if (t.days.contains(iso) && c.timeInMillis > now.timeInMillis) {
                return c.timeInMillis
            }
        }
        return null
    }

    private fun isoDayOfWeek(c: Calendar): Int {
        val dow = c.get(Calendar.DAY_OF_WEEK)
        return if (dow == Calendar.SUNDAY) 7 else dow - 1
    }
}
