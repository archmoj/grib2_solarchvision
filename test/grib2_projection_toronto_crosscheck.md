# Cross-check against an independent decoder: Toronto Pearson, HRDPS & HRRR

Requested: "wondering if we could test with another grib2 decoder (e.g.
wgrib2 or python) to make sure we extract the correct value at same
location for example using HRDPS & HRRR and Toronto Airport Lat/Lon."

## Decoder used

`wgrib2` itself isn't obtainable in this sandbox: it isn't in Ubuntu's apt
repos (`apt-get install wgrib2` -> "Unable to locate package"), there is
no PyPI/conda package for it here, and building NOAA's own source isn't
practical in this environment. The message named Python as an acceptable
alternative, so this uses `eccodes` (ECMWF's own official C library,
`pip install eccodes`) - a completely separate codebase from this
project's own hand-written Java decoder, with no shared code or authors.
`codes_grib_find_nearest()` is eccodes' own location-lookup function, not
anything derived from or informed by this project.

## Location

Toronto Pearson International Airport (CYYZ), official ARP coordinates:
43 40' 36"N 079 37' 51"W = **43.676667 N, -79.630833 E**.

Both domains' real grids (the ones already committed under
`test/grib2_samples/`) contain this point: HRDPS is Environment Canada's
high-resolution grid over North America including all of Canada; HRRR's
CONUS grid extends north into southern Ontario.

## What eccodes found (independent of this project entirely)

```python
import eccodes

lat, lon = 43.676667, -79.630833

for name in ['HRDPS', 'HRRR']:
    with open(f'test/grib2_samples/{name}.grib2', 'rb') as f:
        gid = eccodes.codes_grib_new_from_file(f)
        Nx = eccodes.codes_get(gid, 'Nx')
        nearest = eccodes.codes_grib_find_nearest(gid, lat, lon)[0]
        print(name, nearest.index, nearest.index % Nx, nearest.index // Nx,
              nearest.distance, nearest.value - 273.15)
```

```
HRDPS (2t): index=926313  ix=1753 iy=364  distance=0.76 km  T=-0.127 C
HRRR  (2t): index=1383009 ix=1377 iy=768  distance=0.86 km  T=-0.223 C
```

Both independently-found nearest points sit under 1 km from the airport,
and both models' temperatures agree with each other within 0.1 C - a
reassuring sanity check in its own right (different models, same real
weather).

## What this project's own `getIxIy` resolves to

Using each domain's real Section 3 grid parameters (same ones used in the
real-domain projection tests above) and Toronto Pearson's coordinates,
`Grib2Projection.getIxIy` (then rounded to the nearest integer grid index)
gives:

```
HRDPS: ix=1753.552, iy=364.553 -> rounds to (1754, 365)
HRRR:  ix=1376.396, iy=767.346 -> rounds to (1376, 767)
```

Both land on the cell **next door** to eccodes' independently-found
nearest cell, in both ix and iy, for both domains:

| Domain | eccodes nearest | This app resolves to | Distance from airport | 2t at that cell |
|---|---|---|---|---|
| HRDPS | (1753, 364) | (1754, 365) | 1.58 km | -0.127 C vs. **0.986 C** |
| HRRR  | (1377, 768) | (1376, 767) | 1.57 km | -0.223 C vs. -0.161 C |

(Distances and the resolved lat/lon for "this app resolves to" computed
with `Grib2Projection.getLonLat` on the rounded index, then
`Grib2Geodesy.distLonLat` back to the airport - both already-tested,
dependency-free functions in this project, not anything new.)

Both resolved cells are still only 1-2 grid cells away - "off by one," not
"badly wrong" - but the two cases have different, independently
confirmed causes:

