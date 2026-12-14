#!/usr/bin/env python3
"""Single comparison point for every cross-decoder-agreement source.

Split out 2026-12-14 from Grib2CrossDecoderAgreementTest.java (which used
to assert its own two in-process sources - this project's own decode and
netCDF-Java - against hardcoded literals) and cross_decoder_agreement.py
(which used to assert eccodes/GDAL/wgrib2/grib2class against each other,
pivoted on eccodes, never against the Java side's literals at all). Those
were two genuinely separate silos of agreement: either half could pass
while quietly disagreeing with the other, since nothing ever checked them
against each other.

This script closes that gap. It is the ONLY place any of the six sources
below get asserted against anything:

  - project    (this project's own GRIB2CLASS/Grib2Projection decode)
  - netcdfjava (Unidata's netCDF-Java, in-process, via Grib2CrossDecoder
                AgreementTest.java - see that file's own doc comment)
  - eccodes, gdal, wgrib2, grib2class (cross_decoder_agreement.py)

All six now do extraction only - decode the real sample file, write what
they found to a CSV, assert nothing. This script reads both CSVs plus
test/grib2_cross_decoder_expected.json (the single shared ground truth
and tolerance table - see that file's own header) and checks every row
from every source against it directly, rather than checking sources
against each other pairwise. A real decode disagreement in any one source
still fails here exactly as it would have failed inline before; the
difference is that EVERY source, not just the ones that happened to share
a process, gets checked against the same numbers.

Usage:
  compare_cross_decoder_extractions.py <java_csv> <python_csv> <expected_json>
"""

import csv
import json
import sys
from collections import defaultdict
from pathlib import Path

# Sources whose lon/lat/value come from an in-process, float32 pipeline -
# tight tolerances (test/grib2_cross_decoder_expected.json's own
# "position_tolerance"/"value_tolerance", "netcdf_*" overrides for
# netcdfjava specifically).
INPROCESS_SOURCES = {"project", "netcdfjava"}

# Sources invoked as a separate tool/process - four different toolchains,
# not just float32-vs-float64 within one process, so looser
# ("cross_tool_*") tolerances apply (see expected JSON's own header).
CROSS_TOOL_SOURCES = {"eccodes", "gdal", "wgrib2", "grib2class"}

# Only these sources perform their own bilinear interpolation, so only
# these can report a ring0 row at all - see expected JSON's own
# "ring0_value: null" comment for IFS/RDPA.
RING0_SOURCES = {"project", "netcdfjava", "grib2class"}

CORNER_POINTS = ["corner0", "corner1", "corner2", "corner3"]


def load_extraction_csv(path):
    """-> {(domain, source, point): {metric: value}}"""
    rows = defaultdict(dict)
    with open(path, newline="") as f:
        for row in csv.DictReader(f):
            key = (row["domain"], row["source"], row["point"])
            rows[key][row["metric"]] = float(row["value"])
    return rows


def tolerances_for(source, domain_cfg):
    if source in INPROCESS_SOURCES:
        position = domain_cfg["position_tolerance"]
        value = domain_cfg["value_tolerance"]
        if source == "netcdfjava":
            position = domain_cfg.get("netcdf_position_tolerance", position)
            value = domain_cfg.get("netcdf_value_tolerance", value)
        return position, value
    # cross-tool source
    return None, None  # filled in by caller from the top-level table


def check_value(failures, domain, source, point, metric, actual, expected, tolerance):
    if expected is None:
        return
    if abs(actual - expected) > tolerance:
        failures.append(
            f"{domain}/{source}/{point}/{metric}: got {actual:.6f}, expected {expected:.6f} "
            f"(tolerance {tolerance:.6f}, off by {abs(actual - expected):.6f})"
        )


