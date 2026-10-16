package com.vova.autopilot

import org.json.JSONArray
import org.json.JSONObject

/** Условие срабатывания правила. */
data class Trigger(
    val type: String,
    val hour: Int = 0,
    val minute: Int = 0,
    val days: List<Int> = (1..7).toList(), // 1=Пн .. 7=Вс
    val level: Int = 0,
    val ssid: String = "",     // для wifi_connected / wifi_disconnected
    val device: String = ""    // для bluetooth_connected / bluetooth_disconnected
)

/** Действие, которое выполняет телефон. */
data class Action(
    val type: String,
    val mode: String = "",     // ringer: normal|vibrate|silent ; dnd: on|off ;
    // autobrightness/autorotate/flashlight: on|off ; media_control: play_pause|next|previous
    val percent: Int = 0,      // media_volume/ring_volume/notif_volume/alarm_volume/brightness
    val pkg: String = "",      // launch_app
    val text: String = "",     // notify / speak
    val url: String = "",      // open_url
    val value: Int = 0         // screen_timeout (секунды) и прочие числовые
)

data class Rule(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val trigger: Trigger,
    val actions: List<Action>,
    val fromHour: Int = -1,    // ограничение по времени суток (включительно)
    val toHour: Int = -1       // -1 = без ограничения
)

data class Config(
    val enabled: Boolean,
    val rules: List<Rule>
)

object RuleParser {

    fun parse(json: String): Config {
        val root = JSONObject(json)
        val enabled = root.optBoolean("enabled", true)
        val arr = root.optJSONArray("rules") ?: JSONArray()
        val rules = ArrayList<Rule>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val t = o.getJSONObject("trigger")
            val daysArr = t.optJSONArray("days")
            val days = if (daysArr != null) {
                (0 until daysArr.length()).map { daysArr.getInt(it) }
            } else (1..7).toList()

            // действия: либо массив "actions", либо одиночное "action"
            val actions = ArrayList<Action>()
            val actsArr = o.optJSONArray("actions")
            if (actsArr != null) {
                for (j in 0 until actsArr.length()) actions.add(parseAction(actsArr.getJSONObject(j)))
            } else {
                o.optJSONObject("action")?.let { actions.add(parseAction(it)) }
            }

            var fromH = -1
            var toH = -1
            o.optJSONObject("between")?.let {
                fromH = it.optInt("from", -1)
                toH = it.optInt("to", -1)
            }

            rules.add(
                Rule(
                    id = o.optString("id", i.toString()),
                    name = o.optString("name", "Правило ${i + 1}"),
                    enabled = o.optBoolean("enabled", true),
                    trigger = Trigger(
                        type = t.optString("type"),
                        hour = t.optInt("hour", 0),
                        minute = t.optInt("minute", 0),
                        days = days,
                        level = t.optInt("level", 0),
                        ssid = t.optString("ssid", ""),
                        device = t.optString("device", "")
                    ),
                    actions = actions,
                    fromHour = fromH,
                    toHour = toH
                )
            )
        }
        return Config(enabled, rules)
    }

    private fun parseAction(a: JSONObject): Action = Action(
        type = a.optString("type"),
        mode = a.optString("mode", ""),
        percent = a.optInt("percent", 0),
        pkg = a.optString("pkg", ""),
        text = a.optString("text", ""),
        url = a.optString("url", ""),
        value = a.optInt("value", 0)
    )
}
