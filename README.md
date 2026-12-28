<div align="center">

<img src="app/src/main/res/drawable/app_logo.png" alt="AdbStraker Logo" width="128"/>

# AdbStraker

**Espelhamento de tela e controle remoto Android → Android via Wi-Fi, USB-C OTG ou VPS.**
**Cliente nativo do Scrcpy v4.1 para Android — sem PC e sem root.**

Mantido por **[@eduardo20042004](https://github.com/eduardo20042004)**

[![Release](https://img.shields.io/github/v/release/eduardo20042004/AdbStraker?style=flat-square&color=18181B&label=release)](https://github.com/eduardo20042004/AdbStraker/releases/latest)
[![Download AdbStraker](https://img.shields.io/badge/AdbStraker-v2.5.0-FFFFFF?style=flat-square&logo=android&logoColor=09090B)](https://github.com/eduardo20042004/AdbStraker/releases/latest)
[![AdbStraker Helper](https://img.shields.io/badge/AdbStraker%20Helper-v1.5.0-22C55E?style=flat-square&logo=android&logoColor=white)](https://github.com/eduardo20042004/AdbStraker/releases/latest)
[![License](https://img.shields.io/badge/license-Apache--2.0-3B82F6?style=flat-square)](LICENSE)

</div>

---

<div align="center">
  <img src="public/screenshot_1.jpg" width="280" alt="Controle total — Wi-Fi, USB OTG, VPS e monitor em tempo real"/>
  &nbsp;&nbsp;
  <img src="public/screenshot_2.jpg" width="280" alt="Espelhamento com zoom e gravação MP4"/>
  &nbsp;&nbsp;
  <img src="public/screenshot_3.jpg" width="280" alt="Ficheiros, Helper embutido e identidade única"/>
</div>

---

## 📖 O que é

**AdbStraker** é um cliente open-source do **scrcpy** que roda **no próprio Android**: visualize e controle outro celular (por exemplo, um aparelho com tela quebrada ou sem resposta) direto do seu smartphone — pela rede local Wi-Fi, por um cabo USB-C OTG **ou pela Internet através de uma VPS** (relé InstaBox). O tráfego local fica na sua rede ou no cabo; a longa distância passa por **sua própria máquina na nuvem**.

## 🆕 Novidades da v2.5.0

- **Lista de aparelhos sempre visível** — a aba VPS mantém TODOS os aparelhos que já se conectaram, mesmo **offline**, com a data/hora do último contato em fonte minúscula (pt-BR). Sobrevive a reinícios do relay.
- **Controles remotos de tela** — na aba VPS: **DESBLOQUEAR**, **BLOQUEAR** e **GRAVAR DESBLOQUEIO** (envia PIN/keycodes por ADB e acorda a tela do alvo antes de espelhar).
- **Gravação MP4 corrigida** — `reset_video` + força de keyframe no início da gravação: nada mais de «Nenhum quadro foi gravado» ao gravar depois de abrir o espelho.
- **Verificação ed25519 do relé (estilo RustDesk)** — o relay assina um desafio por conexão com sua chave privada; Helper e controlador **recusam relé falso/MITM** em vez de só avisar.
- **Helper v1.5.0 invisível** — abrir o ícone não mostra NADA (inicia o serviço e fecha, inclusive no Android 10); presença a cada 15 s; ops de estado remotas (`ping`/`aparelho`/`bateria`); prova do relé em modo **estrito**.
- **Servidor próprio no repositório** — [`server/relay_v4.py`](server/) é exatamente o código que roda em produção, e [`tools/`](tools/) traz os testes usados antes de cada release.
## ✨ Funcionalidades

- **Modos Wi-Fi, USB-C OTG e VPS** — conexão por Wi-Fi/hotspot local (ADB TCP/IP), por cabo direto com ponte ADB em loopback em memória, ou à distância pelo **AdbStraker Relay** hospedado na sua máquina InstaBox.
- **Acesso à distância via VPS (InstaBox)** — aba **VPS** na tela inicial: mostra a máquina (`NO AR` / `EM PAUSA`), tem botão **INICIAR** para acordá-la pela API oficial e lista os aparelhos conectados ao relé em tempo real (livre/em uso) — **e mantém os offline visíveis com data/hora do último contato** —, com um toque para conectar e botões **DESBLOQUEAR / BLOQUEAR / GRAVAR DESBLOQUEIO** para a tela do alvo.
- **Máquina sempre acordada durante o uso** — o app renova automaticamente o *activity lease* da InstaBox a cada 25 s de sessão (impede a auto-pausa de 30 min); ao terminar, a máquina volta a pausar sozinha.
- **Helper embutido no APK** — o **AdbStraker Helper v1.5.0** vive DENTRO do AdbStraker (`assets/adbstraker-helper.apk`): instale no alvo via USB OTG ou Wi-Fi com um toque, **sem baixar nada** (Menu → Helper e APKs). O v1.5.0 abre **invisível** (inicia o serviço e fecha) e **recusa relé não autêntico** (prova ed25519 estrita). Também continua disponível como APK separado.
- **Helper conectado à distância** — o Helper agora fala com o AdbStraker Relay (WebSocket, TLS): registra o aparelho pelo ANDROID_ID e, quando um controlador pareia, faz o pipe do ADB (`127.0.0.1:5555`) até a VPS com reconexão automática.
- **ID do alvo capturado na instalação** — ao instalar o Helper (USB/Wi-Fi), o app lê o `android_id` do aparelho e o associa ao alvo — é a identidade usada pelo relé.
- **Pareamento sem fio Android 11+** — pareie via QR code ou código de 6 dígitos com mDNS. O AdbStraker **não precisa de permissão de câmera**.
- **Troca quente entre múltiplos dispositivos** — mantenha vários dispositivos Wi-Fi conectados em segundo plano e alterne em tela cheia com um toque. Apenas o dispositivo visível roda um decodificador `MediaCodec`.
- **Pipeline de vídeo por hardware** — decodificação H.264/H.265 com `MediaCodec` (`KEY_LOW_LATENCY`) renderizando direto numa `SurfaceView`.
- **Controles completos** — toque multi-touch encaminhado, trava de retrato, ligar/desligar display físico, sincronização bidirecional de clipboard, HUD superior fino com FPS, dock inferior (`Power`, `Display Off/On`, `Back`, `Home`, `Recents`) e botão flutuante de ocultar/mostrar.
- **Zoom e modos de tela** — pinça para zoom (1x–6x), duplo toque para alternar, e modos **Ajustar / Preencher / Esticar**.
- **Gravação MP4 no controlador** — grava o stream H.264/H.265 em MP4 e captura PNG da tela do alvo.
- **Gerenciador de ficheiros do alvo** — navegue, envie, baixe, crie pastas, remova e instale APKs direto do controlador.
- **Controles combináveis de privacidade/anti-toque** — os três são independentes e podem ficar ativos ao mesmo tempo:
  - **Apenas ver** — trava os SEUS toques no controlador (nada é enviado ao alvo);
  - **Escudo anti-toque** — além de travar os toques, cobre o vídeo com uma cortina no controlador (anti-toque acidental); botão REMOVER ESCUDO na própria cortina;
  - **Lua (visor apagado)** — desliga o visor do ALVO: nada se vê do que está sendo feito lá.
- **Monitor em tempo real** — varredura a cada 30 s dos alvos salvos (online/offline na tela inicial), **reconexão automática** e auto-conexão ao abrir o app.
- **Tela cheia de verdade** — o vídeo expande por TODA a tela do controlador (botão ⛶ ou duplo toque).
- **Identidade única no alvo** — nomes exclusivos do AdbStraker (`adbstraker-scrcpy-server.jar`, UDP `ADBSTRAKER_*`): dois controladores nunca se atrapalham.
- **Checador de atualizações e guia rápido** — consulta o GitHub Releases e inclui um guia rápido no diálogo de informações.

## ⚙️ Presets de qualidade

| Preset | Max Size | Bitrate | Max FPS | Perfil |
| :--- | :---: | :---: | :---: | :--- |
| `720p • 60 FPS` | `720` | `4 Mbps` | `60` | Zero Lag |
| `720p • 30 FPS` | `720` | `2.5 Mbps` | `30` | Lite |
| `1080p • 30 FPS` | `1080` | `6 Mbps` | `30` | Balanced |
| `1080p • 60 FPS` | `1080` | `8 Mbps` | `60` | Pro HD |

## 📲 Como usar

### 1. Wi-Fi (pareamento Android 11+)

1. No aparelho **alvo**, ative as **Opções do desenvolvedor** e ligue a **Depuração Wi-Fi**.
2. Abra o **AdbStraker** no controlador e toque em **Pair Device**.
3. No alvo, escolha **Parear dispositivo com QR code** e escaneie o QR exibido — ou digite IP, porta e código de 6 dígitos.
4. Escolha um preset e toque em **Connect**.

*Para Android 8.0–10 ou aparelhos sem Depuração Wi-Fi, rode `adb tcpip 5555` uma vez (PC ou USB OTG) e conecte em `<ip-do-alvo>:5555`.*

### 2. USB-C OTG

1. Ative a **Depuração USB** no aparelho alvo.
2. Conecte os dois aparelhos com um cabo USB-C de dados (ou adaptador OTG).
3. No AdbStraker, vá à aba **USB**, conceda a permissão USB e toque em **Connect**.

### 3. Celular com tela quebrada (AdbStraker Helper)

**O Helper está embutido no AdbStraker** — não baixe nada:

1. Conecte o alvo por USB OTG ou Wi-Fi (aba correspondente).
2. Menu → **Helper e APKs** → **Instalar Helper** (USB ou Wi-Fi, com o switch «Ativar porta 5555» para já habilitar o acesso à distância).
3. O app instala, concede as permissões (`WRITE_SECURE_SETTINGS`, whitelist Doze) e inicia o serviço sozinho.

Alternativa via PC:

```bash
adb install AdbStraker-Helper-v1.5.0.apk
adb shell settings put global adb_allowed_connection_time 0
adb shell pm grant com.revivelink.host android.permission.WRITE_SECURE_SETTINGS
adb shell dumpsys deviceidle whitelist +com.revivelink.host
adb shell am start -n com.revivelink.host/.HeadlessTriggerActivity
```

Depois disso: ligue o hotspot (ou mesmo Wi-Fi), abra o **AdbStraker** → **Find Device** → **FIND PHONE** → **Connect**.

### 4. Acesso à distância via VPS (InstaBox)

A aba **VPS** (à direita de Wi-Fi / USB OTG) conecta seus aparelhos pela Internet usando **a sua própria máquina InstaBox** como relé — sem depender de serviços de terceiros para o tráfego:

1. **Instale o Helper no alvo** (passo 3) com a porta 5555 ativada. O Helper se conecta sozinho ao relé (endpoint e token já embutidos no APK) e o aparelho aparece na lista da aba VPS.
2. Se a máquina estiver **EM PAUSA**, toque em **INICIAR** — o app acorda a máquina pela API da InstaBox e espera ela subir.
3. Toque em **CONECTAR** no aparelho desejado: o app cria uma ponte local (`127.0.0.1:<porta>`) e entra no mesmo fluxo de espelhamento/controle — tudo funciona como se fosse Wi-Fi.
4. Durante a sessão o app mantém a máquina acordada (lease renovado a cada 25 min). Ao fechar a sessão, a máquina volta a pausar sozinha após 30 min de ociosidade.
5. **Controles de tela do alvo** na aba VPS: **DESBLOQUEAR** acorda e desbloqueia a tela (PIN/keycodes por ADB), **BLOQUEAR** apaga e trava, e **GRAVAR DESBLOQUEIO** grava o MP4 do desbloqueio por segurança — úteis quando o alvo está longe, com tela apagada ou bloqueado.

**Requisitos do modo VPS:** Helper instalado no alvo com ADB na porta 5555 ativo (reativar via USB/Wi-Fi após reiniciar o alvo) e máquina InstaBox com crédito/ativo.

### 5. Gerenciador de ficheiros e instalação remota

Com o espelhamento ativo, toque no ícone de **pasta** no topo: navegar, enviar, baixar, criar pastas, remover e **instalar APKs** no alvo.

## ⚠️ Limitações conhecidas

- **VPS (InstaBox):** a máquina pausa após 30 min sem atividade e tem **máximo de 8 h de execução contínua por ciclo** (limite da plataforma) — depois disso, toque em INICIAR na aba VPS. Sem internet ou com a máquina pausada, o controle à distância não funciona (os modos locais Wi-Fi/USB não dependem dela).
- **VPS após reinício do alvo:** a porta 5555 é limpa pelo Android ao reiniciar — reative uma vez por USB OTG/Wi-Fi (switch «Ativar porta 5555» na instalação do Helper).
- **Restrições de papel USB de alguns fabricantes:** certas combinações (HyperOS, One UI) bloqueiam a negociação data-role USB-C entre dois celulares — nesses casos use o modo Wi-Fi.
- **Reinicialização:** `adb tcpip 5555` fica em RAM e limpa ao reiniciar; no Android 11+ a Depuração Wi-Fi usa porta TLS dinâmica após reiniciar.
- **FBE:** após reinício completo, desbloqueie a tela do alvo uma vez antes de serviços em segundo plano iniciarem.
- **Autorização inicial:** uma chave nova de controlador sempre precisa de uma aprovação única no alvo.
- **Gravação:** grava o stream recebido (qualidade do preset ativo); se a conexão cair, a gravação para com segurança.

## 🏗️ Arquitetura

```
Modos locais (Wi-Fi / USB OTG)
Celular Controlador (AdbStraker)               Celular Alvo
---------------------------------              ------------
UI Jetpack Compose (MirrorScreen)              Android OS / SurfaceFlinger
        |                                         |
        v                                         v
ScrcpyController  --- ADB control --->  scrcpy-server.jar (v4.1)
VideoDecoder      <-- H.264/H.265 ----  MediaCodec (encoder de hardware)
        |
        v
   SurfaceView

Modo VPS (InstaBox) — longa distância
Controlador ── ponte local 127.0.0.1:<p> ── wss ──> AdbStraker Relay (VPS) <── wss ── Helper ──> adbd :5555
 (Dadb + scrcpy inteiros correm dentro do canal)      aiohttp/systemd                (WS+pipe)
```

## 🛠️ Compilando do código-fonte

- **Requisitos:** JDK 17+, Android SDK (`compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`).
- **Gradle:** wrapper incluso (`gradle-9.4.1`).
- **Servidor:** o relay usado à distância está em [`server/`](server/) (systemd + protocolo) e os testes de validação em [`tools/`](tools/).

```bash
git clone https://github.com/eduardo20042004/AdbStraker.git
cd AdbStraker

# Build dos dois APKs release
./gradlew :app:assembleRelease :host:assembleRelease
```

Credenciais VPS (opcional, para o modo à distância): crie um `vps.properties` na raiz (gitignored) com `relay_url`, `relay_token`, `instabox_machine_id` e `instabox_api_key` — sem ele o resto do app compila normalmente e apenas a aba VPS fica inativa.

Saída:
- `app/build/outputs/apk/release/app-release.apk` — **AdbStraker** (com Helper embutido)
- `host/build/outputs/apk/release/host-release.apk` — **AdbStraker Helper**

*(Para assinar release com a sua chave, crie um `keystore.properties` na raiz. Sem ele, o Gradle usa o `debug.keystore` incluído no repositório — só para testes.)*

> 💡 **Máquinas com pouca RAM:** configurado com `kotlin.compiler.execution.strategy=in-process` e heap reduzido (~2 GB de RAM livres bastam).

## 📥 APKs prontos

Baixe sempre a versão mais recente na página de [**Releases**](https://github.com/eduardo20042004/AdbStraker/releases/latest):

| Arquivo | App | Instalar em |
| :-- | :-- | :-- |
| `AdbStraker-v2.5.0.apk` | Controle/espelho (controlador) — **Helper v1.5.0 já embutido** | Seu celular |
| `AdbStraker-Helper-v1.5.0.apk` | Companheiro headless (o mesmo que vem dentro do app) | Celular com tela quebrada |

## 🙏 Créditos e licença

- [Genymobile/scrcpy](https://github.com/Genymobile/scrcpy) — protocolo e servidor que este projeto consome
- Este projeto é um fork de [bayazidzaman/ReviveLink](https://github.com/bayazidzaman/ReviveLink), mantido aqui com o nome AdbStraker
- Bibliotecas: `dadb`, `libadb-android`, `BouncyCastle`, `Conscrypt`, `ZXing`, `Jetpack Compose`
- Infra de acesso à distância: [instabox.sh](https://instabox.sh) (máquina VPS do autor)

Licenciado sob [Apache License 2.0](LICENSE). Mantido por [@eduardo20042004](https://github.com/eduardo20042004).

---

<div align="center">
  <sub>Tráfego local fica na sua rede; à distância, passa pela SUA própria VPS.</sub>
</div>
