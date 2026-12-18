#!/usr/bin/env bash
# Ряди z-оцінок: GWSA (DDK3, з відніманням SWS_f, середнє 12 членів ансамблю) і середнє свердловин EUGM
# для трьох регіонів: басейн Західного Бугу, Східна Польща (Нарев, Вепш, Сян), коло 250 км навколо Києва.
# Вхід — data/processed/hydro/wells_<регіон>.txt і wells_summary.txt (WellsIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/wells_series.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro"
OUT="${1:-data/processed/hydro/fig_wells_series}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
{
    echo "S 0.3c - 0.5c - 1.2p,black 0.7c $(u 'GWSA за GRACE (DDK3)')"
    echo "S 0.3c - 0.5c - 1p,royalblue 0.7c $(u 'середнє свердловин EUGM')"
} > "${TMP}/leg.txt"
regs=(zakhidnyi_buh east_poland kyiv_250km)
names=('басейн Західного Бугу' 'Східна Польща (Нарев, Вепш, Сян)' 'коло 250 км навколо Києва')

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 8p,Helvetica FONT_LABEL 9p,Helvetica \
        MAP_FRAME_TYPE plain FONT_TAG 9p,Helvetica-Bold
    gmt subplot begin 3x1 -Fs16c/4.5c -M0.3c/0.5c -A"a)"+o0.1c/0.1c -Sr+l"$(u 'z-оцінка')"
        for p in 0 1 2; do
            reg=${regs[$p]}
            gmt subplot set $p
            if [ $p = 2 ]; then
                gmt basemap -R2002/2027/-3.5/3.5 -BWSne -Bxa2f1+l"$(u 'рік')" -Bya1f0.5g1
            else
                gmt basemap -R2002/2027/-3.5/3.5 -BWSne -Bxa2f1 -Bya1f0.5g1
            fi
            gmt plot "${IN}/wells_${reg}.txt" -i0,3 -gx0.3 -W1p,royalblue
            gmt plot "${IN}/wells_${reg}.txt" -i0,2 -gx0.3 -W1.2p,black
            # r з сезонним ходом, без нього і без сезону й тренду (DDK3) — з таблиці підсумків
            read -r n r rds rdt < <(LC_ALL=C awk -v g="${reg}" '$1=="DDK3" && $2==g {printf "%d %.2f %.2f %.2f\n", $3, $6, $9, $22}' \
                "${IN}/wells_summary.txt" | tr . ,)
            echo "2003.3 3.0 $(u "${names[$p]}: свердловин ${n}; r = ${r}, без сезону ${rds}, без сезону і тренду ${rdt}")" \
                | gmt text -F+f8p,Helvetica+jML -Gwhite
            [ $p = 0 ] && gmt legend "${TMP}/leg.txt" -DjBL+o0.2c+w5c -F+gwhite+p0.25p
        done
    gmt subplot end
gmt end
