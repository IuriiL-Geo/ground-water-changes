#!/usr/bin/env bash
# Фазори річних вертикальних зміщень: довжина стрілки — амплітуда, напрям — доба максимуму (1 січня — на північ,
# за годинниковою стрілкою; 1 липня — на південь). Чорні — ГНСС − GAC (NGL), червоні — прогноз GRACE/GRACE-FO
# (середнє CSR, JPL, GFZ; DDK3). Межі України визнані міжнародним правом (з АР Крим і м. Севастополем).
# Вхід — data/processed/gnss/gnss_summary.txt (GnssIT) і data/processed/hydro/masks/ukraine.nc, вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/gnss_phasor.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/gnss"
MASKS="data/processed/hydro/masks"
OUT="${1:-data/processed/gnss/fig_gnss_phasor}"
PRED="${2:-GRACE_DDK3_MEAN}"
CM_PER_MM=0.12
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
# довгота широта азимут(градуси) довжина(см): азимут = 360·φ/365,25
LC_ALL=C awk -v p="${PRED}" -v k="${CM_PER_MM}" '!/^#/ && $6==p {print $3, $2, 360*$9/365.25, k*$8}' \
    "${IN}/gnss_summary.txt" > "${TMP}/gnss.txt"
LC_ALL=C awk -v p="${PRED}" -v k="${CM_PER_MM}" '!/^#/ && $6==p {print $3, $2, 360*$11/365.25, k*$10}' \
    "${IN}/gnss_summary.txt" > "${TMP}/pred.txt"
LEN5=$(LC_ALL=C awk -v k="${CM_PER_MM}" 'BEGIN {printf "%.3f", 5*k}')
{
    echo "S 0.3c v0.2c+e+a40 ${LEN5}c black 1p,black 0.7c $(u 'ГНСС - GAC, 5 мм')"
    echo "S 0.3c v0.2c+e+a40 ${LEN5}c red 1p,red 0.7c $(u 'прогноз GRACE (DDK3), 5 мм')"
    echo "S 0.3c - 0.5c - 1.2p,black 0.7c $(u 'Україна')"
} > "${TMP}/leg.txt"

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 MAP_DEGREE_SYMBOL none FONT_ANNOT_PRIMARY 8p,Helvetica \
        FONT_LABEL 9p,Helvetica MAP_FRAME_TYPE plain
    gmt basemap -R20/41/44/53.5 -JL30/49/45/52/17c -Bxa4f2 -Bya2f1 -BWSne
    gmt coast -W0.3p,gray40 -Di -Glightyellow -Sazure -N1/0.25p,gray60
    gmt grdcontour "${MASKS}/ukraine.nc" -C+0.5 -W1.2p,black
    gmt plot "${TMP}/gnss.txt" -SV0.2c+e+a40 -W1p,black -Gblack
    gmt plot "${TMP}/pred.txt" -SV0.2c+e+a40 -W1p,red -Gred
    gmt legend "${TMP}/leg.txt" -DjTR+o0.2c+w5.8c -F+gwhite+p0.5p
    echo "$(u 'напрям: 1 січня - північ, 1 квітня - схід, 1 липня - південь')" \
        | gmt text -F+cBL+f8p,Helvetica+jBL -Dj0.2c/0.5c -Gwhite
gmt end
