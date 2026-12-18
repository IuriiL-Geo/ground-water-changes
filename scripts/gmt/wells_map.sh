#!/usr/bin/env bash
# Карта: свердловини EUGM (Gomez et al., 2026), колір — кореляція z-оцінок рівня з GWSA регіону без сезонного
# ходу (DDK3); сірі — не відібрані (напірні, глибші 50 м або короткі ряди); межі регіонів порівняння
# (ізолінії частки 0,5 масок на сітці 0,5 градуса) і Україна в межах, визнаних міжнародним правом
# (з АР Крим і м. Севастополем). Вхід — data/processed/hydro/ (WellsIT, HydroIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/wells_map.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro"
OUT="${1:-data/processed/hydro/fig_wells_map}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
# не відібрані: довгота широта; відібрані: довгота широта r_без_сезону
awk '!/^#/ && $8=="ні" {print $3, $4}' "${IN}/wells_inventory.txt" > "${TMP}/rejected.txt"
awk '!/^#/ {print $3, $4, $6}' "${IN}/wells_points.txt" > "${TMP}/used.txt"
{
    echo "S 0.25c c 0.18c gray70 0.25p,gray40 0.5c $(u 'не відібрані')"
    echo "S 0.25c - 0.5c - 1.2p,black 0.5c $(u 'Україна')"
    echo "S 0.25c - 0.5c - 1p,red,- 0.5c $(u 'басейн Західного Бугу')"
    echo "S 0.25c - 0.5c - 1p,darkgreen,- 0.5c $(u 'Східна Польща')"
    echo "S 0.25c - 0.5c - 1p,blue,- 0.5c $(u 'коло 250 км навколо Києва')"
} > "${TMP}/leg.txt"

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 MAP_DEGREE_SYMBOL none FONT_ANNOT_PRIMARY 8p,Helvetica \
        FONT_LABEL 9p,Helvetica MAP_FRAME_TYPE plain
    gmt makecpt -Cpolar -T-1/1/0.2 -H > "${TMP}/r.cpt"
    gmt basemap -R18/34/47.7/55.5 -JL26/51.5/49/54/16c -Baf -BWSne
    gmt coast -W0.3p,gray40 -Di -Glightyellow -Sazure -N1/0.25p,gray60
    gmt grdcontour "${IN}/masks/ukraine.nc" -C+0.5 -W1.2p,black
    gmt grdcontour "${IN}/masks/zakhidnyi_buh.nc" -C+0.5 -W1p,red,-
    gmt grdcontour "${IN}/masks/east_poland.nc" -C+0.5 -W1p,darkgreen,-
    gmt grdcontour "${IN}/masks/kyiv_250km.nc" -C+0.5 -W1p,blue,-
    gmt plot "${TMP}/rejected.txt" -Sc0.15c -Ggray70 -W0.25p,gray40
    gmt plot "${TMP}/used.txt" -Sc0.22c -C"${TMP}/r.cpt" -W0.25p,black
    gmt legend "${TMP}/leg.txt" -DjTR+o0.2c+w5.5c -F+gwhite+p0.5p
    gmt colorbar -C"${TMP}/r.cpt" -DJBC+w9c/0.3c+h -Bxa0.2+l"$(u 'кореляція з GWSA без сезонного ходу (DDK3)')"
gmt end
