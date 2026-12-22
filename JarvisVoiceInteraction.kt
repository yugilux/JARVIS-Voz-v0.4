package com.yugilux.jarvisvoz

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Build
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.Manifest
import android.content.pm.PackageManager
import android.util.Log

class JarvisVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        instance = this
        val enabled = getSharedPreferences("jarvis_settings", Context.MODE_PRIVATE)
            .getBoolean("wake_enabled", false)
        val granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (enabled && granted) {
            val intent = Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_START)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            } catch (e: Exception) {
                Log.w("JarvisVIS", "Não foi possível reiniciar a escuta", e)
            }
        }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var instance: JarvisVoiceInteractionService? = null
        fun showAssistant(): Boolean {
            val service = instance ?: return false
            service.showSession(Bundle().apply { putBoolean("jarvis_wake", true) }, VoiceInteractionSession.SHOW_WITH_ASSIST)
            return true
        }
    }
}

class JarvisSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = JarvisSession(this)
}

class JarvisSession(context: Context) : VoiceInteractionSession(context) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val intent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_WAKE
            putExtra(MainActivity.EXTRA_WAKE, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        try { context.startActivity(intent) } catch (e: Exception) { Log.e("JarvisSession", "Não foi possível abrir o painel", e) }
        finish()
    }
}
