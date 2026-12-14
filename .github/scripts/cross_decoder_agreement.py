#!/usr/bin/env python3
"""Cross-decoder agreement check for Grib2CrossDecoderAgreementTest.

Used by cross-decoder-agreement.yml to independently re-derive, on every
run, the same ring0/ring1 Toronto Pearson values that
app/src/test/java/grib2_solarchvision/Grib2CrossDecoderAgreementTest.java
hardcodes as literals - using eccodes, GDAL and wgrib2 (three separate
codebases, none of them this project's own) plus grib2class v1.2.0 (this
project's own JS sibling port, kept as a fourth, non-independent
cross-check only - see that Java test's own doc comment for why it's
never treated as sole ground truth for anything).

This script does NOT feed values into the Java test at build time - the
Java test stays dependency-free and runs its own hardcoded literals,
exactly like every other real-domain test in this suite (see
test/grib2_samples_ground_truth.md's own "why hardcode" reasoning). This
script's job is narrower and different: catch *drift* - a future refresh
of test/grib2_samples/HRDPS.grib2 or HRRR.grib2, or a regression in any
of these four tools' own output - that would otherwise go unnoticed until
someone manually re-ran this whole investigation by hand again (as this
project's own test/grib2_projection_toronto_crosscheck.md and
test/grib2_cross_decoder_agreement.md document happening more than once
already). It exits non-zero (failing the CI job) if any of the four
sources disagree beyond the tolerances below, OR if the current real
sample files no longer resolve Toronto Pearson to the same grid corners
the Java test's own literals assume - the clearest sign that the Java
test's hardcoded expected values themselves need regenerating.

Requires (installed by cross-decoder-agreement.yml, not by this script):
  - eccodes          (Python bindings; pip)
  - gdallocationinfo  (GDAL CLI; conda-forge gdal)
  - wgrib2            (CLI; conda-forge wgrib2)
  - node + grib2class@1.2.0 (npm, installed into NODE_PATH or a local
    node_modules/ this script can require() via a small inline driver)
"""

import json
import math
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
SAMPLES_DIR = REPO_ROOT / "test" / "grib2_samples"

TORONTO_LAT = 43.676667
TORONTO_LON = -79.630833

# Each domain's floor(ix)/floor(iy) corner - must match
# Grib2CrossDecoderAgreementTest.java's own asserted ix0/iy0 exactly.
# If a future sample refresh moves these, both this script AND that
# Java test need updating together - this script fails loudly instead
# of silently comparing the wrong 4 points.
DOMAINS = {
    "HRDPS": {"ix0": 1752, "iy0": 364},
    "HRRR": {"ix0": 1377, "iy0": 767},
}

# Value tolerance: 0.05 C is tight enough to catch a real decode/position
# bug, loose enough to absorb ordinary float32 vs. float64 rounding noise
# between a Java float pipeline and Python/C float64 ones (see
# Grib2CrossDecoderAgreementTest.java's own 0.01 C literal-comparison
# tolerance, which compares Java-float-to-Java-float, a narrower
# question than this script's four-completely-different-toolchains one).
VALUE_TOLERANCE_C = 0.05
POSITION_TOLERANCE_DEG = 0.001


def run(cmd):
    result = subprocess.run(cmd, capture_output=True, text=True)
    if result.returncode != 0:
        # Surface the tool's own stderr/stdout directly in the CI log -
        # a bare CalledProcessError hides exactly the detail (e.g. GDAL's
        # own "ERROR 4: ... no driver" or "Unable to open ... (GDAL
        # error)") needed to tell "wrong pin/missing plugin" apart from
        # "real disagreement", which is the whole reason to run this
        # script in CI instead of trusting the hand-run investigation.
        print(f"command failed ({result.returncode}): {' '.join(cmd)}", file=sys.stderr)
        if result.stdout.strip():
            print(f"stdout:\n{result.stdout}", file=sys.stderr)
        if result.stderr.strip():
            print(f"stderr:\n{result.stderr}", file=sys.stderr)
        raise subprocess.CalledProcessError(result.returncode, cmd, result.stdout, result.stderr)
    return result.stdout


