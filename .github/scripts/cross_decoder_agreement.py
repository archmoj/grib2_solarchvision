#!/usr/bin/env python3
"""Cross-decoder extraction for the independent-tool side of
cross-decoder-agreement.yml.

Used by cross-decoder-agreement.yml to independently re-derive, on every
run, the same ring0/ring1 points Grib2CrossDecoderAgreementTest.java
checks - using eccodes, GDAL and wgrib2 (three separate codebases, none
of them this project's own) plus grib2class v2.4.0 (this project's own
JS sibling port, kept as a fourth, non-independent cross-check only - see
test/grib2_cross_decoder_expected.json's own doc comment for why it's
never treated as sole ground truth for anything, and for which domains
it's skipped on).

As of 2026-12-14, this script does EXTRACTION ONLY: it decodes every
domain through each of the four tools and writes what it found to a CSV
file (domain,source,point,metric,value) - it no longer asserts anything
itself, not even against the other three tools here. All the actual
comparing - against test/grib2_cross_decoder_expected.json's shared
literals, and against Grib2CrossDecoderAgreementTest.java's own
extraction of this project's own decode and netCDF-Java - happens in one
place: .github/scripts/compare_cross_decoder_extractions.py. See that
script's own doc comment for why: before this split, this script checked
these four tools against EACH OTHER (pivoted on eccodes) and never
against the Java side's literals at all, so the two halves could each
pass while quietly disagreeing with one another.

This script does NOT feed values into the Java test at build time - the
Java test stays dependency-free and runs its own hardcoded ix0/iy0,
exactly like every other real-domain test in this suite (see
test/grib2_samples_ground_truth.md's own "why hardcode" reasoning). This
script's job is narrower and different: catch *drift* - a future refresh
of any test/grib2_samples/*.grib2 fixture, or a regression in any of
these four tools' own output - that would otherwise go unnoticed until
someone manually re-ran this whole investigation by hand again (as this
project's own test/grib2_projection_toronto_crosscheck.md and
test/grib2_cross_decoder_agreement.md document happening more than once
already).

Requires (installed by cross-decoder-agreement.yml, not by this script):
  - eccodes          (Python bindings; pip)
  - gdallocationinfo  (GDAL CLI; conda-forge gdal)
  - wgrib2            (CLI; conda-forge wgrib2)
  - node + grib2class@2.4.0 (npm, installed into NODE_PATH or a local
    node_modules/ this script can require() via a small inline driver) +
    pngjs (npm, test-only - only needed for a domain whose "decoder" is
    "png")
"""

import csv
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
# of silently comparing the wrong 4 points. This is a genuine extraction
# INPUT (which grid cell to query), not a cross-tool expectation, so it
# stays here rather than moving to test/grib2_cross_decoder_expected.json
# alongside the other literals - see that file's own doc comment.
#
#   station       - (lon, lat) in native -180..180 degrees.
#   is_temp       - eccodes/grib2class return Kelvin raw for a
#                   temperature field; this script subtracts 273.15
#                   before writing it out. False for a non-temperature
#                   field (RDPA's own precipitation amount), written as-is.
#   decoder       - "jpeg2000", "png", "ccsds", or None (simple/complex
#                   packing needs no special decoder at all) - which
#                   grib2class decoder option this domain's own Template
#                   needs. "ccsds" is IFS's own Template 5.42 - added in
#                   grib2class 2.3.0 (see the "Pin bump: grib2class 2.2.0
#                   -> 2.3.0" entry in grib2_cross_decoder_agreement.md).
#   use_grib2class - False skips grib2class entirely for this domain
#                   (either it doesn't implement the Template at all, or
#                   its decode looks buggy on this specific fixture -
#                   RDPA's PNG path returned values hundreds of times
#                   too large when checked outside this script; see
#                   Grib2CrossDecoderAgreementTest.java's own doc
#                   comment). ring0 is skipped too whenever this is
#                   False, since grib2class is this suite's only
#                   independent bilinear cross-check.
DOMAINS = {
    "HRDPS": {"ix0": 1752, "iy0": 364, "station": (TORONTO_LON, TORONTO_LAT), "is_temp": True, "decoder": "jpeg2000", "use_grib2class": True},
    "HRRR":  {"ix0": 1377, "iy0": 767, "station": (TORONTO_LON, TORONTO_LAT), "is_temp": True, "decoder": None,       "use_grib2class": True},
    "GDPS":  {"ix0": 1869, "iy0": 891, "station": (TORONTO_LON, TORONTO_LAT), "is_temp": True, "decoder": "jpeg2000", "use_grib2class": True},
    "GFS":   {"ix0": 1121, "iy0": 185, "station": (TORONTO_LON, TORONTO_LAT), "is_temp": True, "decoder": None,       "use_grib2class": True},
    "RAP":   {"ix0": 342,  "iy0": 205, "station": (TORONTO_LON, TORONTO_LAT), "is_temp": True, "decoder": "jpeg2000", "use_grib2class": True},
    "IFS":   {"ix0": 401,  "iy0": 185, "station": (TORONTO_LON, TORONTO_LAT),   "is_temp": True,  "decoder": "ccsds",  "use_grib2class": True},
    "RDPA":  {"ix0": 379,  "iy0": 490, "station": (VANCOUVER_LON, VANCOUVER_LAT), "is_temp": False, "decoder": "png", "use_grib2class": False},
}

