#!/usr/bin/env bash
# Модель GIA ICE-6G_D (VM5a): лінійні тренди повністю нормованих коефіцієнтів Стокса (за рік), n ≤ 256.
# Коефіцієнти — з файлу «ICE-6G_D STOKES» (додаткові матеріали Peltier et al., 2018, JGR Solid Earth 123,
# 2019–2028), у форматі GFZ GravIS (допоміжний файл продукту COST-G RL02 Level-2B, ліцензія CC BY 4.0).
# На сайті W. R. Peltier коефіцієнти Стокса опубліковано лише для ICE-6G_C. Ту саму модель ICE-6G_D
# віднято в масконах JPL і CSR і враховано в TN-13. Наявний файл не перезаписується.
#
# Використання (з кореня репозиторію): scripts/download/gia.sh
set -euo pipefail

URL="https://isdc-data.gfz.de/grace/GravIS/COST-G/Level-2B/aux_data"
FILE="GRAVIS-2B_COSTG_0200_GIA_ICE-6G_D_VM5a_0001.gz"
DIR="data/raw/gia"

mkdir -p "${DIR}"
if [ -e "${DIR}/${FILE}" ]; then
    echo "${FILE} вже є"
else
    echo "${FILE}"
    curl -s --fail -L -o "${DIR}/${FILE}.part" "${URL}/${FILE}"
    mv "${DIR}/${FILE}.part" "${DIR}/${FILE}"
fi
# Перевірка: gzip, а не HTML-сторінка з помилкою.
file "${DIR}/${FILE}"
