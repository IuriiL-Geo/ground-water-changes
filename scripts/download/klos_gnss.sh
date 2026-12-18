#!/usr/bin/env bash
# Еталонні ряди вертикальних зміщень ГНСС-станцій Європи для гідрогеодезії (Kłos A., Bogusz J., 2026,
# RepOD, doi:10.18150/68WQXO; опис — Klos et al., 2026, ESSD 18, 9057–9077): ряди NGL (IGS14) з вилученими
# викидами, стрибками, неприпливним атмосферним і океанічним навантаженням (GFZ), розкладені вейвлетами
# на довгоперіодний (> 1,1 року, без тренду), сезонний (7 міс. – 1,4 року) і короткоперіодний складники;
# тренди GPS і GIA (ICE-6G_D) — окремим файлом. У проєкті — контроль власного очищення рядів NGL.
# Файли беруться через API Dataverse (ідентифікатори файлів — з опису набору), архів розпаковується
# в окремий каталог. Наявні файли не перезаписуються.
#
# Використання (з кореня репозиторію): scripts/download/klos_gnss.sh
set -euo pipefail

DOI="doi:10.18150/68WQXO"
API="https://repod.icm.edu.pl/api"
DIR="data/raw/klos_gnss"
mkdir -p "${DIR}"

# Перелік файлів набору: «ідентифікатор<TAB>ім'я».
curl -sf -m 120 "${API}/datasets/:persistentId/?persistentId=${DOI}" | python3 -I -c '
import json, sys
for f in json.load(sys.stdin)["data"]["latestVersion"]["files"]:
    d = f["dataFile"]
    print(str(d["id"]) + "\t" + d["filename"])
' > "${DIR}/files.tsv"

while IFS=$'\t' read -r id name; do
    out="${DIR}/${name}"
    [ -s "${out}" ] && continue
    curl -sf -m 1800 -o "${out}.part" "${API}/access/datafile/${id}"
    mv "${out}.part" "${out}"
done < "${DIR}/files.tsv"

ZIP="${DIR}/GPS benchmarks Europe.zip"
file -b "${ZIP}" | grep -q "Zip archive" || { echo "Не zip: ${ZIP}" >&2; exit 1; }
if [ ! -d "${DIR}/unzipped" ]; then
    # Розпаковка без відновлення символьних посилань і шляхів поза каталогом (zipfile це перевіряє).
    python3 -I -c 'import sys, zipfile; zipfile.ZipFile(sys.argv[1]).extractall(sys.argv[2])' "${ZIP}" "${DIR}/unzipped.part"
    mv "${DIR}/unzipped.part" "${DIR}/unzipped"
fi

cat > "${DIR}/SOURCE.txt" <<EOF
Kłos A., Bogusz J. (2026). Benchmark datasets of vertical displacements of European GPS stations for
hydrogeodesy. RepOD, https://doi.org/10.18150/68WQXO (версія 1.0; ліцензію в метаданих не зазначено).
Опис: Klos A. et al. (2026). Earth Syst. Sci. Data, 18, 9057–9077. https://doi.org/10.5194/essd-18-9057-2026
Завантажено $(date +%Y-%m-%d) сценарієм scripts/download/klos_gnss.sh.
EOF
echo "Файлів у архіві: $(find "${DIR}/unzipped" -type f | wc -l)"
