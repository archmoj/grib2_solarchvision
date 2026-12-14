# Finding 2: off-by-one divisor bug - found, documented red, now fixed

**Status (2026-12-13): fixed.** `Grib2Projection.java`'s `getLonLat`/
`getIxIy` now divide by `(g.gridNx - 1)`/`(g.gridNy - 1)` in both the
plain and rotated branches (confirmed by reading the current source), and
the 7 tests below - originally added in a deliberately red/failing state
to document the bug before any fix existed - all pass as part of the
normal suite run now (see "Current suite state" below). This file is kept
as the historical record of how the bug was found and corroborated; the
rest of it below describes the pre-fix state and is left unchanged for
that reason.

This originally delivered a red/failing test suite documenting the
Nx/Ny-vs-(Nx-1)/(Ny-1) divisor bug (Finding 2) in
`Grib2Projection.getLonLat`/`getIxIy`, before any fix was made. The bug
itself: both the plain lat/lon and rotated lat/lon branches computed

```java
lon = ix * (lon2 - lon1) / g.gridNx + lon1;
lat = iy * (lat2 - lat1) / g.gridNy + lat1;
```

dividing by the point count (`Nx`/`Ny`) instead of the interval count
(`Nx-1`/`Ny-1`). GRIB2's own Section 3 fields define `La1`/`Lo1` as the
coordinate of grid point index `(0,0)` and `La2`/`Lo2` as the coordinate
of the *last* grid point, index `(Nx-1,Ny-1)` - with `Nx` total points
there are only `Nx-1` gaps between them (a fencepost/off-by-one error),
so the correct divisor is `Nx-1`/`Ny-1`.

## Independent corroboration (not just one decoder's say-so)

1. **Spec self-consistency, no decoder needed**: plug the current (buggy)
   formula in at `ix = Nx-1` for GFS (`Lo1=0, Lo2=359.75, Nx=1440`) and it
   returns `359.50018`, not `359.75` - a direct contradiction of what
   `Lo2` is defined to mean.
2. **Two independently-written decoders agree on the underlying data**:
   cross-checked raw corner values for GFS, GDPS, IFS, HRDPS (rotated)
   and HRRR (Lambert) between `eccodes` (ECMWF) and GDAL's own GRIB
   driver (based on NOAA's `degrib`, a separate codebase) - 20/20 corner
   values matched to float precision. This rules out "one decoder is
   misreading the file" as an explanation for any discrepancy measured
   earlier in this project's test suite.

## The new tests (7, all currently failing)

Each asserts `getLonLat(0, 0)` exactly equals the grid's declared first
point, and `getLonLat(Nx-1, Ny-1)` exactly equals the grid's declared
last point, with a tight tolerance (not the loosened `LATLON_EPS`/
`ROTATED_EPS` the existing real-domain tests use to honestly accommodate
this same bug). Index `(0,0)` always passes (zero divisor error there
regardless of which formula is used); index `(Nx-1,Ny-1)` is where the
error is largest and is the one that currently fails.

- `latLon_getLonLat_firstAndLastGridPoint_mustExactlyMatchLo1La1Lo2La2_realGfsGridParameters`
  (plain lat/lon, GFS) - asserts directly against `Lo1`/`La1`/`Lo2`/`La2`,
  no decoder needed (that's what those fields mean, by definition).
- `latLon_getLonLat_firstAndLastGridPoint_mustExactlyMatchLo1La1Lo2La2_allRemainingRealDomains`
  - the same identity check, looped over the other 10 plain lat/lon
  domains: GDPS, GEFS, GEPS, IFS, GDWPS, GLWU, Lake-Ontario, Lake-Erie,
  Lake-Huron-Michigan, Lake-Superior. Stops at GDPS (first in the list)
  per normal JUnit behaviour for a loop - a Java probe (not shown here)
  confirmed all 10 fail the same way before this test was written, so the
  loop is expected to keep failing until the fix, then pass through all
  10 at once.
- `rotatedLatLon_getLonLat_firstAndLastGridPoint_mustExactlyMatchRealGeography_real{Rdps,Reps,Hrdpa,Rdpa,Rdwps}GridParameters`
  (5 tests, one per rotated-lat/lon domain) - La1/Lo1/La2/Lo2 for a
  rotated grid are expressed in the ROTATED pole's own coordinate frame,
  not geographic coordinates, so these assert against the real geographic
  coordinate of grid point `(0,0)` and `(Nx-1,Ny-1)`, read directly from
  each domain's own real sample file via eccodes
  (`codes_grib_get_data` - matched lat/lon/value triples, no formula
  involved on either side). RDPA shares RDPS's exact grid (confirmed
  identical La1/Lo1/La2/Lo2/Nx/Ny and identical real first/last-point
  geography via eccodes).

**Not extended to**: REFS-AK (polar stereographic) or
HRRR/RAP/REFS-CONUS/RRFS (Lambert conformal) - both use a metric,
km-based `dx`/`dy` formula with no `Nx`/`Ny`-point-count divisor step, so
Finding 2 doesn't reach them. REFS-HI/REFS-PR (Mercator) are a separate,
already-documented gap (`mercator_getLonLat_realRefsHiGridParameters_
DOCUMENTS_UNSUPPORTED_PROJECTION`, `@Disabled`) - the projection is
unsupported entirely, not an off-by-one.

## Current suite state

**Pre-fix, 2026-12-12** (`./test/run_pure_tests_offline.sh`):

```
106 tests completed, 98 passed, 7 failed, 1 skipped
```

The 7 failures were exactly the 7 tests above - everything else in the
suite was unaffected. That was the "red" step before the fix.

**Post-fix, 2026-12-13** (same script, against the current source and the
refreshed 2026-12-13 sample data):

```
131 tests completed, 131 passed, 0 failed, 0 skipped
```

All 7 tests above now pass, along with everything else in the suite
(the higher total reflects other tests - e.g. `Grib2BitmapTest` - added
to the suite since this file was first written, not anything from this
fix). The divisor fix (`gridNx`/`gridNy` to `(gridNx-1)`/`(gridNy-1)` in
both `getLonLat` and `getIxIy`, both the plain and rotated branches) is
confirmed present in the current `Grib2Projection.java`.
