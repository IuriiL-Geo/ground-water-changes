#!/usr/bin/env bash
# Подія 6.06.2023 (знищення греблі Каховської ГЕС російськими військами), DDK3:
# a) коло 250 км навколо колишнього водосховища (в межах України): k x TWSA GRACE-FO (середнє центрів), модель
#    «до події» (зсув, тренд, 1 і 2 цикли/рік за 06.2018-05.2023) та її продовження, k x SWS шляхом GRACE;
# b) аномалія сезонної зміни «квітень-травень -> липень-серпень» 2023 р. відносно інших 22 років для регіонів:
#    k x TWSA (GRACE), k x SWS (водосховища), SM+SWE+CWS (моделі) і залишок GWSA; вуса — міжрічне СКВ зміни.
# Вхід — data/processed/hydro/kakhovka2023_kakhovka_250km.txt, kakhovka2023_change.txt (SurfaceWaterIT).
# Використання (з кореня репозиторію): scripts/gmt/hydro_kakhovka2023.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro"
OUT="${1:-data/processed/hydro/fig_kakhovka2023}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
REGS=(kakhovka_250km lower_dnipro pivdennyi_buh ukraine siverskyi_donets dnister zakhidnyi_buh tysa)
NAMES=("коло 250 км" "нижній Дніпро" "Південний Буг" "Україна" "Сів. Донець" "Дністер" "Західний Буг" "Тиса")
# Відбір рядків таблиці і розстановка стовпчиків за абсцисою (без обчислень величин).
: > "${TMP}/T.txt"; : > "${TMP}/S.txt"; : > "${TMP}/M.txt"; : > "${TMP}/G.txt"; : > "${TMP}/lab.txt"
for i in "${!REGS[@]}"; do
    x=$((i + 1))
    LC_ALL=C awk -v r="${REGS[$i]}" -v x=$x '$1 == r {
        print x - 0.3, $4, $5 >> "'"${TMP}"'/T.txt"; print x - 0.1, $6 >> "'"${TMP}"'/S.txt"
        print x + 0.1, $7, $8 >> "'"${TMP}"'/M.txt"; print x + 0.3, $9, $11 >> "'"${TMP}"'/G.txt" }' \
        "${IN}/kakhovka2023_change.txt"
    echo "${x} -110 $(u "${NAMES[$i]}")" >> "${TMP}/lab.txt"
done
{
    echo "S 0.3c - 0.5c - 1.2p,royalblue 0.7c $(u 'k x TWSA GRACE-FO (середнє CSR, JPL, GFZ)')"
    echo "S 0.3c - 0.5c - 1p,royalblue,- 0.7c $(u 'модель до події та її продовження')"
    echo "S 0.3c - 0.5c - 1p,red 0.7c $(u 'k x SWS шляхом GRACE (водосховища)')"
} > "${TMP}/leg_a.txt"
{
    echo "S 0.3c r 0.3c royalblue - 0.6c $(u 'k x TWSA')"
    echo "S 0.3c r 0.3c red - 0.6c $(u 'k x SWS')"
    echo "S 0.3c r 0.3c darkorange - 0.6c $(u 'SM+SWE+CWS')"
    echo "S 0.3c r 0.3c black - 0.6c $(u 'GWSA (залишок)')"
} > "${TMP}/leg_b.txt"
echo "2023.43 -1000" > "${TMP}/ev.txt"; echo "2023.43 1000" >> "${TMP}/ev.txt"

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 8p,Helvetica FONT_LABEL 9p,Helvetica \
        MAP_FRAME_TYPE plain FONT_TAG 9p,Helvetica-Bold
    gmt subplot begin 2x1 -Fs16c/6c -M0.3c/0.8c -A"a)"+o0.1c/0.1c
        gmt subplot set 0
        gmt basemap -R2018.3/2027/-500/170 -BWSne -Bxa1f0.25+l"$(u 'рік')" -Bya100f25g100+l"$(u 'мм в. е.')"
        gmt plot "${TMP}/ev.txt" -W0.8p,gray40,-
        gmt plot "${IN}/kakhovka2023_kakhovka_250km.txt" -i0,2 -W1p,royalblue,-
        gmt plot "${IN}/kakhovka2023_kakhovka_250km.txt" -i0,1 -W1.2p,royalblue
        gmt plot "${IN}/kakhovka2023_kakhovka_250km.txt" -i0,3 -W1p,red
        echo "2023.43 -470 $(u 'знищення греблі, 6.06.2023')" | gmt text -F+f7p+jMR -D-0.15c/0 -Gwhite
        gmt legend "${TMP}/leg_a.txt" -DjTR+o0.2c+w8c -F+gwhite+p0.25p
        gmt subplot set 1
        gmt basemap -R0.4/8.6/-120/110 -BWSne -Bxf1 -Bya25f5g25+l"$(u 'мм в. е.')"
        gmt plot -W0.5p,black <<< $'0 0\n9 0'
        gmt plot "${TMP}/T.txt" -Sb0.18c+b0 -Groyalblue -Ey+p0.6p
        gmt plot "${TMP}/S.txt" -Sb0.18c+b0 -Gred
        gmt plot "${TMP}/M.txt" -Sb0.18c+b0 -Gdarkorange -Ey+p0.6p
        gmt plot "${TMP}/G.txt" -Sb0.18c+b0 -Gblack -Ey+p0.6p
        gmt text "${TMP}/lab.txt" -F+f7p+jMC -N
        gmt legend "${TMP}/leg_b.txt" -DjTR+o0.2c+w3.2c -F+gwhite+p0.25p
    gmt subplot end
gmt end