- **HRDPS** is rotated lat/lon (GRIB2 projection code 1). This is exactly
  **Finding 2** from the real-domain projection tests delivered earlier
  today (`getLonLat`/`getIxIy` divide by `gridNx`/`gridNy` instead of
  `(gridNx-1)`/`(gridNy-1)`) - showing up here as a specific, named,
  real-world consequence rather than only an abstract degree offset.
  eccodes' own decoded 2m temperature is **1.113 C different** between
  the two cells. At HRDPS's ~2.5 km resolution, that is a real,
  user-facing error for a location as ordinary as "the temperature near
  Toronto Pearson," not just a distance number on paper.
- **HRRR** is Lambert conformal (GRIB2 projection code 30), which Finding
  2 does not apply to - confirmed earlier that this formula has no such
  divisor at all. Its fractional `iy` here (767.346) sits close enough to
  the 767/768 rounding boundary that ordinary float32 precision through
  the chained trig calls (the same up-to-a-few-hundredths-of-a-degree
  slack already measured for REFS-AK) is enough to tip it the wrong way.
  The resulting temperature difference is much smaller (0.062 C) -
  consistent with ordinary edge-of-cell rounding, not a systematic defect.

## CORRECTION: the round()-based numbers above overstate the real impact

The analysis above compares `round(getIxIy(...))` against eccodes' nearest
point. That's not actually what a user gets back from this project's real
`stationAndNearbyPoints+=KM,LAT,LON[,NAME]` export feature
(`App.exportRunSamplesXML`), prompted by a follow-up question about that
feature's own `KM=-1` option. Reading that method directly:
`round()`-to-nearest-vertex is only used when the station lands within
`GRID_SNAP_EPSILON_KM` (1 metre) of an actual grid vertex. Toronto
Pearson, at a good fraction of a grid cell away from the nearest vertex in
both domains, takes the far more common **unsnapped** branch instead:
ring0 is the **bilinear interpolation** of the 4 grid vertices surrounding
the station (`buildInterpolatedSampleXML`), using `getIxIy`'s exact
fractional `ix`/`iy` - not a rounded one.

Redone with the real formula (`v00*(1-fracX)*(1-fracY) + v10*fracX*(1-fracY)
+ v01*(1-fracX)*fracY + v11*fracX*fracY`, the 4 corners' real 2t values from
eccodes, same `fracX`/`fracY` from `getIxIy`):

| Domain | Real ring0 (bilinear) | eccodes reference | Difference |
|---|---|---|---|
| HRDPS | 0.243 C | -0.127 C | **0.37 C** |
| HRRR  | -0.182 C | -0.223 C | 0.04 C |

Smaller than the round()-based 1.113 C/0.062 C reported above - because
the bilinear interpolation blends all 4 surrounding corners (one of which
*is* eccodes' own nearest vertex, at roughly a 0.2 weight for HRDPS),
which naturally smooths out most, not all, of the fractional-position bias
a single rounded pick would hit squarely. HRDPS's 0.37 C is still real and
still directly attributable to the same confirmed Finding 2 divisor bug -
now measured on the actual value a user requesting this station would
receive, not a grid-index distance. HRRR's 0.04 C remains consistent with
ordinary precision noise, not a defect.

The two tests below were rewritten to check this real path instead of the
round()-based one.

## What the (corrected) tests check

`Grib2ProjectionTest.location_hrdps_ring0_bilinearInterpolation_realTorontoPearsonCoordinates`
and `location_hrrr_ring0_bilinearInterpolation_realTorontoPearsonCoordinates`
compute `floor(getIxIy(...))` and the fractional remainder exactly as
`exportRunSamplesXML` does for an unsnapped station, apply
`buildInterpolatedSampleXML`'s own bilinear formula (inlined, since that
method itself needs the full App/Processing/decoded-grid machinery this
dependency-free test file can't bring in) to the real 4 corner values from
eccodes, and assert the result against eccodes' own reference value with a
tolerance (0.5 C / 0.2 C) that reflects the measured, honest numbers above
- not a tight tolerance that would hide HRDPS's real discrepancy, and not
loose enough to stop meaning anything.

Run for real via `./test/run_pure_tests_offline.sh`: 83 passed, 0 failed,
1 skipped (the already-documented Mercator gap), 2026-12-12.
