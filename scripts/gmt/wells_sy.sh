#!/usr/bin/env bash
# Питома водовіддача Sy трьох регіонів (DDK3): оцінки з даних (регресія GWSA на рівень свердловин і відношення
# річних амплітуд), центр і діапазон за Johnson (1967) для літології IHME1500 відібраних свердловин,
# медіана пористості GLHYMPS 2.0 (лише де вона є: у полігонах GUM пористості немає).
# Вхід — data/processed/hydro/wells_summary.txt (WellsIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/wells_sy.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro"
OUT="${1:-data/processed/hydro/fig_wells_sy}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
# x — номер регіону (1..3) зі зсувом за варіантом; стовпці таблиці: 15 fit, 16 amp, 17 lit, 18 мін, 19 макс, 20 glh
LC_ALL=C awk '$1=="DDK3" {i++; print i-0.24, $15}' "${IN}/wells_summary.txt" > "${TMP}/fit.txt"
LC_ALL=C awk '$1=="DDK3" {i++; print i-0.08, $16}' "${IN}/wells_summary.txt" > "${TMP}/amp.txt"
LC_ALL=C awk '$1=="DDK3" {i++; print i+0.08, $17}' "${IN}/wells_summary.txt" > "${TMP}/lit.txt"
# діапазон Johnson (мін…макс) — окремі відрізки з засічками на кінцях
LC_ALL=C awk '$1=="DDK3" {i++; x=i+0.08; print ">"; print x, $18; print x, $19;
    print ">"; print x-0.03, $18; print x+0.03, $18; print ">"; print x-0.03, $19; print x+0.03, $19}' \
    "${IN}/wells_summary.txt" > "${TMP}/range.txt"
LC_ALL=C awk '$1=="DDK3" {i++; if ($20!="NaN") print i+0.24, $20}' \
    "${IN}/wells_summary.txt" > "${TMP}/glh.txt"
{
    echo "1 -0.03 $(u 'басейн Західного Бугу')"
    echo "2 -0.03 $(u 'Східна Польща')"
    echo "3 -0.03 $(u 'коло 250 км навколо Києва')"
} > "${TMP}/names.txt"
{
    echo "S 0.25c c 0.22c black - 0.5c $(u 'з даних: регресія GWSA на рівень')"
    echo "S 0.25c s 0.22c royalblue - 0.5c $(u 'з даних: відношення річних амплітуд')"
    echo "S 0.25c d 0.25c darkorange 0.5p,darkorange 0.5c $(u 'Johnson (1967): центр і діапазон')"
    echo "S 0.25c t 0.25c darkgreen - 0.5c $(u 'GLHYMPS 2.0: медіана пористості')"
} > "${TMP}/leg.txt"

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 8p,Helvetica FONT_LABEL 9p,Helvetica MAP_FRAME_TYPE plain
    gmt basemap -R0.5/3.5/0/0.5 -JX14c/8c -BWSne -Bya0.05f0.01g0.05+l"$(u 'питома водовіддача Sy')" -Bx0
    gmt plot "${TMP}/range.txt" -W0.8p,darkorange
    gmt plot "${TMP}/lit.txt" -Sd0.25c -Gdarkorange
    gmt plot "${TMP}/fit.txt" -Sc0.22c -Gblack
    gmt plot "${TMP}/amp.txt" -Ss0.22c -Groyalblue
    [ -s "${TMP}/glh.txt" ] && gmt plot "${TMP}/glh.txt" -St0.25c -Gdarkgreen
    gmt text "${TMP}/names.txt" -F+f8p,Helvetica+jTC -N
    gmt legend "${TMP}/leg.txt" -DjTL+o0.2c+w7c -F+gwhite+p0.25p
gmt end
