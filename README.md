<div align="center">

<img src="app/src/main/res/drawable/app_logo.png" alt="AdbStraker Logo" width="128"/>

# AdbStraker

**Espelhamento de tela e controle remoto Android → Android via Wi-Fi ou USB-C OTG.**
**Cliente nativo do Scrcpy v4.1 para Android — sem PC e sem root.**

Mantido por **[@eduardo20042004](https://github.com/eduardo20042004)**

[![Release](https://img.shields.io/github/v/release/eduardo20042004/AdbStraker?style=flat-square&color=18181B&label=release)](https://github.com/eduardo20042004/AdbStraker/releases/latest)
[![Download AdbStraker](https://img.shields.io/badge/AdbStraker-v2.4.1-FFFFFF?style=flat-square&logo=android&logoColor=09090B)](https://github.com/eduardo20042004/AdbStraker/releases/latest)
[![AdbStraker Helper](https://img.shields.io/badge/AdbStraker%20Helper-v1.2.0-22C55E?style=flat-square&logo=android&logoColor=white)](https://github.com/eduardo20042004/AdbStraker/releases/latest)
[![License](https://img.shields.io/badge/license-Apache--2.0-3B82F6?style=flat-square)](LICENSE)

</div>

---

<div align="center">
  <img src="public/screenshot_1.jpg" width="280" alt="Controle total — Wi-Fi, USB OTG, Tailscale e monitor em tempo real"/>
  &nbsp;&nbsp;
  <img src="public/screenshot_2.jpg" width="280" alt="Espelhamento com zoom e gravação MP4"/>
  &nbsp;&nbsp;
  <img src="public/screenshot_3.jpg" width="280" alt="Ficheiros, Helper embutido e identidade única"/>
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
- **Monitor em tempo real** — varredura a cada 30 s dos alvos salvos (online/offline ao vivo na tela inicial), **reconexão automática** quando o alvo volta a ficar online e auto-conexão ao abrir o app.
- **Tailscale nativo** — cliente OAuth embutido no APK: as listas de dispositivos da sua conta carregam sozinhas (protegidas pela sua chave de acesso pessoal) e você conecta pelo IP 100.x.
- **Tela cheia de verdade** — o vídeo expande por TODA a tela do controlador (sem barras nem moldura): botão ⛶ ou duplo toque; controles de bloqueio/visor flutuam por cima.
- **Só Assistir (bloqueio)** — trava seus toques no controlador para nada ser clicado por acidente; indicador visível e alternância pelo cadeado no topo.
- **Assistente Tailscale** — ao conectar por 100.x, o app abre o Tailscale sozinho e espera o túnel subir (até 45 s) antes de conectar; no alvo, o Helper define o Tailscale como **VPN Sempre Ativa** — o túnel sobe no boot sem tocar na tela quebrada.
- **v2.4.1 — correção crítica do espelhamento**: o servidor scrcpy morria na partida («Unknown server option: codec_options») e o túnel nunca abria («Conexão recusada» em loop). Comando corrigido (`video_codec_options`, `tunnel_forward=false` — o server agora ESCUTA no `localabstract:scrcpy` que o app abre), saída do server aparece no log como linhas `server: …` para diagnóstico imediato, contador de reconexão deixou de reiniciar (backoff 1→2→4→8→10 s, máx. 5 tentativas) e o jar de 716 KB não é re-enviado a cada tentativa.
- **Identidade única no alvo** — servidor scrcpy e descoberta LAN com nomes exclusivos do AdbStraker (`adbstraker-scrcpy-server.jar`, UDP `ADBSTRAKER_*`): dois controladores nunca se atrapalham; o Helper reafirma a Depuração sem fio a cada 5 minutos.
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
adb install AdbStraker-Helper-v1.2.0.apk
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

O AdbStraker **v2.3.0** já vem com um cliente OAuth do Tailscale **embutido no APK** — não é preciso criar chave de API nenhuma:

1. Abra **Menu → Tailscale (Acesso à Distância)**.
2. Na primeira vez, digite a **chave de acesso pessoal** do app (somente o dono do AdbStraker pode usar esta seção).
3. Pronto: os dispositivos da sua conta Tailscale aparecem e se atualizam sozinhos (online/offline a cada 60 s). Toque no alvo → **Conectar por Tailscale**.

No aparelho controlado, o **Helper v1.2.0** define o Tailscale como VPN **Sempre Ativa** (`always_on_vpn`, usando a WRITE_SECURE_SETTINGS já concedida): o túnel sobe sozinho a cada boot, sem tocar na tela quebrada. O Helper também abre o Tailscale uma única vez para o login inicial (feito via espelhamento do próprio AdbStraker). Embutir o motor do Tailscale (tailscaled) dentro dos APKs não é tecnicamente viável (SDK Go/gomobile + registro de nó interativo), então o app oficial do Tailscale permanece necessário — mas é instalado e conectado uma única vez; todo o resto é automático.

### 🛠 Solução de problemas de conexão

| Sintoma no log | Causa provável | O que fazer |
|---|---|---|
| `server: Unknown server option: …` | Versão desalinhada entre app e jar do servidor | Atualize ambos os APKs para a mesma versão |
| `Conexão recusada` repetindo | O servidor scrcpy não subiu no alvo | Veja as linhas `server:` acima do erro no log do app |
| `Dispositivo não autorizado` | A caixa de depuração USB não foi aceita no alvo | Toque em «Permitir» na tela do alvo (via espelhamento/USB OTG) |
| `Rede indisponível` | Alvo saiu do Wi-Fi / trocou de rede | Reconecte o alvo à mesma rede e toque em INICIAR |

**Espelhando o PRÓPRIO aparelho (controlador = alvo):** funciona — o ADB conecta a si mesmo (`ip-do-celular:5555`). O vídeo mostra o próprio AdbStraker (efeito de espelhos infinitos); para testar o controle sem loop visual, minimize o AdbStraker com a sessão ativa ou desligue o visor pelo ícone lua.

**Requisitos:** app Tailscale instalado e conectado **nos dois aparelhos** (mesma conta) e a porta ADB 5555 ativada no alvo uma única vez. O status/listagem funciona com qualquer internet; o **controle remoto** em si exige o túnel do Tailscale ativo nos dois lados — é a criptografia WireGuard deles que encaminha o IP 100.x.

#### Usando a SUA conta (para quem baixar o projeto)

O cliente embutido é pessoal do autor e é protegido pela chave de acesso do app. Para usar com a **sua própria** conta Tailscale:

1. Em `login.tailscale.com/admin/settings/api`, gere um **OAuth client** (escopo `devices:core:read`) ou uma **API key**.
2. Se for compilar o app: crie um ficheiro `tailscale.properties` na raiz com `client_id=…` e `client_secret=…` (ou apenas use o campo de chave de API que já existe na tela do Tailscale no app).
3. Os dispositivos da sua conta passam a ser listados e conectados normalmente.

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
| `AdbStraker-v2.4.1.apk` | Controle/espelho (controlador) | Seu celular |
| `AdbStraker-Helper-v1.2.0.apk` | Companheiro headless | Celular com tela quebrada |

## 🙏 Créditos e licença

- [Genymobile/scrcpy](https://github.com/Genymobile/scrcpy) — protocolo e servidor que este projeto consome
- Este projeto é um fork de [bayazidzaman/ReviveLink](https://github.com/bayazidzaman/ReviveLink), mantido aqui com o nome AdbStraker
- Bibliotecas: `dadb`, `libadb-android`, `BouncyCastle`, `Conscrypt`, `ZXing`, `Jetpack Compose`

Licenciado sob [Apache License 2.0](LICENSE). Mantido por [@eduardo20042004](https://github.com/eduardo20042004) — melhorias contínuas de estabilidade, build e experiência.

---

<div align="center">
  <sub>Todo o tráfego permanece na sua rede local — nenhuma tela sai do seu ambiente.</sub>
</div>
