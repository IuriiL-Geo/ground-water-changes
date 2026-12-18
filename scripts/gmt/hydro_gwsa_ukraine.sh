#!/usr/bin/env bash
# Ряди над Україною (ансамбль 3 центри × 4 моделі, DDK3): k·TWSA GRACE, сума SM, SWE, CWS моделей і GWSA
# (середнє ± розкид ансамблю). Вхід — data/processed/hydro/gwsa_ukraine.txt (HydroIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/hydro_gwsa_ukraine.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro/gwsa_ukraine.txt"
OUT="${1:-data/processed/hydro/fig_gwsa_ukraine}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
{
    echo "S 0.3c - 0.5c - 1p,royalblue 0.7c $(u 'k x TWSA GRACE, середнє CSR, JPL, GFZ')"
    echo "S 0.3c - 0.5c - 1p,darkorange 0.7c $(u 'SM+SWE+CWS, середнє Noah, CLSM, VIC, ERA5-Land')"
} > "${TMP}/leg_a.txt"
{
    echo "S 0.3c - 0.5c - 1.2p,black 0.7c $(u 'GWSA: середнє ансамблю')"
    echo "S 0.3c r 0.5c lightgray 0.25p,gray50 0.7c $(u 'розкид ансамблю (стандартне відхилення)')"
} > "${TMP}/leg.txt"

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 8p,Helvetica FONT_LABEL 9p,Helvetica \
        MAP_FRAME_TYPE plain FONT_TAG 9p,Helvetica-Bold
    gmt subplot begin 2x1 -Fs16c/5.5c -M0.3c/0.5c -A"a)"+o0.1c/0.1c -R2002/2027/-400/200 -Sc+l -Sr+l"$(u 'мм в. е.')"
        gmt subplot set 0
        gmt basemap -BWSne -Bxa2f1 -Bya100f20g100
        gmt plot "${IN}" -i0,6 -gx0.3 -W1p,royalblue
        gmt plot "${IN}" -i0,7 -gx0.3 -W1p,darkorange
        gmt legend "${TMP}/leg_a.txt" -DjBL+o0.2c+w8.5c -F+gwhite+p0.25p
        gmt subplot set 1
        gmt basemap -BWSne -Bxa2f1+l"$(u 'рік')" -Bya100f20g100
        gmt plot "${IN}" -i0,1,2 -gx0.3 -L+d -Glightgray -W0.25p,gray50
        gmt plot "${IN}" -i0,1 -gx0.3 -W1.2p,black
        gmt legend "${TMP}/leg.txt" -DjBL+o0.2c+w6.5c -F+gwhite+p0.25p
    gmt subplot end
gmt end
