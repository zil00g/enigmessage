#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 zil00g <zil00g@protonmail.com>
# Monta el instalador (.exe) de Enigmessage para Windows x64 desde Linux. No hay versión portable.
#   tools/build-windows.sh <desktop.jar de release> <skiko-awt-runtime-windows-x64.jar> <versión> <salida>
# Todo lo que se descarga se verifica: el JDK por su SHA-256 publicado y Tor por su firma GPG.
set -euo pipefail

APP_JAR=$1
SKIKO_JAR=$2
VERSION=$3
OUT=$4
HERE=$(cd "$(dirname "$0")" && pwd)
CACHE=${XDG_CACHE_HOME:-$HOME/.cache}/enigmessage-build
JLINK=/usr/lib/jvm/java-21-openjdk-amd64/bin/jlink

JDK_ZIP=OpenJDK21U-jdk_x64_windows_hotspot_21.0.12.1_1.zip
JDK_URL=https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.12.1%2B1/$JDK_ZIP
JDK_SHA256=f9d6e191ab098c0d416e7d588a24420a8621cd2f4720dab2459b8b7b2d2d8b4e
MODULES=java.base,java.datatransfer,java.xml,java.prefs,java.desktop,java.logging,java.security.sasl,java.naming,java.transaction.xa,java.sql,jdk.crypto.ec,jdk.unsupported

TOR_VERSION=16.0.3
TOR_TGZ=tor-expert-bundle-windows-x86_64-$TOR_VERSION.tar.gz
TOR_URL=https://dist.torproject.org/torbrowser/$TOR_VERSION/$TOR_TGZ
# Clave de firma de los desarrolladores de Tor Browser (publicada en torproject.org)
TOR_KEY_FPR=EF6E286DDA85EA2A4BA7DE684E2C6E8793298290

mkdir -p "$CACHE"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# Descarga a la caché (una sola vez); la verificación se hace siempre, también con lo ya descargado
fetch() {
    if [ ! -s "$CACHE/$2" ]; then
        curl -fsSL --proto =https -o "$CACHE/$2.part" "$1"
        mv "$CACHE/$2.part" "$CACHE/$2"
    fi
}

echo "· JDK de Windows (Temurin)"
fetch "$JDK_URL" "$JDK_ZIP"
echo "$JDK_SHA256  $CACHE/$JDK_ZIP" | sha256sum -c --quiet
unzip -q "$CACHE/$JDK_ZIP" 'jdk-*/jmods/*' -d "$work/jdk"

echo "· Java mínimo con jlink"
app="$work/Enigmessage"
mkdir -p "$app/app" "$app/resources/tor"
"$JLINK" --module-path "$(echo "$work"/jdk/jdk-*/jmods)" --add-modules "$MODULES" \
    --output "$app/runtime" --strip-debug --no-header-files --no-man-pages --compress=zip-6

echo "· Tor Expert Bundle $TOR_VERSION (comprobando la firma GPG)"
fetch "$TOR_URL" "$TOR_TGZ"
fetch "$TOR_URL.asc" "$TOR_TGZ.asc"
export GNUPGHOME="$work/gnupg"
mkdir -m 700 "$GNUPGHOME"
gpg --quiet --auto-key-locate nodefault,wkd --locate-keys torbrowser@torproject.org >/dev/null 2>&1
# VALIDSIG lleva primero la subclave que firmó y al final la clave principal: se exige esta última
gpg --status-fd 1 --verify "$CACHE/$TOR_TGZ.asc" "$CACHE/$TOR_TGZ" 2>/dev/null | grep -qE "^\[GNUPG:\] VALIDSIG .* $TOR_KEY_FPR\$" \
    || { echo "¡La firma de Tor NO es válida! Se aborta." >&2; exit 1; }
tar -xzf "$CACHE/$TOR_TGZ" -C "$work"
# Solo tor.exe: los pluggable transports y tor-gencert no se usan (menos binarios, menos superficie)
cp "$work/tor/tor.exe" "$app/resources/tor/"
mkdir -p "$app/resources/data" "$app/licencias/tor"
cp "$work"/data/geoip "$work"/data/geoip6 "$app/resources/data/"
# Solo las licencias de lo que se incluye: Tor y las librerías que lleva dentro
for doc in tor openssl libevent zlib; do cp "$work/docs/$doc.txt" "$app/licencias/tor/"; done

echo "· Aplicación"
cp "$APP_JAR" "$app/app/desktop.jar"
# El .dll, su .sha256 (Skiko lo verifica) y icudtl.dat (datos Unicode de Skia: sin él, al dibujar
# cualquier texto se produce un fallo nativo). Los tres van juntos en la carpeta de la app.
unzip -q -j "$SKIKO_JAR" 'skiko-windows-x64.dll' 'skiko-windows-x64.dll.sha256' 'icudtl.dat' -d "$app/app"
cp "$HERE/../desktop/icons/enigmessage.ico" "$work/enigmessage.ico"
cp "$HERE/windows/LEEME.txt" "$app/LEEME.txt"
cp "$HERE/../LICENSE" "$app/licencias/LICENSE.txt"
cp "$HERE/../COPYING.NOTICE" "$app/licencias/COPYING.NOTICE.txt"
cp "$HERE/../THIRD-PARTY-NOTICES.txt" "$app/licencias/THIRD-PARTY-NOTICES.txt"
cp "$HERE/windows/autotest.bat" "$app/autotest.bat"

echo "· Lanzador"
makensis -V2 -DVERSION="$VERSION" -DICON="$work/enigmessage.ico" -DOUT="$app/Enigmessage.exe" "$HERE/windows/launcher.nsi"

mkdir -p "$OUT"
echo "· Instalador"
makensis -V2 -DVERSION="$VERSION" -DICON="$work/enigmessage.ico" -DSRC="$app" -DLICENSE="$app/licencias/LICENSE.txt" \
    -DOUT="$OUT/Enigmessage-$VERSION-instalador-windows.exe" "$HERE/windows/installer.nsi"

ls -la "$OUT"
