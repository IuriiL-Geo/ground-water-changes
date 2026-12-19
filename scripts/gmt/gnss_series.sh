#!/usr/bin/env bash
# Місячні вертикальні зміщення чотирьох станцій EPN в Україні (NGL, IGS20): ГНСС після вилучення
# атмосферного й океанічного навантаження (GAC), прогноз GRACE/GRACE-FO (середнє CSR, JPL, GFZ; DDK3) і
# прогноз моделей суші GLDAS (середнє Noah, CLSM, VIC). Ряди центровано; тренди не вилучено (у підписі — тренди
# ГНСС − GAC і прогнозу GRACE з gnss_summary.txt).
# Вхід — data/processed/gnss/series/gnss_<SITE>.txt і gnss_summary.txt (GnssIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/gnss_series.sh [вихідний_файл_без_розширення] [станції…]
set -euo pipefail
IN="data/processed/gnss"
OUT="${1:-data/processed/gnss/fig_gnss_series}"
shift || true
SITES=("$@")
[ ${#SITES[@]} -gt 0 ] || SITES=(SULP GLSV POLV MIKL)
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
{
    echo "N 3"
    echo "S 0.3c - 0.5c - 0.8p,black 0.7c $(u 'ГНСС - GAC')"
    echo "S 0.3c - 0.5c - 1.2p,red 0.7c $(u 'прогноз GRACE (DDK3)')"
    echo "S 0.3c - 0.5c - 1p,royalblue,- 0.7c $(u 'прогноз моделей GLDAS')"
} > "${TMP}/leg.txt"
np=${#SITES[@]}

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 8p,Helvetica FONT_LABEL 9p,Helvetica \
        MAP_FRAME_TYPE plain FONT_TAG 9p,Helvetica-Bold
    gmt subplot begin ${np}x1 -Fs16c/4c -M0.3c/0.45c -A"a)"+o0.1c/0.1c -Sr+l"$(u 'зміщення, мм')"
        for ((p = 0; p < np; p++)); do
            s=${SITES[$p]}
            f="${IN}/series/gnss_${s}.txt"
            [ -f "$f" ] || { echo "Немає ${f}" >&2; exit 1; }
            gmt subplot set $p
            if [ $p = $((np - 1)) ]; then
                gmt basemap -R2002/2027/-24/24 -BWSne -Bxa2f1+l"$(u 'рік')" -Bya10f5g10
            else
                gmt basemap -R2002/2027/-24/24 -BWSne -Bxa2f1 -Bya10f5g10
            fi
            gmt plot "$f" -i0,4 -gx0.2 -W0.8p,black
            gmt plot "$f" -i0,6 -gx0.2 -W1p,royalblue,-
            gmt plot "$f" -i0,5 -gx0.2 -W1.2p,red
            read -r ag ap ra dp wr tg tp < <(LC_ALL=C awk -v s="$s" '$1==s && $6=="GRACE_DDK3_MEAN" \
                {printf "%.1f %.1f %.2f %.0f %.0f %+.2f %+.2f\n", $8, $10, $12, $13, $15, $18, $19}' \
                "${IN}/gnss_summary.txt" | tr . ,)
            {
                echo "2003.2 21 $(u "${s}: річна амплітуда ГНСС ${ag} мм, GRACE ${ap} мм; відношення ${ra}; різниця фаз ${dp} діб; WRMS ${wr} %")"
                echo "2003.2 16.5 $(u "тренд: ГНСС - GAC ${tg} мм/рік, GRACE ${tp} мм/рік")"
            } | gmt text -F+f8p,Helvetica+jML -Gwhite
            [ $p = 0 ] && gmt legend "${TMP}/leg.txt" -DjBL+o0.15c+w13c -F+gwhite+p0.25p
        done
    gmt subplot end
gmt end
