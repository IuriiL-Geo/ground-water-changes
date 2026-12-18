#!/usr/bin/env bash
# GWSA басейнів (повний водозбір; ансамбль 3 центри × 4 моделі, DDK3): середнє ± розкид ансамблю.
# Вхід — data/processed/hydro/gwsa_<басейн>.txt (HydroIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/hydro_gwsa_basins.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro"
OUT="${1:-data/processed/hydro/fig_gwsa_basins}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 7p,Helvetica FONT_LABEL 8p,Helvetica \
        MAP_FRAME_TYPE plain FONT_TAG 8p,Helvetica-Bold FONT_TITLE 9p,Helvetica MAP_TITLE_OFFSET 3p
    gmt subplot begin 3x2 -Fs8c/4c -M0.25c/0.45c -A"a)"+o0.1c/0.1c -R2002/2027/-450/150 -Scb+l"$(u 'рік')" \
        -Srl+l"$(u 'GWSA, мм в. е.')" -Bxa4f1 -Bya100f50g100
        k=0
        for b in dnipro:Дніпро pivdennyi_buh:"Південний Буг" dnister:Дністер siverskyi_donets:"Сіверський Донець" \
                 zakhidnyi_buh:"Західний Буг" tysa:Тиса; do
            code="${b%%:*}"
            gmt subplot set $k
            gmt basemap -B+t"$(u "${b#*:}")"
            gmt plot "${IN}/gwsa_${code}.txt" -i0,1,2 -gx0.3 -L+d -Glightgray -W0.25p,gray50
            gmt plot "${IN}/gwsa_${code}.txt" -i0,1 -gx0.3 -W0.9p,black
            k=$((k + 1))
        done
    gmt subplot end
gmt end
