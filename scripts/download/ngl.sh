#!/usr/bin/env bash
# Щодобові ряди координат ГНСС-станцій Nevada Geodetic Laboratory (NGL; Blewitt et al., 2018, Eos 99):
# розв'язки GipsyX PPP у системі IGS20, формат tenv3 (схід, північ, висота відносно опорної точки, м).
# Завантажуються:
#   DataHoldings.txt — перелік станцій (координати, перша й остання доба, кількість розв'язків);
#   steps.txt        — дати стрибків: тип 1 — заміна обладнання, тип 2 — землетруси;
#   tenv3            — ряди станцій області обчислень, які мають ≥ MIN_YEARS років після 2002 р.
#                      і ≥ MIN_SOL добових розв'язків (остаточний відбір — у коді, GnssConstants).
# Ряди NGL оновлюються щодня, тому кожен запуск пише в новий каталог з датою: уже завантажені дані
# в data/raw не змінюються. Запити — послідовні, з паузою, щоб не навантажувати сервер.
#
# Використання (з кореня репозиторію): scripts/download/ngl.sh [пн. ш. мін. макс. сх. д. мін. макс.]
set -euo pipefail

LAT_MIN="${1:-43}"; LAT_MAX="${2:-58}"; LON_MIN="${3:-16}"; LON_MAX="${4:-42}"
MIN_YEARS=5
MIN_SOL=1500
FIRST_YEAR=2002
PAUSE_S=1

BASE="https://geodesy.unr.edu"
DIR="data/raw/ngl/$(date +%Y-%m-%d)"
mkdir -p "${DIR}/tenv3"

for f in DataHoldings.txt steps.txt; do
    [ -s "${DIR}/${f}" ] || wget --quiet -O "${DIR}/${f}.part" "${BASE}/NGLStationPages/${f}"
    [ -s "${DIR}/${f}" ] || mv "${DIR}/${f}.part" "${DIR}/${f}"
done
head -1 "${DIR}/DataHoldings.txt" | grep -q "^Sta" || { echo "DataHoldings.txt — не перелік станцій" >&2; exit 1; }

# Відбір станцій: рамка, тривалість після FIRST_YEAR, кількість розв'язків.
LC_ALL=C awk -v a="${LAT_MIN}" -v b="${LAT_MAX}" -v c="${LON_MIN}" -v d="${LON_MAX}" \
    -v y="${MIN_YEARS}" -v n="${MIN_SOL}" -v f0="${FIRST_YEAR}" '
    NR > 1 && $2 >= a && $2 <= b && $3 >= c && $3 <= d && $11 >= n {
        split($8, s, "-"); split($9, e, "-");
        t0 = s[1] + (s[2] - 1) / 12; t1 = e[1] + (e[2] - 1) / 12;
        if (t0 < f0) t0 = f0;
        if (t1 - t0 >= y) print $1
    }' "${DIR}/DataHoldings.txt" > "${DIR}/stations.txt"
echo "Станцій до завантаження: $(wc -l < "${DIR}/stations.txt")"

fail=0
while read -r s; do
    out="${DIR}/tenv3/${s}.tenv3"
    [ -s "${out}" ] && continue
    if wget --quiet -O "${out}.part" "${BASE}/gps_timeseries/IGS20/tenv3/IGS20/${s}.tenv3" \
            && head -1 "${out}.part" | grep -q "^site YYMMMDD"; then
        mv "${out}.part" "${out}"
    else
        echo "Не вдалося: ${s}" >&2
        rm -f "${out}.part"
        fail=$((fail + 1))
    fi
    sleep "${PAUSE_S}"
done < "${DIR}/stations.txt"

cat > "${DIR}/SOURCE.txt" <<EOF
Nevada Geodetic Laboratory: ряди tenv3 (GipsyX PPP, IGS20), DataHoldings.txt, steps.txt.
${BASE}/gps_timeseries/IGS20/tenv3/IGS20/ ; ${BASE}/NGLStationPages/
Відбір: ${LAT_MIN}–${LAT_MAX}° пн. ш., ${LON_MIN}–${LON_MAX}° сх. д.; ≥ ${MIN_YEARS} років після ${FIRST_YEAR} р.;
≥ ${MIN_SOL} розв'язків. Завантажено $(date +%Y-%m-%d) сценарієм scripts/download/ngl.sh.
Посилання: Blewitt G., Hammond W.C., Kreemer C. (2018). Harnessing the GPS data explosion for interdisciplinary
science. Eos, 99. https://doi.org/10.1029/2018EO104623
EOF
echo "Завантажено: $(ls "${DIR}/tenv3" | grep -c 'tenv3$'); невдач: ${fail}"
[ "${fail}" -eq 0 ]
