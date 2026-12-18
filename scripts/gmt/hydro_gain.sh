#!/usr/bin/env bash
# Поклітинні коефіцієнти підсилення k (TWS GLDAS-2.1, фільтр DDK3): Noah, CLSM, VIC і середнє, з межею
# України (маска, ізолінія 0,5). Вхід — data/processed/hydro/gain_DDK3_*.nc (HydroIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/hydro_gain.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro"
OUT="${1:-data/processed/hydro/fig_gain}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 MAP_DEGREE_SYMBOL none FONT_ANNOT_PRIMARY 7p,Helvetica \
        FONT_LABEL 8p,Helvetica FONT_TAG 9p,Helvetica-Bold MAP_FRAME_TYPE plain FONT_TITLE 9p,Helvetica \
        MAP_TITLE_OFFSET 2p COLOR_NAN white
    gmt makecpt -Cvik -T0/2/0.1 -D -H > "${TMP}/k.cpt"
    gmt subplot begin 2x2 -Fs8c/6c -M0.3c/0.8c -A"a)"+o0.1c/0.1c -R17/41.5/43.5/57.5 -JL29/50/45/55/8c -Bwesn
        k=0
        for m in NOAH CLSM VIC GLDAS; do
            case $m in GLDAS) t="середнє трьох моделей";; *) t="$m";; esac
            gmt subplot set $k
            gmt grdimage "${IN}/gain_DDK3_${m}.nc" -C"${TMP}/k.cpt" -Q -nn
            gmt coast -W0.25p,gray30 -N1/0.3p,gray40 -Di -Baf -BWSne+t"$(u "$t")"
            gmt grdcontour "${IN}/masks/ukraine.nc" -C+0.5 -W0.8p,black
            k=$((k + 1))
        done
    gmt subplot end
    gmt colorbar -C"${TMP}/k.cpt" -DJBC+w10c/0.3c+h+e+o0/0.6c -Bxa0.5f0.1+l"$(u 'коефіцієнт підсилення k')"
gmt end
