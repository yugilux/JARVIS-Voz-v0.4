# Correções aplicadas em JARVIS Voz v0.4.0-beta

## Erros corrigidos
- `JarvisAgent.kt`: adicionado import `android.content.Intent` (usado em `openKnownApp`). Sem esse import o projeto não compilava.
- `app/build.gradle`: completado com `buildTypes`, `compileOptions` (Java 17), `kotlinOptions` (jvmTarget 17). Mantidos minSdk 26, targetSdk 32, compileSdk 34 e a dependência `openwakeword-android:0.1.0`.

## Adições
- Ícone próprio simples (vetor + adaptive icon) referenciado no `AndroidManifest.xml` como `@mipmap/ic_launcher`.
- Estrutura de recursos mínima criada (`drawable`, `mipmap-anydpi-v26`, `values/colors.xml`).

## O que foi preservado integralmente
- Modelo `jarvis.onnx` em `assets/`
- Biblioteca `openwakeword-android`
- `WakeWordService`, `JarvisVoiceInteractionService`, `JarvisRecognitionService`, `JarvisSessionService`
- Agente com tool calling, memória SQLite, Keystore para API key
- Reconhecimento e TTS em pt-BR
- Workflow do GitHub Actions
- Três atalhos/intents existentes (MAIN/LAUNCHER, ASSIST, VOICE_ASSIST)

## Compilação
Não foi possível executar `gradle assembleDebug` neste ambiente (Android SDK e Gradle wrapper não estão pré-instalados). O workflow `.github/workflows/build-apk.yml` continua válido para geração do APK debug via GitHub Actions.

## Pendências (precisam de teste físico no Moto G20 / Android 11)
- Funcionamento contínuo do wake word em segundo plano e com tela bloqueada.
- Retomada automática do serviço após reinicialização do aparelho (hoje depende do `VoiceInteractionService.onReady` quando o JARVIS é o assistente padrão).
- Consumo real de bateria e RAM.
- Comportamento do papel de assistente padrão no Motorola.
- Teste real de tool calling com provedores (OpenRouter, Groq, etc.).

Projeto continua inspirado em OpenUltron / OpenJarvis, com IA remota + ferramentas locais leves, adequado para aparelho de 4 GB de RAM.
