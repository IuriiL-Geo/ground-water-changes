#!/usr/bin/env bash
# Маски регіонів модуля hydro на сітці 0,5°: частка клітинки в Україні (кольором) і межі басейнів
# (ізолінії частки 0,5). Вхід — data/processed/hydro/masks/*.nc (HydroIT), вихід — PNG.
# Використання (з кореня репозиторію): scripts/gmt/hydro_masks.sh [вихідний_файл_без_розширення]
set -euo pipefail
IN="data/processed/hydro/masks"
OUT="${1:-data/processed/hydro/fig_masks}"
u() { echo "$1" | iconv -f UTF-8 -t ISO-8859-5; }
TMP=$(mktemp -d)
trap 'rm -rf "${TMP}"' EXIT

gmt begin "${OUT}" png E300
    gmt set PS_CHAR_ENCODING ISO-8859-5 MAP_DEGREE_SYMBOL none FONT_ANNOT_PRIMARY 8p,Helvetica \
        FONT_LABEL 9p,Helvetica MAP_FRAME_TYPE plain COLOR_NAN white
    # Частка 0 (і похибки округлення трохи нижче 0) — колір фону B = white; будь-яка ненульова частка — сіра.
    gmt makecpt -Cgray -T0/1/0.1 -I -H | sed '1s/^0\t/1e-6\t/' > "${TMP}/m.cpt"
    gmt basemap -R17/41.5/43.5/57.5 -JL29/50/45/55/16c -Baf -BWSne
    gmt grdimage "${IN}/ukraine.nc" -C"${TMP}/m.cpt" -Q -nn  # -nn: без бікубічного «дзвону» на межах клітинок
    gmt coast -W0.3p,gray40 -N1/0.4p,gray50 -Di
    i=0
    for b in dnipro pivdennyi_buh dnister siverskyi_donets zakhidnyi_buh tysa; do
        col=$(echo "blue red darkgreen purple orange brown" | cut -d' ' -f$((i + 1)))
        gmt grdcontour "${IN}/${b}.nc" -C+0.5 -W1.2p,${col}
        i=$((i + 1))
    done
    printf '%s\n' "S 0.25c - 0.5c - 1.2p,blue 0.5c $(u 'Дніпро')" "S 0.25c - 0.5c - 1.2p,red 0.5c $(u 'Південний Буг')" \
        "S 0.25c - 0.5c - 1.2p,darkgreen 0.5c $(u 'Дністер')" "S 0.25c - 0.5c - 1.2p,purple 0.5c $(u 'Сіверський Донець')" \
        "S 0.25c - 0.5c - 1.2p,orange 0.5c $(u 'Західний Буг')" "S 0.25c - 0.5c - 1.2p,brown 0.5c $(u 'Тиса')" \
        | gmt legend -DjTR+o0.2c+w4.2c -F+gwhite+p0.5p
    gmt colorbar -C"${TMP}/m.cpt" -DJBC+w8c/0.3c+h -Bxa0.2+l"$(u 'частка клітинки в межах України')"
gmt end
