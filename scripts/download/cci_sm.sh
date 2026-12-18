#!/usr/bin/env bash
# Супутникова вологість ґрунту ESA CCI SM / C3S (Dorigo et al., 2017; Gruber et al., 2019; коренева зона —
# Pasik et al., 2023), Copernicus Climate Data Store: набір satellite-soil-moisture (doi:10.24381/cds.d7782f18,
# ліцензія CC BY), сенсор COMBINED, місячні середні, сітка 0,25°:
#   root_zone_soil_moisture_volumetric — об'ємна волога кореневої зони 0–100 см, м³/м³;
#   surface_soil_moisture_volumetric   — об'ємна волога поверхневого шару 2–5 см, м³/м³.
# Обрізки за областю CDS для цього набору не підтримує — файли глобальні (≈ 4 МБ на місяць).
# Один запит — одна змінна за всі ще відсутні місяці року (zip з файлом на місяць); файли розкладаються
# в каталоги місяців рік-місяць/. Запити йдуть послідовно: CDS обмежує кількість запитів у черзі на набір.
# Версії (перевірено пробними запитами 18.12.2026; повідомлення CDS від 21.10.2026):
#   CDR (кліматичний ряд)        — v202505 для обох змінних;
#   ICDR (оперативне продовження) — до 08.2026 v202505; для кореневої зони з 11.2025 — v202505_1
#                                   (01–10.2025 лише у v202505); з 09.2026 — v202505_2 (у старших версіях
#                                   1–20.09.2026 багато пропусків).
# Відповідь CDS «not produced a valid combination» означає, що місяців у цьому типі запису немає; інші
# помилки (черга, мережа) повторюються, після кількох невдач сценарій зупиняється з помилкою.
# Потрібні: обліковий запис CDS, прийнята ліцензія набору, ключ лише в ~/.cdsapirc.
# Клієнт cdsapi — у віртуальному середовищі поза репозиторієм (той самий, що в era5land.sh).
# Наявні каталоги місяців не перезаписуються.
#
# Використання (з кореня репозиторію): scripts/download/cci_sm.sh [перший_рік [останній_рік]]
set -euo pipefail

FIRST="${1:-2002}"
LAST="${2:-$(date +%Y)}"
DIR="data/raw/cci_sm"
VENV="${XDG_CACHE_HOME:-${HOME}/.cache}/gracegw/cdsapi-venv"

[ -s "${HOME}/.cdsapirc" ] || { echo "Немає ~/.cdsapirc" >&2; exit 1; }
if [ ! -x "${VENV}/bin/python" ]; then
    python3 -m venv "${VENV}"
    "${VENV}/bin/pip" install --quiet "cdsapi>=0.7.4"
fi
mkdir -p "${DIR}"

for year in $(seq "${FIRST}" "${LAST}"); do
    "${VENV}/bin/python" -I - "${year}" "${DIR}" <<'PYEOF'
import os
import re
import shutil
import subprocess
import sys
import time
import zipfile

import cdsapi

year, root = int(sys.argv[1]), sys.argv[2]
RETRIES, PAUSE_S = 5, 120
VARIABLES = ["root_zone_soil_moisture_volumetric", "surface_soil_moisture_volumetric"]
DATE = re.compile(r"-MONTHLY-(\d{4})(\d{2})01000000-")


def versions(var, month):
    """Пари (тип запису, версія) у порядку спроб для змінної й місяця."""
    if (year, month) >= (2026, 9):
        icdr = ["v202505_2"]
    elif var.startswith("root"):
        icdr = ["v202505_1", "v202505"]
    else:
        icdr = ["v202505"]
    return [("cdr", "v202505")] + [("icdr", v) for v in icdr]


missing = [m for m in range(1, 13) if not os.path.isdir(os.path.join(root, f"{year}-{m:02d}"))]
if not missing:
    print(f"{year} вже є")
    sys.exit(0)
