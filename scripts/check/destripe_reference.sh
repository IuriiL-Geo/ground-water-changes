#!/usr/bin/env bash
# Еталон для DestripingFilterTest: gravity-toolkit (MIT) destripe_harmonics на зафіксованому коміті.
# Пише src/test/resources/filter/destripe_{in,out}.txt. Потрібні python3 і numpy.
# Використання (з кореня репозиторію): scripts/check/destripe_reference.sh
set -euo pipefail
COMMIT="4eb733df515ac5131049bccb046ad364d8498149"
TMP="$(mktemp -d)"
trap 'rm -rf "${TMP}"' EXIT
curl -sSfL --max-time 60 -o "${TMP}/destripe_harmonics.py" \
    "https://raw.githubusercontent.com/polargeodesy/gravity-toolkit/${COMMIT}/gravity_toolkit/destripe_harmonics.py"
python3 -I scripts/check/python/destripe_reference.py "${TMP}/destripe_harmonics.py" src/test/resources/filter
wc -l src/test/resources/filter/destripe_in.txt src/test/resources/filter/destripe_out.txt
