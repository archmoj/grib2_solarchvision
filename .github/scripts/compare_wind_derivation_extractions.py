#!/usr/bin/env python3
"""Single comparison point for the wind-derivation cross-check's sources.

Sibling of compare_cross_decoder_extractions.py - same split-then-compare
shape (extraction scripts write CSVs and assert nothing; this script is
the only place anything gets checked against anything), kept as a
separate file because the two checks compare different things against
different ground truth with a different natural schema - see
Grib2WindDerivationCrossCheckTest.java's own doc comment for the full
reasoning.

Reads two CSVs (Grib2WindDerivationCrossCheckTest.java's "project"/
"netcdfjava" extraction, cross_decoder_wind_agreement.py's "eccodes"/
"gdal"/"wgrib2"/"grib2class" extraction) plus
test/grib2_wind_derivation_expected.json (ground truth WIND/WDIR per
station + tolerances) and checks, per (station, source):

  - u and v, each source's own raw decode, against every OTHER source's
    own raw decode of the same stored value (not against a ground-truth
    literal - there is no independently-published "correct" U/V to check
    against, only whether every decoder read the same bytes the same
    way) - see expected JSON's own "u_v_tolerance_ms" comment.
  - speed and direction (both already rotated/derived - see
    Grib2WindDerivationCrossCheckTest.java's and
    cross_decoder_wind_agreement.py's own doc comments for why every
    source shares one derivation formula), against the station's
    native_speed_ms/native_direction_deg ground-truth literal.

Prints a human-readable table (build_table()) alongside the pass/fail
result, same spirit as compare_cross_decoder_extractions.py's own.

Usage:
  compare_wind_derivation_extractions.py <java_csv> <python_csv> <expected_json>
"""

import csv
import json
import statistics
import sys
from collections import defaultdict
from pathlib import Path

SOURCE_ORDER = ["project", "netcdfjava", "eccodes", "gdal", "wgrib2", "grib2class"]


def load_extraction_csv(path):
    """-> {(station, source): {metric: value}}"""
    rows = defaultdict(dict)
    with open(path, newline="") as f:
        for row in csv.DictReader(f):
            key = (row["point"], row["source"])
            rows[key][row["metric"]] = float(row["value"])
    return rows


def circular_diff(a, b):
    d = abs(a - b) % 360
    return 360 - d if d > 180 else d


def compare(extraction, expected):
    failures = []
    stations = expected["stations"]
    speed_tol = expected["speed_tolerance_ms"]
    dir_tol = expected["direction_tolerance_deg"]
    uv_tol = expected["u_v_tolerance_ms"]

    # First pass: every source's raw (u, v) against the MEDIAN of all
    # sources that reported this station - a real decode disagreement in
    # any one source shows up against the group, without needing a single
    # "reference" tool singled out (same reasoning
    # compare_cross_decoder_extractions.py's own cross-tool tolerance
    # applies, just without a ground-truth literal to anchor to here).
    # Median rather than mean deliberately: with one bad source among six,
    # a mean gets dragged toward the bad value enough to also flag every
    # good source against it (confirmed by deliberately breaking one
    # source's u while building this check) - median isn't moved by a
    # single outlier, so only the actual disagreeing source(s) get named.
    for station in stations:
        reporters = {src: extraction[(station, src)] for src in SOURCE_ORDER if (station, src) in extraction}
        if len(reporters) < 2:
            continue
        median_u = statistics.median(r["u"] for r in reporters.values() if "u" in r)
        median_v = statistics.median(r["v"] for r in reporters.values() if "v" in r)
        for src, r in reporters.items():
            if "u" in r and abs(r["u"] - median_u) > uv_tol:
                failures.append(
                    f"{station}/{src}/u: got {r['u']:.6f}, group median {median_u:.6f} "
                    f"(tolerance {uv_tol:.6f}, off by {abs(r['u'] - median_u):.6f})"
                )
            if "v" in r and abs(r["v"] - median_v) > uv_tol:
                failures.append(
                    f"{station}/{src}/v: got {r['v']:.6f}, group median {median_v:.6f} "
                    f"(tolerance {uv_tol:.6f}, off by {abs(r['v'] - median_v):.6f})"
                )

    # Second pass: every source's derived speed/direction against the
    # station's native WIND/WDIR ground truth.
    for station, cfg in stations.items():
        native_speed = cfg["native_speed_ms"]
        native_dir = cfg["native_direction_deg"]
        for src in SOURCE_ORDER:
            reported = extraction.get((station, src))
            if reported is None:
                continue
            if "speed" in reported and abs(reported["speed"] - native_speed) > speed_tol:
                failures.append(
                    f"{station}/{src}/speed: got {reported['speed']:.4f}, native WIND {native_speed:.4f} "
                    f"(tolerance {speed_tol:.4f}, off by {abs(reported['speed'] - native_speed):.4f})"
                )
            if "direction" in reported:
                diff = circular_diff(reported["direction"], native_dir)
                if diff > dir_tol:
                    failures.append(
                        f"{station}/{src}/direction: got {reported['direction']:.3f}, native WDIR {native_dir:.3f} "
                        f"(tolerance {dir_tol:.3f}, off by {diff:.3f})"
                    )

    return failures


