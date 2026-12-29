#!/usr/bin/env python3
"""Cross-decoder wind speed/direction extraction, for the independent-tool
side of cross-decoder-agreement.yml's wind-derivation check.

Sibling of cross_decoder_agreement.py (ring1/ring0 scalar-field
extraction), kept deliberately separate rather than extending that
script - see Grib2WindDerivationCrossCheckTest.java's own doc comment for
why the two questions ("do decoders agree on one stored scalar" vs. "do
decoders agree on two stored scalars AND on deriving speed/direction from
them") don't share a schema cleanly.

For HRDPS only, at the same 4 real stations
Grib2WindDerivationCrossCheckTest.java uses (ix0/iy0 kept in sync here by
comment convention, same tradeoff test/grib2_cross_decoder_expected.json's
own header describes for the scalar-field check's ix0/iy0), this
independently re-derives wind speed/direction via:

  - eccodes          (ECMWF's official C library, via its Python bindings)
  - GDAL's own GRIB2 driver (gdallocationinfo CLI)
  - wgrib2            (NOAA/NCEP's own reference GRIB2 tool, CLI)
  - grib2class v2.5.0 (this project's own JS sibling port, kept as a
                       fourth, non-independent cross-check only - same
                       status it has in cross_decoder_agreement.py)

Each tool decodes its OWN raw (u, v) independently, but all four are then
rotated/derived through the exact same shared formula: grib2class's own
windDerive.js (deriveWindSpeedDirection), called once per (tool, station)
pair via a small inline Node driver, rather than a second, independently
written Python rotation formula - this project's own "one function, one
public home" preference (see windDerive.js's own doc comment). This
deliberately isolates "did this tool decode the same raw bytes" from
"does this tool apply the same meteorological convention" - GDAL in
particular returns HRDPS's wind components exactly as stored
(grid-relative, since HRDPS's own resolutionAndComponentFlags says so),
with no rotation step of its own, so comparing its raw output directly
against a naive sqrt/atan2 would conflate the two.

This script does EXTRACTION ONLY, same as cross_decoder_agreement.py: it
writes what it found to a CSV (domain,source,point,metric,value, point
being the station name, metric being u/v/speed/direction) and asserts
nothing itself. All the actual comparing - against
test/grib2_wind_derivation_expected.json's ground-truth WIND/WDIR
literals, and against Grib2WindDerivationCrossCheckTest.java's own
"project"/"netcdfjava" extraction - happens in
compare_wind_derivation_extractions.py.

Requires (installed by cross-decoder-agreement.yml, not by this script):
  - eccodes          (Python bindings; conda-forge python-eccodes)
  - gdallocationinfo  (GDAL CLI; conda-forge gdal)
  - wgrib2            (CLI; conda-forge wgrib2)
  - node + grib2class@2.5.0 (npm, installed into a local checkout this
    script is pointed at, same as cross_decoder_agreement.py)
"""

import csv
import json
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]
SAMPLES_DIR = REPO_ROOT / "test" / "grib2_samples"

UGRD_FILE = SAMPLES_DIR / "HRDPS-wind-verify-UGRD.grib2"
VGRD_FILE = SAMPLES_DIR / "HRDPS-wind-verify-VGRD.grib2"

# (lon, lat) is only used to query GDAL/wgrib2 unambiguously (AT the
# exact corner coordinate eccodes reports for ix0/iy0 - see below, same
# convention cross_decoder_agreement.py's own gdal_value()/wgrib2_value()
# use); ix0/iy0 is the real extraction input and must stay in sync with
# Grib2WindDerivationCrossCheckTest.java's own STATION_IX0/STATION_IY0 -
# see that file's own doc comment for how these were resolved and why
# they're duplicated here rather than shared.
STATIONS = {
    "TorontoPearson":  {"ix0": 1752, "iy0": 364},
    "MontrealTrudeau": {"ix0": 1874, "iy0": 526},
    "VancouverYVR":    {"ix0": 411,  "iy0": 351},
    "CalgaryYYC":      {"ix0": 677,  "iy0": 422},
}


def run(cmd):
    result = subprocess.run(cmd, capture_output=True, text=True)
    if result.returncode != 0:
        print(f"command failed ({result.returncode}): {' '.join(cmd)}", file=sys.stderr)
        if result.stdout.strip():
            print(f"stdout:\n{result.stdout}", file=sys.stderr)
        if result.stderr.strip():
            print(f"stderr:\n{result.stderr}", file=sys.stderr)
        raise subprocess.CalledProcessError(result.returncode, cmd, result.stdout, result.stderr)
    return result.stdout


def eccodes_raw(path, ix, iy):
    import eccodes

    with open(path, "rb") as f:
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
    return float(vals[q]), lon, float(lats[q])


def gdal_raw(path, lon, lat):
    out = run(["gdallocationinfo", "-valonly", "-b", "1", "-wgs84", str(path), str(lon), str(lat)])
    return float(out.strip().splitlines()[0])