work = os.path.join(root, f"{year}.tmp")
shutil.rmtree(work, ignore_errors=True)
os.makedirs(work)
client = cdsapi.Client(quiet=True, progress=False)
got = {}                                   # (змінна, місяць) → "запис версія"
for var in VARIABLES:
    for attempt_no in range(3):
        # місяці цієї змінної, яких ще немає, згруповані за (тип запису, версія) спроби attempt_no
        groups = {}
        for m in missing:
            cand = versions(var, m)
            if (var, m) not in got and attempt_no < len(cand):
                groups.setdefault(cand[attempt_no], []).append(m)
        for (record, ver), months in groups.items():
            request = {"variable": [var], "type_of_sensor": ["combined"], "time_aggregation": ["month_average"],
                       "year": [str(year)], "month": [f"{m:02d}" for m in months], "day": ["01"],
                       "type_of_record": [record], "version": [ver]}
            part = os.path.join(work, f"{var}-{record}-{ver}.zip.part")
            for retry in range(RETRIES):
                try:
                    client.retrieve("satellite-soil-moisture", request, part)
                    break
                except Exception as e:
                    text = str(e)
                    if "valid combination" in text:
                        part = None
                        break
                    print(f"  {year} {var} {record}: {text.splitlines()[0][:150]}; повтор через {PAUSE_S} с",
                          file=sys.stderr)
                    time.sleep(PAUSE_S)
            else:
                sys.exit(f"  {year} {var} {record}: запит не вдався після {RETRIES} спроб")
            if part is None:
                continue
            with zipfile.ZipFile(part) as z:
                for info in z.infolist():
                    name = os.path.basename(info.filename)
                    d = DATE.search(name)
                    if not name.endswith(".nc") or not d or int(d.group(1)) != year:
                        continue
                    m = int(d.group(2))
                    mdir = os.path.join(work, f"{m:02d}")
                    os.makedirs(mdir, exist_ok=True)
                    with z.open(info) as fi, open(os.path.join(mdir, name), "wb") as fo:
                        fo.write(fi.read())
                    got[(var, m)] = f"{record} {ver}"
            os.remove(part)
# Місяць готовий, якщо є обидві змінні; перевірка формату — утиліта file.
done = []
for m in missing:
    if all((v, m) in got for v in VARIABLES):
        mdir = os.path.join(work, f"{m:02d}")
        for name in os.listdir(mdir):
            kind = subprocess.run(["file", "-b", os.path.join(mdir, name)], capture_output=True, text=True).stdout
            if "NetCDF" not in kind and "Hierarchical Data Format" not in kind:
                sys.exit(f"Не netCDF: {name}")
        with open(os.path.join(mdir, "RECORD"), "w") as f:
            f.write("".join(f"{v} {got[(v, m)]}\n" for v in VARIABLES))
        os.rename(mdir, os.path.join(root, f"{year}-{m:02d}"))
        done.append(m)
shutil.rmtree(work)
print(f"{year}: місяців {len(done)}" + (f"; немає даних: {sorted(set(missing) - set(done))}"
                                         if set(missing) - set(done) else ""))
PYEOF
done

cat > "${DIR}/SOURCE.txt" <<EOF
ESA CCI Soil Moisture / C3S satellite-soil-moisture, COMBINED, місячні середні, 0,25°.
Змінні: root_zone_soil_moisture_volumetric (0–100 см), surface_soil_moisture_volumetric (2–5 см), м³/м³.
Версії: CDR v202505; ICDR v202505 (коренева зона до 10.2025, поверхня до 08.2026), v202505_1 (коренева зона
11.2025–08.2026), v202505_2 (з 09.2026).
Джерело: Copernicus Climate Data Store, doi:10.24381/cds.d7782f18; ліцензія CC BY.
Посилання: Dorigo et al. (2017) RSE 203; Gruber et al. (2019) ESSD 11; Pasik et al. (2023) GMD 16.
Завантажено сценарієм scripts/download/cci_sm.sh; тип запису і версія кожної змінної — у файлі RECORD
каталогу місяця.
EOF
