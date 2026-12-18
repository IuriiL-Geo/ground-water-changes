#!/usr/bin/env bash
# Полігони водойм для модуля hydro (поверхневі води).
#   HydroLAKES v1.0 (Messager et al., 2016, Nature Communications 7, 13603): полігони 1,4 млн озер і
#       водосховищ з атрибутами Hylak_id, Lake_name, Lake_type (2 — водосховище), Lake_area (км²),
#       Vol_total (млн м³). Ліцензія CC BY 4.0, https://www.hydrosheds.org/products/hydrolakes.
# Архів (~820 МБ) зберігається як є і розпаковується в окремий новий каталог. Наявні файли не перезаписуються.
#
# Використання (з кореня репозиторію): scripts/download/hydrolakes.sh
set -euo pipefail

URL="https://data.hydrosheds.org/file/hydrolakes/HydroLAKES_polys_v10_shp.zip"
DIR="data/raw/hydrolakes"
f="${DIR}/$(basename "${URL}")"
mkdir -p "${DIR}"
if [ -e "${f}" ]; then
    echo "$(basename "${f}") вже є"
else
    echo "$(basename "${f}")"
    curl -s --fail -L -C - -o "${f}.part" "${URL}"
    mv "${f}.part" "${f}"
fi
# Перевірка: ZIP-архів, а не HTML-сторінка з помилкою.
file "${f}" | grep -q "Zip archive" || { echo "Не ZIP: ${f}" >&2; exit 1; }
# Розпакування без символьних посилань і шляхів за межами каталогу (zipfile Python).
out="${f%.zip}"
if [ ! -d "${out}" ]; then
    python3 -I -c 'import sys, zipfile; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])' "${f}" "${out}"
fi
[ -e "${DIR}/SOURCE.txt" ] || printf '%s\nзавантажено %s\n' "${URL}" "$(date +%Y-%m-%d)" > "${DIR}/SOURCE.txt"
find "${DIR}" -name "*.shp" -exec file {} \;
