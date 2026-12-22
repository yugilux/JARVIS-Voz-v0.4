package com.yugilux.jarvisvoz

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.openwakeword.OpenWakeWord

/** Foreground microphone service. User opt-in is stored so the assistant can resume after system recreation. */
class WakeWordService : Service() {
    private var detector: OpenWakeWord? = null
    @Volatile private var listening = false
    @Volatile private var stopping = false
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).edit().putBoolean("wake_enabled", false).apply()
                stopping = true
                stopDetector {
                    stopForegroundCompat()
                    stopSelf(startId)
                }
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                stopDetector { updateNotification("Microfone liberado para reconhecer seu comando") }
                return START_STICKY
            }
            ACTION_RESUME -> {
                startForegroundCompat()
                startDetector()
                return START_STICKY
            }
            else -> {
                val enabled = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).getBoolean("wake_enabled", false)
                if (!enabled) { stopSelf(startId); return START_NOT_STICKY }
                stopping = false
                startForegroundCompat()
                startDetector()
                return START_STICKY
            }
        }
    }

    private fun startForegroundCompat() {
        startForeground(NOTIFICATION_ID, buildNotification("Escuta ativa — diga JARVIS"))
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun startDetector() {
        if (listening || stopping) return
        try {
            if (detector == null) {
                detector = OpenWakeWord.Builder(this)
                    .setModelAsset("jarvis.onnx")
                    .setThreshold(0.5f)
                    .setDebounceMs(2500L)
                    .build()
            }
            listening = true
            detector?.start {
                if (!listening || stopping) return@start
                Log.i(TAG, "JARVIS detectado (score=$it)")
                listening = false
                val current = detector
                Thread {
                    try { current?.stop() } catch (e: Exception) { Log.w(TAG, "Falha ao liberar microfone", e) }
                    main.post {
                        if (stopping) return@post
                        updateNotification("JARVIS detectado — abrindo o assistente")
                        val shown = JarvisVoiceInteractionService.showAssistant()
                        if (!shown) {
                            val launch = Intent(this, MainActivity::class.java).apply {
                                action = MainActivity.ACTION_WAKE
                                putExtra(MainActivity.EXTRA_WAKE, true)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            }
                            val pending = PendingIntent.getActivity(this, 1, launch, PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag())
                            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification("JARVIS detectado — toque para falar", pending))
                        }
                    }
                }.start()
            }
            updateNotification("Escuta ativa — diga JARVIS")
        } catch (e: Exception) {
            listening = false
            Log.e(TAG, "Não foi possível iniciar o detector ONNX", e)
            updateNotification("Falha ao iniciar o detector. Abra JARVIS e confira a permissão de microfone.")
        }
    }

    private fun stopDetector(done: () -> Unit) {
        val current = detector
        listening = false
        if (current == null) { done(); return }
        Thread {
            try { current.stop() } catch (e: Exception) { Log.w(TAG, "Erro ao pausar detector", e) }
            main.post { done() }
        }.start()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "JARVIS — Escuta", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Mostra quando o detector de palavra de ativação está usando o microfone."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun immutableFlag() = if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0

    private fun buildNotification(message: String, overridePending: PendingIntent? = null): Notification {
        val launch = Intent(this, MainActivity::class.java)
        val content = overridePending ?: PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag())
        val stop = PendingIntent.getService(
            this, 2, Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or immutableFlag()
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this)
        return builder.setContentTitle("JARVIS Voz")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(content)
            .addAction(Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_pause),
                "Parar",
                stop
            ).build())
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(message: String) {
        try { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message)) }
        catch (e: Exception) { Log.w(TAG, "Não foi possível atualizar a notificação", e) }
    }

    override fun onDestroy() {
        stopping = true
        listening = false
        try { detector?.release() } catch (e: Exception) { Log.w(TAG, "Erro ao liberar detector", e) }
        detector = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.yugilux.jarvisvoz.START_WAKE"
        const val ACTION_STOP = "com.yugilux.jarvisvoz.STOP_WAKE"
        const val ACTION_PAUSE = "com.yugilux.jarvisvoz.PAUSE_WAKE"
        const val ACTION_RESUME = "com.yugilux.jarvisvoz.RESUME_WAKE"
        private const val TAG = "JarvisWakeService"
        private const val CHANNEL_ID = "jarvis_voice_channel"
        private const val NOTIFICATION_ID = 7301
    }
}
