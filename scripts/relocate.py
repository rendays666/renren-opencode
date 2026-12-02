#!/usr/bin/env python3
"""Relokasi bootstrap Termux ke prefix lain (harus sama panjang)."""
import sys
import zipfile

src, dst, old, new = sys.argv[1:5]
ob, nb = old.encode(), new.encode()
if len(ob) != len(nb):
    raise SystemExit("prefix harus sama panjang: %d != %d" % (len(ob), len(nb)))

changed = 0
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        if ob in data:
            data = data.replace(ob, nb)
            changed += 1
        zout.writestr(item, data)
print("relocated %d files: %s -> %s" % (changed, old, new))
