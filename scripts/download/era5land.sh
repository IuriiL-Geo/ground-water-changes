#!/usr/bin/env bash
# ERA5-Land, місячні середні (Muñoz-Sabater et al., 2021), Copernicus Climate Data Store:
#   набір reanalysis-era5-land-monthly-means, продукт monthly_averaged_reanalysis, сітка 0,1°;
#   змінні: об'ємна волога 4 шарів ґрунту (0–7, 7–28, 28–100, 100–289 см), водний еквівалент снігу,
#   вода на поверхні рослин і ґрунту (skin reservoir) — для віднімання SM, SWE, CWS у модулі hydro.
# Область — Україна із запасом (42–56° пн. ш., 18–44° сх. д.). Один файл netCDF на рік.
# Потрібні: обліковий запис CDS, прийнята ліцензія набору, ключ лише в ~/.cdsapirc.
# Клієнт cdsapi ставиться в окреме віртуальне середовище поза репозиторієм (не залежність проєкту).
# Наявні файли не перезаписуються.
#
# Використання (з кореня репозиторію): scripts/download/era5land.sh [перший_рік [останній_рік [місяці]]]
#   приклад пробного запиту: scripts/download/era5land.sh 2019 2019 04
set -euo pipefail

FIRST="${1:-2002}"
LAST="${2:-$(date +%Y)}"
MONTHS="${3:-01 02 03 04 05 06 07 08 09 10 11 12}"
DIR="data/raw/era5land"
VENV="${XDG_CACHE_HOME:-${HOME}/.cache}/gracegw/cdsapi-venv"

[ -s "${HOME}/.cdsapirc" ] || { echo "Немає ~/.cdsapirc" >&2; exit 1; }
if [ ! -x "${VENV}/bin/python" ]; then
    python3 -m venv "${VENV}"
    "${VENV}/bin/pip" install --quiet "cdsapi>=0.7.4"
fi
mkdir -p "${DIR}"

for year in $(seq "${FIRST}" "${LAST}"); do
    tag="${year}"
    [ "${MONTHS}" = "01 02 03 04 05 06 07 08 09 10 11 12" ] || tag="${year}_$(echo ${MONTHS} | tr ' ' '-')"
    f="${DIR}/era5land_monthly_${tag}.nc"
    if [ -e "${f}" ]; then
        echo "$(basename "${f}") вже є"
        continue
    fi
    echo "$(basename "${f}")"
    # Поточний рік: CDS сам відкидає ще не опубліковані місяці.
    "${VENV}/bin/python" -I - "${year}" "${MONTHS}" "${f}.part" <<'EOF'
import sys
import cdsapi

year, months, target = sys.argv[1], sys.argv[2].split(), sys.argv[3]
request = {
    "product_type": ["monthly_averaged_reanalysis"],
    "variable": [
        "volumetric_soil_water_layer_1", "volumetric_soil_water_layer_2",
        "volumetric_soil_water_layer_3", "volumetric_soil_water_layer_4",
        "snow_depth_water_equivalent", "skin_reservoir_content",
    ],
    "year": [year],
    "month": months,
    "time": ["00:00"],
    "area": [56, 18, 42, 44],          # північ, захід, південь, схід
    "data_format": "netcdf",
    "download_format": "unarchived",
}
cdsapi.Client(quiet=True, progress=False).retrieve("reanalysis-era5-land-monthly-means", request, target)
EOF
    # Перевірка: netCDF (класичний або netCDF-4/HDF5), а не сторінка з помилкою.
    file "${f}.part" | grep -qE "NetCDF|Hierarchical Data Format" || { echo "Не netCDF: ${f}.part" >&2; exit 1; }
    mv "${f}.part" "${f}"
done
[ -e "${DIR}/SOURCE.txt" ] || printf 'Copernicus CDS, reanalysis-era5-land-monthly-means (monthly_averaged_reanalysis), 42-56N 18-44E\nзавантажено %s\n' \
    "$(date +%Y-%m-%d)" > "${DIR}/SOURCE.txt"
file "${DIR}"/*.nc