def eccodes_corner(domain, ix, iy):
    import eccodes

    with open(SAMPLES_DIR / f"{domain}.grib2", "rb") as f:
        gid = eccodes.codes_grib_new_from_file(f)
        Nx = eccodes.codes_get(gid, "Nx")
        lats = eccodes.codes_get_array(gid, "latitudes")
        lons = eccodes.codes_get_array(gid, "longitudes")
        vals = eccodes.codes_get_values(gid)
        eccodes.codes_release(gid)
    q = iy * Nx + ix
    lon = float(lons[q])
    if lon > 180:
        lon -= 360
    return {"lon": lon, "lat": float(lats[q]), "celsius": float(vals[q]) - 273.15}


def gdal_corner_celsius(domain, lon, lat):
    out = run(["gdallocationinfo", "-valonly", "-wgs84", str(SAMPLES_DIR / f"{domain}.grib2"), str(lon), str(lat)])
    return float(out.strip())


def wgrib2_corner_celsius(domain, lon, lat):
    # wgrib2's own nearest-point lookup at a real corner's own exact
    # coordinate - querying a point AT a real grid vertex makes "nearest"
    # unambiguous (distance zero), avoiding any need to decode wgrib2's
    # own grid-index flags for this check. `-s` (short inventory) keeps
    # the "val=" field easy to parse regardless of wgrib2's default
    # verbosity.
    out = run(["wgrib2", str(SAMPLES_DIR / f"{domain}.grib2"), "-s", "-lon", str(lon), str(lat)])
    # Typical wgrib2 -lon output line ends in "...val=<kelvin>"
    last_field = out.strip().split(":")[-1]
    kelvin = float(last_field.split("=")[-1])
    return kelvin - 273.15


def grib2class_ring0_and_corners(domain, grib2class_dir):
    # Drives grib2class v1.2.0 (installed by the workflow at
    # grib2class_dir, pinned via npm) through a tiny inline Node script,
    # the same way its own test/ringSamples.test.js exercises
    # ringSamples(). km=-1 returns ring0 (bilinear) + ring1 (4 raw
    # corners), matching exactly what a real
    # `stationAndNearbyPoints+=-1,...` export would (see
    # ringSamples.js's own header comment).
    driver = f"""
    var fs = require('fs');
    var path = require('path');
    var grib2class = require('{grib2class_dir}/grib2class.js');
    var ringSamples = require('{grib2class_dir}/ringSamples.js');
    var jpeg2000decoder = require('{grib2class_dir}/jpeg2000decoder.js');

    var g = new grib2class({{ numMembers: 1, log: false, jpeg2000decoder: jpeg2000decoder }});
    g.parse(fs.readFileSync('{SAMPLES_DIR / (domain + ".grib2")}'));
    var result = ringSamples(g, {{ name: 'Toronto', lon: {TORONTO_LON}, lat: {TORONTO_LAT}, km: -1 }});
    console.log(JSON.stringify(result.samples.map(function (s) {{
      return {{ ring: s.distRing, lon: s.lon, lat: s.lat, celsius: s.value - 273.15 }};
    }})));
    """
    out = run(["node", "-e", driver])
    return json.loads(out.strip())


