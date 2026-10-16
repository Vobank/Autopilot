package com.vova.autopilot

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.btnStart).setOnClickListener { startSvc() }
        findViewById<Button>(R.id.btnPermNotif).setOnClickListener { askNotifications() }
        findViewById<Button>(R.id.btnPermDnd).setOnClickListener { openDndAccess() }
        findViewById<Button>(R.id.btnPermAlarm).setOnClickListener { openExactAlarm() }
        findViewById<Button>(R.id.btnPermBattery).setOnClickListener { openBatteryOpt() }
        findViewById<Button>(R.id.btnPermSettings).setOnClickListener { openWriteSettings() }
        findViewById<Button>(R.id.btnPermLocation).setOnClickListener { askLocation() }
        findViewById<Button>(R.id.btnPermBluetooth).setOnClickListener { askBluetooth() }
        findViewById<Button>(R.id.btnRefresh).setOnClickListener { refresh() }

        // служба стартует сама при открытии приложения
        try {
            ContextCompat.startForegroundService(this, Intent(this, AutopilotService::class.java))
        } catch (_: Exception) {
        }
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun startSvc() {
        val i = Intent(this, AutopilotService::class.java)
        ContextCompat.startForegroundService(this, i)
        Toast.makeText(this, "Служба запущена", Toast.LENGTH_SHORT).show()
        refresh()
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            } else {
                Toast.makeText(this, "Уже разрешено", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Не требуется на этой версии", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openDndAccess() {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
    }

    private fun openExactAlarm() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        .setData(Uri.parse("package:$packageName"))
                )
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_DATE_SETTINGS))
            }
        } else {
            Toast.makeText(this, "Не требуется на этой версии", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openBatteryOpt() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:$packageName"))
            )
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun openWriteSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
                    .setData(Uri.parse("package:$packageName"))
            )
        } else {
            Toast.makeText(this, "Уже разрешено", Toast.LENGTH_SHORT).show()
        }
    }

    private fun askLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 2)
        } else {
            Toast.makeText(this, "Уже разрешено. Для Wi-Fi-правил держи геолокацию включённой.",
                Toast.LENGTH_LONG).show()
        }
    }

    private fun askBluetooth() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 3)
            } else {
                Toast.makeText(this, "Уже разрешено", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Не требуется на этой версии", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refresh() {
        val cfg = RuleStore.load(this)
        val rulesView = findViewById<TextView>(R.id.tvRules)
        rulesView.text = if (cfg.rules.isEmpty()) {
            "Правил нет. Создай их в ПК-админке и отправь на телефон."
        } else {
            cfg.rules.joinToString("\n") { r ->
                (if (r.enabled) "✓ " else "✗ ") + r.name
            }
        }

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val dnd = nm.isNotificationPolicyAccessGranted
        val exact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) am.canScheduleExactAlarms() else true
        val battOk = pm.isIgnoringBatteryOptimizations(packageName)

        findViewById<TextView>(R.id.tvStatus).text =
            "Общий выключатель: ${if (cfg.enabled) "ВКЛ" else "выкл"}\n" +
            "Не беспокоить: ${ok(dnd)}  ·  Будильники: ${ok(exact)}  ·  Батарея: ${ok(battOk)}\n" +
            "Папка правил: ${RuleStore.dir(this).absolutePath}"

        val log = RuleStore.logFile(this)
        findViewById<TextView>(R.id.tvLog).text = if (log.exists()) {
            val lines = log.readLines()
            lines.takeLast(15).joinToString("\n")
        } else "—"
    }

    private fun ok(b: Boolean) = if (b) "✓" else "✗"
}
