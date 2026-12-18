#!/usr/bin/env bash
# Числа Лява навантаження (k′n, h′n, l′n) для моделі PREM — три незалежні набори для порівняння:
#   WANG2012     — Wang et al. (2012), Computers & Geosciences 49, 190–199; n = 1…5000;
#   HAN_WAHR1995 — Han & Wahr (1995), Geophys. J. Int. 120, 287–311; n = 0…696;
#   LOADDEF2019  — LoadDef, Martens et al. (2019), Earth Space Sci. 6; обчислюємо самі
#                  сценарієм scripts/download/loaddef_lln.sh (готової таблиці автори не публікують).
# Перші два файли — з відкритого репозиторію gravity-toolkit (ліцензія MIT) на зафіксованому коміті,
# щоб завантаження було відтворюваним. Наявні файли не перезаписуються.
#
# Використання (з кореня репозиторію): scripts/download/love_numbers.sh
set -euo pipefail

COMMIT="4eb733df515ac5131049bccb046ad364d8498149"   # gravity-toolkit, гілка main на 18.12.2026
URL="https://raw.githubusercontent.com/polargeodesy/gravity-toolkit/${COMMIT}/gravity_toolkit/data"
DIR="data/raw/love/gravity-toolkit"
FILES=(PREM-LLNs-truncated.dat love_numbers)

mkdir -p "${DIR}"
for f in "${FILES[@]}"; do
    if [ -e "${DIR}/${f}" ]; then
        echo "${f} вже є"
        continue
    fi
    echo "${f}"
    curl -s --fail -L -o "${DIR}/${f}.part" "${URL}/${f}"
    mv "${DIR}/${f}.part" "${DIR}/${f}"
done
[ -e "${DIR}/SOURCE.txt" ] || printf 'https://github.com/polargeodesy/gravity-toolkit, коміт %s\nзавантажено %s\n' \
    "${COMMIT}" "$(date +%Y-%m-%d)" > "${DIR}/SOURCE.txt"

# Перевірка: текстові таблиці, а не HTML-сторінка з помилкою.
file "${DIR}"/*
