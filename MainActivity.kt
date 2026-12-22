package com.yugilux.jarvisvoz

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var conversation: TextView
    private lateinit var endpointField: EditText
    private lateinit var modelField: EditText
    private lateinit var keyField: EditText
    private lateinit var messageField: EditText
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speakReply = false
    private var pendingStartListening = false
    private val agent by lazy { JarvisAgent(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        loadSettings()
        initTts()
        if (intent?.getBooleanExtra(EXTRA_WAKE, false) == true) {
            showOnLockScreen()
            window.decorView.postDelayed({ startSpeechInput(true) }, 450)
        }
    }

    private fun buildScreen() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 30, 28, 28)
        }
        content.addView(TextView(this).apply { text = "JARVIS — Assistente móvel"; textSize = 24f })
        status = TextView(this).apply {
            text = "Base v0.4 beta. Ativação por voz e núcleo de IA em integração."
            textSize = 14f
            setPadding(0, 12, 0, 12)
        }
        content.addView(status)
        content.addView(actionButton("DEFINIR COMO ASSISTENTE DO ANDROID") { requestAssistantRole() })
        content.addView(actionButton("ATIVAR ESCUTA JARVIS") { enableWakeWord() })
        content.addView(actionButton("PARAR ESCUTA") { disableWakeWord() })
        content.addView(TextView(this).apply { text = "Configuração da inteligência (API remota opcional)"; textSize = 18f; setPadding(0, 24, 0, 8) })
        endpointField = field("URL HTTPS de chat/completions", "https://openrouter.ai/api/v1/chat/completions")
        modelField = field("Nome exato do modelo", "ex.: nome/modelo")
        keyField = field("Chave API (fica criptografada neste aparelho)", "Cole sua chave aqui").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        content.addView(endpointField)
        content.addView(modelField)
        content.addView(keyField)
        content.addView(actionButton("SALVAR CONFIGURAÇÃO DE IA") { saveSettings() })
        content.addView(actionButton("ESQUECER CHAVE API") {
            JarvisSecureSettings.forgetApiKey(this)
            status.text = "Chave removida do armazenamento criptografado."
        })
        content.addView(TextView(this).apply {
            text = "A API do provedor é separada da assinatura do aplicativo ChatGPT. O uso pode ter limites ou custos. Nunca envie sua chave em uma conversa."
            textSize = 12f
            setPadding(0, 8, 0, 16)
        })
        content.addView(TextView(this).apply { text = "Conversa"; textSize = 18f; setPadding(0, 16, 0, 8) })
        conversation = TextView(this).apply { text = "JARVIS pronto para receber comandos.\n"; textSize = 16f; setPadding(0, 8, 0, 12) }
        content.addView(conversation)
        content.addView(actionButton("FALAR COM JARVIS") { startSpeechInput(false) })
        messageField = field("Digite um comando", "Ex.: lembre que prefiro respostas objetivas")
        content.addView(messageField)
        content.addView(actionButton("ENVIAR COMANDO") { sendTextMessage() })
        val scroll = ScrollView(this).apply { addView(content) }
        setContentView(scroll)
    }

    private fun field(label: String, hintText: String): EditText = EditText(this).apply {
        hint = "$label — $hintText"
        textSize = 14f
        setSingleLine(true)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun actionButton(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label
        setOnClickListener { action() }
    }

    private fun loadSettings() {
        endpointField.setText(JarvisSecureSettings.endpoint(this))
        modelField.setText(JarvisSecureSettings.model(this))
        keyField.hint = if (JarvisSecureSettings.hasApiKey(this)) "Chave já salva. Deixe vazio para manter." else "Cole sua chave aqui"
    }

    private fun saveSettings() {
        try {
            JarvisSecureSettings.save(this, endpointField.text.toString(), modelField.text.toString(), keyField.text.toString())
            keyField.text.clear()
            keyField.hint = "Chave salva de forma criptografada. Deixe vazio para manter."
            status.text = "Configuração salva. A chave fica protegida pelo Android Keystore."
        } catch (e: Exception) {
            status.text = e.message ?: "Não foi possível salvar a configuração."
        }
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val manager = getSystemService(RoleManager::class.java)
            if (manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                if (manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                    status.text = "JARVIS já é o assistente digital padrão."
                } else startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT), REQUEST_ASSISTANT_ROLE)
            } else status.text = "Este Android não disponibilizou a função de assistente padrão."
        } else {
            startActivity(Intent("android.settings.VOICE_INPUT_SETTINGS"))
        }
    }

    private fun enableWakeWord() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MICROPHONE)
            return
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("wake_enabled", true).apply()
        val intent = Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_START)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
            status.text = "Escuta solicitada. A notificação persistente deve aparecer. Configure JARVIS como assistente padrão para o painel de voz do sistema."
        } catch (e: Exception) { status.text = "O Android bloqueou a inicialização: ${e.javaClass.simpleName}. Abra o app e tente novamente." }
    }

    private fun disableWakeWord() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean("wake_enabled", false).apply()
        startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP))
        status.text = "Escuta desativada."
    }

    private fun startSpeechInput(fromWakeWord: Boolean) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingStartListening = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MICROPHONE)
            return
        }
        pauseWakeWord()
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Este aparelho não disponibilizou um serviço de reconhecimento de fala."
            resumeWakeWord()
            return
        }
        try {
            recognizer?.destroy()
            val speech = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer = speech
            speech.setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (spoken.isBlank()) { status.text = "Não entendi. Tente novamente."; resumeWakeWord() }
                    else { messageField.setText(spoken); sendMessage(spoken, true) }
                }
                override fun onError(error: Int) {
                    status.text = "Não consegui reconhecer a fala (código $error). Você pode digitar o comando."
                    resumeWakeWord()
                }
                override fun onReadyForSpeech(params: Bundle?) { status.text = "Estou ouvindo. Fale agora." }
                override fun onBeginningOfSpeech() { status.text = "Fala detectada..." }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { status.text = "Processando sua solicitação..." }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            window.decorView.postDelayed({
                try { speech.startListening(speechIntent) } catch (e: Exception) {
                    status.text = "Falha ao iniciar o reconhecimento de voz."
                    resumeWakeWord()
                }
            }, if (fromWakeWord) 350L else 150L)
        } catch (e: Exception) {
            status.text = "Reconhecimento de fala indisponível."
            resumeWakeWord()
        }
    }

    private fun sendTextMessage() {
        val text = messageField.text.toString().trim()
        if (text.isNotBlank()) sendMessage(text, false)
    }

    private fun sendMessage(text: String, spoken: Boolean) {
        append("Você", text)
        status.text = "JARVIS está pensando..."
        speakReply = spoken
        agent.ask(text) { answer -> runOnUiThread {
            append("JARVIS", answer)
            status.text = "Resposta recebida."
            if (speakReply) speak(answer) else resumeWakeWord()
        } }
    }

    private fun append(who: String, text: String) {
        conversation.append("\n$who: $text\n")
    }

    private fun initTts() {
        tts = TextToSpeech(this) { result ->
            ttsReady = result == TextToSpeech.SUCCESS
            if (ttsReady) {
                val languageResult = tts?.setLanguage(Locale("pt", "BR"))
                if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    status.text = "A voz pt-BR não está instalada. Instale uma voz em português nas configurações de texto para fala."
                }
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { runOnUiThread { resumeWakeWord() } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { runOnUiThread { resumeWakeWord() } }
                })
            }
        }
    }

    private fun speak(text: String) {
        if (!ttsReady || tts == null) { status.text = "Resposta pronta. A voz pt-BR não está disponível."; resumeWakeWord(); return }
        tts?.speak(text.take(2500), TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
    }

    private fun pauseWakeWord() {
        startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_PAUSE))
    }

    private fun resumeWakeWord() {
        if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean("wake_enabled", false)) {
            startService(Intent(this, WakeWordService::class.java).setAction(WakeWordService.ACTION_RESUME))
        }
    }

    private fun showOnLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.getBooleanExtra(EXTRA_WAKE, false) == true) {
            showOnLockScreen()
            window.decorView.postDelayed({ startSpeechInput(true) }, 400)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MICROPHONE && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            if (pendingStartListening) { pendingStartListening = false; startSpeechInput(false) }
            else enableWakeWord()
        } else if (requestCode == REQUEST_MICROPHONE) {
            status.text = "Permissão de microfone negada. A ativação por voz não pode funcionar sem ela."
        }
    }

    override fun onDestroy() {
        recognizer?.destroy(); recognizer = null
        tts?.stop(); tts?.shutdown(); tts = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_WAKE = "com.yugilux.jarvisvoz.ACTION_WAKE"
        const val EXTRA_WAKE = "jarvis_wake"
        const val PREFS = "jarvis_settings"
        private const val REQUEST_MICROPHONE = 8
        private const val REQUEST_ASSISTANT_ROLE = 91
    }
}
