#!/usr/bin/env bash
# Завантаження місячних коефіцієнтів GSM Level-2 (CSR, JPL, GFZ) і технічних приміток TN-13, TN-14
# з відкритого сервера GFZ ISDC (вхід не потрібен).
#   GRACE    (2002–2017): реліз RL06   (файли *_0600.gz)
#   GRACE-FO (з 2018):    реліз RL06.3 (файли *_0603.gz)
# Наявні файли не перезаписуються (wget -nc), тож сценарій можна запускати повторно для оновлення.
# Технічні примітки оновлюються разом із кожним релізом, тому їх завантажуємо щоразу заново
# у новий файл із датою в назві, щоб не змінювати вже наявні в data/raw.
#
# Використання (з кореня репозиторію): scripts/download/grace_l2_isdc.sh
set -euo pipefail

BASE="https://isdc-data.gfz.de"
RAW="data/raw/grace"
CENTRES=(CSR JPL GFZ)

download_dir() {
    # $1 — URL каталогу, $2 — локальний каталог
    mkdir -p "$2"
    wget --quiet --no-verbose -r -l1 -nd -nc --no-parent \
         --accept 'GSM-2_*.gz' --reject 'index.html*' \
         -P "$2" "$1"
}

for c in "${CENTRES[@]}"; do
    echo "GRACE RL06, ${c}"
    download_dir "${BASE}/grace/Level-2/${c}/RL06/" "${RAW}/L2/${c}/RL06"
    echo "GRACE-FO RL06.3, ${c}"
    download_dir "${BASE}/grace-fo/Level-2/${c}/RL06.3/" "${RAW}/L2/${c}/RL06.3"
done

TN_DIR="${RAW}/TN/$(date +%Y-%m-%d)"
mkdir -p "${TN_DIR}"
for f in TN-13_GEOC_CSR_RL06.3.txt TN-13_GEOC_JPL_RL06.3.txt TN-13_GEOC_GFZ_RL06.3.txt \
         TN-14_C30_C20_SLR_GSFC.txt; do
    echo "${f}"
    wget --quiet -nc -P "${TN_DIR}" "${BASE}/grace-fo/DOCUMENTS/TECHNICAL_NOTES/${f}"
done

# Перевірка: завантажено gzip і текст, а не HTML-сторінки з помилкою.
bad=$(find "${RAW}/L2" -name '*.gz' -exec file {} + | grep -vc 'gzip compressed' || true)
echo "Файлів GSM: $(find "${RAW}/L2" -name 'GSM-2_*.gz' | wc -l); не gzip: ${bad}"
file "${TN_DIR}"/*
