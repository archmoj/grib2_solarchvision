# Ground truth for the new real-domain tests in `Grib2ProjectionTest`

Added in response to: "test the program handles all these domains grib2
tables including projections and i,j directions correctly."

**Status (2026-12-13): both findings below are fixed.** Finding 1
(Mercator entirely unsupported) and Finding 2 (the Nx/Ny-vs-(Nx-1)/(Ny-1)
divisor bug, covered in its own `test/finding2_failing_tests.md`) have
both been fixed in `Grib2Projection.java` and `App.java`'s Section 3
parser (confirmed by reading the current source: `App.java` now has a
`TypeOfProjection == 10` branch, and `Grib2Projection.java`'s plain/
rotated lat/lon branches divide by `(gridNx - 1)`/`(gridNy - 1)`). Mercator
now has real-domain test coverage for both REFS-HI and REFS-PR (see
`mercator_getLonLat_realRefsHiGridParameters` and
`mercator_getLonLat_realRefsPrGridParameters` in `Grib2ProjectionTest`).
The rest of this document describes the pre-fix investigation and is left
unchanged as the historical record of how each bug was found.

## Survey: which projections and scan directions the 24 real domains use

Checked via `eccodes` against the files in `test/grib2_samples/`:

| GRIB2 Grid Definition Template | Projection | Domains |
|---|---|---|
| 0 | Plain lat/lon | GDPS, GDWPS, GEFS, GEPS, GFS, GLWU, IFS |
| 1 | Rotated lat/lon | HRDPA, HRDPS, RDPA, RDPS, RDWPS, REPS |
| 10 | Mercator | REFS-HI, REFS-PR |
| 20 | Polar stereographic | REFS-AK |
| 30 | Lambert conformal | HRRR, RAP, REFS-CONUS, RRFS |

`Grib2Projection.getLonLat`/`getIxIy` (extracted from `App.java`'s own
`getLonLat`/`getIxIy`) only ever had hand-picked "plausible" parameters
tested against it, for only 3 of these 4 supported codes (0, 1, 20) plus
real HRRR parameters for 30. This update adds real per-domain parameters
for one domain per remaining code (two for code 0, to also cover both
scan directions actually present among the 24: GFS scans north-to-south,
GDPS scans south-to-north), checked against values independently computed
by `eccodes`, plus documents that code 10 (Mercator) isn't supported at
all.

iScansNegatively is 0 for all 24 real domains (no grid scans east-to-west),
so that half of the scan-direction space isn't exercised by any real
domain this project currently downloads - noted for completeness, not
a gap this update claims to close.

## Section 3 -> GridConfig field mapping used

Confirmed by reading `App.java`'s `GRIB2CLASS` parser directly (not
assumed):

- `gridScanX`/`gridScanY` are GRIB2's raw `iScansNegatively`/
  `jScansPositively` bits **inverted**: `ScanX`/`ScanY` default to 1 and
  flip to 0 specifically when the raw bit is set (see `App.java`'s
  `Mode_BitNumbers` block). All 24 real domains have
  `iScansNegatively=0` -> `gridScanX=1`. Domains with
  `jScansPositively=1` (the common case) -> `gridScanY=0`.
- For rotated lat/lon, `App.java`'s own Section 3 parser does
  `if (Lo2 < Lo1) Lo2 += 360` before `Lo2` is used anywhere else. RDPS's
  raw `Lo2` (48.990594) is less than its raw `Lo1` (306.141412), so the
  test feeds `Lo2 + 360`, matching what the real decoder would actually
  hand `getLonLat`/`getIxIy` - not eccodes' raw, un-adjusted value.
- Polar stereographic's `LaD`/`LoV` fields read from eccodes'
  `LaDInDegrees`/`orientationOfTheGridInDegrees` keys - confirmed these
  are the same two fields `App.java`'s own Section 3 parser reads for
  `GridDEF_Polar_DeclinationOfTheGrid`/`GridDEF_Polar_OrientationOfTheGrid`.
  `Dx`/`Dy` are stored in `App.java` as kilometres (its own parser does
  `0.000001f *` on the raw GRIB2 units of 10^-3 m, i.e.
  mm -> km), so `DxInMetres`/`DyInMetres` from eccodes are divided by
  1000 before use.