def wgrib2_raw(path, lon, lat):
    # Queried AT eccodes' own corner coordinate (not by grid index), same
    # as cross_decoder_agreement.py's own wgrib2_value() - makes
    # wgrib2's "nearest point" search land on exactly (ix0, iy0) rather
    # than whichever of the 4 surrounding vertices happens to be closer
    # to the station's own real-world coordinate.
    out = run(["wgrib2", str(path), "-d", "1", "-s", "-lon", str(lon), str(lat)])
    last_field = out.strip().split(":")[-1]
    return float(last_field.split("val=")[-1])


def grib2class_raw(path, ix, iy, grib2class_dir):
    driver = f"""
    var fs = require('fs');
    var grib2class = require('{grib2class_dir}/grib2class.js');
    var jpeg2000decoder = require('{grib2class_dir}/jpeg2000decoder.js');
    var g = new grib2class({{ numMembers: 1, log: false, jpeg2000decoder: jpeg2000decoder }});
    g.parse(fs.readFileSync('{path}'));
    console.log(g.DataValues[0][{iy} * g.Nx + {ix}]);
    """
    out = run(["node", "-e", driver])
    return float(out.strip())


# One shared derivation path for every tool above - see this script's own
# doc comment for why. grid_file only supplies grid geometry
# (getLonLat()/Flag_BitNumbers), identical regardless of which tool
# decoded the raw (u, v) passed in; it is not itself part of what is
# being cross-checked here (that's ring1/ring0 scalar-field agreement,
# covered by cross_decoder_agreement.py already).
def derive_via_grib2class(u, v, ix, iy, grid_file, grib2class_dir):
    driver = f"""
    var fs = require('fs');
    var grib2class = require('{grib2class_dir}/grib2class.js');
    var jpeg2000decoder = require('{grib2class_dir}/jpeg2000decoder.js');
    var windDerive = require('{grib2class_dir}/windDerive.js');
    var g = new grib2class({{ numMembers: 1, log: false, jpeg2000decoder: jpeg2000decoder }});
    g.parse(fs.readFileSync('{grid_file}'));
    var result = windDerive.deriveWindSpeedDirection(g, {ix}, {iy}, {u}, {v});
    console.log(JSON.stringify(result));
    """
    out = run(["node", "-e", driver])
    return json.loads(out.strip())


def extract_station(name, cfg, grib2class_dir, writer):
    ix0, iy0 = cfg["ix0"], cfg["iy0"]

    ecc_u, elon, elat = eccodes_raw(UGRD_FILE, ix0, iy0)
    ecc_v, _, _ = eccodes_raw(VGRD_FILE, ix0, iy0)
    gdal_u = gdal_raw(UGRD_FILE, elon, elat)
    gdal_v = gdal_raw(VGRD_FILE, elon, elat)
    wgrib2_u = wgrib2_raw(UGRD_FILE, elon, elat)
    wgrib2_v = wgrib2_raw(VGRD_FILE, elon, elat)
    g2c_u = grib2class_raw(UGRD_FILE, ix0, iy0, grib2class_dir)
    g2c_v = grib2class_raw(VGRD_FILE, ix0, iy0, grib2class_dir)

    tools = {
        "eccodes": (ecc_u, ecc_v),
        "gdal": (gdal_u, gdal_v),
        "wgrib2": (wgrib2_u, wgrib2_v),
        "grib2class": (g2c_u, g2c_v),
    }

    for tool, (u, v) in tools.items():
        derived = derive_via_grib2class(u, v, ix0, iy0, UGRD_FILE, grib2class_dir)
        writer.writerow(["HRDPS_WIND", tool, name, "u", u])
        writer.writerow(["HRDPS_WIND", tool, name, "v", v])
        writer.writerow(["HRDPS_WIND", tool, name, "speed", derived["speed"]])
        writer.writerow(["HRDPS_WIND", tool, name, "direction", derived["direction"]])
        print(f"{name}: {tool:<10} u={u:.6f} v={v:.6f} speed={derived['speed']:.4f} direction={derived['direction']:.3f}")


def main():
    if len(sys.argv) != 3:
        print("Usage: cross_decoder_wind_agreement.py <path-to-grib2class-checkout-or-node_modules-entry> <output-csv-path>", file=sys.stderr)
        return 2
    grib2class_dir = sys.argv[1]
    output_csv = Path(sys.argv[2])
    output_csv.parent.mkdir(parents=True, exist_ok=True)

    with open(output_csv, "w", newline="") as f:
        writer = csv.writer(f)
        writer.writerow(["domain", "source", "point", "metric", "value"])
        for name, cfg in STATIONS.items():
            extract_station(name, cfg, grib2class_dir, writer)

    print(f"\nWrote extracted wind values for {len(STATIONS)} stations to {output_csv}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
