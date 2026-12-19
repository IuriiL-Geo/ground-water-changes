#!/usr/bin/env bash
# Межі для масок модуля hydro.
#   Natural Earth 1:10m, admin-0, файл ne_10m_admin_0_countries_ukr: державний кордон України в межах,
#       визнаних міжнародним правом (з АР Крим і м. Севастополем). Суспільне надбання (public domain), https://www.naturalearthdata.com.
#   Natural Earth 1:10m, admin-1, файл ne_10m_admin_1_states_provinces: області (коди ISO 3166-2 в атрибуті
#       iso_3166_2) для регіонів «центр» і «південь» гіпотези Г3. Суспільне надбання. Окремий каталог, щоб не
#       змінювати наявний SOURCE.txt каталогу admin-0.
#   HydroBASINS v1c, Європа, рівень 08 (Lehner & Grill, 2013): полігони суббасейнів з атрибутами
#       HYBAS_ID і NEXT_DOWN (граф стоку). Ліцензія HydroSHEDS: безкоштовно з посиланням на джерело,
#       https://www.hydrosheds.org/products/hydrobasins.
# Архіви зберігаються як є; розпаковуються в окремі нові каталоги. Наявні файли не перезаписуються.
#
# Використання (з кореня репозиторію): scripts/download/boundaries.sh
set -euo pipefail

NE_URL="https://naciscdn.org/naturalearth/10m/cultural/ne_10m_admin_0_countries_ukr.zip"
NE_DIR="data/raw/boundaries"
A1_URL="https://naciscdn.org/naturalearth/10m/cultural/ne_10m_admin_1_states_provinces.zip"
A1_DIR="data/raw/boundaries_admin1"
HB_URL="https://data.hydrosheds.org/file/hydrobasins/standard/hybas_eu_lev08_v1c.zip"
HB_DIR="data/raw/hydrobasins"

get() {   # $1 — URL, $2 — каталог
    local f
    f="$2/$(basename "$1")"
    mkdir -p "$2"
    if [ -e "${f}" ]; then
        echo "$(basename "${f}") вже є"
    else
        echo "$(basename "${f}")"
        curl -s --fail -L -o "${f}.part" "$1"
        mv "${f}.part" "${f}"
    fi
    # Перевірка: ZIP-архів, а не HTML-сторінка з помилкою.
    file "${f}" | grep -q "Zip archive" || { echo "Не ZIP: ${f}" >&2; exit 1; }
    # Розпакування без символьних посилань і шляхів за межами каталогу (zipfile Python).
    local out="${f%.zip}"
    if [ ! -d "${out}" ]; then
        python3 -I -c 'import sys, zipfile; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])' "${f}" "${out}"
    fi
}

get "${NE_URL}" "${NE_DIR}"
get "${HB_URL}" "${HB_DIR}"
get "${A1_URL}" "${A1_DIR}"
source_txt() {   # $1 — URL, $2 — каталог; наявний SOURCE.txt не перезаписується
    [ -e "$2/SOURCE.txt" ] || printf '%s\nзавантажено %s\n' "$1" "$(date +%Y-%m-%d)" > "$2/SOURCE.txt"
}
source_txt "${NE_URL}" "${NE_DIR}"
source_txt "${HB_URL}" "${HB_DIR}"
source_txt "${A1_URL}" "${A1_DIR}"
find "${NE_DIR}" "${HB_DIR}" "${A1_DIR}" -name "*.shp" -exec file {} \;
