#!/usr/bin/env bash
# Обчислення чисел Лява навантаження PREM програмою LoadDef (Martens et al., 2019; ліцензія GPL-3)
# для n = 0…1000. LoadDef не є залежністю проєкту: його клонуємо на зафіксованому коміті в тимчасовий
# каталог і запускаємо в окремому віртуальному середовищі Python (numpy, scipy, numba, mpi4py, mpich).
# Результат: data/raw/love/LoadDef/lln_PREM.txt (стовпці n, h, n·l, n·k, …) і SOURCE.txt.
# Контроль: k1 у системі CF = −(h1 + 2 l1)/3 має дорівнювати 0,02621347 (TN-13 RL06.3, Martens et al.).
#
# Використання (з кореня репозиторію): scripts/download/loaddef_lln.sh [кількість процесів, типово 4]
set -euo pipefail

COMMIT="a6e2e02fc8974abc756d209b449b32ea0f2b08ed"   # LoadDef, гілка main на 18.12.2026
NMAX=1000
NP="${1:-4}"
DIR="data/raw/love/LoadDef"
[ -e "${DIR}/lln_PREM.txt" ] && { echo "${DIR}/lln_PREM.txt вже є"; exit 0; }

WORK=$(mktemp -d)
trap 'rm -rf "${WORK}"' EXIT
git clone -q https://github.com/hrmartens/LoadDef.git "${WORK}/LoadDef"
git -C "${WORK}/LoadDef" checkout -q "${COMMIT}"
python3 -m venv --system-site-packages "${WORK}/venv"
"${WORK}/venv/bin/pip" install -q numpy scipy numba mpich mpi4py

cd "${WORK}/LoadDef/working"
sed "s/compute_love_numbers.main(planet_model,rank,comm,size,file_out=file_ext)/compute_love_numbers.main(planet_model,rank,comm,size,startn=0,stopn=${NMAX},file_out=file_ext)/" \
    run_ln.py > run_ln_nmax.py
grep -q "stopn=${NMAX}" run_ln_nmax.py || { echo "Не вдалося задати stopn у run_ln.py" >&2; exit 1; }
"${WORK}/venv/bin/mpirun" -np "${NP}" "${WORK}/venv/bin/python" run_ln_nmax.py > "${WORK}/ln.log" 2>&1
cd - > /dev/null

mkdir -p "${DIR}"
cp "${WORK}/LoadDef/output/Love_Numbers/LLN/lln_PREM.txt" "${DIR}/"
printf 'LoadDef https://github.com/hrmartens/LoadDef, коміт %s\nмодель input/Planet_Models/PREM.txt, n = 0…%d, обчислено %s\n' \
    "${COMMIT}" "${NMAX}" "$(date +%Y-%m-%d)" > "${DIR}/SOURCE.txt"
LC_ALL=C awk '$1 == 1 { printf "k1 (CF) = %.8f; очікується 0.02621347 (TN-13)\n", -($2 + 2 * $3) / 3 }' "${DIR}/lln_PREM.txt"
