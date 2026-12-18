#!/usr/bin/env bash
# Ряди водойм DAHITI (Database for Hydrological Time Series of Inland Waters, DGFI-TUM; Schwatke et al., 2015)
# через API v2 (https://dahiti.dgfi.tum.de/en/api/doc/v2/). Доступ безкоштовний після реєстрації; ключ API
# зберігається лише в ~/.netrc (machine dahiti.dgfi.tum.de, поле password) і ніде не друкується.
#
# Використання (з кореня репозиторію):
#   scripts/download/dahiti.sh list                 # перелік цілей у рамці → data/raw/dahiti/targets.json
#   scripts/download/dahiti.sh download ID [ID …]   # усі доступні продукти цілей → data/raw/dahiti/<ID>/
# Продукти: water_level (альтиметрія), surface_area, volume_variation, hypsometry — лише ті, що позначені
# в data_access як доступні. Наявні файли не перезаписуються; кожен файл перевіряється як JSON.
set -euo pipefail

DIR="data/raw/dahiti"
mkdir -p "${DIR}"
# Рамка пошуку: Україна з басейнами (44–53° пн. ш., 22–41° сх. д.).
exec python3 -I - "${DIR}" "$@" <<'EOF'
import json, netrc, os, sys, time, urllib.error, urllib.request

out, cmd, ids = sys.argv[1], sys.argv[2], sys.argv[3:]
BASE = "https://dahiti.dgfi.tum.de/api/v2/"
BOX = {"min_lon": 22, "max_lon": 41, "min_lat": 44, "max_lat": 53}
auth = netrc.netrc().authenticators("dahiti.dgfi.tum.de")
if not auth or not auth[2]:
    sys.exit("Немає ключа DAHITI у ~/.netrc (machine dahiti.dgfi.tum.de … password <ключ>)")
KEY = auth[2]


def call(endpoint, **args):
    """POST з JSON-тілом; повертає розібраний JSON (помилка, якщо відповідь не JSON або code ≠ 200)."""
    body = json.dumps(dict(args, api_key=KEY)).encode()
    req = urllib.request.Request(BASE + endpoint + "/", data=body, headers={"Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=300) as r:
            text = r.read().decode("utf-8")
    except urllib.error.HTTPError as e:
        raise SystemExit(f"{endpoint}: HTTP {e.code}: {e.read().decode('utf-8', 'replace')[:500]}")
    js = json.loads(text)
    if isinstance(js, dict) and js.get("code") not in (None, 200):
        raise RuntimeError(f"{endpoint}: {js.get('code')} {js.get('message')}")
    return js


def save(path, js):
    tmp = path + ".part"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(js, f, ensure_ascii=False, indent=1)
    os.replace(tmp, path)


if cmd == "list":
    path = os.path.join(out, "targets.json")
    js = call("list-targets", **BOX)
    save(path, js)
    rows = js.get("data", [])
    print(f"цілей у рамці: {len(rows)} → {path}")
    for t in sorted(rows, key=lambda t: (str(t.get("type")), str(t.get("target_name")))):
        acc = t.get("data_access") or {}
        have = ",".join(k for k, v in acc.items() if v)
        print(f"{t.get('dahiti_id'):>6} {str(t.get('type')):<10} {str(t.get('country')):<4} "
              f"{float(t.get('latitude', 0)):7.3f} {float(t.get('longitude', 0)):7.3f}  {t.get('target_name')}  [{have}]")
elif cmd == "download":
    products = {"water_level_altimetry": ("download-water-level", {"format": "json"}),
                "surface_area": ("download-surface-area", {}),
                "volume_variation": ("download-volume-variation", {}),
                "hypsometry": ("download-hypsometry", {})}
    targets = {str(t["dahiti_id"]): t for t in json.load(open(os.path.join(out, "targets.json")))["data"]}
    for i in ids:
        t = targets[i]
        d = os.path.join(out, i)
        os.makedirs(d, exist_ok=True)
        for prod, (endpoint, extra) in products.items():
            if not (t.get("data_access") or {}).get(prod):
                continue
            path = os.path.join(d, prod + ".json")
            if os.path.exists(path):
                print(f"{i} {prod}: вже є")
                continue
            save(path, call(endpoint, dahiti_id=int(i), **extra))
            print(f"{i} {t.get('target_name')}: {prod}")
            time.sleep(1)
        info = os.path.join(d, "SOURCE.txt")
        if not os.path.exists(info):
            with open(info, "w", encoding="utf-8") as f:
                f.write(f"DAHITI {i} {t.get('target_name')} ({t.get('type')}), API v2 {BASE}\n"
                        f"завантажено {time.strftime('%Y-%m-%d')}\n")
else:
    sys.exit("Команда: list | download ID …")
EOF
