#!/usr/bin/env bash
# Ряди зміни об'єму водосховищ ΔV, км³ (аномалії відносно 2004-2010), з рівнів DAHITI: A x Δh.
# a) весь ряд і сума; вертикальна лінія — знищення греблі Каховської ГЕС 6.06.2023;
# b) 2016-05.2023 — сезонний хід. До початку рядів DAHITI — середній сезонний хід (кліматологія).
# Вхід — data/processed/hydro/reservoirs.txt (SurfaceWaterIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/hydro_reservoirs.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro/reservoirs.txt"
OUT="${1:-data/processed/hydro/fig_reservoirs}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
# Стовпці: 0 рік, 1 Київське, 2 Канівське, 3 Кременчуцьке, 6 Каховське, 7 Дністровське, 8 сума.
COLS=(3 6 1 2 7)
PENS=("1p,royalblue" "1p,red" "1p,darkgreen" "1p,orange" "1p,purple")
NAMES=("Кременчуцьке" "Каховське" "Київське" "Канівське" "Дністровське")
: > "${TMP}/leg.txt"
for i in "${!COLS[@]}"; do
    echo "S 0.3c - 0.5c - ${PENS[$i]} 0.7c $(u "${NAMES[$i]}")" >> "${TMP}/leg.txt"
done
echo "S 0.3c - 0.5c - 1.5p,black 0.7c $(u 'сума водосховищ')" >> "${TMP}/leg.txt"
echo "2023.43 -100" > "${TMP}/ev.txt"; echo "2023.43 100" >> "${TMP}/ev.txt"
# Для панелі b — лише місяці до події (відбір рядків, без обчислень).
LC_ALL=C awk '$1 !~ /^#/ && $1 < 2023.42' "${IN}" > "${TMP}/pre.txt"

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 8p,Helvetica FONT_LABEL 9p,Helvetica \
        MAP_FRAME_TYPE plain FONT_TAG 9p,Helvetica-Bold
    gmt subplot begin 2x1 -Fs16c/5.5c -M0.3c/0.6c -A"a)"+o0.1c/0.1c -Sr+l"$(u "зміна об'єму, куб. км")"
        gmt subplot set 0
        gmt basemap -R2002/2027/-24/10 -BWSne -Bxa2f1 -Bya4f1g4
        gmt plot "${TMP}/ev.txt" -W0.8p,gray40,-
        for i in "${!COLS[@]}"; do
            gmt plot "${IN}" -i0,${COLS[$i]} -gx0.3 -W${PENS[$i]}
        done
        gmt plot "${IN}" -i0,8 -gx0.3 -W1.5p,black
        echo "2023.43 -9 $(u 'знищення греблі Каховської ГЕС, 6.06.2023')" | gmt text -F+f7p+jMR -D-0.15c/0 -Gwhite
        gmt legend "${TMP}/leg.txt" -DjBL+o0.2c+w4.2c -F+gwhite+p0.25p
        gmt subplot set 1
        gmt basemap -R2016/2023.5/-6/9 -BWSne -Bxa1f0.25+l"$(u 'рік')" -Bya2f1g2
        for i in "${!COLS[@]}"; do
            gmt plot "${TMP}/pre.txt" -i0,${COLS[$i]} -gx0.3 -W${PENS[$i]}
        done
        gmt plot "${TMP}/pre.txt" -i0,8 -gx0.3 -W1.5p,black
    gmt subplot end
gmt end
