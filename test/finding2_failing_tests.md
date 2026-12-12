# Finding 2: failing tests added, fix not yet applied

This delivers a red/failing test suite documenting the Nx/Ny-vs-(Nx-1)/
(Ny-1) divisor bug (Finding 2) in `Grib2Projection.getLonLat`/`getIxIy`,
before any fix is made. The bug itself: both the plain lat/lon and
rotated lat/lon branches compute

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

Run via `./test/run_pure_tests_offline.sh`, 2026-12-12:

```
106 tests completed, 98 passed, 7 failed, 1 skipped
```

The 7 failures are exactly the 7 tests above - everything else in the
suite is unaffected. This is the "red" step before the fix; the next
delivery will change the two divisors from `gridNx`/`gridNy` to
`(gridNx-1)`/`(gridNy-1)` in both `getLonLat` and `getIxIy` (both the
plain and rotated branches) and reconfirm all 7 turn green, along with
every other test in the suite.
