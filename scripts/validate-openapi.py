#!/usr/bin/env python3
"""Валидация контракта: docs/api/openapi.yaml должен парситься как YAML.

Контракт — источник правды (docs/system-design.md), поэтому битый YAML ломает
swagger/redoc и любую генерацию по контракту (issue #129). Проверка запускается
в CI на каждом PR, включая правки только в docs/**, и пригодна для локального
прогона:

    python3 scripts/validate-openapi.py [путь]

Выход 0 — файл валиден; 1 — ошибка (с номером строки).
"""
from __future__ import annotations

import sys
from pathlib import Path

import yaml

DEFAULT_PATH = Path("docs/api/openapi.yaml")


def main(argv: list[str]) -> int:
    path = Path(argv[1]) if len(argv) > 1 else DEFAULT_PATH

    try:
        text = path.read_text(encoding="utf-8")
    except OSError as exc:
        print(f"FAIL: не читается {path}: {exc}", file=sys.stderr)
        return 1

    try:
        doc = yaml.safe_load(text)
    except yaml.YAMLError as exc:
        print(f"FAIL: {path} не парсится как YAML\n{exc}", file=sys.stderr)
        return 1

    if not isinstance(doc, dict):
        print(f"FAIL: {path} — корень документа не объект", file=sys.stderr)
        return 1
    for key in ("openapi", "paths"):
        if key not in doc:
            print(f"FAIL: {path} — нет обязательного ключа «{key}»", file=sys.stderr)
            return 1

    schemas = doc.get("components", {}).get("schemas", {})
    print(f"OK: {path} — {len(doc['paths'])} paths, {len(schemas)} schemas")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))