def build_table(extraction, expected):
    stations = expected["stations"]
    header = f"{'station':<16} {'source':<12} {'u (m/s)':>10} {'v (m/s)':>10} {'speed':>8} {'dir':>8}  ok?"
    lines = [header, "-" * len(header)]

    for station, cfg in stations.items():
        native_speed = cfg["native_speed_ms"]
        native_dir = cfg["native_direction_deg"]
        lines.append(f"{station:<16} {'(native WIND/WDIR)':<12} {'-':>10} {'-':>10} {native_speed:8.4f} {native_dir:8.3f}")
        for src in SOURCE_ORDER:
            reported = extraction.get((station, src))
            if reported is None:
                continue
            u = reported.get("u")
            v = reported.get("v")
            speed = reported.get("speed")
            direction = reported.get("direction")
            ok = True
            if speed is not None:
                ok = ok and abs(speed - native_speed) <= expected["speed_tolerance_ms"]
            if direction is not None:
                ok = ok and circular_diff(direction, native_dir) <= expected["direction_tolerance_deg"]
            u_s = f"{u:10.6f}" if u is not None else f"{'-':>10}"
            v_s = f"{v:10.6f}" if v is not None else f"{'-':>10}"
            speed_s = f"{speed:8.4f}" if speed is not None else f"{'-':>8}"
            dir_s = f"{direction:8.3f}" if direction is not None else f"{'-':>8}"
            lines.append(f"{station:<16} {src:<12} {u_s} {v_s} {speed_s} {dir_s}  {'ok' if ok else 'FAIL'}")
        lines.append("")

    return lines


def main():
    if len(sys.argv) != 4:
        print(
            "Usage: compare_wind_derivation_extractions.py <java_csv> <python_csv> <expected_json>",
            file=sys.stderr,
        )
        return 2

    java_csv, python_csv, expected_json = (Path(p) for p in sys.argv[1:])
    extraction = {}
    for csv_path in (java_csv, python_csv):
        if not csv_path.is_file():
            print(f"missing extraction file: {csv_path}", file=sys.stderr)
            return 2
        extraction.update(load_extraction_csv(csv_path))

    with open(expected_json) as f:
        expected = json.load(f)

    failures = compare(extraction, expected)

    for line in build_table(extraction, expected):
        print(line)

    if failures:
        print("\nWIND-DERIVATION DISAGREEMENT:", file=sys.stderr)
        for f in failures:
            print(f"  - {f}", file=sys.stderr)
        print(
            "\nIf a test/grib2_samples/HRDPS-wind-verify-*.grib2 fixture was recently "
            "refreshed, this may just mean test/grib2_wind_derivation_expected.json's "
            "own native_speed_ms/native_direction_deg literals need regenerating - same "
            "as test/grib2_cross_decoder_expected.json's own literals do on a scalar-"
            "field fixture refresh.",
            file=sys.stderr,
        )
        return 1

    print("\nAll sources' derived wind speed/direction agree with native WIND/WDIR within tolerance, at every station.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
