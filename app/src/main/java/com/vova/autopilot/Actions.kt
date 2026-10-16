package com.vova.autopilot

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.app.NotificationCompat

object Actions {

    const val ALERT_CHANNEL = "autopilot_alerts"

    fun runAll(context: Context, actions: List<Action>, ruleName: String) {
        for (a in actions) run(context, a, ruleName)
    }

    fun run(context: Context, action: Action, ruleName: String) {
        when (action.type) {
            "ringer" -> setRinger(context, action.mode)
            "dnd" -> setDnd(context, action.mode == "on")
            "media_volume" -> setVolume(context, AudioManager.STREAM_MUSIC, action.percent, "медиа")
            "ring_volume" -> setVolume(context, AudioManager.STREAM_RING, action.percent, "звонок")
            "notif_volume" -> setVolume(context, AudioManager.STREAM_NOTIFICATION, action.percent, "уведомления")
            "alarm_volume" -> setVolume(context, AudioManager.STREAM_ALARM, action.percent, "будильник")
            "brightness" -> setBrightness(context, action.percent)
            "autobrightness" -> setAutoBrightness(context, action.mode == "on")
            "screen_timeout" -> setScreenTimeout(context, action.value)
            "autorotate" -> setAutoRotate(context, action.mode == "on")
            "media_control" -> mediaControl(context, action.mode)
            "flashlight" -> flashlight(context, action.mode == "on")
            "open_url" -> openUrl(context, action.url)
            "launch_app" -> launchApp(context, action.pkg)
            "notify" -> notify(context, ruleName, action.text.ifBlank { ruleName })
            "speak" -> Tts.speak(context, action.text)
            else -> RuleStore.log(context, "Неизвестное действие: ${action.type}")
        }
    }

    private fun audio(context: Context) =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun notifManager(context: Context) =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun canWrite(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Settings.System.canWrite(context) else true
    }

    private fun setRinger(context: Context, mode: String) {
        val am = audio(context)
        try {
            am.ringerMode = when (mode) {
                "silent" -> AudioManager.RINGER_MODE_SILENT
                "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            RuleStore.log(context, "Звук → $mode")
        } catch (e: Exception) {
            RuleStore.log(context, "Не удалось сменить звук ($mode): нужен доступ «Не беспокоить»")
        }
    }

    private fun setDnd(context: Context, on: Boolean) {
        val nm = notifManager(context)
        if (!nm.isNotificationPolicyAccessGranted) {
            RuleStore.log(context, "«Не беспокоить»: нет доступа — включи в приложении")
            return
        }
        try {
            nm.setInterruptionFilter(
                if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL
            )
            RuleStore.log(context, "Не беспокоить → ${if (on) "вкл" else "выкл"}")
        } catch (e: Exception) {
            RuleStore.log(context, "Ошибка «Не беспокоить»: ${e.message}")
        }
    }

    private fun setVolume(context: Context, stream: Int, percent: Int, label: String) {
        val am = audio(context)
        try {
            val max = am.getStreamMaxVolume(stream)
            val target = (max * percent.coerceIn(0, 100) / 100.0).toInt()
            am.setStreamVolume(stream, target, 0)
            RuleStore.log(context, "Громкость ($label) → $percent%")
        } catch (e: Exception) {
            RuleStore.log(context, "Ошибка громкости ($label): нужен доступ «Не беспокоить»")
        }
    }

    private fun setBrightness(context: Context, percent: Int) {
        if (!canWrite(context)) {
            RuleStore.log(context, "Яркость: нет доступа к изменению настроек")
            return
        }
        try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val v = (255 * percent.coerceIn(1, 100) / 100.0).toInt()
            Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, v)
            RuleStore.log(context, "Яркость → $percent%")
        } catch (e: Exception) {
            RuleStore.log(context, "Ошибка яркости: ${e.message}")
        }
    }

    private fun setAutoBrightness(context: Context, on: Boolean) {
        if (!canWrite(context)) {
            RuleStore.log(context, "Автояркость: нет доступа к изменению настроек")
            return
        }
        try {
            Settings.System.putInt(
                context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            RuleStore.log(context, "Автояркость → ${if (on) "вкл" else "выкл"}")
        } catch (e: Exception) {
            RuleStore.log(context, "Ошибка автояркости: ${e.message}")
        }
    }

    private fun setScreenTimeout(context: Context, seconds: Int) {
        if (!canWrite(context)) {
            RuleStore.log(context, "Таймаут экрана: нет доступа к изменению настроек")
            return
        }
        try {
            Settings.System.putInt(
                context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT,
                seconds.coerceIn(15, 1800) * 1000
            )
            RuleStore.log(context, "Таймаут экрана → $seconds сек")
        } catch (e: Exception) {
            RuleStore.log(context, "Ошибка таймаута: ${e.message}")
        }
    }

    private fun setAutoRotate(context: Context, on: Boolean) {
        if (!canWrite(context)) {
            RuleStore.log(context, "Автоповорот: нет доступа к изменению настроек")
            return
        }
        try {
            Settings.System.putInt(
                context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (on) 1 else 0
            )
            RuleStore.log(context, "Автоповорот → ${if (on) "вкл" else "выкл"}")
        } catch (e: Exception) {
            RuleStore.log(context, "Ошибка автоповорота: ${e.message}")
        }
    }

    private fun mediaControl(context: Context, mode: String) {
        val am = audio(context)
        val key = when (mode) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        try {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
            RuleStore.log(context, "Музыка → $mode")
        } catch (e: Exception) {
            RuleStore.log(context, "Ошибка управления музыкой: ${e.message}")
        }
    }

    private var torchCameraId: String? = null
    private fun flashlight(context: Context, on: Boolean) {
        try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            if (torchCameraId == null) {
                torchCameraId = cm.cameraIdList.firstOrNull { id ->
                    cm.getCameraCharacteristics(id)
                        .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
            }
            torchCameraId?.let {
                cm.setTorchMode(it, on)
                RuleStore.log(context, "Фонарик → ${if (on) "вкл" else "выкл"}")
            }
        } catch (e: Exception) {
            RuleStore.log(context, "Ошибка фонарика: ${e.message}")
        }
    }

    private fun openUrl(context: Context, url: String) {
        if (url.isBlank()) return
        try {
            val u = if (url.startsWith("http")) url else "https://$url"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(u))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            RuleStore.log(context, "Открыт сайт: $u")
        } catch (e: Exception) {
            RuleStore.log(context, "Ошибка открытия сайта: ${e.message}")
        }
    }

    private fun launchApp(context: Context, pkg: String) {
        if (pkg.isBlank()) return
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            RuleStore.log(context, "Запуск приложения: $pkg")
        } else {
            RuleStore.log(context, "Приложение не найдено: $pkg")
        }
    }

    fun ensureAlertChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                ALERT_CHANNEL, "Уведомления Автопилота",
                NotificationManager.IMPORTANCE_HIGH
            )
            notifManager(context).createNotificationChannel(ch)
        }
    }

    private fun notify(context: Context, title: String, text: String) {
        ensureAlertChannel(context)
        val n = NotificationCompat.Builder(context, ALERT_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            notifManager(context).notify((System.currentTimeMillis() % 100000).toInt(), n)
            RuleStore.log(context, "Уведомление: $text")
        } catch (e: Exception) {
            RuleStore.log(context, "Ошибка уведомления: ${e.message}")
        }
    }
}
