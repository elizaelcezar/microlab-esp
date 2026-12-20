# MicroLab ESP — MicroPython no bolso

Aplicativo Android (APK) para conectar, programar e controlar uma ou várias **ESP32-C3 Super Mini** por USB OTG, direto do celular, sem computador, sem internet e sem drivers.

## O que o app faz

- **Guia animado de conexão**: na primeira abertura (e por um atalho fixo na tela inicial, em Placas e na tela de gravação), um guia interativo em 5 passos mostra animadamente como ligar a ESP32-C3 Super Mini ao celular pelo cabo USB-C + OTG, como permitir o acesso USB no Android, como tocar em Conectar no app e, opcionalmente, como usar BOOT + RESET no modo bootloader manual. O guia deixa explícito que **não existe botão de parear** — a única “conexão” é a permissão USB do Android.
- **Conecta pela USB Serial/JTAG nativa do ESP32-C3** (VID `303A`, PID `1001`) usando o driver CDC-ACM próprio do app.
- **Grava o firmware oficial do MicroPython v1.29.0** (ESP32_GENERIC_C3, imagem completa no offset `0x0`) usando o protocolo do ROM bootloader Espressif via SLIP — sem esptool externo. Também aceita outro arquivo `.bin` completo pelo seletor de arquivos.
- **Console REPL ao vivo**: comandos, `Ctrl-C`, `Ctrl-D`, `Ctrl-B`, `Ctrl-A`, soft reboot e comandos rápidos.
- **Projetos MicroPython**: editor de código com salvamento automático, vários arquivos por projeto, modelos prontos (pisca LED, ADC, scanner I2C, multi-placa), importação/exportação local em JSON.
- **Um ou mais ESPs**: associe várias placas ao mesmo projeto; cada uma recebe os arquivos + um `device_config.py` gerado com `ALIAS` e `ROLE` próprios.
- **Envio e execução**:
  - `Só enviar`: grava os arquivos na(s) placa(s).
  - `Executar main.py agora`: envia e executa pelo Raw REPL, mostrando a saída de cada placa (até 60 s, com botão Parar).
  - `Enviar e reiniciar`: envia e reinicia as placas para o `main.py` rodar sozinho no boot — ideal para várias placas ao mesmo tempo.
- **Arquivos da placa**: lista, visualiza, executa (com parada) e exclui arquivos na raiz do MicroPython.
- **Logs inteligentes e diagnóstico copiável**: cada erro relevante (USB, conexão, gravação, REPL, arquivos, projetos) gera um botão **Copiar diagnóstico**. O relatório inclui versão do app, Android, modelo do celular, portas USB, estado das placas, firmware, últimas ações e stack traces — pronto para colar no chat. Também captura crashes não tratados para a próxima abertura.
- **Tela inicial minimalista**: resumo compacto no topo, ações rápidas em grade 2x2, estados vazios enxutos e diagnóstico em uma linha compacta, com rolagem confortável até a barra inferior.
- **100% offline e sem permissões de rede** — o APK nem declara `INTERNET`.

## Instalação

1. Copie o APK `MicroLab-ESP-1.3.0.apk` para o celular e instale (autorize "instalar de fontes desconhecidas" se o Android pedir).
2. Requisitos: Android 8.0 (API 26) ou superior com **USB Host/OTG**.
3. Conecte a ESP32-C3 Super Mini com **cabo USB-C de dados** + adaptador OTG (USB-C ou USB-A, conforme o celular).

## Guia animado de conexão

Ao abrir o app pela primeira vez, o guia animado já aparece. Ele também pode ser aberto a qualquer momento pelo cartão **“Como conectar a ESP32-C3”** na tela inicial, pelo botão **“Ver guia animado de conexão”** na aba Placas e pelos atalhos na tela de gravação de firmware.

| Passo | O que a animação mostra |
| --- | --- |
| 1. Use o cabo certo | O conector sai da porta do celular, percorre o cabo e encaixa na porta USB-C da placa; o LED acende. |
| 2. A placa é reconhecida | A tela do celular mostra “Dispositivo USB detectado” e pacotes de energia percorrem o cabo. |
| 3. Permita o acesso USB | Aparece a janela do Android “Permitir acesso USB?” com o toque animado em **Permitir**. É aqui que o guia reforça: não há botão de parear nem Bluetooth. |
| 4. Toque em Conectar no app | A tela mostra o botão **Conectar** sendo tocado e mudando para **MicroPython pronto**. |
| 5. BOOT e RESET (opcional) | Close-up da placa com a sequência animada **1 Segure BOOT → 2 Toque RESET → 3 Solte BOOT**, usada apenas se a gravação automática não entrar em modo bootloader. |

