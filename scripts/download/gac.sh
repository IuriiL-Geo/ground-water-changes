#!/usr/bin/env bash
# Завантаження місячних коефіцієнтів GAC Level-2 (GFZ) з відкритого сервера GFZ ISDC (вхід не потрібен).
# GAC — місячні середні продукту AOD1B: неприпливні зміни мас атмосфери й океану (Dobslaw et al., 2017),
# які вилучено з розв'язків GSM під час їх обчислення. Для порівняння з ГНСС прогноз зміщень від GAC
# віднімається від рядів станцій, щоб ГНСС і GRACE описували ті самі маси (модуль gnss).
#   GRACE    (2002–2017): RL06,   файли GAC-2_*_0600.gz
#   GRACE-FO (з 2018):    RL06.3, файли GAC-2_*_0603.gz
# Формат — рядки GRCOF2, як у GSM (до степеня 180). Наявні файли не перезаписуються (wget -nc).
#
# Використання (з кореня репозиторію): scripts/download/gac.sh
set -euo pipefail

BASE="https://isdc-data.gfz.de"
RAW="data/raw/gac"

download_dir() {
    # $1 — URL каталогу, $2 — локальний каталог
    mkdir -p "$2"
    wget --quiet --no-verbose -r -l1 -nd -nc --no-parent \
         --accept 'GAC-2_*.gz' --reject 'index.html*' \
         -P "$2" "$1"
}

echo "GRACE RL06, GAC"
download_dir "${BASE}/grace/Level-2/GFZ/RL06/" "${RAW}/RL06"
echo "GRACE-FO RL06.3, GAC"
download_dir "${BASE}/grace-fo/Level-2/GFZ/RL06.3/" "${RAW}/RL06.3"

# Перевірка: усі файли — gzip, а не HTML-сторінки з помилкою.
bad=0
for f in "${RAW}"/RL06*/GAC-2_*.gz; do
    if ! file -b "$f" | grep -q "gzip compressed"; then
        echo "Не gzip: $f" >&2
        bad=1
    fi
done
[ "${bad}" -eq 0 ] || exit 1

cat > "${RAW}/SOURCE.txt" <<EOF
GAC Level-2 (GFZ), місячні середні AOD1B RL06: неприпливні атмосфера й океан.
GRACE RL06 (*_0600.gz) і GRACE-FO RL06.3 (*_0603.gz), ${BASE}/grace{,-fo}/Level-2/GFZ/.
Посилання: Dobslaw H. et al. (2017), Geophys. J. Int. 211, 263–269.
Завантажено $(date +%Y-%m-%d) сценарієм scripts/download/gac.sh.
EOF
echo "RL06: $(ls "${RAW}/RL06" | wc -l) файлів; RL06.3: $(ls "${RAW}/RL06.3" | wc -l) файлів"
