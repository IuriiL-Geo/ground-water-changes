#!/usr/bin/env bash
# Карта: станції ГНСС NGL України й прикордоння; колір — зменшення WRMS рядів (ГНСС − GAC) після віднімання
# прогнозу GRACE/GRACE-FO (середнє CSR, JPL, GFZ; DDK3), %; сірі — станції, не включені в порівняння
# (менше 60 спільних місяців); межі України (визнані міжнародним правом, з АР Крим і м. Севастополем) і
# басейнів (ізолінії частки 0,5 масок на сітці 0,5 градуса).
# Вхід — data/processed/gnss/ (GnssIT) і data/processed/hydro/masks/ (HydroIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/gnss_map.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/gnss"
MASKS="data/processed/hydro/masks"
OUT="${1:-data/processed/gnss/fig_gnss_map}"
PRED="${2:-GRACE_DDK3_MEAN}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
# не включені: довгота широта; включені: довгота широта зменшення_WRMS
LC_ALL=C awk '!/^#/ && $11==0 {print $3, $2}' "${IN}/stations.txt" > "${TMP}/rejected.txt"
LC_ALL=C awk -v p="${PRED}" '!/^#/ && $6==p {print $3, $2, $15}' "${IN}/gnss_summary.txt" > "${TMP}/used.txt"
n_used=$(wc -l < "${TMP}/used.txt")
{
    echo "S 0.4c c 0.15c gray70 0.25p,gray40 0.9c $(u 'не включені в порівняння')"
    echo "S 0.4c - 0.5c - 1.2p,black 0.9c $(u 'Україна')"
    echo "S 0.4c - 0.5c - 0.6p,blue,- 0.9c $(u 'басейни річок')"
} > "${TMP}/leg.txt"

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 MAP_DEGREE_SYMBOL none FONT_ANNOT_PRIMARY 8p,Helvetica \
        FONT_LABEL 9p,Helvetica MAP_FRAME_TYPE plain
    gmt makecpt -Cpolar -T-60/60/10 -D -I -H > "${TMP}/w.cpt"
    gmt basemap -R16/42/43/58 -JL29/50.5/45/55/17c -Bxa4f2 -Bya2f1 -BWSne
    gmt coast -W0.3p,gray40 -Di -Glightyellow -Sazure -N1/0.25p,gray60
    for b in dnipro pivdennyi_buh dnister siverskyi_donets zakhidnyi_buh tysa; do
        gmt grdcontour "${MASKS}/${b}.nc" -C+0.5 -W0.6p,blue,-
    done
    gmt grdcontour "${MASKS}/ukraine.nc" -C+0.5 -W1.2p,black
    gmt plot "${TMP}/rejected.txt" -Sc0.12c -Ggray70 -W0.25p,gray40
    gmt plot "${TMP}/used.txt" -Sc0.2c -C"${TMP}/w.cpt" -W0.25p,black
    gmt legend "${TMP}/leg.txt" -DjTR+o0.2c+w5.2c -F+gwhite+p0.5p
    echo "$(u "станцій у порівнянні: ${n_used}")" | gmt text -F+cBL+f8p,Helvetica+jBL -Dj0.2c/0.5c -Gwhite
    gmt colorbar -C"${TMP}/w.cpt" -DJBC+w10c/0.3c+h+e \
        -Bxa20f10+l"$(u 'зменшення WRMS ГНСС - GAC прогнозом GRACE (DDK3), %')"
gmt end
