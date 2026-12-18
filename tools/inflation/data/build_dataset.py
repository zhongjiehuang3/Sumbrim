#!/usr/bin/env python3
"""Rebuild the monthly dataset offline and audit the original Trading Economics capture."""

import csv
import datetime as dt
import hashlib
import json
import re
from decimal import Decimal, ROUND_HALF_UP
from pathlib import Path

ROOT = Path(__file__).resolve().parent
CATALOG = json.loads((ROOT / "sources.json").read_text(encoding="utf-8"))
MONTHS = "Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split()
SOURCES = CATALOG["series"]
FIELDS = ["currency", "date", "rate", "source", "source_url", "frequency", "measure", "accessed_at"]


def month_index(date):
    return int(date[:4]) * 12 + int(date[5:7]) - 1


def month_date(index):
    return f"{index // 12:04d}-{index % 12 + 1:02d}-15"


def parse_tooltip(value):
    found = re.fullmatch(r"([A-Z][a-z]{2}) ([0-9]{4})\s+(-?[0-9]+(?:\.[0-9]+)?)%", value.strip())
    if found is None or found[1] not in MONTHS:
        raise ValueError(f"Malformed displayed tooltip: {value!r}")
    date = f"{found[2]}-{MONTHS.index(found[1]) + 1:02d}-15"
    dt.date.fromisoformat(date)
    rate = Decimal(found[3])
    if not rate.is_finite() or rate <= -100 or rate >= 100:
        raise ValueError(f"Unexpected inflation rate: {rate}")
    return date, format(rate, ".2f")


def validate_recent(code, captured, monthly):
    """Compare independently captured 1Y labels to precise 10Y tooltips."""
    if captured.get("points"):
        axes = captured["axis"]
        year_positions = [i for i, item in enumerate(axes) if re.fullmatch(r"[0-9]{4}", item["label"])]
        assert len(year_positions) == 1, (code, "ambiguous year axis")
        anchor = year_positions[0]
        year = int(axes[anchor]["label"])
        seen = set()
        for point in captured["points"]:
            nearest = min(range(len(axes)), key=lambda i: abs(axes[i]["x"] - point["x"]))
            assert abs(axes[nearest]["x"] - point["x"]) < 2, (code, "ambiguous point alignment")
            assert nearest not in seen, (code, "two data points at the same month")
            seen.add(nearest)
            date = month_date(year * 12 + nearest - anchor)
            assert Decimal(monthly[date]) == Decimal(point["value"]), (code, date, "1Y/10Y mismatch")
    if captured.get("tooltipRecords"):
        for tooltip in captured["tooltipRecords"]:
            date, rate = parse_tooltip(tooltip)
            assert monthly[date] == rate, (code, date, "1Y/10Y tooltip mismatch")


def write_csv(name, rows, fields=FIELDS):
    with (ROOT / name).open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=fields, lineterminator="\n")
        writer.writeheader()
        writer.writerows(rows)


def read_observations(path):
    observations = {}
    with path.open(encoding="utf-8", newline="") as handle:
        for row in csv.DictReader(handle):
            currency, date = row["currency"], row["month"] + "-15"
            if dt.date.fromisoformat(date).isoformat() != date or date > CATALOG["asOf"]:
                raise ValueError(f"Invalid calendar month {date}")
            key = (currency, row["series"])
            values = observations.setdefault(key, {})
            value = Decimal(row["observation"])
            if date in values or not value.is_finite():
                raise ValueError(f"Duplicate or invalid observation for {key} {date}")
            values[date] = value
    return observations


def rates(part, values):
    if part["method"] == "index":
        if any(x <= 0 for x in values.values()):
            raise ValueError("Index levels must be positive")
        # Use the same calendar month, never the twelfth earlier row across a gap.
        rates_by_date = {}
        for date, current in values.items():
            previous = values.get(month_date(month_index(date) - 12))
            if previous is not None:
                rates_by_date[date] = ((current - previous) * 100 / previous).quantize(
                    Decimal("0.1"), rounding=ROUND_HALF_UP
                )
    elif part["method"] == "yoy":
        rates_by_date = values
    else:
        raise ValueError("Unknown series method")
    if min(rates_by_date)[:7] != part["start"] or max(rates_by_date)[:7] != part["end"]:
        raise ValueError(f"Unexpected date range for {part['id']}")
    for date, rate in sorted(rates_by_date.items()):
        if rate <= -100 or rate > Decimal("999.99") or rate != rate.quantize(Decimal("0.01")):
            raise ValueError(f"Invalid year-on-year rate at {date}")
        yield date, format(rate if rate else Decimal(0), ".2f")


def main():
    raw_path = ROOT / "raw" / "observations.csv"
    observations = read_observations(raw_path)
    evidence = json.loads((ROOT / "raw" / "visible-chart-evidence.json").read_text(encoding="utf-8"))
    if set(evidence) != set(SOURCES):
        raise ValueError("Historical capture and catalog currencies differ")
    all_rows, changes, coverage, corrections = [], [], [], []
    for currency, parts in SOURCES.items():
        rows, compact, previous = [], [], None
        for part in parts:
            values = observations.pop((currency, part["id"]))
            for date, rate in rates(part, values):
                if previous and date <= previous["date"]:
                    raise ValueError(f"Overlapping releases for {currency} {date}")
                row = dict(
                    zip(
                        FIELDS,
                        (
                            currency,
                            date,
                            rate,
                            part["source"],
                            part["url"],
                            "monthly",
                            part["measure"],
                            CATALOG["asOf"],
                        ),
                    )
                )
                rows.append(row)
                if (
                    previous
                    and previous["rate"] == rate
                    and month_index(date) == month_index(previous["date"]) + 1
                ):
                    compact[-1]["observed_through"] = date
                else:
                    compact.append({**row, "observed_through": date})
                previous = row

        monthly = {row["date"]: row["rate"] for row in rows}
        first, last = rows[0]["date"], rows[-1]["date"]
        missing = [
            month_date(i)
            for i in range(month_index(first), month_index(last) + 1)
            if month_date(i) not in monthly
        ]
        if missing != [k + "-15" for k in CATALOG["gaps"].get(currency, [])]:
            raise ValueError(f"Undocumented gap for {currency}: {missing}")

        capture = evidence[currency]
        archive = dict(parse_tooltip(item) for item in capture["history"])
        validate_recent(currency, capture, archive)
        for date, old in sorted(archive.items()):
            if monthly[date] != old:
                corrections.append(dict(currency=currency, date=date, previous=old, revised=monthly[date]))
        all_rows.extend(rows)
        changes.extend(compact)
        coverage.append(
            dict(
                currency=currency,
                reference_month_start=first,
                reference_month_end=last,
                raw_observations=len(rows),
                change_points=len(compact),
                missing_reference_months=missing,
            )
        )

    if observations:
        raise ValueError(f"Unrecognized series {list(observations)}")
    write_csv("inflation_monthly_raw.csv", all_rows)
    write_csv("inflation_change_points.csv", changes, FIELDS + ["observed_through"])
    result = dict(
        accessed_at=CATALOG["asOf"],
        raw_evidence_sha256=hashlib.sha256(raw_path.read_bytes()).hexdigest(),
        total_raw_observations=len(all_rows),
        total_change_points=len(changes),
        currencies=coverage,
        revisions_from_chart=corrections,
    )
    (ROOT / "coverage.json").write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    print(f"{len(all_rows)} observations, {len(changes)} intervals, {len(corrections)} revisions")


if __name__ == "__main__":
    main()
