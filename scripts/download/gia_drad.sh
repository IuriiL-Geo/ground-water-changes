#!/usr/bin/env bash
# Модель GIA ICE-6G_D (VM5a): сучасна швидкість радіального (вертикального) зміщення UP, мм/рік, сітка 0,2°
# (файл drad.12mgrid_512.nc зі сторінки даних W. R. Peltier, Торонтський університет; посилання —
# Peltier, Argus, Drummond, 2018, JGR Solid Earth 123, 2019–2028, doi:10.1002/2016JB013844).
# Потрібна для порівняння трендів ГНСС з прогнозом GRACE: у рядах ГНСС є вертикальний рух GIA, у прогнозі
# пружного навантаження за GRACE (після віднімання GIA з коефіцієнтів) — немає.
#
# Сервер не надсилає проміжний сертифікат Sectigo. Перевірку TLS не вимикаємо: проміжний сертифікат
# завантажується за адресою AIA з сертифіката сервера і додається до системного набору.
# Наявний файл не перезаписується.
#
# Використання (з кореня репозиторію): scripts/download/gia_drad.sh
set -euo pipefail

URL="https://www.atmosp.physics.utoronto.ca/~peltier/datasets/Ice6G_D_VM5a_O512"
FILE="drad.12mgrid_512.nc"
DIR="data/raw/gia"
INTER="http://crt.sectigo.com/SectigoPublicServerAuthenticationCAOVR36.crt"
SYSTEM_CA="/etc/ssl/certs/ca-certificates.crt"

mkdir -p "${DIR}"
if [ -e "${DIR}/${FILE}" ]; then
    echo "${FILE} вже є"
else
    TMP=$(mktemp -d)
    trap 'rm -rf "${TMP}"' EXIT
    curl -s --fail -o "${TMP}/inter.der" "${INTER}"
    openssl x509 -inform DER -in "${TMP}/inter.der" -out "${TMP}/inter.pem"
    cat "${SYSTEM_CA}" "${TMP}/inter.pem" > "${TMP}/bundle.pem"
    echo "${FILE}"
    curl -s --fail -L --cacert "${TMP}/bundle.pem" -o "${DIR}/${FILE}.part" "${URL}/${FILE}"
    mv "${DIR}/${FILE}.part" "${DIR}/${FILE}"
fi
# Перевірка: netCDF, а не HTML-сторінка з помилкою.
file "${DIR}/${FILE}"