## Two real findings from this exercise, each confirmed by actually
## compiling and running `Grib2Projection.java` - not by reading the
## source alone

### Finding 1: Mercator (code 10) is completely unsupported

`getLonLat`/`getIxIy`'s if-chain only has cases for projection codes 0, 1,
20 and 30. For code 10, control falls through everything and returns the
method's unset initial `lon=0, lat=0` locals. Confirmed live:

```
=== REFS-HI (Mercator, type 10) ===
ix=160 iy=112 -> lon=0.000000 lat=0.000000 (expected approx lon=-157.697 lat=20.601)
```

The same gap exists one layer up, in `App.java`'s own `GRIB2CLASS`
Section 3 parser: its `if (TypeOfProjection == 0) ... else if (... == 1)
... else if (... == 20) ... else if (... == 30)` chain (around
`App.java:8832`-`8944`) also has no branch for 10, so none of
`La1`/`Lo1`/`LaD`/`Dx`/`Dy` are even read off the wire for a Mercator
message - fixing `getLonLat` alone would not be enough.

This affects the 2 real domains this project downloads that use
Mercator: **REFS-HI** and **REFS-PR**. Every rendered pixel and every XML
point-sample lookup for these two domains would be placed at (0°N, 0°E)
instead of near Hawaii/Puerto Rico.

Documented as a `@Disabled` test (`Grib2ProjectionTest.
mercator_getLonLat_realRefsHiGridParameters_DOCUMENTS_UNSUPPORTED_PROJECTION`),
matching this project's own established convention for a confirmed,
not-yet-fixed defect (see `lambert_roundTrip_requiresGrib2NativeZeroTo360Convention`'s
own comment for the precedent) - with the correct expected value already
written in, so un-skipping it is the fix's own acceptance test.

### Finding 2: codes 0 and 1 divide by the point count, not (count - 1)

Both branches interpolate with
`ix * (lon2 - lon1) / gridNx + lon1` (and the `lat`/`gridNy` equivalent).
GRIB2's own `La2`/`Lo2` are the real, inclusive coordinate of the
**last** actual grid point, index `Nx-1`/`Ny-1` - so recovering that
point exactly needs a divisor of `(gridNx - 1)`/`(gridNy - 1)`, not
`gridNx`/`gridNy`. The result is an error that's exactly zero at
`(0, 0)` and grows linearly to very close to one full grid cell at the
far `(Nx-1, Ny-1)` corner.

