# Ground truth for `Grib2RealDataDecodeTest`

Every expected value in `app/src/test/java/grib2_solarchvision/Grib2RealDataDecodeTest.java`
was computed with [ECMWF's `eccodes`](https://github.com/ecmwf/eccodes)
Python library, reading the exact files committed under
`test/grib2_samples/` - independently of this project's own decode code,
the same way `Grib2DecodeTest`'s own synthetic fixture was independently
verified (see that test's own doc comment).

**Regenerated 2026-12-13** against the refreshed 00Z, 2026-12-13 samples
(`test/download_grib2_samples.sh` - see that script's own header comment
for exactly which domains needed a date/product-token fix and why). Only
the point/percentile/min/max/mean *values* below changed - a fresh
forecast run has different weather at every point, by definition - the
grid definitions themselves (`Nx`/`Ny`, scanning mode, template numbers)
are identical to the 2026-12-11 run this doc originally shipped with,
confirmed by rerunning the exact "Per-domain metadata" check below
against the new files before regenerating anything.

## Why these 6 domains

A survey of all 24 real files in `test/grib2_samples/` (originally fetched
2026-12-11 00Z, refreshed to 2026-12-13 00Z since - see above - by
`test/download_grib2_samples.sh`) found that **none of them use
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
`vals.mean()` result for all 6 domains, both on the original 2026-12-11
run and on the 2026-12-13 regeneration below.

## Raw output

Regenerated 2026-12-13 against the refreshed `test/grib2_samples/` files
(same `eccodes` 2.50.1 / `eccodeslib` 2.50.0.34, same script above,
unchanged). `Nx`/`Ny`/`n` are identical to the 2026-12-11 run for all 6
domains, as expected for the same grid definitions; only the decoded
values moved, since this is a different forecast valid time.

```json
{
  "GDPS": {
    "Nx": 2400, "Ny": 1201, "n": 2882400,
    "min": 220.48842773437502, "max": 318.138427734375, "mean": 278.43921293941247,
    "points": {
      "0": 245.83842773437502, "1": 245.83842773437502, "2": 245.83842773437502,
      "2399": 245.83842773437502, "2400": 245.788427734375, "2401": 245.788427734375,
      "1441200": 302.963427734375, "1441201": 302.938427734375,
      "2880000": 256.338427734375, "2882398": 256.338427734375, "2882399": 256.338427734375
    }
  },
  "RAP": {
    "Nx": 451, "Ny": 337, "n": 151987,
    "min": 247.61166381835938, "max": 301.9866638183594, "mean": 279.5900308004039,
    "points": {
      "0": 297.4241638183594, "1": 297.5491638183594, "2": 297.9241638183594,
      "450": 301.2991638183594, "451": 297.2366638183594, "452": 297.2366638183594,
      "75993": 269.0491638183594, "75994": 269.0491638183594,
      "151536": 279.9241638183594, "151985": 271.5491638183594, "151986": 271.6741638183594
    }
  },
  "RDPA": {
    "Nx": 1140, "Ny": 1045, "n": 1191300,
    "min": 0.0, "max": 82.006, "mean": 0.7207830787375138,
    "points": {
      "0": 0.0, "1": 0.2388, "2": 0.7163,
      "1139": 0.0, "1140": 1.4098000000000002, "1141": 1.3285,
      "595650": 2.1505, "595651": 2.1804,
      "1190160": 0.0, "1191298": 0.0478, "1191299": 0.0505
    }
  },
  "IFS": {
    "Nx": 1440, "Ny": 721, "n": 1038240,
    "min": 218.46531677246094, "max": 318.96531677246094, "mean": 278.32064839135444,
    "points": {
      "0": 252.21531677246094, "1": 252.21531677246094, "2": 252.21531677246094,
      "1439": 252.21531677246094, "1440": 251.96531677246094, "1441": 251.96531677246094,
      "519120": 300.21531677246094, "519121": 300.71531677246094,
      "1036800": 247.21531677246094, "1038238": 247.21531677246094, "1038239": 247.21531677246094
    }
  },
  "HRRR": {
    "Nx": 1799, "Ny": 1059, "n": 1905141,
    "min": 244.7524871826172, "max": 301.2524871826172, "mean": 280.19224567687036,
    "sorted_index_values": {
      "0": 244.7524871826172, "95257": 261.5649871826172, "190514": 264.6274871826172,
      "476285": 271.0024871826172, "952570": 280.8149871826172, "1428855": 289.7524871826172,
      "1714626": 295.8149871826172, "1809883": 298.1899871826172, "1905140": 301.2524871826172
    }
  },
  "GFS": {
    "Nx": 1440, "Ny": 721, "n": 1038240,
    "min": 224.724921875, "max": 318.63492187500003, "mean": 278.08187093302126,
    "sorted_index_values": {
      "0": 224.724921875, "51912": 245.454921875, "103824": 249.014921875,
      "259560": 262.394921875, "519120": 280.44492187500003, "778679": 295.934921875,
      "934415": 300.624921875, "986327": 301.63492187500003, "1038239": 318.63492187500003
    }
  }
}
```
