# Extending the real-location cross-check to every forecast and wave domain

Requested: "Could we extend the tests to all forecast models and wave
models as well as HRDPA and RDPA?" - following on from the Toronto
Pearson cross-check against HRDPS and HRRR.

## Which domains got a real-location "ring0 bilinear" test, and at what point

Every real domain this project downloads except 2, using the same method
as the HRDPS/HRRR tests: compute `floor(getIxIy(lon, lat))` with the
domain's real Section 3 parameters, bilinearly interpolate the real 4
corner values from eccodes with the exact fractional remainder, and
compare against eccodes' own nearest-point reference value.

| Domain | Test point | Why |
|---|---|---|
| GDPS, HRDPS, HRRR | Toronto Pearson | already covered (GDPS: location-only, see below; HRDPS/HRRR: full value check) |
| RDPS, REPS, HRDPA, RDPA, RAP, REFS-CONUS, RRFS | Toronto Pearson | real domains that cover it with valid data |
| RDWPS, GLWU, Lake-Ontario | 43.60 N, 79.45 W (just offshore from Toronto, in Lake Ontario) | Toronto itself is dry land - wave height is undefined there (correctly masked) |
| GDWPS | 40 N, 50 W (North Atlantic) | the Great Lakes aren't resolved at GDWPS's 0.25-degree global resolution - confirmed masked even over open Lake Ontario water |
| Lake-Erie | 42.2 N, 81.2 W (central Lake Erie) | doesn't cover the Toronto/Lake Ontario area at all |
| Lake-Huron-Michigan | 44.5 N, 82.5 W (central Lake Huron) | doesn't cover the Toronto/Lake Ontario area at all |
| Lake-Superior | 47.7 N, 87.5 W (central Lake Superior) | doesn't cover the Toronto/Lake Ontario area at all |
| REFS-AK | 61.2181 N, 149.9003 W (Anchorage, Alaska) | Alaska-only ensemble - confirmed its "nearest" point to Toronto is 2732 km away and masked |

**Not extended to GEFS, GEPS, GFS, IFS** (plus GDPS gets location-only,
not a value check) - see "Why not the other 4 coarse global models" below.
**Not extended to REFS-HI, REFS-PR** - both Mercator, already covered by
the existing `mercator_getLonLat_realRefsHiGridParameters_
DOCUMENTS_UNSUPPORTED_PROJECTION` test; a Toronto-specific version would
just reconfirm the same already-documented gap.

## Why not the other 4 coarse global models

Tried this first, honestly, before deciding to leave them out. GDPS,
GEFS, GEPS, GFS and IFS are global grids at 0.15-0.5 degree spacing
(roughly 15-55 km). At that resolution, eccodes' own *single-nearest-point*
value sits 3-22 km from Toronto - much further than HRDPS/HRRR/
REFS-CONUS/RRFS/REFS-AK (under 1 km) or RAP/RDPS/REPS (under 7 km), and
further than RDWPS/the Lake wave domains (under 1 km). Computed the
comparison anyway, for completeness:

```
GDPS   bilinear=-2.335 C  eccodes_ref=-1.610 C  diff=-0.725 C  (dist=3.3 km)
GEFS   bilinear= 4.519 C  eccodes_ref= 2.297 C  diff= 2.223 C  (dist=12.6 km)
GEPS   bilinear=-1.683 C  eccodes_ref= 2.096 C  diff=-3.778 C  (dist=22.3 km)
GFS    bilinear= 4.324 C  eccodes_ref= 1.578 C  diff= 2.746 C  (dist=12.6 km)
IFS    bilinear= 2.316 C  eccodes_ref=-0.113 C  diff= 2.429 C  (dist=12.6 km)
```

These differences (0.7-3.8 C) are much bigger than anything Finding 2 or
ordinary float32 precision explains - and they are **not a new defect**.
They're real synoptic-scale temperature variation over a 3-22 km gap,
which a 2m-temperature field can easily have on an ordinary day.
Interpolating exactly at Toronto's coordinates and comparing that against
a value several real grid cells away isn't an apples-to-apples check at
this resolution. A tolerance wide enough to "pass" this comparison (4+ C)
wouldn't actually be testing anything - it would pass whether the
projection math was right or badly broken.

