#!/usr/bin/env bash
# Місячні поля моделей суші GLDAS-2.1 (Rodell et al., 2004), сітка 1°, netCDF-4: Noah, CLSM (Catchment), VIC.
# Джерело — NASA GES DISC, потрібен вхід NASA Earthdata (облікові дані лише в ~/.netrc).
# Перелік файлів береться з каталогу NASA CMR; період — з 2002-01 (початок GRACE) до останнього доступного місяця.
# Наявні файли не перезаписуються; незавершені завантаження мають суфікс .part.
#
# Використання (з кореня репозиторію): scripts/download/gldas.sh [NOAH CLSM VIC]
set -euo pipefail

MODELS=("${@:-NOAH CLSM VIC}")
read -r -a MODELS <<< "${MODELS[*]}"
VERSION="2.1"
START="2002-01-01T00:00:00Z"
RAW="data/raw/gldas"
PARALLEL=4

COOKIES=$(mktemp)
LIST=$(mktemp)
trap 'rm -f "${COOKIES}" "${LIST}"' EXIT

fetch() {   # $1 — URL, $2 — каталог
    local f="$2/$(basename "$1")"
    [ -e "${f}" ] && return 0
    curl -s --fail --netrc -c "${COOKIES}" -b "${COOKIES}" -L -o "${f}.part" "$1"
    # Перевірка: HDF5 (netCDF-4), а не HTML-сторінка з помилкою чи входом.
    if ! head -c 8 "${f}.part" | grep -q "HDF"; then
        echo "Не netCDF-4: $(basename "$1")" >&2
        rm -f "${f}.part"
        return 1
    fi
    mv "${f}.part" "${f}"
}
export -f fetch
export COOKIES

for model in "${MODELS[@]}"; do
    short="GLDAS_${model}10_M"
    dir="${RAW}/${model}"
    mkdir -p "${dir}"
    curl -s "https://cmr.earthdata.nasa.gov/search/granules.json?short_name=${short}&version=${VERSION}&temporal=${START},&page_size=2000&sort_key=start_date" \
        | python3 -I -c '
import json, sys
for e in json.load(sys.stdin)["feed"]["entry"]:
    for l in e["links"]:
        h = l["href"]
        if h.startswith("https://data.gesdisc") and h.endswith(".nc4"):
            print(h)
            break' > "${LIST}"
    n=$(wc -l < "${LIST}")
    [ "${n}" -gt 0 ] || { echo "${short}: порожній перелік CMR" >&2; exit 1; }
    echo "${short} ${VERSION}: ${n} файлів"
    xargs -P "${PARALLEL}" -I{} bash -c 'fetch "$1" "$2"' _ {} "${dir}" < "${LIST}"
    have=$(find "${dir}" -name "*.nc4" | wc -l)
    [ "${have}" -eq "${n}" ] || { echo "${short}: є ${have} з ${n}" >&2; exit 1; }
    [ -e "${dir}/SOURCE.txt" ] || printf '%s %s, NASA GES DISC (перелік — CMR), %s файлів\nзавантажено %s\n' \
        "${short}" "${VERSION}" "${n}" "$(date +%Y-%m-%d)" > "${dir}/SOURCE.txt"
done
