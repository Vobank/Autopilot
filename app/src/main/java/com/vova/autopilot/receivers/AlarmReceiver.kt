package com.vova.autopilot.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vova.autopilot.RuleEngine

/** Срабатывает, когда наступает время правила. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ruleId = intent.getStringExtra(RuleEngine.EXTRA_RULE_ID) ?: return
        RuleEngine.onAlarmFired(context, ruleId)
    }
}
