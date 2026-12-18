#!/usr/bin/env bash
# Аномалії вологи ґрунту товщі 0–1 м (відносно 2004–2009 рр.), мм: супутникова ESA CCI SM (C3S RZSM) і моделі
# суші GLDAS Noah, GLDAS CLSM, ERA5-Land для України, Східної Польщі (Нарев, Вепш, Сян) і басейну Західного Бугу.
# Вхід — data/processed/hydro/sm_cci_<регіон>.txt і sm_cci_summary.txt (SoilMoistureIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/sm_cci_series.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro"
OUT="${1:-data/processed/hydro/fig_sm_cci_series}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
{
    echo "N 4"
    echo "S 0.3c - 0.5c - 1.4p,black 0.7c $(u 'ESA CCI SM, 0-1 м')"
    echo "S 0.3c - 0.5c - 0.8p,darkorange 0.7c $(u 'GLDAS Noah')"
    echo "S 0.3c - 0.5c - 0.8p,forestgreen 0.7c $(u 'GLDAS CLSM')"
    echo "S 0.3c - 0.5c - 0.8p,royalblue 0.7c $(u 'ERA5-Land')"
} > "${TMP}/leg.txt"
regs=(ukraine east_poland zakhidnyi_buh)
names=('Україна' 'Східна Польща (Нарев, Вепш, Сян)' 'басейн Західного Бугу')

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 8p,Helvetica FONT_LABEL 9p,Helvetica \
        MAP_FRAME_TYPE plain FONT_TAG 9p,Helvetica-Bold
    gmt subplot begin 3x1 -Fs16c/4.5c -M0.3c/0.5c -A"a)"+o0.1c/0.1c -Sr+l"$(u 'аномалія, мм')"
        for p in 0 1 2; do
            reg=${regs[$p]}
            f="${IN}/sm_cci_${reg}.txt"
            gmt subplot set $p
            if [ $p = 2 ]; then
                gmt basemap -R2002/2027/-215/140 -BWSne -Bxa2f1+l"$(u 'рік')" -Bya50f10g50
            else
                gmt basemap -R2002/2027/-215/140 -BWSne -Bxa2f1 -Bya50f10g50
            fi
            # розрив лінії лише на прогалинах понад 3,5 місяця (зимові пропуски CCI)
            gmt plot "$f" -i0,2 -gx0.3 -W0.8p,darkorange
            gmt plot "$f" -i0,3 -gx0.3 -W0.8p,forestgreen
            gmt plot "$f" -i0,4 -gx0.3 -W0.8p,royalblue
            gmt plot "$f" -i0,1 -gx0.3 -W1.4p,black
            # r без сезонного ходу CCI з кожною моделлю — з таблиці підсумків
            read -r rn rc re < <(LC_ALL=C awk -v g="${reg}" '$1==g {r[$2]=$4} END {printf "%.2f %.2f %.2f\n", r["NOAH"], r["CLSM"], r["ERA5LAND"]}' \
                "${IN}/sm_cci_summary.txt" | tr . ,)
            echo "2003.3 115 $(u "${names[$p]}: r без сезону з Noah ${rn}, CLSM ${rc}, ERA5-Land ${re}")" \
                | gmt text -F+f8p,Helvetica+jML -Gwhite
            [ $p = 0 ] && gmt legend "${TMP}/leg.txt" -DjBL+o0.15c+w15c -F+gwhite+p0.25p
        done
    gmt subplot end
gmt end
