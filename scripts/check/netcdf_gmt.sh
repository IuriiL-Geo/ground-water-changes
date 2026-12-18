#!/usr/bin/env bash
# Перевірка: сітки netCDF-3 і текстові ряди, записані NetcdfGridWriter і TimeSeriesText,
# читаються GMT з правильною реєстрацією (за клітинками), межами й кроком.
# Вхід — маскони з data/raw/mascons (scripts/download/mascons.sh); MasconIT пише фрагменти
# в data/processed/check, далі GMT будує пробну карту й графік.
#
# Використання (з кореня репозиторію): scripts/check/netcdf_gmt.sh
set -euo pipefail

OUT="data/processed/check"
mkdir -p "${OUT}"
./mvnw -q test -Dtest=MasconIT -Dgracegw.checkDir="${OUT}" 2>&1 | grep -v SLF4J || true
for f in jpl_last_month.nc csr_ukraine.nc ukraine_mean_jpl_csr.txt; do
    [ -s "${OUT}/${f}" ] || { echo "Немає ${OUT}/${f}" >&2; exit 1; }
done

# Статичне поле читається без імені змінної; у ряді імʼя обовʼязкове (інакше GMT візьме time_bounds).
echo "== JPL, останній місяць (очікується: 22/41/44/53, крок 0.5, Pixel node registration)"
gmt grdinfo -L "${OUT}/jpl_last_month.nc"
echo "== CSR, перший шар ряду (очікується: 22/41/44/53, крок 0.25, Pixel node registration)"
gmt grdinfo -L "${OUT}/csr_ukraine.nc?lwe_thickness[0]"
echo "== Ряд: стовпці й межі"
gmt info "${OUT}/ukraine_mean_jpl_csr.txt"

# Перевірка в сценарії, а не лише на око: реєстрація і межі.
for g in "${OUT}/jpl_last_month.nc" "${OUT}/csr_ukraine.nc?lwe_thickness[0]"; do
    gmt grdinfo "$g" | grep -q "Pixel node registration" || { echo "Не pixel-реєстрація: $g" >&2; exit 1; }
    [ "$(gmt grdinfo -C "$g" | awk '{print $2"/"$3"/"$4"/"$5}')" = "22/41/44/53" ] \
        || { echo "Неправильні межі: $g" >&2; exit 1; }
done

LABEL=$(echo "JPL, останній місяць, мм" | iconv -f UTF-8 -t ISO-8859-5)
YLABEL=$(echo "EWH, мм" | iconv -f UTF-8 -t ISO-8859-5)
gmt begin "${OUT}/netcdf_gmt_check" png
    # У ISO-8859-5 немає знака «°» (виходить «A»), тому підписи координат без нього: 52N, 30E.
    gmt set PS_CHAR_ENCODING ISO-8859-5 MAP_DEGREE_SYMBOL none FONT_ANNOT_PRIMARY 9p,Helvetica FONT_LABEL 10p,Helvetica
    gmt subplot begin 2x1 -Fs16c/9c,16c/6c -M1c
        gmt subplot set 0
        gmt makecpt -Cpolar -T-400/400/50 -D
        gmt grdimage "${OUT}/jpl_last_month.nc" -JM? -Q
        gmt coast -W0.4p -N1/0.5p,gray30 -Baf -BWSne
        gmt colorbar -DJRM+w7c/0.35c+o0.5c/0 -Bxaf+l"${LABEL}"
        gmt subplot set 1
        gmt plot "${OUT}/ukraine_mean_jpl_csr.txt" -i0,1 -gx0.2 -W1p,blue -R2002/2027/-350/200 -JX?/? \
            -Bxaf -Byaf+l"${YLABEL}" -BWSne -lJPL
        gmt plot "${OUT}/ukraine_mean_jpl_csr.txt" -i0,2 -gx0.2 -W0.8p,red -lCSR
        gmt legend -DjTR+o0.2c -F+gwhite+p0.5p
    gmt subplot end
gmt end
echo "Рисунок: ${OUT}/netcdf_gmt_check.png"