O guia avança sozinho a cada 8 segundos (com botão para pausar), tem botões Voltar/Avançar e, no último passo, **Concluir** e **Abrir Placas**.

Prévia visual dos cinco passos: [`docs/guia-animado-preview.png`](docs/guia-animado-preview.png)

## Primeiro uso

1. Siga o **guia animado** que abre na primeira vez (ou abra-o depois pela tela inicial).
2. Abra **Placas** e toque em **Conectar** (ou **Permitir e conectar**). Autorize o acesso USB quando o Android perguntar.
3. Se a placa for nova/vazia, o app mostra "Sem MicroPython". Toque em **Gravar MicroPython** (ou use o atalho na aba Início).
   - O app reinicia a placa em modo bootloader automaticamente, grava o firmware e testa o REPL ao final.
   - Se a placa não entrar sozinha em modo bootloader: segure **BOOT (GPIO 9)**, toque em **RESET**, solte **BOOT** e use **"Já está em modo bootloader — gravar agora"**.
   - Na primeira gravação o Android pode pedir permissão USB mais de uma vez (a placa se re-enumera ao entrar/sair do bootloader). Toque em **Permitir**.
4. Abra **Projetos**, crie um projeto a partir de um modelo, edite o `main.py` e toque em **Enviar para as placas**.
5. Na aba **Executar**, use **Executar main.py agora** (com saída ao vivo e botão Parar) ou **Enviar e reiniciar**.

## Várias placas

- Conecte as placas por um hub USB-C (ou adaptador OTG com hub).
- No projeto, aba **Placas**, ative cada placa e defina **ALIAS** (ex.: `sala`, `garagem`) e **ROLE** (ex.: `mestre`, `sensor`, `atuador`).
- O código pode usar:

```python
import device_config
print(device_config.ALIAS, device_config.ROLE)
```

- `Enviar e reiniciar` manda o projeto para todas as placas conectadas do projeto e reinicia cada uma; cada `main.py` roda de forma autônoma com sua configuração.
- `Executar main.py agora` executa em todas ao mesmo tempo e mostra a saída separada por placa; o botão **Parar** envia `Ctrl-C` para todas.

## Logs e diagnóstico (para copiar e colar)

Os logs ficam disponíveis em **Início → Diagnóstico** (ou pelo ícone de terminal no topo da tela inicial). A tela **Diagnóstico & logs** mostra os eventos mais recentes primeiro, com filtro **Tudo / Só erros**, e oferece:

- **Copiar tudo** / **Copiar erros** (ou **Copiar somente os erros (N)**): copia o relatório completo para a área de transferência e mostra um aviso “Diagnóstico copiado!”.
- **Compartilhar**: abre o compartilhamento do Android com o mesmo relatório.
- **Limpar**: apaga os logs depois de confirmação.

Atalhos diretos para copiar o diagnóstico aparecem exatamente onde o erro acontece:

- **Placas**: botão **Copiar diagnóstico** no cartão da placa com erro de conexão.
- **Gravar MicroPython**: botões **Copiar diagnóstico do erro** e **Abrir todos os logs** quando a gravação falha.
- **Projeto → Executar**: botão **Copiar diagnóstico** abaixo da atividade do projeto.

O relatório copiado tem três blocos:

1. **Ambiente**: versão do app, Android/API, fabricante/modelo, hardware, idioma e data/hora.
2. **Estado no momento da cópia**: firmware embutido e SHA-256, fase/progresso da gravação, portas USB (VID:PID, serial, permissão), placas e estágio, sessões abertas, reconexão automática, jobs ativos e projetos.
3. **Logs**: eventos cronológicos com nível (`INFO`, `AVISO`, `ERRO`, `DEBUG`), tag (`USB`, `CONEXÃO`, `REPL`, `FLASH`, `ARQUIVOS`, `PROJETO`, `CRASH`…), mensagem e detalhes/stack traces.

Exemplo de uso: reproduza o erro, toque em **Copiar diagnóstico**, abra o chat e cole. Se o app tiver fechado sozinho, na próxima abertura haverá um registro `E/CRASH` com a exceção não tratada da execução anterior.

## Firmware incluído

