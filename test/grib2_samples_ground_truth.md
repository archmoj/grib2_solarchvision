# Ground truth for `Grib2RealDataDecodeTest`

Every expected value in `app/src/test/java/grib2_solarchvision/Grib2RealDataDecodeTest.java`
was computed with [ECMWF's `eccodes`](https://github.com/ecmwf/eccodes)
Python library, reading the exact files committed under
`test/grib2_samples/` - independently of this project's own decode code,
the same way `Grib2DecodeTest`'s own synthetic fixture was independently
verified (see that test's own doc comment).

## Why these 6 domains

A survey of all 24 real files in `test/grib2_samples/` (fetched 2026-12-11
00Z by `test/download_grib2_samples.sh`) found that **none of them use
Data Representation Template 5.0** (simple packing) - the only template
`Grib2DecodeTest`'s existing fixture exercises. Every real domain uses one
of:

| Template | Name                                   | Domains |
|----------|-----------------------------------------|---------|
| 5.3      | Complex packing + spatial differencing  | GEFS, GFS, GLWU, HRRR, REFS-CONUS, REFS-HI, REFS-PR, RRFS |
| 5.40     | JPEG 2000                                | GDPS, GDWPS, GEPS, HRDPS, Lake-Erie, Lake-Huron-Michigan, Lake-Ontario, Lake-Superior, RAP, RDPS, RDWPS, REFS-AK, REPS |
| 5.41     | PNG                                      | RDPA, HRDPA |
| 5.42     | CCSDS                                    | IFS |

`HRRR`/`GFS` (5.3), `GDPS`/`RAP` (5.40), `RDPA` (5.41) and `IFS` (5.42)
were picked to cover all four, across both CMC and NOAA/ECMWF, and both
plain Lat-Lon (3.0/3.1) and Lambert-conformal/rotated (3.30) grids.

## Setup

```sh
pip install eccodes
```

This pulls in the `eccodeslib` wheel, which bundles ECMWF's native
`libeccodes` - no system package install needed. Confirmed working,
2026-12-12 (`eccodes` 2.50.1 / `eccodeslib` 2.50.0.34).

## Per-domain metadata

```
HRRR: shortName=2t parameterName=Temperature bitmapPresent=0 iScansNegatively=0
      jScansPositively=1 scanningMode=64 Nx=1799 Ny=1059 numberOfDataPoints=1905141
      dataRepresentationTemplateNumber=3 gridDefinitionTemplateNumber=30

GFS:  shortName=2t parameterName=Temperature bitmapPresent=0 iScansNegatively=0
      jScansPositively=0 scanningMode=0 Nx=1440 Ny=721 numberOfDataPoints=1038240
      dataRepresentationTemplateNumber=3 gridDefinitionTemplateNumber=0

GDPS: shortName=2t parameterName=Temperature bitmapPresent=0 iScansNegatively=0
      jScansPositively=1 scanningMode=64 Nx=2400 Ny=1201 numberOfDataPoints=2882400
      dataRepresentationTemplateNumber=40 gridDefinitionTemplateNumber=0

RAP:  shortName=2t parameterName=Temperature bitmapPresent=0 iScansNegatively=0
      jScansPositively=1 scanningMode=64 Nx=451 Ny=337 numberOfDataPoints=151987
      dataRepresentationTemplateNumber=40 gridDefinitionTemplateNumber=30

RDPA: shortName=unknown parameterName=Total precipitation bitmapPresent=0
      iScansNegatively=0 jScansPositively=1 scanningMode=64 Nx=1140 Ny=1045
      numberOfDataPoints=1191300 dataRepresentationTemplateNumber=41
      gridDefinitionTemplateNumber=1

IFS:  shortName=2t parameterName=Temperature bitmapPresent=0 iScansNegatively=0
      jScansPositively=0 scanningMode=0 Nx=1440 Ny=721 numberOfDataPoints=1038240
      dataRepresentationTemplateNumber=42 gridDefinitionTemplateNumber=0
```

`bitmapPresent=0` for all 6 (no missing-data mask), which is why the test
doesn't need to handle `FLOAT_undefined`/bitmap-flagged points at all.

**GDPS and RAP both have `jScansPositively=1`** (south-to-north, a
non-default scan direction) while using Template 5.40 (JPEG 2000) - the
exact combination `App.java`'s own `gridScanningModeRaw` comment flags as
never having the canonical row-reversal applied, unlike Template 5.0/2/3.
This test's own index-by-index comparisons for GDPS/RAP still pass either
way (both sides read the same raw, as-stored order with no reordering),
so they validate *decoded value* correctness, not grid *orientation*
correctness - those are different claims. Confirming the grid actually
points the right way up for a non-default-scan Template 5.40/5.41/5.42
domain is a gap this doc is flagging, not closing.

## Script used to generate the expected values

```python
import eccodes
import json

def load(name):
    with open(f'test/grib2_samples/{name}.grib2', 'rb') as f:
        gid = eccodes.codes_grib_new_from_file(f)
        vals = eccodes.codes_get_values(gid)
        Nx = eccodes.codes_get(gid, 'Nx')
        Ny = eccodes.codes_get(gid, 'Ny')
        eccodes.codes_release(gid)
        return Nx, Ny, vals

out = {}

# Positional domains (no reordering expected in App.java's 40/41/42 branch)
for name in ['GDPS', 'RAP', 'RDPA', 'IFS']:
    Nx, Ny, vals = load(name)
    n = len(vals)
    idxs = sorted(set([0, 1, 2, Nx - 1, Nx, Nx + 1, n // 2, n // 2 + 1, n - Nx, n - 2, n - 1]))
    points = {str(i): float(vals[i]) for i in idxs}
    out[name] = {
        'Nx': Nx, 'Ny': Ny, 'n': n,
        'min': float(vals.min()), 'max': float(vals.max()), 'mean': float(vals.mean()),
        'points': points,
    }

# Distribution-fingerprint domains (complex packing + spatial differencing,
# row-reversed by App.java, so positional comparison isn't meaningful)
for name in ['HRRR', 'GFS']:
    Nx, Ny, vals = load(name)
    n = len(vals)
    s = sorted(vals.tolist())
    ranks = [0.0, 0.05, 0.1, 0.25, 0.5, 0.75, 0.9, 0.95, 1.0]
    percentiles = {}
    for r in ranks:
        idx = min(n - 1, int(round(r * (n - 1))))
        percentiles[str(idx)] = float(s[idx])
    out[name] = {
        'Nx': Nx, 'Ny': Ny, 'n': n,
        'min': float(vals.min()), 'max': float(vals.max()), 'mean': float(vals.mean()),
        'sorted_index_values': percentiles,
    }

print(json.dumps(out, indent=2))
```

The mean values above also had their accumulation precision double
checked against an explicit float64 accumulator (`vals.astype('float64').mean()`),
to rule out numpy's own summation order as a source of noise in these
expected values themselves - confirmed bit-identical to the plain
`vals.mean()` result for all 6 domains, 2026-12-12.

## Raw output

```json
{
  "GDPS": {
    "Nx": 2400, "Ny": 1201, "n": 2882400,
    "min": 213.49033203125, "max": 316.74033203125003, "mean": 278.77539815670104,
    "points": {
      "0": 246.34033203125, "1": 246.34033203125, "2": 246.34033203125,
      "2399": 246.34033203125, "2400": 246.19033203125002, "2401": 246.19033203125002,
      "1441200": 302.79033203125, "1441201": 302.79033203125,
      "2880000": 258.39033203125, "2882398": 258.39033203125, "2882399": 258.39033203125
    }
  },
  "RAP": {
    "Nx": 451, "Ny": 337, "n": 151987,
    "min": 249.54547119140625, "max": 301.85797119140625, "mean": 280.70433510739906,
    "points": {
      "0": 298.04547119140625, "1": 297.98297119140625, "2": 297.92047119140625,
      "450": 301.29547119140625, "451": 297.92047119140625, "452": 297.85797119140625,
      "75993": 277.17047119140625, "75994": 276.29547119140625,
      "151536": 278.54547119140625, "151985": 272.79547119140625, "151986": 272.79547119140625
    }
  },
  "RDPA": {
    "Nx": 1140, "Ny": 1045, "n": 1191300,
    "min": 0.0, "max": 147.72075, "mean": 0.7587954927390247,
    "points": {
      "0": 0.0, "1": 0.0, "2": 0.0,
      "1139": 0.0, "1140": 0.0, "1141": 0.0,
      "595650": 0.041, "595651": 0.04175,
      "1190160": 0.0, "1191298": 0.159, "1191299": 0.169
    }
  },
  "IFS": {
    "Nx": 1440, "Ny": 721, "n": 1038240,
    "min": 216.0373077392578, "max": 317.0373077392578, "mean": 278.7404671725295,
    "points": {
      "0": 263.2873077392578, "1": 263.2873077392578, "2": 263.2873077392578,
      "1439": 263.2873077392578, "1440": 263.2873077392578, "1441": 263.2873077392578,
      "519120": 300.0373077392578, "519121": 299.7873077392578,
      "1036800": 245.2873077392578, "1038238": 245.2873077392578, "1038239": 245.2873077392578
    }
  },
  "HRRR": {
    "Nx": 1799, "Ny": 1059, "n": 1905141,
    "min": 252.92674255371094, "max": 301.23924255371094, "mean": 281.31142979602004,
    "sorted_index_values": {
      "0": 252.92674255371094, "95257": 268.42674255371094, "190514": 270.61424255371094,
      "476285": 274.11424255371094, "952570": 279.11424255371094, "1428855": 289.36424255371094,
      "1714626": 295.61424255371094, "1809883": 297.61424255371094, "1905140": 301.23924255371094
    }
  },
  "GFS": {
    "Nx": 1440, "Ny": 721, "n": 1038240,
    "min": 220.79802734375, "max": 315.67802734375, "mean": 278.56657137017936,
    "sorted_index_values": {
      "0": 220.79802734375, "51912": 246.32802734375, "103824": 249.73802734375002,
      "259560": 264.63802734375, "519120": 280.34802734375, "778679": 295.90802734375,
      "934415": 300.62802734375003, "986327": 301.68802734375, "1038239": 315.67802734375
    }
  }
}
```
