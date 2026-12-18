#!/usr/bin/env bash
# Ряди рівнів підземних вод для модуля hydro (порівняння GWSA зі свердловинами).
#   EUGM — Analysis-ready European Groundwater Monitoring database (Gomez et al., 2026, ESSD Discussions,
#       essd-2026-748), Zenodo, doi:10.5281/zenodo.21891416, версія V1, ліцензія CC BY 4.0.
#   EUGM_mp.csv — метадані пунктів (координати EPSG:3035, висота, глибина, тип горизонту);
#   EUGM_gwl.csv — місячні рівні (м над рівнем моря) після контролю якості (~560 МБ);
#   static.csv — статичні атрибути (літологія IHME1500 тощо); README.md — опис стовпців.
#   dynamic.csv (метеорологія ERA5-Land, ~950 МБ) не потрібен і не завантажується.
# Розмір кожного файлу звіряється з метаданими Zenodo. Наявні файли не перезаписуються.
#
# Використання (з кореня репозиторію): scripts/download/eugm.sh
set -euo pipefail

RECORD="21891416"
API="https://zenodo.org/api/records/${RECORD}"
DIR="data/raw/eugm"
FILES="README.md EUGM_mp.csv static.csv EUGM_gwl.csv"
mkdir -p "${DIR}"
meta="$(curl -s --fail "${API}")"
for name in ${FILES}; do
    f="${DIR}/${name}"
    size="$(printf '%s' "${meta}" | python3 -I -c 'import json, sys
d = json.load(sys.stdin)
print(next(x["size"] for x in d["files"] if x["key"] == sys.argv[1]))' "${name}")"
    if [ -e "${f}" ]; then
        echo "${name} вже є"
    else
        echo "${name} (${size} байт)"
        curl -s --fail -L -C - -o "${f}.part" "${API}/files/${name}/content"
        mv "${f}.part" "${f}"
    fi
    [ "$(stat -c %s "${f}")" = "${size}" ] || { echo "Розмір ${name} не збігається з Zenodo" >&2; exit 1; }
    file "${f}" | grep -q "text" || { echo "Не текст: ${f}" >&2; exit 1; }
done
[ -e "${DIR}/SOURCE.txt" ] || printf '%s\ndoi:10.5281/zenodo.%s, CC BY 4.0\nзавантажено %s\n' \
    "${API}" "${RECORD}" "$(date +%Y-%m-%d)" > "${DIR}/SOURCE.txt"
ls -l "${DIR}"
