#!/usr/bin/env bash
# Карта: маса водосховищ після шляху даних GRACE (DDK3, n <= 60) у липні 2023 р., після спорожнення
# Каховського водосховища, мм в. е.; полігони водосховищ (HydroLAKES), межа України і басейни Дніпра
# та Південного Бугу (ізолінії частки 0,5 масок). Вхід — data/processed/hydro/ (SurfaceWaterIT, HydroIT).
# Використання (з кореня репозиторію): scripts/gmt/hydro_sws_map.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro"
OUT="${1:-data/processed/hydro/fig_sws_map}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
{
    echo "S 0.25c r 0.4c steelblue 0.5p,navy 0.5c $(u 'водосховища (HydroLAKES)')"
    echo "S 0.25c - 0.5c - 1.2p,black 0.5c $(u 'Україна')"
    echo "S 0.25c - 0.5c - 1p,blue,- 0.5c $(u 'басейн Дніпра')"
    echo "S 0.25c - 0.5c - 1p,red,- 0.5c $(u 'басейн Південного Бугу')"
} > "${TMP}/leg.txt"

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 MAP_DEGREE_SYMBOL none FONT_ANNOT_PRIMARY 8p,Helvetica \
        FONT_LABEL 9p,Helvetica MAP_FRAME_TYPE plain COLOR_NAN white
    gmt makecpt -Cpolar -T-44/44/4 -D -H > "${TMP}/s.cpt"
    gmt basemap -R20/41.5/43.5/53.5 -JL30/48/45/52/16c -Baf -BWSne
    gmt grdimage "${IN}/sws_DDK3_2023-07.nc" -C"${TMP}/s.cpt" -nn
    gmt grdcontour "${IN}/sws_DDK3_2023-07.nc" -C4 -W0.25p,gray30 -A8+f6p
    gmt coast -W0.3p,gray40 -Di
    gmt grdcontour "${IN}/masks/dnipro.nc" -C+0.5 -W1p,blue,-
    gmt grdcontour "${IN}/masks/pivdennyi_buh.nc" -C+0.5 -W1p,red,-
    gmt grdcontour "${IN}/masks/ukraine.nc" -C+0.5 -W1.2p,black
    gmt plot "${IN}/reservoirs.gmt" -Gsteelblue -W0.3p,navy
    gmt legend "${TMP}/leg.txt" -DjTR+o0.2c+w5c -F+gwhite+p0.5p
    gmt colorbar -C"${TMP}/s.cpt" -DJBC+w9c/0.3c+h+e -Bxa8f4+l"$(u 'маса водосховищ (DDK3), липень 2023 р., мм в. е.')"
gmt end
