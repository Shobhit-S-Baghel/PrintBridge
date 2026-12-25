#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/check
d=build/check
java -jar "$ECJ" -proc:none -nowarn -encoding UTF-8 -1.8 -d "$d" \
 src/org/printbridge/client/{Advert,Format,Link,Ipp,Plan,Printer,Raster,Jbig,Xqx,Zjs}.java \
 tests/{Reference,RasterCheck}.java
if [[ -n "${FOO2XQX:-}" ]]; then
 python3 tests/compare.py "$d" "$FOO2XQX" ${FOO2ZJS:+"$FOO2ZJS"}
fi
python3 tests/network.py
python3 tests/range.py
java -cp "$d" org.printbridge.client.RasterCheck "$d"
python3 tests/raster.py "$d"
