#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Independently parse synthetic Kotlin exporter fixtures. No real health data."""
import csv
import json
from datetime import datetime
from pathlib import Path
import sys

root = Path(sys.argv[1])
with (root / "fixture.csv").open(encoding="utf-8", newline="") as handle:
    csv_rows = list(csv.DictReader(handle))
with (root / "fixture.json").open(encoding="utf-8") as handle:
    doc = json.load(handle)
assert doc["schema_version"] == 4 and doc["kind"] == "daily_summaries"
assert doc["device_model_code"] == "AMAZFITACTIVE2ROUND"
assert doc["time_zone"] == "Europe/Berlin"
assert doc["first_local_date"] == "2026-03-29" and doc["last_local_date"] == "2026-03-30"
assert len(csv_rows) == len(doc["rows"]) == 28
assert len({(r["local_date"], r["metric"]) for r in csv_rows}) == 28
assert all(len(row) == 13 and None not in row for row in csv_rows)
for left, right in zip(csv_rows, doc["rows"]):
    for key in ("schema_version", "exported_at_utc", "device_model_code", "time_zone"):
        assert left[key] == str(doc[key]), key
    for key, value in right.items():
        if key == "value":
            assert left[key] == "" if value is None else float(left[key]) == value
        elif key == "source" and value == "=synthetic_formula":
            assert left[key] == "'=synthetic_formula"  # formula protection is documented
        else:
            assert left[key] == ("" if value is None else value), key
    span = datetime.fromisoformat(right["day_end_utc_exclusive"]) - datetime.fromisoformat(right["day_start_utc"])
    assert span.total_seconds() == (23 if right["local_date"] == "2026-03-29" else 24) * 3600
    assert (right["value"] is None) == (right["availability"] != "AVAILABLE")
    assert set(right) == {"local_date", "day_start_utc", "day_end_utc_exclusive", "metric", "value", "unit", "availability", "recorded_at_utc", "source"}
rows = {r["metric"]: r for r in doc["rows"] if r["local_date"] == "2026-03-29"}
assert rows["STEPS"]["value"] == 0.0
assert rows["STRESS"]["value"] == 42.0 and rows["STRESS"]["unit"] == "/100"
assert rows["SLEEP"]["value"] == 420.0 and "Sum of non-overlapping" in rows["SLEEP"]["source"]
assert rows["HRV"]["availability"] == "ERROR"
assert rows["OXYGEN"]["availability"] == "UNSUPPORTED"
assert rows["HEART"]["source"] == 'Recorded, "quoted"\nline · 😀'
assert rows["TEMPERATURE"]["value"] == -0.5
assert rows["WRIST_TEMPERATURE"]["value"] == 32.5 and rows["WRIST_TEMPERATURE"]["unit"] == "°C"
assert rows["SLEEP_SCORE"]["value"] == 85 and rows["SLEEP_SCORE"]["unit"] == "/100"
assert rows["PAI"]["value"] == 0 and rows["PAI"]["unit"] == ""
assert rows["INTENSITY"]["value"] == 30 and rows["INTENSITY"]["unit"] == "min"
assert rows["VO2"]["value"] == 42.5 and rows["VO2"]["unit"] == "ml/kg/min"
assert not any("199.0" in (root / name).read_text() for name in ("fixture.csv", "fixture.json"))
print("PASS: Python independently parsed both UTF-8 formats; equivalent fields, DST boundaries, missing/zero, CSV formula guard and Unicode round-trip")
