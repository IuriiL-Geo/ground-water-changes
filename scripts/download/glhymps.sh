#!/usr/bin/env bash
# Пористість і проникність порід для оцінки питомої водовіддачі Sy (модуль hydro, свердловини).
#   GLHYMPS 2.0 — GLobal HYdrogeology MaPS 2.0 (Huscroft et al., 2018, Geophysical Research Letters 45,
#       1897–1904), Borealis, doi:10.5683/SP2/TTJNIU, ліцензія CC BY 4.0. Полігони у проєкції
#       Cylindrical Equal Area (WGS84, стандартна паралель 0); стовпець Porosity_x100 — пористість × 100.
# Архів (~2,6 ГБ) зберігається як є і розпаковується в окремий новий каталог (~7 ГБ).
# Наявні файли не перезаписуються.
#
# Використання (з кореня репозиторію): scripts/download/glhymps.sh
set -euo pipefail

DATA_ID="71909"
README_ID="71773"
BASE="https://borealisdata.ca/api/access/datafile"
DIR="data/raw/glhymps"
SIZE="2595563951"
f="${DIR}/GLHYMPS.zip"
mkdir -p "${DIR}"
if [ -e "${f}" ] && [ "$(stat -c %s "${f}")" = "${SIZE}" ]; then
    echo "GLHYMPS.zip вже є"
else
    echo "GLHYMPS.zip (${SIZE} байт)"
    curl -s --fail -L -C - -o "${f}.part" "${BASE}/${DATA_ID}"
    mv "${f}.part" "${f}"
fi
[ "$(stat -c %s "${f}")" = "${SIZE}" ] || { echo "Розмір GLHYMPS.zip не збігається з Borealis" >&2; exit 1; }
file "${f}" | grep -q "Zip archive" || { echo "Не ZIP: ${f}" >&2; exit 1; }
[ -e "${DIR}/Readme_GLHYMPS2_0.txt" ] || curl -s --fail -L -o "${DIR}/Readme_GLHYMPS2_0.txt" "${BASE}/${README_ID}"
# Розпакування без символьних посилань і шляхів за межами каталогу (zipfile Python).
out="${DIR}/GLHYMPS"
if [ ! -d "${out}" ]; then
    python3 -I -c 'import sys, zipfile; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])' "${f}" "${out}.part"
    mv "${out}.part" "${out}"
fi
[ -e "${DIR}/SOURCE.txt" ] || printf '%s/%s\ndoi:10.5683/SP2/TTJNIU, CC BY 4.0\nзавантажено %s\n' \
    "${BASE}" "${DATA_ID}" "$(date +%Y-%m-%d)" > "${DIR}/SOURCE.txt"
find "${DIR}" -name "*.shp" -exec file {} \;
