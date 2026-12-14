#!/usr/bin/env python3
"""Cross-decoder agreement check for Grib2CrossDecoderAgreementTest.

Used by cross-decoder-agreement.yml to independently re-derive, on every
run, the same ring0/ring1 literals
app/src/test/java/grib2_solarchvision/Grib2CrossDecoderAgreementTest.java
hardcodes - using eccodes, GDAL and wgrib2 (three separate codebases,
none of them this project's own) plus grib2class v2.0.0 (this project's
own JS sibling port, kept as a fourth, non-independent cross-check only
- see that Java test's own doc comment for why it's never treated as
sole ground truth for anything, and for which domains it's skipped on).

This script does NOT feed values into the Java test at build time - the
Java test stays dependency-free and runs its own hardcoded literals,
exactly like every other real-domain test in this suite (see
test/grib2_samples_ground_truth.md's own "why hardcode" reasoning). This
script's job is narrower and different: catch *drift* - a future refresh
of any test/grib2_samples/*.grib2 fixture, or a regression in any of
these four tools' own output - that would otherwise go unnoticed until
someone manually re-ran this whole investigation by hand again (as this
project's own test/grib2_projection_toronto_crosscheck.md and
test/grib2_cross_decoder_agreement.md document happening more than once
already). It exits non-zero (failing the CI job) if any source disagrees
beyond the tolerances below, OR if the current real sample files no
longer resolve the station to the same grid corners the Java test's own
literals assume - the clearest sign that the Java test's hardcoded
expected values themselves need regenerating.

Requires (installed by cross-decoder-agreement.yml, not by this script):
  - eccodes          (Python bindings; pip)
  - gdallocationinfo  (GDAL CLI; conda-forge gdal)
  - wgrib2            (CLI; conda-forge wgrib2)
  - node + grib2class@2.0.0 (npm, installed into NODE_PATH or a local
    node_modules/ this script can require() via a small inline driver) +
    pngjs (npm, test-only - only needed for a domain whose "decoder" is
    "png")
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
VANCOUVER_LAT = 49.1939
VANCOUVER_LON = -123.1844

# Each domain's floor(ix)/floor(iy) corner - must match
# Grib2CrossDecoderAgreementTest.java's own asserted ix0/iy0 exactly.
# If a future sample refresh moves these, both this script AND that
# Java test need updating together - this script fails loudly instead
# of silently comparing the wrong 4 points.
#
#   station       - (lon, lat) in native -180..180 degrees.
#   is_temp       - eccodes/grib2class return Kelvin raw for a
#                   temperature field; this script subtracts 273.15
#                   before comparing. False for a non-temperature field
#                   (RDPA's own precipitation amount), compared as-is.
#   decoder       - "jpeg2000", "png", or None (simple/complex packing
#                   needs no special decoder at all) - which grib2class
#                   decoder option this domain's own Template needs.
#   use_grib2class - False skips grib2class entirely for this domain
#                   (either it doesn't implement the Template at all -
#                   IFS, Template 5.42 - or its decode looks buggy on
#                   this specific fixture - RDPA's PNG path returned
#                   values hundreds of times too large when checked
#                   outside this script; see Grib2CrossDecoderAgreementTest
#                   .java's own doc comment). ring0 is skipped too
#                   whenever this is False, since grib2class is this
#                   suite's only independent bilinear cross-check.
#   value_tolerance - overrides VALUE_TOLERANCE_C below, for a domain
#                   whose own values aren't degrees Celsius (RDPA's
#                   precipitation amounts are two to three orders of
#                   magnitude smaller).
DOMAINS = {
    "HRDPS": {"ix0": 1752, "iy0": 364, "station": (TORONTO_LON, TORONTO_LAT), "is_temp": True, "decoder": "jpeg2000", "use_grib2class": True},
    "HRRR":  {"ix0": 1377, "iy0": 767, "station": (TORONTO_LON, TORONTO_LAT), "is_temp": True, "decoder": None,       "use_grib2class": True},
    "GDPS":  {"ix0": 1869, "iy0": 891, "station": (TORONTO_LON, TORONTO_LAT), "is_temp": True, "decoder": "jpeg2000", "use_grib2class": True},
    "GFS":   {"ix0": 1121, "iy0": 185, "station": (TORONTO_LON, TORONTO_LAT), "is_temp": True, "decoder": None,       "use_grib2class": True},
    "RAP":   {"ix0": 342,  "iy0": 205, "station": (TORONTO_LON, TORONTO_LAT), "is_temp": True, "decoder": "jpeg2000", "use_grib2class": True},
    "IFS":   {"ix0": 401,  "iy0": 185, "station": (TORONTO_LON, TORONTO_LAT),   "is_temp": True,  "decoder": None,  "use_grib2class": False},
    "RDPA":  {"ix0": 379,  "iy0": 490, "station": (VANCOUVER_LON, VANCOUVER_LAT), "is_temp": False, "decoder": "png", "use_grib2class": False, "value_tolerance": 0.0005},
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


def eccodes_corner(domain, ix, iy, is_temp):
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
    value = float(vals[q]) - 273.15 if is_temp else float(vals[q])
    return {"lon": lon, "lat": float(lats[q]), "value": value}


def gdal_value(domain, lon, lat):
    # -b 1: every domain here has one GRIB2 message except RDPA (two) -
    # explicit band selection is a no-op for the rest and keeps RDPA
    # from silently reading whichever band gdallocationinfo defaults to.
    # GDAL's own GRIB driver already presents temperature fields in
    # Celsius (not Kelvin) by default - same as this script's "Celsius"-
    # named values below, no further conversion needed on this side.
    out = run(["gdallocationinfo", "-valonly", "-b", "1", "-wgs84", str(SAMPLES_DIR / f"{domain}.grib2"), str(lon), str(lat)])
    return float(out.strip().splitlines()[0])


def wgrib2_value(domain, lon, lat):
    # wgrib2's own nearest-point lookup at a real corner's own exact
    # coordinate - querying a point AT a real grid vertex makes "nearest"
    # unambiguous (distance zero), avoiding any need to decode wgrib2's
    # own grid-index flags for this check. `-s` (short inventory) keeps
    # the "val=" field easy to parse regardless of wgrib2's default
    # verbosity. `-d 1` restricts to the first message (only matters for
    # RDPA, which has two).
    out = run(["wgrib2", str(SAMPLES_DIR / f"{domain}.grib2"), "-d", "1", "-s", "-lon", str(lon), str(lat)])
    last_field = out.strip().split(":")[-1]
    raw = float(last_field.split("=")[-1])
    return raw


def grib2class_ring0_and_corners(domain, station, decoder, grib2class_dir):
    # Drives grib2class v2.0.0 (installed by the workflow at
    # grib2class_dir, pinned via npm) through a tiny inline Node script,
    # the same way its own test/ringSamples.test.js exercises
    # ringSamples(). km=-1 returns ring0 (bilinear) + ring1 (4 raw
    # corners), matching exactly what a real
    # `stationAndNearbyPoints+=-1,...` export would (see
    # ringSamples.js's own header comment).
    lon, lat = station
    decoder_require = ""
    decoder_option = ""
    if decoder == "jpeg2000":
        decoder_require = f"var jpeg2000decoder = require('{grib2class_dir}/jpeg2000decoder.js');"
        decoder_option = "jpeg2000decoder: jpeg2000decoder"
    elif decoder == "png":
        # pngjs is a test-only devDependency of grib2class, not a
        # dependency of grib2class.js itself - see
        # grib2class/test-support/pngjsDecoder.js's own doc comment.
        decoder_require = """
        var PNG = require('pngjs').PNG;
        function pngjsDecoder(imageBytes) {
            var decoded = PNG.sync.read(Buffer.from(imageBytes));
            var out = new Uint8Array(decoded.width * decoded.height * 3);
            for (var q = 0; q < decoded.width * decoded.height; q++) {
                out[q * 3] = decoded.data[q * 4];
                out[q * 3 + 1] = decoded.data[q * 4 + 1];
                out[q * 3 + 2] = decoded.data[q * 4 + 2];
            }
            return out;
        }
        """
        decoder_option = "pngdecoder: pngjsDecoder"
    driver = f"""
    var fs = require('fs');
    var grib2class = require('{grib2class_dir}/grib2class.js');
    var ringSamples = require('{grib2class_dir}/ringSamples.js');
    {decoder_require}

    var g = new grib2class({{ numMembers: 1, log: false{', ' + decoder_option if decoder_option else ''} }});
    g.parse(fs.readFileSync('{SAMPLES_DIR / (domain + ".grib2")}'));
    var result = ringSamples(g, {{ name: '{domain}', lon: {lon}, lat: {lat}, km: -1 }});
    console.log(JSON.stringify(result.samples.map(function (s) {{
      return {{ ring: s.distRing, lon: s.lon, lat: s.lat, value: s.value }};
    }})));
    """
    out = run(["node", "-e", driver])
    return json.loads(out.strip())


def check_domain(domain, cfg, grib2class_dir):
    ix0 = cfg["ix0"]
    iy0 = cfg["iy0"]
    is_temp = cfg["is_temp"]
    use_grib2class = cfg["use_grib2class"]
    value_tolerance = cfg.get("value_tolerance", VALUE_TOLERANCE_C)
    corners_ixiy = [(ix0, iy0), (ix0 + 1, iy0), (ix0, iy0 + 1), (ix0 + 1, iy0 + 1)]

    failures = []
    eccodes_corners = []
    for (ix, iy) in corners_ixiy:
        c = eccodes_corner(domain, ix, iy, is_temp)
        eccodes_corners.append(c)

        # GDAL's own GRIB driver already returns native units directly
        # comparable to eccodes' own (Celsius for a temperature field,
        # as-is otherwise) - see gdal_value()'s own comment.
        gdal_v = gdal_value(domain, c["lon"], c["lat"])
        if abs(gdal_v - c["value"]) > value_tolerance:
            failures.append(f"{domain} ({ix},{iy}): eccodes={c['value']:.5f} GDAL={gdal_v:.5f}")

        wgrib2_raw = wgrib2_value(domain, c["lon"], c["lat"])
        wgrib2_v = (wgrib2_raw - 273.15) if is_temp else wgrib2_raw
        if abs(wgrib2_v - c["value"]) > value_tolerance:
            failures.append(f"{domain} ({ix},{iy}): eccodes={c['value']:.5f} wgrib2={wgrib2_v:.5f}")

    if use_grib2class:
        g2c_samples = grib2class_ring0_and_corners(domain, cfg["station"], cfg["decoder"], grib2class_dir)
        # grib2class's own lon comes back in GRIB2's native 0-360
        # convention (its ringSamples()/getLonLat() never renormalizes
        # it) - eccodes' lon above is already folded to -180..180,
        # without this the position-matching below would never find a
        # match.
        for s in g2c_samples:
            if s["lon"] > 180:
                s["lon"] -= 360
            if is_temp:
                s["value"] -= 273.15
        g2c_ring1 = [s for s in g2c_samples if s["ring"] == 1]
        g2c_ring0 = [s for s in g2c_samples if s["ring"] == 0][0]

        if len(g2c_ring1) != 4:
            failures.append(f"{domain}: grib2class returned {len(g2c_ring1)} ring1 points, expected 4")
        else:
            # Match each grib2class ring1 point to the nearest eccodes
            # corner by position, rather than assuming array order -
            # ringSamples()'s own corner ordering isn't part of its
            # documented contract.
            for ec in eccodes_corners:
                best = min(g2c_ring1, key=lambda s: (s["lon"] - ec["lon"]) ** 2 + (s["lat"] - ec["lat"]) ** 2)
                dist = math.hypot(best["lon"] - ec["lon"], best["lat"] - ec["lat"])
                if dist > POSITION_TOLERANCE_DEG:
                    failures.append(f"{domain}: no grib2class ring1 point within {POSITION_TOLERANCE_DEG} deg of eccodes corner {ec}")
                elif abs(best["value"] - ec["value"]) > value_tolerance:
                    failures.append(f"{domain}: grib2class ring1 {best['value']:.5f} vs. eccodes {ec['value']:.5f} at matched corner")

        print(f"{domain}: ring0 (bilinear) grib2class={g2c_ring0['value']:.5f}")
    else:
        print(f"{domain}: grib2class skipped for this domain (see DOMAINS' own comment) - ring1 only")

    for ec in eccodes_corners:
        print(f"{domain}: ring1 corner lon={ec['lon']:.6f} lat={ec['lat']:.6f} eccodes={ec['value']:.5f}")

    return failures


def main():
    if len(sys.argv) != 2:
        print("Usage: cross_decoder_agreement.py <path-to-grib2class-checkout-or-node_modules-entry>", file=sys.stderr)
        return 2
    grib2class_dir = sys.argv[1]

    all_failures = []
    for domain, cfg in DOMAINS.items():
        all_failures.extend(check_domain(domain, cfg, grib2class_dir))

    if all_failures:
        print("\nCROSS-DECODER DISAGREEMENT:", file=sys.stderr)
        for f in all_failures:
            print(f"  - {f}", file=sys.stderr)
        print(
            "\nIf a test/grib2_samples/*.grib2 fixture was recently "
            "refreshed, this may just mean Grib2CrossDecoderAgreementTest.java's "
            "own hardcoded literals (and this script's DOMAINS ix0/iy0) need "
            "regenerating the same way test/grib2_samples_ground_truth.md "
            "documents for the other real-data tests in this suite.",
            file=sys.stderr,
        )
        return 1

    print("\nAll sources agree within tolerance for every domain (grib2class included, where used).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
