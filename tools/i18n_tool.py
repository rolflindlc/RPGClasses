"""Helpers to edit tools/i18n without breaking the indexed translations.

The nine non-English locales store one line per key of ``en_<n>.json`` ("<index> <text>"), in the order of that
file. Removing a key from the middle of a part shifts every later index, so it must be removed from the locale files
too and the following lines renumbered. A key whose text changed is moved to a new part instead of edited in place:
its old translations stop applying (the locale falls back to English) until someone translates the new part.

Usage from Python::

    import i18n_tool as t
    t.remove(["ability.rites_and_paths.old.name"])               # gone from en_* and the locales
    t.move(["subclass.rites_and_paths.x.desc"], part=19)         # old translations dropped, key moved to en_19
    t.put({"subclass.rites_and_paths.x.desc": "New text"}, 19)   # add or replace English in en_19

Run as a script to check that every locale file still lines up with its English part.
"""
import glob
import json
import os
from collections import OrderedDict

HERE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "i18n")
LOCALES = ("zh_cn", "ru_ru", "pt_br", "pt_pt", "de_de", "fr_fr", "zh_tw", "ja_jp", "it_it")


def _parts():
    for f in sorted(glob.glob(os.path.join(HERE, "en_*.json"))):
        yield int(os.path.basename(f)[3:-5]), f


def _load(path):
    with open(path, encoding="utf-8") as fh:
        return json.load(fh, object_pairs_hook=OrderedDict)


def _save(path, data):
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(json.dumps(data, ensure_ascii=False, indent=2) + "\n")


def _read_locale(part, locale):
    path = os.path.join(HERE, f"{locale}_{part}.txt")
    if not os.path.exists(path):
        return path, []
    with open(path, encoding="utf-8") as fh:
        lines = [l for l in fh.read().split("\n") if l.strip()]
    return path, [l.partition(" ")[2] for l in lines]


def _write_locale(path, values):
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("".join(f"{i} {v}\n" for i, v in enumerate(values)))


def remove(keys):
    """Remove keys from their English part and drop their translated lines (renumbering the rest)."""
    keys = set(keys)
    for part, path in _parts():
        data = _load(path)
        order = list(data)
        drop = [i for i, k in enumerate(order) if k in keys]
        if not drop:
            continue
        for locale in LOCALES:
            lpath, values = _read_locale(part, locale)
            if not values:
                continue
            values = [v for i, v in enumerate(values) if i not in drop]
            _write_locale(lpath, values)
        for k in list(data):
            if k in keys:
                del data[k]
        _save(path, data)


def move(keys, part):
    """Move keys (with their current English) to ``part``; their old translations are dropped."""
    english = {}
    for _, path in _parts():
        data = _load(path)
        for k in keys:
            if k in data:
                english[k] = data[k]
    remove(keys)
    put(english, part)


def put(entries, part):
    """Add or replace English texts in en_<part>.json (created if missing). Keys in other parts are moved."""
    others = [k for k in entries if any(k in _load(p) for n, p in _parts() if n != part)]
    if others:
        remove(others)
    path = os.path.join(HERE, f"en_{part}.json")
    data = _load(path) if os.path.exists(path) else OrderedDict()
    data.update(entries)
    _save(path, data)


def check():
    ok = True
    for part, path in _parts():
        n = len(_load(path))
        for locale in LOCALES:
            _, values = _read_locale(part, locale)
            if len(values) > n:
                print(f"{locale}_{part}: {len(values)} lines for {n} keys")
                ok = False
    return ok


if __name__ == "__main__":
    print("ok" if check() else "mismatch")
