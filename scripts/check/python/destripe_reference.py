"""Еталон декореляції смуг для DestripingFilterTest: функція destripe_harmonics з gravity-toolkit
(Swenson & Wahr, 2006; LMAX = 60, ROUND = True, NARROW = False — типові значення пакета).

Аргументи: шлях до destripe_harmonics.py, вихідний каталог. Пише destripe_in.txt і destripe_out.txt
у форматі «n m C S» (повна точність). Вхід — псевдовипадкові коефіцієнти зі смугами: до шуму додано
складник, що чергується за парністю n (типовий вигляд смугастих похибок GRACE)."""
import importlib.util
import os
import sys

import numpy as np

src, out = sys.argv[1:3]
spec = importlib.util.spec_from_file_location("destripe_harmonics", src)
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)

LMAX = 60
rng = np.random.default_rng(20261218)
clm = np.zeros((LMAX + 1, LMAX + 1))
slm = np.zeros((LMAX + 1, LMAX + 1))
for n in range(LMAX + 1):
    for m in range(n + 1):
        stripe = (1 if n % 2 == 0 else -1) * 1e-10 * np.exp(-m / 20)
        clm[n, m] = rng.normal(0, 3e-11) + stripe + 2e-11 * np.sin(n / 7.0)
        slm[n, m] = 0 if m == 0 else rng.normal(0, 3e-11) - stripe
res = mod.destripe_harmonics(clm, slm, LMAX=LMAX)


def write(name, c, s):
    with open(os.path.join(out, name), "w") as f:
        f.write("# n m C S; gravity-toolkit 4eb733df destripe_harmonics(LMAX=60), seed 20261218\n")
        for n in range(LMAX + 1):
            for m in range(n + 1):
                f.write(f"{n} {m} {c[n, m]!r} {s[n, m]!r}\n")


write("destripe_in.txt", clm, slm)
write("destripe_out.txt", res["clm"], res["slm"])
