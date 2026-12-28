#!/bin/bash
# Garante um SDK Android compilável antes de ./gradlew.
# Diretórios configuráveis:
#   ADBSTRAKER_SDK      (padrão: $HOME/android-sdk)
#   ADBSTRAKER_SDK_ZIPS (zips de plataforma/build-tools para restaurar, opcional)
set -e
SDK="${ADBSTRAKER_SDK:-$HOME/android-sdk}"
ZIPS="${ADBSTRAKER_SDK_ZIPS:-}"

if [ ! -d "$SDK" ]; then
  echo "SDK não existe em $SDK — instale com sdkmanager:" >&2
  echo "  sdkmanager 'platforms;android-37.0' 'build-tools;36.0.0' 'platform-tools'" >&2
  exit 1
fi

# Restauração rápida a partir de zips previamente baixados (modo offline)
if [ -n "$ZIPS" ]; then
  if [ ! -d "$SDK/platforms/android-37.0" ] && [ -f "$ZIPS/platform.zip" ]; then
    unzip -qo "$ZIPS/platform.zip" -d "$SDK/platforms/" && echo "platform restaurada"
  fi
  if [ ! -x "$SDK/build-tools/36.0.0/aapt2" ] && [ -f "$ZIPS/bt36.zip" ]; then
    rm -rf /tmp/bt36x && mkdir -p /tmp/bt36x "$SDK/build-tools"
    unzip -qo "$ZIPS/bt36.zip" -d /tmp/bt36x
    rm -rf "$SDK/build-tools/36.0.0"
    mv -f /tmp/bt36x/android-16 "$SDK/build-tools/36.0.0" && echo "build-tools restauradas"
  fi
fi

ls "$SDK/platforms/" 2>/dev/null | head -2
echo "SDK pronto: $SDK"
