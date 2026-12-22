package com.yugilux.jarvisvoz

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** OpenAI-compatible, bounded tool-calling agent. Network calls always run off the UI thread. */
class JarvisAgent(context: Context) {
    private val app = context.applicationContext
    private val memory = JarvisMemory(app)
    private val history = mutableListOf<JSONObject>()

    fun ask(userText: String, callback: (String) -> Unit) {
        Thread {
            val answer = try { runAgent(userText.trim()) } catch (e: Exception) {
                "Não consegui completar a tarefa: ${safeMessage(e)}"
            }
            callback(answer)
        }.start()
    }

    @Synchronized
    private fun runAgent(userText: String): String {
        require(userText.isNotBlank()) { "Digite ou fale um comando." }
        val endpoint = JarvisSecureSettings.endpoint(app)
        val model = JarvisSecureSettings.model(app)
        val apiKey = JarvisSecureSettings.apiKey(app)
        require(apiKey.isNotBlank()) { "Configure uma chave de IA nas configurações do JARVIS. A API é separada da assinatura do aplicativo ChatGPT." }
        require(model.isNotBlank()) { "Configure o nome do modelo de IA." }
        validateEndpoint(endpoint)

        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt()))
        history.takeLast(18).forEach { messages.put(JSONObject(it.toString())) }
        messages.put(JSONObject().put("role", "user").put("content", userText))

        var lastAnswer = "Não recebi uma resposta final do modelo."
        for (iteration in 0 until 4) {
            val reply = request(endpoint, model, apiKey, messages)
            val choices = reply.optJSONArray("choices")
                ?: throw IllegalStateException("A resposta da IA não contém choices.")
            if (choices.length() == 0) throw IllegalStateException("A IA retornou uma resposta vazia.")
            val assistant = choices.getJSONObject(0).optJSONObject("message")
                ?: throw IllegalStateException("A resposta da IA não contém a mensagem esperada.")
            messages.put(JSONObject(assistant.toString()))
            val calls = assistant.optJSONArray("tool_calls")
            if (calls == null || calls.length() == 0) {
                lastAnswer = assistant.optString("content", "").ifBlank { "A IA não retornou texto." }
                rememberTurn(messages)
                return lastAnswer
            }
            if (iteration == 3) {
                lastAnswer = "A tarefa atingiu o limite de etapas desta versão. Divida o pedido em partes menores."
                rememberTurn(messages)
                return lastAnswer
            }
            for (i in 0 until calls.length()) {
                val call = calls.getJSONObject(i)
                val function = call.optJSONObject("function") ?: continue
                val name = function.optString("name")
                val args = try { JSONObject(function.optString("arguments", "{}")) }
                    catch (_: Exception) { JSONObject() }
                val result = executeTool(name, args)
                messages.put(
                    JSONObject()
                        .put("role", "tool")
                        .put("tool_call_id", call.optString("id"))
                        .put("content", result)
                )
            }
        }
        return lastAnswer
    }

    private fun rememberTurn(messages: JSONArray) {
        // Keep only user/assistant/tool messages from this bounded session in RAM.
        history.clear()
        val start = maxOf(1, messages.length() - 18)
        for (i in start until messages.length()) history.add(messages.getJSONObject(i))
    }

    private fun systemPrompt(): String = """
        Você é JARVIS, um assistente móvel em português brasileiro. Seja claro, estratégico e honesto.
        Planeje tarefas em etapas curtas, use ferramentas quando forem úteis e confira o resultado antes de afirmar que algo foi feito.
        Você pode consultar horário/bateria, abrir aplicativos conhecidos e guardar/recuperar memórias locais.
        Só salve uma informação quando o usuário pedir explicitamente para lembrar. Não invente resultados.
        Não envie mensagens, não faça chamadas, não compre, não apague dados e não altere configurações sensíveis.
        Quando uma tarefa não estiver disponível, explique a limitação.
        Memórias locais disponíveis (podem ser enviadas ao provedor junto com a pergunta):
        ${memory.recentForPrompt()}
    """.trimIndent()

    private fun request(endpoint: String, model: String, key: String, messages: JSONArray): JSONObject {
        val body = JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("tools", toolDefinitions())
            .put("tool_choice", "auto")
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 60000
            doOutput = true
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $key")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val providerMessage = try { JSONObject(responseText).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                throw IllegalStateException("Erro HTTP $code${providerMessage?.takeIf { it.isNotBlank() }?.let { ": ${it.take(180)}" } ?: ". Verifique provedor, chave, modelo e limite de uso."}")
            }
            return JSONObject(responseText)
        } finally {
            connection.disconnect()
        }
    }

    private fun validateEndpoint(endpoint: String) {
        val uri = URI(endpoint)
        require(uri.scheme.equals("https", true)) { "Use um endereço HTTPS para proteger a chave." }
        require(uri.path.orEmpty().endsWith("/chat/completions")) { "Informe a URL completa de chat/completions." }
        val allowed = setOf("api.openai.com", "openrouter.ai", "api.groq.com", "api.deepseek.com", "integrate.api.nvidia.com")
        require(uri.host?.lowercase(Locale.ROOT) in allowed) {
            "Este protótipo aceita OpenAI, OpenRouter, Groq, DeepSeek ou NVIDIA. Outros provedores precisam de adaptação segura."
        }
    }

    private fun toolDefinitions(): JSONArray {
        val tools = JSONArray()
        fun add(name: String, description: String, properties: JSONObject, required: JSONArray = JSONArray()) {
            tools.put(JSONObject().put("type", "function").put("function", JSONObject()
                .put("name", name).put("description", description)
                .put("parameters", JSONObject().put("type", "object").put("properties", properties).put("required", required))))
        }
        add("get_device_time", "Consultar data e horário local do aparelho.", JSONObject())
        add("get_battery_status", "Consultar nível e estado da bateria.", JSONObject())
        add("open_app", "Abrir um aplicativo conhecido instalado no aparelho. Não envia dados.",
            JSONObject().put("app_name", JSONObject().put("type", "string").put("description", "Nome: YouTube, WhatsApp, Chrome, Configurações, Audiomack ou ChatGPT")),
            JSONArray().put("app_name"))
        add("remember_fact", "Salvar uma memória local somente quando o usuário pedir explicitamente para lembrar.",
            JSONObject().put("key", JSONObject().put("type", "string")).put("value", JSONObject().put("type", "string")),
            JSONArray().put("key").put("value"))
        add("recall_memory", "Pesquisar memórias que foram salvas neste aparelho.",
            JSONObject().put("query", JSONObject().put("type", "string")), JSONArray().put("query"))
        return tools
    }

    private fun executeTool(name: String, args: JSONObject): String = when (name) {
        "get_device_time" -> SimpleDateFormat("EEEE, dd 'de' MMMM 'de' yyyy, HH:mm:ss", Locale("pt", "BR")).format(Date())
        "get_battery_status" -> {
            val bm = app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            "Bateria: $level%."
        }
        "remember_fact" -> memory.remember(args.optString("key"), args.optString("value"))
        "recall_memory" -> memory.search(args.optString("query"))
        "open_app" -> openKnownApp(args.optString("app_name"))
        else -> "Ferramenta não disponível nesta versão: $name"
    }

    private fun openKnownApp(appName: String): String {
        val apps = mapOf(
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "chrome" to "com.android.chrome",
            "configurações" to "com.android.settings",
            "settings" to "com.android.settings",
            "audiomack" to "com.audiomack",
            "chatgpt" to "com.openai.chatgpt"
        )
        val pkg = apps[appName.trim().lowercase(Locale.ROOT)]
            ?: return "Por segurança, só posso abrir aplicativos desta lista inicial: YouTube, WhatsApp, Chrome, Configurações, Audiomack e ChatGPT."
        val launch = app.packageManager.getLaunchIntentForPackage(pkg)
            ?: return "Esse aplicativo não foi encontrado instalado."
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(launch)
        return "Solicitei a abertura de $appName."
    }

    private fun safeMessage(e: Exception): String =
        (e.message ?: "erro desconhecido").replace(Regex("(?i)bearer\\s+\\S+"), "Bearer [oculto]").take(240)
}
