#!/usr/bin/env bash
# Коефіцієнти анізотропного фільтра DDK (Kusche, 2007; Kusche et al., 2009) — блочно-діагональні матриці
# W для n = 2…120, обчислені R. Rietbroek; репозиторій GRACE-filter (ліцензія MIT) на зафіксованому коміті.
#   DDK1 = 1d14, DDK2 = 1d13, DDK3 = 1d12, DDK4 = 5d11, DDK5 = 1d11, DDK6 = 5d10, DDK7 = 1d10, DDK8 = 5d9
#   (параметр степеневого закону сигналу alpha·n^4; DDK1 — найсильніше згладжування).
# Також тестовий набір репозиторію: GSM-розвʼязок GFZ (n ≤ 120 і n ≤ 60) до і після фільтра DDK2 — еталон для DdkIT.
# Наявні файли не перезаписуються.
#
# Використання (з кореня репозиторію): scripts/download/ddk.sh
set -euo pipefail

COMMIT="e5ed172e4e94fe3696ef86d06c0dde68bad0267a"   # strawpants/GRACE-filter, master на 18.12.2026
URL="https://raw.githubusercontent.com/strawpants/GRACE-filter/${COMMIT}"
DIR="data/raw/ddk"
FILTERS=(1d14 1d13 1d12 5d11 1d11 5d10 1d10 5d9)
TESTS=(GSM-2_2008122-2008153_0030_EIGEN_G---_0004in GSM-2_2008122-2008153_0030_EIGEN_G---_0004out
       GSM-2_2008122-2008153_0030_EIGEN_G---_0004lmax60in GSM-2_2008122-2008153_0030_EIGEN_G---_0004lmax60out
       readmeDDKtest)
FILTER_SIZE=9793592   # розмір кожного файлу Wbd за GitHub API

get() {   # $1 — шлях у репозиторії, $2 — файл
    if [ -e "$2" ]; then
        echo "$(basename "$2") вже є"
        return
    fi
    echo "$(basename "$2")"
    curl -s --fail -L -o "$2.part" "${URL}/$1"
    mv "$2.part" "$2"
}

mkdir -p "${DIR}/tests"
for f in "${FILTERS[@]}"; do
    get "data/DDK/Wbd_2-120.a_${f}p_4" "${DIR}/Wbd_2-120.a_${f}p_4"
done
for f in "${TESTS[@]}"; do
    get "tests/${f}" "${DIR}/tests/${f}"
done
get LICENSE "${DIR}/LICENSE"
[ -e "${DIR}/SOURCE.txt" ] || printf 'https://github.com/strawpants/GRACE-filter, коміт %s\nзавантажено %s\n' \
    "${COMMIT}" "$(date +%Y-%m-%d)" > "${DIR}/SOURCE.txt"

# Перевірка: двійкові файли потрібного розміру, а не HTML-сторінка з помилкою.
for f in "${FILTERS[@]}"; do
    size=$(stat -c %s "${DIR}/Wbd_2-120.a_${f}p_4")
    [ "${size}" -eq "${FILTER_SIZE}" ] || { echo "Неочікуваний розмір Wbd_2-120.a_${f}p_4: ${size}" >&2; exit 1; }
done
file "${DIR}"/Wbd_* "${DIR}"/tests/*
