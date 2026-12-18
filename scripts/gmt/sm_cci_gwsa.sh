#!/usr/bin/env bash
# Ряди z-оцінок GWSA (DDK3, з відніманням SWS_f; 3 центри × Noah, CLSM, ERA5-Land) у трьох варіантах —
# модельна SM, ESA CCI SM замість SM 0–1 м, контроль без SM 0–1 м — і середнє свердловин EUGM для басейну
# Західного Бугу, Східної Польщі (Нарев, Вепш, Сян) і кола 250 км навколо Києва.
# Вхід — data/processed/hydro/wells_cci_<регіон>.txt і wells_cci_summary.txt (SoilMoistureIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/sm_cci_gwsa.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro"
OUT="${1:-data/processed/hydro/fig_sm_cci_gwsa}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
{
    echo "N 4"
    echo "S 0.3c - 0.5c - 1.2p,black 0.7c $(u 'GWSA, модельна SM')"
    echo "S 0.3c - 0.5c - 1p,red 0.7c $(u 'GWSA, CCI SM 0-1 м')"
    echo "S 0.3c - 0.5c - 0.8p,gray50,- 0.7c $(u 'GWSA без SM 0-1 м')"
    echo "S 0.3c - 0.5c - 1p,royalblue 0.7c $(u 'свердловини EUGM')"
} > "${TMP}/leg.txt"
regs=(zakhidnyi_buh east_poland kyiv_250km)
names=('басейн Західного Бугу' 'Східна Польща (Нарев, Вепш, Сян)' 'коло 250 км навколо Києва')

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 8p,Helvetica FONT_LABEL 9p,Helvetica \
        MAP_FRAME_TYPE plain FONT_TAG 9p,Helvetica-Bold
    gmt subplot begin 3x1 -Fs16c/4.5c -M0.3c/0.5c -A"a)"+o0.1c/0.1c -Sr+l"$(u 'z-оцінка')"
        for p in 0 1 2; do
            reg=${regs[$p]}
            f="${IN}/wells_cci_${reg}.txt"
            gmt subplot set $p
            if [ $p = 2 ]; then
                gmt basemap -R2002/2027/-4.3/3.5 -BWSne -Bxa2f1+l"$(u 'рік')" -Bya1f0.5g1
            else
                gmt basemap -R2002/2027/-4.3/3.5 -BWSne -Bxa2f1 -Bya1f0.5g1
            fi
            gmt plot "$f" -i0,6 -gx0.3 -W0.8p,gray50,-
            gmt plot "$f" -i0,5 -gx0.3 -W1p,royalblue
            gmt plot "$f" -i0,3 -gx0.3 -W1.2p,black
            gmt plot "$f" -i0,4 -gx0.3 -W1p,red
            # r без сезону і тренду для трьох варіантів — з таблиці підсумків
            read -r rb rc rn < <(LC_ALL=C awk -v g="${reg}" '$1==g {printf "%.2f %.2f %.2f\n", $6, $10, $18}' \
                "${IN}/wells_cci_summary.txt" | tr . ,)
            echo "2003.9 3.0 $(u "${names[$p]}: r без сезону і тренду: модельна SM ${rb}, CCI ${rc}, без SM 0-1 м ${rn}")" \
                | gmt text -F+f8p,Helvetica+jML -Gwhite
            [ $p = 0 ] && gmt legend "${TMP}/leg.txt" -DjBL+o0.15c+w15c -F+gwhite+p0.25p
        done
    gmt subplot end
gmt end
