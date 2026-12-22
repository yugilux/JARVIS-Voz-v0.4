# JARVIS Voz — versão 0.4.0-beta (protótipo Android)

## O que foi mantido e corrigido
- A estrutura Android Kotlin original.
- A biblioteca `openwakeword-android`.
- O modelo personalizado `app/src/main/assets/jarvis.onnx` do pacote integrado.
- Serviço de escuta em primeiro plano com ações de pausar, retomar e parar.
- Configuração de assistente Android (`VoiceInteractionService`) inspirada nos padrões públicos do projeto Hark.

## Recursos adicionados nesta versão beta
- Núcleo remoto compatível com APIs no formato OpenAI Chat Completions.
- Ciclo de agente limitado a quatro chamadas, com ferramentas locais e allowlist de aplicativos.
- Memória factual local usando SQLite.
- Chave API protegida pelo Android Keystore (AES-GCM).
- Reconhecimento de fala em pt-BR usando o serviço de fala instalado no Android.
- Resposta falada com Android TextToSpeech, quando houver voz pt-BR instalada.
- Ferramentas iniciais: data/hora, bateria, abrir apps selecionados, salvar e recuperar memórias.

## Importante: estado de validação
Este é um **protótipo de código**, ainda não compilado pelo GitHub Actions nem testado no Moto G20. A estrutura de assistente padrão e a retomada após reinicialização precisam de teste físico. Não considerar a escuta contínua como garantida até esses testes.

## Como ativar
1. Instale o APK de depuração depois que o GitHub Actions concluir a compilação.
2. Abra JARVIS e conceda permissão de microfone.
3. Toque em `DEFINIR COMO ASSISTENTE DO ANDROID` e escolha JARVIS, se o Android mostrar essa opção.
4. Toque em `ATIVAR ESCUTA JARVIS`. Deve aparecer uma notificação persistente.
5. Configure um provedor de IA HTTPS, modelo e chave API. A chave é armazenada criptografada localmente.
6. Para conversar sem falar a palavra de ativação, use `FALAR COM JARVIS` ou digite um comando.

## Provedores aceitos pelo protótipo
- OpenAI: `https://api.openai.com/v1/chat/completions`
- OpenRouter: `https://openrouter.ai/api/v1/chat/completions`
- Groq: `https://api.groq.com/openai/v1/chat/completions`
- DeepSeek: `https://api.deepseek.com/chat/completions`
- NVIDIA: `https://integrate.api.nvidia.com/v1/chat/completions`

O modelo escolhido precisa suportar chamadas de ferramentas (tool calling). A chave de API e o uso do provedor são separados da assinatura do app ChatGPT e podem ter cobrança/limites. Não cole chaves em conversas nem compartilhe o APK com sua chave.

## Limitações atuais
- O reconhecimento de fala usa o serviço disponível no Android; dependendo do serviço, pode precisar de internet.
- O JARVIS não executa envio de mensagens, chamadas, compras, exclusões ou alterações sensíveis nesta versão.
- A lista inicial de apps permitidos é curta e poderá ser ampliada após teste.
- O protótipo não treina nem altera pesos de modelos. A memória local guarda fatos; isso não equivale à aprendizagem de modelo do OpenJarvis.
- O modelo local Gemma 4 do OpenUltron não foi incluído: o próprio projeto recomenda 6 GB+ de RAM e o arquivo tem cerca de 2,5 GB, acima do perfil adequado para o Moto G20 de 4 GB.
- O suporte de voz com tela bloqueada depende de o usuário definir JARVIS como assistente padrão e das regras do fabricante/Android.

## Compilação pelo GitHub Actions
O workflow `.github/workflows/build-apk.yml` usa JDK 17 e Gradle 8.7 para executar `gradle assembleDebug` e publicar o APK como artefato. O workflow precisa ser executado em um repositório GitHub acessível.

## Referências técnicas
- OpenUltron (Apache-2.0): https://github.com/codeWithNitish01/OpenUltron
- OpenJarvis (Apache-2.0): https://github.com/open-jarvis/OpenJarvis
- Hark (Apache-2.0): https://github.com/OpenAppCapabilityProtocol/hark
- AndroClaw (MIT): https://github.com/AndroClawD/AndroClaw
- openWakeWord Android: https://github.com/msnilsen/openwakeword-android