def compare(extraction, expected):
    failures = []
    domains = expected["domains"]
    cross_tool_value_tol = expected["cross_tool_value_tolerance"]
    cross_tool_pos_tol = expected["cross_tool_position_tolerance"]
    cross_tool_value_overrides = expected.get("cross_tool_value_tolerance_overrides", {})
    skip_grib2class = set(expected.get("cross_tool_skip_grib2class", []))

    sources_seen = defaultdict(set)  # domain -> set of sources that reported anything
    for (domain, source, point) in extraction:
        sources_seen[domain].add(source)

    for domain, cfg in domains.items():
        corners = cfg["corners"]
        ring0_expected = cfg.get("ring0_value")

        for source in sorted(sources_seen.get(domain, [])):
            in_process = source in INPROCESS_SOURCES
            if in_process:
                pos_tol, val_tol = tolerances_for(source, cfg)
            else:
                pos_tol = cross_tool_pos_tol
                val_tol = cross_tool_value_overrides.get(domain, cross_tool_value_tol)

            for i, point in enumerate(CORNER_POINTS):
                reported = extraction.get((domain, source, point))
                if reported is None:
                    continue  # this source didn't report this corner (e.g. GDAL has no ring1_count row)
                exp = corners[i]
                if "lon" in reported:
                    check_value(failures, domain, source, point, "lon", reported["lon"], exp["lon"], pos_tol)
                if "lat" in reported:
                    check_value(failures, domain, source, point, "lat", reported["lat"], exp["lat"], pos_tol)
                if "value" in reported:
                    check_value(failures, domain, source, point, "value", reported["value"], exp["value"], val_tol)

            if source in RING0_SOURCES:
                reported_ring0 = extraction.get((domain, source, "ring0"))
                if ring0_expected is None:
                    if reported_ring0 is not None:
                        failures.append(
                            f"{domain}/{source}/ring0: reported a value but expected JSON has "
                            f"ring0_value=null for this domain (see its own doc comment for why)"
                        )
                elif reported_ring0 is not None:
                    check_value(failures, domain, source, "ring0", "value", reported_ring0["value"], ring0_expected, val_tol)

        # grib2class presence check: must be absent entirely for a
        # skipped domain, present for all 4 corners (+ ring0 where
        # expected) otherwise - this is what used to be
        # cross_decoder_agreement.py's own "returned N ring1 points,
        # expected 4" check.
        has_grib2class = "grib2class" in sources_seen.get(domain, set())
        if domain in skip_grib2class:
            if has_grib2class:
                failures.append(f"{domain}: grib2class reported data but this domain is in cross_tool_skip_grib2class")
        elif has_grib2class:
            missing = [p for p in CORNER_POINTS if (domain, "grib2class", p) not in extraction]
            if missing:
                failures.append(f"{domain}: grib2class missing corner(s) {missing} (expected all 4 ring1 points)")
            if ring0_expected is not None and (domain, "grib2class", "ring0") not in extraction:
                failures.append(f"{domain}: grib2class missing ring0 (expected a bilinear estimate)")

    return failures


def main():
    if len(sys.argv) != 4:
        print(
            "Usage: compare_cross_decoder_extractions.py <java_csv> <python_csv> <expected_json>",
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

    sources_by_domain = defaultdict(set)
    for (domain, source, _point) in extraction:
        sources_by_domain[domain].add(source)
    for domain in sorted(expected["domains"]):
        print(f"{domain}: checked against {', '.join(sorted(sources_by_domain.get(domain, [])))}")

    if failures:
        print("\nCROSS-DECODER DISAGREEMENT:", file=sys.stderr)
        for f in failures:
            print(f"  - {f}", file=sys.stderr)
        print(
            "\nIf a test/grib2_samples/*.grib2 fixture was recently refreshed, this "
            "may just mean test/grib2_cross_decoder_expected.json's own literals "
            "need regenerating - same as test/grib2_samples_ground_truth.md "
            "documents for the other real-data tests in this suite.",
            file=sys.stderr,
        )
        return 1

    print("\nAll sources agree within tolerance for every domain (grib2class included, where used).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
