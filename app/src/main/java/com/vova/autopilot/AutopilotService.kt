package com.vova.autopilot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.NetworkInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.FileObserver
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

class AutopilotService : Service() {

    private val FG_CHANNEL = "autopilot_service"
    private val FG_ID = 1001

    private var eventReceiver: BroadcastReceiver? = null
    private var fileObserver: FileObserver? = null
    private var lastSsid: String? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        registerSystemEvents()
        watchRulesFile()
        RuleStore.log(this, "Автопилот запущен")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        RuleEngine.scheduleAll(this)
        return START_STICKY
    }

    private fun startAsForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                FG_CHANNEL, "Служба Автопилота",
                NotificationManager.IMPORTANCE_LOW
            )
            ch.setShowBadge(false)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(ch)
        }
        val n: Notification = NotificationCompat.Builder(this, FG_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("Автопилот работает")
            .setContentText("Правила выполняются в фоне")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this, FG_ID, n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(FG_ID, n)
        }
    }

    private fun registerSystemEvents() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_HEADSET_PLUG)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        eventReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_POWER_CONNECTED -> RuleEngine.onEvent(ctx, "power_connected")
                    Intent.ACTION_POWER_DISCONNECTED -> RuleEngine.onEvent(ctx, "power_disconnected")
                    Intent.ACTION_USER_PRESENT -> RuleEngine.onEvent(ctx, "screen_unlocked")
                    Intent.ACTION_SCREEN_OFF -> RuleEngine.onEvent(ctx, "screen_off")
                    Intent.ACTION_HEADSET_PLUG -> {
                        val state = intent.getIntExtra("state", -1)
                        if (state == 1) RuleEngine.onEvent(ctx, "headset_plugged")
                        else if (state == 0) RuleEngine.onEvent(ctx, "headset_unplugged")
                    }
                    Intent.ACTION_BATTERY_CHANGED -> {
                        val level = intent.getIntExtra("level", -1)
                        val scale = intent.getIntExtra("scale", 100)
                        if (level >= 0 && scale > 0) {
                            RuleEngine.onEvent(ctx, "battery", level * 100 / scale)
                        }
                    }
                    WifiManager.NETWORK_STATE_CHANGED_ACTION -> handleWifi(ctx, intent)
                    BluetoothDevice.ACTION_ACL_CONNECTED ->
                        RuleEngine.onEvent(ctx, "bluetooth_connected", strArg = btName(intent))
                    BluetoothDevice.ACTION_ACL_DISCONNECTED ->
                        RuleEngine.onEvent(ctx, "bluetooth_disconnected", strArg = btName(intent))
                }
            }
        }
        ContextCompat.registerReceiver(
            this, eventReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    @Suppress("DEPRECATION")
    private fun handleWifi(ctx: Context, intent: Intent) {
        val info = intent.getParcelableExtra<NetworkInfo>(WifiManager.EXTRA_NETWORK_INFO)
        val connected = info?.isConnected == true
        if (connected) {
            val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val ssid = (wifi.connectionInfo?.ssid ?: "").trim('"')
            if (ssid.isNotBlank() && ssid != "<unknown ssid>" && ssid != lastSsid) {
                lastSsid = ssid
                RuleEngine.onEvent(ctx, "wifi_connected", strArg = ssid)
            }
        } else {
            if (lastSsid != null) {
                lastSsid = null
                RuleEngine.onEvent(ctx, "wifi_disconnected")
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun btName(intent: Intent): String {
        return try {
            val dev: BluetoothDevice? =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                else intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            dev?.name ?: ""
        } catch (e: SecurityException) {
            ""
        } catch (e: Exception) {
            ""
        }
    }

    private fun watchRulesFile() {
        val dir = RuleStore.dir(this)
        fileObserver = object : FileObserver(dir.absolutePath, CLOSE_WRITE or MOVED_TO) {
            override fun onEvent(event: Int, path: String?) {
                if (path != null && path.contains("rules")) {
                    RuleStore.log(this@AutopilotService, "Правила обновлены — перепланирую")
                    RuleEngine.scheduleAll(this@AutopilotService)
                }
            }
        }
        fileObserver?.startWatching()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { eventReceiver?.let { unregisterReceiver(it) } } catch (_: Exception) {}
        fileObserver?.stopWatching()
        RuleStore.log(this, "Автопилот остановлен")
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