POSITION_MATCH_TOLERANCE_DEG = 0.001  # for matching a grib2class sample to the eccodes corner it corresponds to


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
    # Celsius (not Kelvin) by default - same convention this script
    # writes everything else out in, no further conversion needed here.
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
    # Drives grib2class v2.4.0 (installed by the workflow at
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
    elif decoder == "ccsds":
        # Template 5.42 (IFS). Unlike jpeg2000decoder/pngdecoder above,
        # ccsdsDecoder takes a second (params) argument - but that's
        # supplied by grib2class.js's own Section 5/7 dispatch, not by
        # this driver, so wiring it in here is identical in shape to the
        # jpeg2000 case: a bare function reference as the option value.
        decoder_require = f"var ccsdsDecoder = require('{grib2class_dir}/ccsdsDecoder.js');"
        decoder_option = "ccsdsDecoder: ccsdsDecoder"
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


def extract_domain(domain, cfg, grib2class_dir, writer):
    ix0 = cfg["ix0"]
    iy0 = cfg["iy0"]
    is_temp = cfg["is_temp"]
    use_grib2class = cfg["use_grib2class"]
    corners_ixiy = [(ix0, iy0), (ix0 + 1, iy0), (ix0, iy0 + 1), (ix0 + 1, iy0 + 1)]
    point_names = ["corner0", "corner1", "corner2", "corner3"]

    eccodes_corners = []
    for point, (ix, iy) in zip(point_names, corners_ixiy):
        c = eccodes_corner(domain, ix, iy, is_temp)
        eccodes_corners.append(c)
        writer.writerow([domain, "eccodes", point, "lon", c["lon"]])
        writer.writerow([domain, "eccodes", point, "lat", c["lat"]])
        writer.writerow([domain, "eccodes", point, "value", c["value"]])

        # GDAL and wgrib2 are both queried AT eccodes' own corner
        # coordinate (not by grid index), so they have no independently
        # derived lon/lat to write here - value only.
        gdal_v = gdal_value(domain, c["lon"], c["lat"])
        writer.writerow([domain, "gdal", point, "value", gdal_v])

        wgrib2_raw = wgrib2_value(domain, c["lon"], c["lat"])
        wgrib2_v = (wgrib2_raw - 273.15) if is_temp else wgrib2_raw
        writer.writerow([domain, "wgrib2", point, "value", wgrib2_v])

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
        g2c_ring0_list = [s for s in g2c_samples if s["ring"] == 0]

        # Match each grib2class ring1 point to the eccodes corner it
        # corresponds to, by nearest position, rather than assuming
        # array order - ringSamples()'s own corner ordering isn't part
        # of its documented contract. This is extraction-time labeling
        # (which named corner is this?), not a pass/fail judgment - the
        # actual position-correctness check happens in
        # compare_cross_decoder_extractions.py, against the same shared
        # literal every other source is checked against.
        if len(g2c_ring1) == 4:
            for point, ec in zip(point_names, eccodes_corners):
                best = min(g2c_ring1, key=lambda s: (s["lon"] - ec["lon"]) ** 2 + (s["lat"] - ec["lat"]) ** 2)
                dist = math.hypot(best["lon"] - ec["lon"], best["lat"] - ec["lat"])
                if dist > POSITION_MATCH_TOLERANCE_DEG:
                    # Can't confidently label this sample as "the corner
                    # nearest eccodes' own ec" - leave it unwritten
                    # rather than mislabeling it; the comparison script's
                    # missing-corner check will flag this domain.
                    continue
                writer.writerow([domain, "grib2class", point, "lon", best["lon"]])
                writer.writerow([domain, "grib2class", point, "lat", best["lat"]])
                writer.writerow([domain, "grib2class", point, "value", best["value"]])
        else:
            print(f"{domain}: grib2class returned {len(g2c_ring1)} ring1 points, expected 4 - leaving ring1 unwritten", file=sys.stderr)

        if g2c_ring0_list:
            writer.writerow([domain, "grib2class", "ring0", "value", g2c_ring0_list[0]["value"]])
        print(f"{domain}: grib2class ring0 (bilinear) = {g2c_ring0_list[0]['value']:.5f}" if g2c_ring0_list else f"{domain}: grib2class returned no ring0 sample")
    else:
        print(f"{domain}: grib2class skipped for this domain (see DOMAINS' own comment) - ring1 only")

    for point, ec in zip(point_names, eccodes_corners):
        print(f"{domain}: {point} lon={ec['lon']:.6f} lat={ec['lat']:.6f} eccodes={ec['value']:.5f}")


def main():
    if len(sys.argv) != 3:
        print("Usage: cross_decoder_agreement.py <path-to-grib2class-checkout-or-node_modules-entry> <output-csv-path>", file=sys.stderr)
        return 2
    grib2class_dir = sys.argv[1]
    output_csv = Path(sys.argv[2])
    output_csv.parent.mkdir(parents=True, exist_ok=True)

    with open(output_csv, "w", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["domain", "source", "point", "metric", "value"])
        for domain, cfg in DOMAINS.items():
            extract_domain(domain, cfg, grib2class_dir, writer)

    print(f"\nWrote extracted values for {len(DOMAINS)} domains to {output_csv}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
