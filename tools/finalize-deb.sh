#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 zil00g <zil00g@protonmail.com>
# Añade el paquete tor de Debian a las dependencias del .deb que genera jpackage.
# Uso: tools/finalize-deb.sh <entrada.deb> <salida.deb>
set -euo pipefail
in=$1
out=$2
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

dpkg-deb -R "$in" "$work/pkg"
control="$work/pkg/DEBIAN/control"
sed -i -E 's/[[:space:]]+$//' "$control"
grep -q '^Depends:.*\btor\b' "$control" || sed -i -E 's/^(Depends: .*)$/\1, tor (>= 0.4.8)/' "$control"
# Copyright y licencias propios en lugar del texto genérico de jpackage
root=$(cd "$(dirname "$0")/.." && pwd)
doc="$work/pkg/opt/enigmessage/share/doc"
mkdir -p "$doc"
cat "$root/COPYING.NOTICE" > "$doc/copyright"
cp "$root/LICENSE" "$doc/LICENSE"
cp "$root/THIRD-PARTY-NOTICES.txt" "$doc/THIRD-PARTY-NOTICES.txt"

# Integración de escritorio robusta: instalamos nosotros el .desktop y los iconos en rutas del
# sistema (no dependemos de `xdg-desktop-menu` del postinst de jpackage, que falla al instalar
# sin sesión gráfica y solo registraba para el usuario que instala).
apps="$work/pkg/usr/share/applications"
mkdir -p "$apps"
cat > "$apps/enigmessage.desktop" <<'DESK'
[Desktop Entry]
Name=Enigmessage
Comment=Mensajería privada de persona a persona por Tor
Exec=/opt/enigmessage/bin/enigmessage
Icon=enigmessage
Terminal=false
Type=Application
Categories=Network;InstantMessaging;
StartupWMClass=com-enigmessage-desktop-PrincipalKt
DESK
# Iconos por NOMBRE en el tema hicolor (lo que resuelve `Icon=enigmessage`)
for s in 16 24 32 48 64 128 256 512; do
    [ -f "$root/desktop/icons/icon-$s.png" ] || continue
    d="$work/pkg/usr/share/icons/hicolor/${s}x${s}/apps"
    mkdir -p "$d"
    cp "$root/desktop/icons/icon-$s.png" "$d/enigmessage.png"
done
# El .desktop de jpackage vive en /opt y el menú no lo lee: se retira para no duplicar entradas
rm -f "$work/pkg/opt/enigmessage/lib/enigmessage-enigmessage.desktop"

# postinst/prerm/postrm propios: refrescan las cachés del sistema, sin xdg-desktop-menu
cat > "$work/pkg/DEBIAN/postinst" <<'PI'
#!/bin/sh
set -e
if [ "$1" = "configure" ]; then
    if command -v gtk-update-icon-cache >/dev/null 2>&1; then
        gtk-update-icon-cache -f -t /usr/share/icons/hicolor >/dev/null 2>&1 || true
    fi
    if command -v update-desktop-database >/dev/null 2>&1; then
        update-desktop-database -q /usr/share/applications >/dev/null 2>&1 || true
    fi
fi
exit 0
PI
cat > "$work/pkg/DEBIAN/prerm" <<'PR'
#!/bin/sh
set -e
exit 0
PR
cat > "$work/pkg/DEBIAN/postrm" <<'PO'
#!/bin/sh
set -e
if [ "$1" = "remove" ] || [ "$1" = "purge" ]; then
    if command -v gtk-update-icon-cache >/dev/null 2>&1; then
        gtk-update-icon-cache -f -t /usr/share/icons/hicolor >/dev/null 2>&1 || true
    fi
    if command -v update-desktop-database >/dev/null 2>&1; then
        update-desktop-database -q /usr/share/applications >/dev/null 2>&1 || true
    fi
fi
exit 0
PO
chmod 0755 "$work/pkg/DEBIAN/postinst" "$work/pkg/DEBIAN/prerm" "$work/pkg/DEBIAN/postrm"

# Regenerar md5sums (hemos añadido y quitado ficheros)
( cd "$work/pkg" && find . -type f -not -path './DEBIAN/*' -printf '%P\0' | xargs -0 md5sum > DEBIAN/md5sums )

mkdir -p "$(dirname "$out")"
fakeroot dpkg-deb --root-owner-group -Zxz -b "$work/pkg" "$out" >/dev/null
echo "$out"