| Item | Valor |
| --- | --- |
| Arquivo | `ESP32_GENERIC_C3-20260824-v1.29.0.bin` |
| Versão | MicroPython v1.29.0 (24/08/2026) |
| Alvo | ESP32_GENERIC_C3 (USB Serial/JTAG em GPIO 18/19) |
| Tamanho | 1.754.736 bytes (1,67 MB) |
| Offset de gravação | `0x0` (imagem completa) |
| SHA-256 | `bf72ed9eb88ad3a8f49d02c3d371f9ea34c90a8a303aeb9e324d8efd4a2a655a` |
| Fonte | https://micropython.org/resources/firmware/ESP32_GENERIC_C3-20260824-v1.29.0.bin |

O firmware é embutido no APK em `app/src/main/assets/firmware/micropython_esp32c3.bin` e não é baixado da internet.

> Observação: o firmware oficial `ESP32_GENERIC_C3` é indicado para módulos ESP32-C3 revisão 3 ou mais recente, com 4 MB ou mais de flash — é o caso das Super Mini atuais. Para firmware personalizado, use apenas imagens completas para ESP32-C3 no offset `0x0`; o app valida o byte mágico `0xE9` e, quando o bootloader informa, o chip ID (5 = ESP32-C3).

## Pinagem útil da ESP32-C3 Super Mini

- LED onboard: **GPIO 8** (acende em nível baixo, `0`).
- ADC1: GPIO 0 a 4 (ex.: leitura no GPIO 0 com atenuação `ATTN_11DB`).
- I2C padrão nos exemplos: **SDA = GPIO 8**, **SCL = GPIO 9** (`SoftI2C`).
- USB nativo: GPIO 18 (D−) e 19 (D+), já ligado ao conector USB-C.

## Como o app foi feito

- Kotlin + Jetpack Compose (Material 3), tema escuro, `minSdk 26`, `targetSdk 36`.
- `usb/CdcAcmSerial.kt`: driver CDC-ACM mínimo sobre `UsbManager` (bulk IN/OUT + `SET_LINE_CODING`/`SET_CONTROL_LINE_STATE`).
- `esp/EsptoolFlasher.kt`: SLIP, comandos do ROM bootloader (`SYNC`, `GET_SECURITY_INFO`, `FLASH_BEGIN/DATA/END`) e sequência de reset USB Serial/JTAG (`DTR/RTS`).
- `esp/MicroPythonClient.kt`: Raw REPL (Ctrl-A/Ctrl-D/Ctrl-B), upload/download de arquivos em blocos base64, execução de scripts e interrupção.
- `esp/Capture.kt`: buffer de captura cancelável para respostas do REPL.
- `data/ProjectStore.kt`: projetos persistidos em `filesDir/projects.json`.
- Sem bibliotecas de terceiros de USB, rede ou banco de dados.

## Compilar

```bash
cd /workspace/microlab-esp
./gradlew testDebugUnitTest assembleDebug
./gradlew assembleRelease
```

- APK debug: `app/build/outputs/apk/debug/app-debug.apk`
- APK release assinado: `app/build/outputs/apk/release/app-release.apk`
- Assinatura de release: configure `local.properties` (não versionado) ou variáveis de ambiente `MICROLAB_STORE_FILE`, `MICROLAB_STORE_PASSWORD`, `MICROLAB_KEY_ALIAS` e `MICROLAB_KEY_PASSWORD`. `MICROLAB_STORE_FILE` é resolvido relativo à raiz do projeto; o keystore e as senhas nunca devem ser versionados. Sem essas credenciais, o release é gerado sem assinatura e o debug/testes continuam funcionando.

Os testes unitários cobrem SLIP/checksum, buffer de captura, parser de informações da placa, validação de nomes, a sequência de reset DTR/RTS da USB Serial/JTAG (idêntica à do esptool) e o protocolo de gravação completo contra um ROM bootloader simulado em memória (incluindo rejeição de chip errado, imagem inválida e o comando final de reboot).

## Limitações conhecidas

- O driver USB implementado é CDC-ACM (USB Serial/JTAG do ESP32-C3). Adaptadores USB-UART externos (CH340, CP2102, FTDI) não são suportados nesta versão.
- A gravação automática depende da placa aceitar o reset por DTR/RTS da USB Serial/JTAG. Se a placa não entrar em bootloader, use o modo manual (BOOT + RESET).
- Não há emulação de teclado ANSI completa no console (setas/histórico); o REPL amigável funciona com linha de comando, teclas de controle e comandos rápidos.
- `Executar main.py agora` tem limite de 60 s por execução; scripts em loop infinito devem ser parados manualmente ou rodar via `Enviar e reiniciar`.
- A gravação foi validada com simulação de protocolo em testes unitários; recomenda-se um teste real em uma ESP32-C3 Super Mini antes de distribuir em produção.