def check_domain(domain, grib2class_dir):
    ix0 = DOMAINS[domain]["ix0"]
    iy0 = DOMAINS[domain]["iy0"]
    corners_ixiy = [(ix0, iy0), (ix0 + 1, iy0), (ix0, iy0 + 1), (ix0 + 1, iy0 + 1)]

    failures = []
    eccodes_corners = []
    for (ix, iy) in corners_ixiy:
        c = eccodes_corner(domain, ix, iy)
        eccodes_corners.append(c)

        gdal_c = gdal_corner_celsius(domain, c["lon"], c["lat"])
        if abs(gdal_c - c["celsius"]) > VALUE_TOLERANCE_C:
            failures.append(f"{domain} ({ix},{iy}): eccodes={c['celsius']:.3f}C GDAL={gdal_c:.3f}C")

        wgrib2_c = wgrib2_corner_celsius(domain, c["lon"], c["lat"])
        if abs(wgrib2_c - c["celsius"]) > VALUE_TOLERANCE_C:
            failures.append(f"{domain} ({ix},{iy}): eccodes={c['celsius']:.3f}C wgrib2={wgrib2_c:.3f}C")

    g2c_samples = grib2class_ring0_and_corners(domain, grib2class_dir)
    # grib2class's own lon comes back in GRIB2's native 0-360 convention
    # (its ringSamples()/getLonLat() never renormalizes it) - eccodes'
    # lon above is already folded to -180..180, so without this the
    # position-matching below would compare e.g. 280.34 against -79.66
    # and never find a match.
    for s in g2c_samples:
        if s["lon"] > 180:
            s["lon"] -= 360
    g2c_ring1 = [s for s in g2c_samples if s["ring"] == 1]
    g2c_ring0 = [s for s in g2c_samples if s["ring"] == 0][0]

    if len(g2c_ring1) != 4:
        failures.append(f"{domain}: grib2class returned {len(g2c_ring1)} ring1 points, expected 4")
    else:
        # Match each grib2class ring1 point to the nearest eccodes corner
        # by position, rather than assuming array order - ringSamples()'s
        # own corner ordering isn't part of its documented contract.
        for ec in eccodes_corners:
            best = min(g2c_ring1, key=lambda s: (s["lon"] - ec["lon"]) ** 2 + (s["lat"] - ec["lat"]) ** 2)
            dist = math.hypot(best["lon"] - ec["lon"], best["lat"] - ec["lat"])
            if dist > POSITION_TOLERANCE_DEG:
                failures.append(f"{domain}: no grib2class ring1 point within {POSITION_TOLERANCE_DEG} deg of eccodes corner {ec}")
            elif abs(best["celsius"] - ec["celsius"]) > VALUE_TOLERANCE_C:
                failures.append(f"{domain}: grib2class ring1 {best['celsius']:.3f}C vs. eccodes {ec['celsius']:.3f}C at matched corner")

    print(f"{domain}: ring0 (bilinear) grib2class={g2c_ring0['celsius']:.3f}C")
    for ec in eccodes_corners:
        print(f"{domain}: ring1 corner lon={ec['lon']:.6f} lat={ec['lat']:.6f} eccodes={ec['celsius']:.3f}C")

    return failures


def main():
    if len(sys.argv) != 2:
        print("Usage: cross_decoder_agreement.py <path-to-grib2class-checkout-or-node_modules-entry>", file=sys.stderr)
        return 2
    grib2class_dir = sys.argv[1]

    all_failures = []
    for domain in DOMAINS:
        all_failures.extend(check_domain(domain, grib2class_dir))

    if all_failures:
        print("\nCROSS-DECODER DISAGREEMENT:", file=sys.stderr)
        for f in all_failures:
            print(f"  - {f}", file=sys.stderr)
        print(
            "\nIf test/grib2_samples/HRDPS.grib2 or HRRR.grib2 were recently "
            "refreshed, this may just mean Grib2CrossDecoderAgreementTest.java's "
            "own hardcoded literals (and this script's DOMAINS ix0/iy0) need "
            "regenerating the same way test/grib2_samples_ground_truth.md "
            "documents for the other real-data tests in this suite.",
            file=sys.stderr,
        )
        return 1

    print("\nAll four sources (eccodes, GDAL, wgrib2, grib2class v1.2.0) agree within tolerance.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