The fair, meaningful thing to check on a coarse global grid is grid
*position* accuracy, independent of any local weather gradient - and
GDPS and GFS already get exactly that, in the real-domain projection
tests delivered earlier (`latLon_getLonLat_realGdpsGridParameters`,
`latLon_getLonLat_realGfsGridParameters`), which is what actually
exercises Finding 2 (the Nx/Ny-vs-(Nx-1)/(Ny-1) divisor bug) in the first
place. GEFS shares GFS's *exact* grid (La1/Lo1/La2/Lo2/Nx/Ny all
identical, confirmed via eccodes), and GEPS/IFS use the same
projection-0 formula already proven to carry Finding 2 - adding
location-only tests for these three wouldn't establish anything GDPS/GFS
don't already cover, so they were left out rather than padded in for
their own sake.

## Confirmed-valid comparisons for the 15 newly added domains

All computed the same way as HRDPS/HRRR: real Section 3 parameters into
`Grib2Projection.getIxIy`, `floor()` for the corner, the fractional
remainder for `buildInterpolatedSampleXML`'s exact bilinear formula, real
corner values from eccodes, compared against eccodes' own nearest-point
reference.

| Domain | Field | Bilinear | eccodes ref | Diff | Nearest dist |
|---|---|---|---|---|---|
| RDPS | 2t | -2.098 C | -2.090 C | 0.008 C | 3.7 km |
| REPS | 2t | -2.021 C | -2.194 C | 0.173 C | 3.5 km |
| HRDPA | APCP6H | 0.000 mm | 0.000 mm | 0.000 mm | 0.8 km |
| RDPA | APCP6H | 0.003 mm | 0.000 mm | 0.003 mm | 3.7 km |
| RDWPS | swh | 0.121 m | 0.122 m | 0.001 m | 0.9 km |
| REFS-AK | 2t | -11.522 C | -11.600 C | 0.077 C | 0.8 km |
| RAP | 2t | 0.546 C | 0.458 C | 0.088 C | 6.1 km (RAP's own grid spacing is ~13.5 km, coarser than the other Lambert domains here) |
| REFS-CONUS | 2t | 0.364 C | 0.335 C | 0.029 C | 0.9 km |
| RRFS | 2t | 0.463 C | 0.310 C | 0.153 C | 0.9 km (a different model run from REFS-CONUS despite sharing its exact grid, so some real model-to-model difference is expected) |
| GDWPS | swh | 1.963 m | 1.944 m | 0.019 m | 0.0 km (exact grid-node hit) |
| GLWU | swh | 0.010 m | 0.010 m | 0.000 m | 0.001 km |
| Lake-Ontario | swh | 0.107 m | 0.104 m | 0.003 m | 0.5 km |
| Lake-Erie | swh | 0.403 m | 0.404 m | 0.0005 m | 0.3 km |
| Lake-Huron-Michigan | swh | 1.101 m | 1.101 m | 0.0007 m | 0.5 km |
| Lake-Superior | swh | 0.743 m | 0.743 m | 0.0001 m | 0.4 km |

Every one of these is small and consistent with the domain's own
resolution and nearest-point distance - no new Finding-2-scale defect
turned up in any of them. HRDPA/RDPA both show a real, valid "no
precipitation" answer (0 mm) rather than a masked/missing one, which is
itself worth confirming: these two aren't just numerically fine, they're
exercising a genuine zero-value case correctly.

## What the tests check

17 `location_*_ring0_bilinearInterpolation_*` tests total in
`Grib2ProjectionTest.java` (the 2 from the original HRDPS/HRRR cross-check
plus these 15), each asserting:
1. `floor(getIxIy(...))` lands on the expected integer grid cell (a
   stability check - if this ever changes, the corner values below would
   need updating too).
2. The bilinear-interpolated ring0 value, using real eccodes corner data
   and the function's own fractional remainder, is within an honest
   tolerance (set just above each domain's measured difference above - see
   each test's own assertion message) of eccodes' independent reference
   value.

Run for real via `./test/run_pure_tests_offline.sh`: 98 passed, 0 failed,
1 skipped (the already-documented Mercator gap), 2026-12-12.
