#!/bin/bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 zil00g <zil00g@protonmail.com>
# Código fuente de una versión, tal como exige la GPL al distribuir los binarios.
# Uso: tools/source-tarball.sh <versión> <carpeta de salida>
set -euo pipefail
cd "$(dirname "$0")/.."
git diff --quiet HEAD -- || { echo "Hay cambios sin commit: el código fuente no correspondería a los binarios" >&2; exit 1; }
mkdir -p "$2"
git archive --format=tar.gz --prefix="Enigmessage-$1/" -o "$2/Enigmessage-$1-codigo-fuente.tar.gz" HEAD
echo "$2/Enigmessage-$1-codigo-fuente.tar.gz"
