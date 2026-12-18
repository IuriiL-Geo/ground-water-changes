#!/usr/bin/env bash
# Супутникова вологість ґрунту ESA CCI SM / C3S (Dorigo et al., 2017; Gruber et al., 2019; коренева зона —
# Pasik et al., 2023), Copernicus Climate Data Store: набір satellite-soil-moisture (doi:10.24381/cds.d7782f18,
# ліцензія CC BY), сенсор COMBINED, місячні середні, сітка 0,25°:
#   root_zone_soil_moisture_volumetric — об'ємна волога кореневої зони 0–100 см, м³/м³;
#   surface_soil_moisture_volumetric   — об'ємна волога поверхневого шару 2–5 см, м³/м³.
# Обрізки за областю CDS для цього набору не підтримує — файли глобальні (≈ 4 МБ на місяць). Кожна
# змінна місяця — окремий запит (zip з одним файлом netCDF); файли складаються в каталог місяця.
# Версії (перевірено пробними запитами 18.12.2026; повідомлення CDS від 21.10.2026):
#   CDR (кліматичний ряд)        — v202505 для обох змінних;
#   ICDR (оперативне продовження) — до 08.2026 v202505 (поверхня) і v202505_1 (коренева зона);
#                                   з 09.2026 — v202505_2 (у старших версіях 1–20.09.2026 багато пропусків).
# Потрібні: обліковий запис CDS, прийнята ліцензія набору, ключ лише в ~/.cdsapirc.
# Клієнт cdsapi — у віртуальному середовищі поза репозиторієм (той самий, що в era5land.sh).
# Наявні каталоги місяців не перезаписуються; місяць, якого ще немає ні в CDR, ні в ICDR, пропускається.
#
# Використання (з кореня репозиторію): scripts/download/cci_sm.sh [перший_рік [останній_рік [місяці]]]
#   приклад пробного запиту: scripts/download/cci_sm.sh 2019 2019 07
set -euo pipefail

FIRST="${1:-2002}"
LAST="${2:-$(date +%Y)}"
MONTHS="${3:-01 02 03 04 05 06 07 08 09 10 11 12}"
DIR="data/raw/cci_sm"
VENV="${XDG_CACHE_HOME:-${HOME}/.cache}/gracegw/cdsapi-venv"

[ -s "${HOME}/.cdsapirc" ] || { echo "Немає ~/.cdsapirc" >&2; exit 1; }
if [ ! -x "${VENV}/bin/python" ]; then
    python3 -m venv "${VENV}"
    "${VENV}/bin/pip" install --quiet "cdsapi>=0.7.4"
fi
mkdir -p "${DIR}"

# Запити і розпакування одного місяця: для кожної змінної спершу CDR, потім ICDR з версією за датою.
# Код виходу 3 — змінної за цей місяць ще немає.
FETCH=$(cat <<'PYEOF'
import os
import sys
import zipfile

import cdsapi

year, month, dst = sys.argv[1:4]
late = (int(year), int(month)) >= (2026, 9)
VARIABLES = {
    "root_zone_soil_moisture_volumetric": [("cdr", "v202505"), ("icdr", "v202505_2" if late else "v202505_1")],
    "surface_soil_moisture_volumetric": [("cdr", "v202505"), ("icdr", "v202505_2" if late else "v202505")],
}
client = cdsapi.Client(quiet=True, progress=False)
os.makedirs(dst, exist_ok=True)
records = []
for var, tries in VARIABLES.items():
    part = os.path.join(dst, var + ".zip.part")
    for record, version in tries:
        request = {"variable": [var], "type_of_sensor": ["combined"], "time_aggregation": ["month_average"],
                   "year": [year], "month": [month], "day": ["01"], "type_of_record": [record],
                   "version": [version]}
        try:
            client.retrieve("satellite-soil-moisture", request, part)
            break
        except Exception as e:
            lines = str(e).splitlines()
            print(f"  {var} {record} {version}: {lines[2] if len(lines) > 2 else lines[0]}"[:200], file=sys.stderr)
    else:
        sys.exit(3)
    records.append(f"{var} {record} {version}")
    with zipfile.ZipFile(part) as z:
        for info in z.infolist():
            name = os.path.basename(info.filename)
            if name.endswith(".nc"):
                with z.open(info) as fi, open(os.path.join(dst, name), "wb") as fo:
                    fo.write(fi.read())
    os.remove(part)
with open(os.path.join(dst, "RECORD"), "w") as f:
    f.write("\n".join(records) + "\n")
PYEOF
)

for year in $(seq "${FIRST}" "${LAST}"); do
    for month in ${MONTHS}; do
        out="${DIR}/${year}-${month}"
        if [ -d "${out}" ]; then
            echo "${year}-${month} вже є"
            continue
        fi
        echo "${year}-${month}"
        rm -rf "${out}.tmp"
        if ! "${VENV}/bin/python" -I -c "${FETCH}" "${year}" "${month}" "${out}.tmp"; then
            echo "  місяць недоступний — пропускаю"
            rm -rf "${out}.tmp"
            continue
        fi
        for f in "${out}.tmp"/*.nc; do
            file "${f}" | grep -qE "NetCDF|Hierarchical Data Format" || { echo "Не netCDF: ${f}" >&2; exit 1; }
        done
        mv "${out}.tmp" "${out}"
    done
done

cat > "${DIR}/SOURCE.txt" <<EOF
ESA CCI Soil Moisture / C3S satellite-soil-moisture, COMBINED, місячні середні, 0,25°.
Змінні: root_zone_soil_moisture_volumetric (0–100 см), surface_soil_moisture_volumetric (2–5 см), м³/м³.
Версії: CDR v202505; ICDR v202505 / v202505_1 (до 08.2026), v202505_2 (з 09.2026).
Джерело: Copernicus Climate Data Store, doi:10.24381/cds.d7782f18; ліцензія CC BY.
Посилання: Dorigo et al. (2017) RSE 203; Gruber et al. (2019) ESSD 11; Pasik et al. (2023) ESSD 15.
Завантажено сценарієм scripts/download/cci_sm.sh; тип запису і версія кожної змінної — у файлі RECORD
каталогу місяця.
EOF
