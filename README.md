<div align="center">

<img src="app/src/main/res/drawable/app_logo.png" alt="AdbStraker Logo" width="128"/>

# AdbStraker

**Espelhamento de tela e controle remoto Android → Android via Wi-Fi ou USB-C OTG.**
**Cliente nativo do Scrcpy v4.1 para Android — sem PC e sem root.**

Mantido por **[@eduardo20042004](https://github.com/eduardo20042004)**

[![Release](https://img.shields.io/github/v/release/eduardo20042004/AdbStraker?style=flat-square&color=18181B&label=release)](https://github.com/eduardo20042004/AdbStraker/releases/latest)
[![Download AdbStraker](https://img.shields.io/badge/AdbStraker-v2.2.0-FFFFFF?style=flat-square&logo=android&logoColor=09090B)](https://github.com/eduardo20042004/AdbStraker/releases/latest)
[![AdbStraker Helper](https://img.shields.io/badge/AdbStraker%20Helper-v1.1.0-22C55E?style=flat-square&logo=android&logoColor=white)](https://github.com/eduardo20042004/AdbStraker/releases/latest)
[![License](https://img.shields.io/badge/license-Apache--2.0-3B82F6?style=flat-square)](LICENSE)

</div>

---

<div align="center">
  <img src="public/screenshot_1.jpg" width="240" alt="Tela inicial"/>
  &nbsp;&nbsp;
  <img src="public/screenshot_2.jpg" width="240" alt="Tela de espelhamento"/>
  &nbsp;&nbsp;
  <img src="public/screenshot_3.jpg" width="240" alt="Pareamento Wi-Fi por QR"/>
</div>

---

## 📖 O que é

**AdbStraker** é um cliente open-source do **scrcpy** que roda **no próprio Android**: visualize e controle outro celular (por exemplo, um aparelho com tela quebrada ou sem resposta) direto do seu smartphone, pela rede local Wi-Fi ou por um cabo USB-C OTG. Todo o tráfego fica na rede local ou no cabo — **sem nuvem, sem conta, sem telemetria**.

## ✨ Funcionalidades

- **Modos Wi-Fi e USB-C OTG** — conexão por Wi-Fi/hotspot local (ADB TCP/IP) ou por cabo direto com uma ponte ADB em loopback em memória (`TCP_NODELAY`, buffers de 256 KB, buffers de pacote reutilizáveis).
- **Pareamento sem fio Android 11+** — pareie via QR code ou código de 6 dígitos com mDNS (`_adb-tls-pairing._tcp` / `_adb-tls-connect._tcp`). O AdbStraker **não precisa de permissão de câmera**.
- **Troca quente entre múltiplos dispositivos** — mantenha vários dispositivos Wi-Fi conectados em segundo plano e alterne em tela cheia com um toque no HUD superior (`● Device ▾`) ou na faixa `ACTIVE` da tela inicial. Apenas o dispositivo visível roda um decodificador `MediaCodec`.
- **App companheiro AdbStraker Helper** — APK leve (~849 KB, pacote `com.revivelink.host`) para aparelhos com tela quebrada: responde a consultas UDP de descoberta sob demanda e inclui um guard opcional `WRITE_SECURE_SETTINGS` para desativar o timeout de 7 dias da chave ADB e manter a Depuração Wi-Fi ligada.
- **Pipeline de vídeo por hardware** — decodificação H.264/H.265 com `MediaCodec` (`KEY_LOW_LATENCY`) renderizando direto numa `SurfaceView`.
- **Controles completos** — toque multi-touch encaminhado, trava de retrato, ligar/desligar display físico, sincronização bidirecional de clipboard, HUD superior fino com FPS em tabular, dock inferior separado (`Power`, `Display Off/On`, `Back`, `Home`, `Recents`) e botão flutuante de ocultar/mostrar.
- **Zoom e modos de tela** — pinça para zoom (1x–6x), duplo toque para alternar, e modos **Ajustar / Preencher / Esticar** para usar o viewport inteiro do controlador.
- **Gravação MP4 no controlador** — grava o próprio stream H.264/H.265 em MP4 (sem `screenrecord`, sem quebrar a conexão) e captura PNG da tela do alvo.
- **Gerenciador de ficheiros do alvo** — navegue, envie, baixe, crie pastas, remova e instale APKs direto do celular controlador (aba Ficheiros na tela de espelhamento).
- **Instalação do Helper por Wi-Fi** — o AdbStraker Helper está embutido no app: instale e configure no alvo pela rede, sem PC, pela aba Helper e APKs.
- **Tailscale (acesso à distância)** — configure a chave da API uma única vez e conecte aos seus aparelhos pela Internet via endereços 100.x do tailnet.
- **Controle invisível** — ligue/desligue o ecrã do aparelho alvo mantendo o controle total: as ações ficam invisíveis no alvo.
- **Checador de atualizações e guia rápido** — consulta o GitHub Releases (com fallback para redirecionamentos públicos em erros `HTTP 403/429` de rate limit) e inclui um guia rápido de 4 cartões no diálogo de informações.

## ⚙️ Presets de qualidade

Os valores abaixo correspondem exatamente aos de [ConnectionModels.kt](app/src/main/java/com/revivelink/ui/ConnectionModels.kt):

| Preset | Max Size | Bitrate | Max FPS | Perfil |
| :--- | :---: | :---: | :---: | :--- |
| `720p • 60 FPS` | `720` | `4 Mbps` | `60` | Zero Lag |
| `720p • 30 FPS` | `720` | `2.5 Mbps` | `30` | Lite |
| `1080p • 30 FPS` | `1080` | `6 Mbps` | `30` | Balanced |
| `1080p • 60 FPS` | `1080` | `8 Mbps` | `60` | Pro HD |

## 📲 Como usar

### 1. Wi-Fi (pareamento Android 11+)

1. No aparelho **alvo**, ative as **Opções do desenvolvedor** e ligue a **Depuração Wi-Fi**.
2. Abra o **AdbStraker** no aparelho controlador e toque em **Pair Device**.
3. No alvo, escolha **Parear dispositivo com QR code** e escaneie o QR exibido no AdbStraker — ou alterne para **Pairing Code** e digite o IP, a porta de pareamento e o código de 6 dígitos.
4. Pareado, escolha um preset de qualidade e toque em **Connect**.

*Para Android 8.0–10 ou aparelhos sem Depuração Wi-Fi, rode `adb tcpip 5555` uma vez (PC ou USB OTG) e conecte em `<ip-do-alvo>:5555`.*

### 2. USB-C OTG

1. Ative a **Depuração USB** no aparelho alvo.
2. Conecte os dois aparelhos com um cabo USB-C de dados (ou adaptador OTG).
3. No AdbStraker, vá à aba **USB**, conceda a permissão USB e toque em **Connect**.

### 3. Celular com tela quebrada (AdbStraker Helper)

Instale o **AdbStraker Helper** uma única vez enquanto tiver acesso temporário a um PC/ADB:

```bash
adb install AdbStraker-Helper-v1.1.0.apk
adb shell settings put global adb_allowed_connection_time 0
adb shell pm grant com.revivelink.host android.permission.WRITE_SECURE_SETTINGS
adb shell dumpsys deviceidle whitelist +com.revivelink.host
adb shell am start -n com.revivelink.host/.HeadlessTriggerActivity
```

- `adb_allowed_connection_time 0` desativa a revogação padrão de chave ADB após 7 dias (o famoso `unauthorized`).
- `WRITE_SECURE_SETTINGS` permite ao AdbStraker Helper manter essa configuração e reativar a Depuração Wi-Fi (`adb_wifi_enabled = 1`).
- `deviceidle whitelist` isenta o serviço das restrições Doze em segundo plano.

Depois disso: ligue o hotspot do celular controlador (ou entre no mesmo Wi-Fi), abra o **AdbStraker**, toque **Find Device** → **FIND PHONE** → **Connect**.

### 4. Acesso pela Internet (Tailscale)

Para controlar o celular quebrado **de qualquer lugar do mundo** (não só na rede local):

1. Instale o app **Tailscale** nos dois aparelhos e entre na mesma conta (VPN ativa nos dois).
2. No alvo, ative a porta ADB uma única vez: `adb tcpip 5555` (via USB ou rede local).
3. Crie uma chave de API em **login.tailscale.com/admin/settings/api**.
4. No AdbStraker: **Menu → Tailscale (Acesso à Distância)** → cole a chave → **Buscar dispositivos**.
5. Toque no aparelho alvo (IP 100.x) → **Conectar por Tailscale**.

Configurado isso **uma vez**, o AdbStraker lista automaticamente todos os dispositivos da sua conta — nunca mais precisa refazer nada. A conexão usa o IP 100.x do tailnet por cima da VPN.

### 5. Gerenciador de ficheiros e instalação remota

Com o espelhamento ativo, toque no ícone de **pasta** no topo da tela de espelhamento:

- Navegar no armazenamento do alvo (começa em `/sdcard`)
- **Enviar** ficheiros do controlador para o alvo
- **Baixar** ficheiros do alvo para o controlador
- **Criar pastas** e **remover** ficheiros/pastas
- **Instalar APKs** no alvo (incluindo o Helper, já embutido no app — Menu → Helper e APKs)

## ⚠️ Limitações conhecidas

- **Restrições de papel USB de alguns fabricantes:** certas combinações (ex.: builds HyperOS e One UI) bloqueiam a negociação data-role USB-C entre dois celulares, mesmo com cabo de dados. Nesses casos use o modo Wi-Fi.
- **Reinicialização:** `adb tcpip 5555` fica em RAM e limpa ao reiniciar. No Android 11+, a Depuração Wi-Fi usa uma porta TLS dinâmica após reiniciar.
- **FBE (File-Based Encryption):** após reinício completo, o Android exige desbloquear a tela uma vez antes de serviços em segundo plano iniciarem.
- **Autorização inicial:** uma chave nova de controlador sempre precisa de uma aprovação única no aparelho alvo.
- **Gravação:** grava o stream recebido (na qualidade/resolução do preset ativo). Se o espelhamento cair, a gravação para com segurança.

## 🏗️ Arquitetura

```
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
```

## 🛠️ Compilando do código-fonte

- **Requisitos:** JDK 17+, Android SDK (`compileSdk = 37`, `targetSdk = 36`, `minSdk = 26`).
- **Gradle:** wrapper incluso (`gradle-9.4.1`).

```bash
git clone https://github.com/eduardo20042004/AdbStraker.git
cd AdbStraker

# Build dos dois APKs release
./gradlew :app:assembleRelease :host:assembleRelease
```

Saída:
- `app/build/outputs/apk/release/app-release.apk` — **AdbStraker**
- `host/build/outputs/apk/release/host-release.apk` — **AdbStraker Helper**

*(Para assinar release com a sua chave, crie um `keystore.properties` na raiz. Sem ele, o Gradle usa o `debug.keystore` padrão do Android incluído no repositório — só para testes, não publique uma app de produção com ele.)*

> 💡 **Máquinas com pouca RAM:** este repositório já vem configurado com `kotlin.compiler.execution.strategy=in-process` e heap reduzido para compilar confortavelmente com ~2 GB de RAM livre.

## 📥 APKs prontos

Baixe sempre a versão mais recente na página de [**Releases**](https://github.com/eduardo20042004/AdbStraker/releases/latest):

| Arquivo | App | Instalar em |
| :-- | :-- | :-- |
| `AdbStraker-v2.2.0.apk` | Controle/espelho (controlador) | Seu celular |
| `AdbStraker-Helper-v1.1.0.apk` | Companheiro headless | Celular com tela quebrada |

## 🙏 Créditos e licença

- [Genymobile/scrcpy](https://github.com/Genymobile/scrcpy) — protocolo e servidor que este projeto consome
- Este projeto é um fork de [bayazidzaman/ReviveLink](https://github.com/bayazidzaman/ReviveLink), mantido aqui com o nome AdbStraker
- Bibliotecas: `dadb`, `libadb-android`, `BouncyCastle`, `Conscrypt`, `ZXing`, `Jetpack Compose`

Licenciado sob [Apache License 2.0](LICENSE). Mantido por [@eduardo20042004](https://github.com/eduardo20042004) — melhorias contínuas de estabilidade, build e experiência.

---

<div align="center">
  <sub>Todo o tráfego permanece na sua rede local — nenhuma tela sai do seu ambiente.</sub>
</div>