Confirmed live against GFS's real parameters (`La1=90, Lo1=0, La2=-90,
Lo2=359.75, Nx=1440, Ny=721`):

```
=== GFS (plain lat-lon) ===
ix=0 iy=0 -> lon=0.000000 lat=90.000000        (exact - zero divisor error)
ix=1439 iy=0 -> lon=359.500183 lat=90.000000   (real last column is 359.75 - 0.25 deg / one grid cell off)
ix=0 iy=720 -> lon=0.000000 lat=-89.750351     (real last row is -90 - 0.25 deg off)
ix=720 iy=360 -> lon=179.875000 lat=0.124825   (midpoint - real is (180, 0), 0.125 deg off, half the edge error)
ix=480 iy=480 -> lon=119.916664 lat=-29.833565 (real is (120, -30))
```

And for RDPS (rotated lat/lon, same root cause, smaller/non-uniform
magnitude after the rotation step compresses it):

```
=== RDPS (rotated lat-lon) ===
ix=0 iy=0 -> lon=-124.613037 lat=-3.771765        (real -124.613048, -3.771776 - exact, zero-divisor point)
ix=1139 iy=0 -> lon=-62.634125 lat=-1.600590      (real -62.588528, -1.638698 - ~0.046/0.038 deg off)
ix=0 iy=1044 -> lon=143.289063 lat=46.624893      (real 143.157696, 46.6265 - ~0.13/0.0 deg off)
ix=1139 iy=1044 -> lon=31.970825 lat=50.107033    (real 32.106908, 50.039804 - ~0.14/0.07 deg off)
```

This affects every real domain using these two projection codes - roughly
half of the 24 this project downloads: **GDPS, GDWPS, GEFS, GEPS, GFS,
GLWU, IFS** (plain lat/lon) and **HRDPA, HRDPS, RDPA, RDPS, RDWPS, REPS**
(rotated lat/lon) - worst at each domain's eastern/northern edge. For a
coarse global grid like GFS's quarter-degree spacing, that is up to about
28 km at the equator.

The new `latLon_getLonLat_realGfsGridParameters`,
`latLon_getLonLat_realGdpsGridParameters` and
`rotatedLatLon_getLonLat_realRdpsGridParameters` tests still pass today,
with a tolerance (0.3 degrees) wide enough to accommodate this measured,
confirmed error - chosen deliberately to still validate what is NOT in
question (basic sign/scale/rotation correctness against real parameters)
without masking this known issue behind a misleadingly tight tolerance,
or turning a pre-existing, out-of-scope-for-today defect into a red CI
run. `latLon_getLonLat_realGfsGridParameters` additionally asserts the
exact `(0, 0)` origin point at normal (`1e-3`) precision, since that
point carries zero divisor error either way.

Polar stereographic and Lambert conformal use a different, metric
(km-based `dx`/`dy`) formula with no such divisor at all, and check out
well within ordinary float32 precision (`polarStereographic_getLonLat_realRefsAkGridParameters`
below 0.1 degrees across the whole REFS-AK domain; the pre-existing
`lambert_roundTrip_realHrrrGridParameters` for HRRR, which - since
REFS-CONUS and RRFS share HRRR's exact grid, confirmed via the same
eccodes survey - covers those two domains' geometry as well).

## How the expected values were produced

`eccodes`' `codes_get_array(gid, 'latitudes')`/`'longitudes')` return one
lat/lon per grid point, in the exact same raw storage order as
`codes_get_values()` - i.e. index `q = iy * Nx + ix` with `iy=0` at
whichever row the file's own scan direction stores first, matching
exactly how `App.java` indexes its own decoded array
(`q = iy * gridNx + ix`, confirmed at `App.java`'s `buildSampleXML`,
which calls `getLonLat(ix, iy)` with that same `q`). Six points per
domain (all four corners, the grid's center, and one more interior point)
were pulled this way for GFS, GDPS, RDPS, REFS-AK and REFS-HI.

```python
import eccodes, json

names = ['GFS', 'GDPS', 'RDPS', 'REFS-AK', 'HRRR', 'REFS-HI']
out = {}
for name in names:
    with open(f'test/grib2_samples/{name}.grib2', 'rb') as f:
        gid = eccodes.codes_grib_new_from_file(f)
        Nx = eccodes.codes_get(gid, 'Nx')
        Ny = eccodes.codes_get(gid, 'Ny')
        lats = eccodes.codes_get_array(gid, 'latitudes')
        lons = eccodes.codes_get_array(gid, 'longitudes')
        eccodes.codes_release(gid)
    candidates = [(0, 0), (Nx-1, 0), (0, Ny-1), (Nx-1, Ny-1), (Nx//2, Ny//2), (Nx//3, 2*Ny//3)]
    pts = []
    for ix, iy in candidates:
        q = iy * Nx + ix
        lon = float(lons[q]); lat = float(lats[q])
        if lon > 180: lon -= 360
        pts.append({'ix': ix, 'iy': iy, 'lon': lon, 'lat': lat})
    out[name] = {'Nx': Nx, 'Ny': Ny, 'points': pts}

print(json.dumps(out, indent=2))
```

Section 3 grid-definition parameters for each `GridConfig` (La1/Lo1/etc.)
were pulled the same way, with `eccodes.codes_get(gid, key)` for the keys
listed in the mapping section above.

Every number above (both the "real" per-point values and the "computed by
Grib2Projection" values) was confirmed by an actual run, not computed by
hand: `eccodes` for the former, and a standalone `javac`/`java` run of the
real `Grib2Projection.java` + `Grib2Geodesy.java` (same two files
`test/run_pure_tests_offline.sh` already compiles dependency-free) against
the exact `GridConfig` values each test below uses, for the latter. The
tests themselves were then run for real via
`./test/run_pure_tests_offline.sh`: 81 passed, 0 failed, 1 skipped (the
documented Mercator gap), 2026-12-12.
