#!/usr/bin/env bash
# Віднімання запасів водосховищ від GWSA (DDK3): a) SWS над Україною шляхом GRACE і пряма;
# b) GWSA України без SWS (етап 1) і з відніманням SWS шляхом GRACE (середнє ± розкид ансамблю);
# c) те саме для басейну Південного Бугу, куди після фільтра потрапляє маса Каховського водосховища.
# Вхід — data/processed/hydro/gwsa_sws_{ukraine,pivdennyi_buh}.txt (SurfaceWaterIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/hydro_gwsa_sws.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro"
OUT="${1:-data/processed/hydro/fig_gwsa_sws}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT
{
    echo "S 0.3c - 0.5c - 1.2p,royalblue 0.7c $(u 'SWS шляхом GRACE (DDK3, n до 60)')"
    echo "S 0.3c - 0.5c - 1p,gray30,- 0.7c $(u 'SWS пряма (об`єм / площа України)' | sed 's/`/'"'"'/')"
} > "${TMP}/leg_a.txt"
{
    echo "S 0.3c - 0.5c - 1p,darkorange 0.7c $(u 'GWSA без SWS (етап 1)')"
    echo "S 0.3c - 0.5c - 1.2p,black 0.7c $(u 'GWSA з відніманням SWS')"
    echo "S 0.3c r 0.5c lightgray 0.25p,gray50 0.7c $(u 'розкид ансамблю')"
} > "${TMP}/leg.txt"

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 FONT_ANNOT_PRIMARY 8p,Helvetica FONT_LABEL 9p,Helvetica \
        MAP_FRAME_TYPE plain FONT_TAG 9p,Helvetica-Bold
    gmt subplot begin 3x1 -Fs16c/4.5c -M0.3c/0.5c -A"a)"+o0.1c/0.1c -Sr+l"$(u 'мм в. е.')"
        gmt subplot set 0
        gmt basemap -R2002/2027/-45/15 -BWSne -Bxa2f1 -Bya10f5g10
        gmt plot "${IN}/gwsa_sws_ukraine.txt" -i0,2 -gx0.3 -W1p,gray30,-
        gmt plot "${IN}/gwsa_sws_ukraine.txt" -i0,1 -gx0.3 -W1.2p,royalblue
        gmt legend "${TMP}/leg_a.txt" -DjBL+o0.2c+w7.5c -F+gwhite+p0.25p
        echo "2016.5 10 $(u 'Україна')" | gmt text -F+f9p,Helvetica+jMC
        for p in 1 2; do
            reg=$([ $p = 1 ] && echo ukraine || echo pivdennyi_buh)
            name=$([ $p = 1 ] && echo 'Україна' || echo 'басейн Південного Бугу')
            gmt subplot set $p
            if [ $p = 1 ]; then
                gmt basemap -R2002/2027/-400/200 -BWSne -Bxa2f1 -Bya100f20g100
            else
                gmt basemap -R2002/2027/-400/200 -BWSne -Bxa2f1+l"$(u 'рік')" -Bya100f20g100
            fi
            gmt plot "${IN}/gwsa_sws_${reg}.txt" -i0,4,5 -gx0.3 -L+d -Glightgray -W0.25p,gray50
            gmt plot "${IN}/gwsa_sws_${reg}.txt" -i0,3 -gx0.3 -W1p,darkorange
            gmt plot "${IN}/gwsa_sws_${reg}.txt" -i0,4 -gx0.3 -W1.2p,black
            echo "2016.5 150 $(u "${name}")" | gmt text -F+f9p,Helvetica+jMC
            [ $p = 1 ] && gmt legend "${TMP}/leg.txt" -DjBL+o0.2c+w5c -F+gwhite+p0.25p
        done
    gmt subplot end
gmt end
