package com.yugilux.jarvisvoz

import android.content.Intent
import android.speech.RecognitionService

/**
 * Android assistant-role compatibility stub.
 * Actual Portuguese speech recognition is handled by SpeechRecognizer in MainActivity.
 */
class JarvisRecognitionService : RecognitionService() {
    override fun onStartListening(intent: Intent?, callback: Callback?) {
        callback?.error(android.speech.SpeechRecognizer.ERROR_CLIENT)
    }

    override fun onCancel(callback: Callback?) {}

    override fun onStopListening(callback: Callback?) {}
}
