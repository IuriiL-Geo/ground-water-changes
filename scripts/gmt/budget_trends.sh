#!/usr/bin/env bash
# Тренди GWSA (з SWS_f) і k·TWSA з інтервалами 95 % (±1,96σ, сумарний бюджет похибок) для України, басейнів
# і груп областей: а) 2002–2026, б) 2012–2023 (смуга — Західний Буг за Solovey et al., 2024: −8,8 ± 5,2 мм/рік).
# Вхід — data/processed/budget/budget_<період>.txt (BudgetIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/budget_trends.sh [вихідний_файл_без_розширення]
set -euo pipefail
export LC_NUMERIC=C   # крапка в числах awk (локаль uk_UA дає кому)
IN="data/processed/budget"
OUT="${1:-data/processed/budget/fig_budget_trends}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }

# Регіони зверху вниз: код і підпис.
REGIONS=(ukraine:Україна dnipro:Дніпро pivdennyi_buh:"Південний Буг" dnister:Дністер
         siverskyi_donets:"Сіверський Донець" zakhidnyi_buh:"Західний Буг" tysa:Тиса
         central:"Центр (5 обл.)" south:"Південь (4 обл.)")
N=${#REGIONS[@]}
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT

# Вибір рядків (без обчислень): y — номер регіону, зсув ±0,15 розводить дві величини.
pick() {   # $1 — файл, $2 — величина, $3 — зсув по y
    local i=0
    for r in "${REGIONS[@]}"; do
        awk -v q="$2" -v c="${r%%:*}" -v y="$((N - i))" -v d="$3" \
            '$1 == q && $2 == c {print $3, y + d, $14}' "$1"
        i=$((i + 1))
    done
}
labels() {
    local i=0
    for r in "${REGIONS[@]}"; do
        echo "$((N - i)) a $(u "${r#*:}")"
        i=$((i + 1))
    done
}
labels > "${TMP}/y.txt"

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 7p,Helvetica FONT_LABEL 8p,Helvetica \
        MAP_FRAME_TYPE plain FONT_TAG 8p,Helvetica-Bold FONT_TITLE 9p,Helvetica MAP_TITLE_OFFSET 3p
    gmt subplot begin 1x2 -Fs7c/7.5c -M0.3c/0.2c -A"a)"+o0.1c/0.1c -R-26/6/0.4/$((N + 1)).1
        for k in 0 1; do
            p=$([ $k -eq 0 ] && echo 2002-2026 || echo 2012-2023)
            f="${IN}/budget_${p}.txt"
            gmt subplot set $k
            if [ $k -eq 0 ]; then
                gmt basemap -Bxa5f1g5+l"$(u 'тренд, мм/рік в. е.')" -Byc"${TMP}/y.txt" -BWSen+t"$(u '2002-2026')"
            else
                gmt basemap -Bxa5f1g5+l"$(u 'тренд, мм/рік в. е.')" -Byc"${TMP}/y.txt" -BwSen+t"$(u '2012-2023')"
                # Solovey et al. (2024): −8,8 ± 5,2 мм/рік — рядок Західного Бугу.
                printf '%s\n' "-14 3.6" "-3.6 3.6" "-3.6 4.4" "-14 4.4" | gmt plot -Gorange@60 -L
                printf '%s\n' "-8.8 3.6" "-8.8 4.4" | gmt plot -W0.8p,darkorange3
            fi
            gmt plot -W0.4p,gray50 <<< $'0 0.4\n0 '"$((N + 1)).1"
            pick "$f" kTWSA 0.15 > "${TMP}/t.txt"
            pick "$f" GWSA -0.15 > "${TMP}/g.txt"
            # Підписи легенди — лише в панелі а).
            lt=(); lg=()
            if [ $k -eq 0 ]; then
                lt=(-l"$(u 'k TWSA')"+N2); lg=(-l"$(u 'GWSA (з SWS_f)')")
            fi
            gmt plot "${TMP}/t.txt" -Ex+w2p+p0.6p,30/120/220 -Sc4p -W0.6p,30/120/220 -Gwhite "${lt[@]}"
            gmt plot "${TMP}/g.txt" -Ex+w2p+p0.8p,black -Sc4p -Gblack "${lg[@]}"
            if [ $k -eq 0 ]; then
                gmt legend -DjTR+o0.15c/0.1c+w5.2c -F+gwhite+p0.3p
            fi
        done
    gmt subplot end
gmt end
