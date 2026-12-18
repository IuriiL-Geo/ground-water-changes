#!/usr/bin/env bash
# Завантаження масконних розв'язків RL06.3 для контролю власного сферично-гармонічного синтезу.
#   JPL RL06.3Mv04 CRI — PO.DAAC, потрібен вхід NASA Earthdata (облікові дані лише в ~/.netrc).
#       Один файл на всі місяці; коефіцієнти підсилення (scale factors) і розміщення масконів —
#       змінні всередині цього файлу.
#   CSR RL06.3 — відкритий сервер CSR (вхід не потрібен): розв'язок з усіма поправками і маска суходолу.
# Наявні файли не перезаписуються. JPL і CSR щомісяця випускають новий файл з усіма місяцями:
# у JPL змінюється назва (останній місяць у назві), у CSR — лише вміст, тому файл CSR зберігаємо
# в каталог з датою завантаження.
#
# Використання (з кореня репозиторію): scripts/download/mascons.sh
set -euo pipefail

RAW="data/raw/mascons"

JPL_DIR="${RAW}/JPL"
JPL_COLLECTION="TELLUS_GRAC-GRFO_MASCON_CRI_GRID_RL06.3_V4"
JPL_URL="https://archive.podaac.earthdata.nasa.gov/podaac-ops-cumulus-protected/${JPL_COLLECTION}"

CSR_URL="https://download.csr.utexas.edu/outgoing/grace/RL0603_mascons"
CSR_DIR="${RAW}/CSR/$(date +%Y-%m-%d)"
CSR_FILES=(CSR_GRACE_GRACE-FO_RL0603_Mascons_all-corrections.nc CSR_GRACE_GRACE-FO_RL06_Mascons_v02_LandMask.nc)

COOKIES=$(mktemp)
trap 'rm -f "${COOKIES}"' EXIT

# Назву поточного файлу JPL беремо з каталогу NASA CMR (вона містить останній місяць).
JPL_FILE=$(curl -s "https://cmr.earthdata.nasa.gov/search/granules.json?short_name=${JPL_COLLECTION}&page_size=1&sort_key=-start_date" \
    | grep -oE 'GRCTellus\.JPL\.[0-9_]+\.GLO\.RL06\.3M\.MSCNv04CRI\.nc' | head -1)
[ -n "${JPL_FILE}" ] || { echo "Не вдалося знайти файл JPL у CMR" >&2; exit 1; }

mkdir -p "${JPL_DIR}"
if [ -e "${JPL_DIR}/${JPL_FILE}" ]; then
    echo "JPL: ${JPL_FILE} вже є"
else
    echo "JPL: ${JPL_FILE}"
    curl -s --fail --netrc -c "${COOKIES}" -b "${COOKIES}" -L -o "${JPL_DIR}/${JPL_FILE}.part" "${JPL_URL}/${JPL_FILE}"
    # Контрольна сума MD5 публікується поруч (відкритий кошик PO.DAAC).
    md5=$(curl -s --fail -L "${JPL_URL/protected/public}/${JPL_FILE}.md5" | grep -oE '[0-9a-f]{32}')
    [ -n "${md5}" ] || { echo "Немає контрольної суми MD5" >&2; exit 1; }
    echo "${md5}  ${JPL_DIR}/${JPL_FILE}.part" | md5sum -c --quiet -
    mv "${JPL_DIR}/${JPL_FILE}.part" "${JPL_DIR}/${JPL_FILE}"
fi

mkdir -p "${CSR_DIR}"
for f in "${CSR_FILES[@]}"; do
    echo "CSR: ${f}"
    wget --quiet -nc -P "${CSR_DIR}" "${CSR_URL}/${f}"
done

# Перевірка: завантажено netCDF-4/HDF5, а не HTML-сторінку з помилкою.
file "${JPL_DIR}/${JPL_FILE}" "${CSR_DIR}"/*.nc
