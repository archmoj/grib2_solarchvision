# Cross-decoder agreement: Toronto Pearson, 5 decoders, 2026-12-13 data

Answers, with a permanent test and CI job rather than only a chat
transcript, the question: *"does grib2_solarchvision agree with other
GRIB2 decoders, not just grib2class, for a real station?"*

This continues (and supersedes, for the two domains below) the ad hoc
investigation in `test/grib2_projection_toronto_crosscheck.md`, which
pre-dates the 2026-12-13 sample refresh and the Finding 2 / Earth-radius
fixes. The numbers here were regenerated after both fixes, against the
current `test/grib2_samples/HRDPS.grib2` and `HRRR.grib2`.

## What is compared, and why in two separate pieces

**ring1** - the 4 raw grid vertices surrounding Toronto Pearson
(43.676667N, -79.630833W) - is an unambiguous, non-interpolated lookup:
every decoder reads the exact same stored byte at the exact same grid
index. All four tools below are expected to agree on both the real-world
geographic coordinate of each corner AND the decoded value, to float32
precision. This is the "exact match" claim.

**ring0** - the bilinear estimate *at* the station's exact coordinates -
is a different quantity: a value none of eccodes, GDAL or wgrib2 compute
by default for an arbitrary point (they report nearest-point or raw
pixel values, not an on-demand bilinear interpolation). It is instead
cross-checked against grib2class v2.0.0's own, separately-implemented
`ringSamples()` bilinear interpolation, built from the same 4
cross-decoder-verified corners.

grib2class is deliberately never treated as independent ground truth by
itself: it is this project's own JS sibling, sharing the same projection
formulas and historically sharing some of the same bugs (both the
Nx/Ny-vs-(Nx-1)/(Ny-1) divisor bug and the Mercator-unsupported gap -
see `test/finding2_failing_tests.md` and
`test/grib2_projection_ground_truth.md` - affected both projects
identically until checked against eccodes/GDAL). It is included as a
fourth, useful cross-check, never a substitute for the first three.

## Tools and pinned versions

| Tool | Version | Source | Role |
| --- | --- | --- | --- |
| eccodes | 2.50.1 (`eccodeslib` 2.50.0.34) via pip in this investigation; **2.46.0** via conda-forge, pinned in CI | ECMWF | independent reference decoder |
| GDAL | 3.8.4 (apt) in this investigation; **3.13.1** via conda-forge, pinned in CI | OSGeo | independent reference decoder (NOAA degrib heritage, not ECMWF's) |
| wgrib2 | not obtainable in the sandbox this investigation ran in; **3.8.0** via conda-forge, pinned in CI | NOAA/NCEP | independent reference decoder - confirmed agreeing in CI's first run, 2026-12-13 (see "CI confirmation" below) |
| grib2class | **2.0.0**, exact match of this repo's own sibling project's current npm release | this project's own JS port | non-independent 4th check (ring0 interpolation + ring1 corners) |
| netCDF-Java | **5.11.0** (`edu.ucar:cdm-core`/`edu.ucar:grib`, resolved from Unidata's own Nexus) | Unidata | independent reference decoder - ring1 corners and ring0, CI-confirmed 2026-12-14 (see "netCDF-Java" below) |

Pins differ slightly between what was hand-run once in this
investigation (eccodes/GDAL versions available in this sandbox) and what
`.github/workflows/cross-decoder-agreement.yml` pins via conda-forge -
conda-forge and PyPI track separate release cadences for the same
project. The CI job's pins are the ones that matter going forward, since
that job re-runs this check on every push.

## CI confirmation (2026-12-13)

`wgrib2` could not be installed in the sandbox this investigation was
first done in (no apt package, no PyPI/conda distribution available
there), so the numbers below were initially confirmed by eccodes, GDAL
and grib2class only, with wgrib2 left as an open gap pending a CI run.

`.github/workflows/cross-decoder-agreement.yml`'s
`independent-tool-cross-check` job installs wgrib2 3.8.0 via conda-forge
(alongside pinned GDAL and eccodes, and `libgdal-grib`/
`libgdal-jp2openjpeg` - conda-forge's GDAL splits those drivers into
separate plugin packages the plain `gdal` metapackage does not pull in,
unlike the monolithic apt build used in the original investigation) and
runs `.github/scripts/cross_decoder_agreement.py` on every push. **That
job's first run (2026-12-13) confirmed all four sources - eccodes, GDAL,
wgrib2 and grib2class v2.0.0 - agree within tolerance for every ring1
corner and both ring0 estimates, closing the gap.** If a future run
disagrees, that job fails with the tool's own stdout/stderr in the log
(see `cross_decoder_agreement.py`'s `run()` helper) and this doc plus
`Grib2CrossDecoderAgreementTest.java`'s literals need revisiting.

## Position: floor(ix, iy) corner

`Grib2Projection.getIxIy(lon, lat, grid)` resolves Toronto Pearson to:

| Domain | floor(ix) | floor(iy) |
| --- | --- | --- |
| HRDPS | 1752 | 364 |
| HRRR | 1377 | 767 |

(eccodes' and GDAL's own *nearest grid point* search independently land
one cell further at (1753, 364) for HRDPS - expected and not a
discrepancy: `floor()` here picks the corner ring0/ring1 interpolate
*from*, which is a different, equally valid question from "which single
vertex is closest".)

## HRDPS (rotated lat/lon, Template 5.40 JPEG 2000)

Ring1 corners (`(ix0,iy0)`, `(ix0+1,iy0)`, `(ix0,iy0+1)`, `(ix0+1,iy0+1)`):

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class v2.0.0 (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.658448 | 43.680276 | 2.329 | 2.329 | 2.329 |
| 1 | -79.630984 | 43.669836 | 2.863 | 2.863 | 2.863 |
| 2 | -79.643976 | 43.700192 | 3.507 | 3.507 | 3.507 |
| 3 | -79.616504 | 43.689748 | 4.182 | 4.182 | 4.182 |

Ring0 (bilinear estimate at the exact station coordinate):

| Source | Value (C) |
| --- | --- |
| This project's own Java bilinear (hand-replicated in Python, matches `Grib2Geodesy`/`Grib2Projection` formulas) | 3.142 |
| grib2class v2.0.0 `ringSamples()` | 3.142 |

## HRRR (Lambert conformal, Template 5.3 complex packing)

Ring1 corners:

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class v2.0.0 (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.644145 | 43.656672 | 2.727 | 2.7275 | 2.728 |
| 1 | -79.607710 | 43.651487 | 3.540 | 3.540 | 3.540 |
| 2 | -79.636983 | 43.683034 | 2.790 | 2.790 | 2.790 |
| 3 | -79.600534 | 43.677848 | 3.227 | 3.227 | 3.228 |

(Corner 0 and 3 show 0.001 C / 0.0005 C spread - ordinary float32 vs.
float64 rounding noise between toolchains, well within the 0.01 C
tolerance `Grib2CrossDecoderAgreementTest.java` and the 0.05 C tolerance
`cross_decoder_agreement.py` use.)

Ring0:

| Source | Value (C) |
| --- | --- |
| This project's own Java bilinear (hand-replicated in Python) | 2.884 |
| grib2class v2.0.0 `ringSamples()` | 2.884 |

## netCDF-Java (CI-confirmed 2026-12-14)

A fifth source, added after the table and ring1/ring0 sections above
were already confirmed in CI: Unidata's own netCDF-Java, re-deriving
both the 4 ring1 corners and the ring0 bilinear estimate via its "Grid
Feature Type" API (`ucar.nc2.dt.grid.GridDataset`) rather than as a CLI
subprocess the way wgrib2/GDAL are invoked from
`cross_decoder_agreement.py`. Like `Grib2CrossDecoderAgreementTest.java`,
it locates the ring1 corners via `Grib2Projection.getIxIy()` (pure
geometry, already independently cross-checked) and reuses the exact
same `fracX`/`fracY` for its own ring0 bilinear blend - but every
decoded lon/lat/value going into that blend comes from netCDF-Java's own
decode, not this project's. It uses the same corner values and expected
literals already in the HRDPS/HRRR tables above - it does not introduce
new expected numbers, only a new way of re-deriving the existing ones.

It is a normal part of `app/src/test/java/` and the default `test`
Gradle task (no separate source set): an earlier draft put it in its own
isolated `netcdfTest` source set/task, because Unidata's `edu.ucar:grib`
module and this project's own `grib-4.3.jar` (then the jar supplying
`App`'s JPEG 2000 decode path) both defined classes in the same
`ucar.nc2.grib.grib2` package, producing a real
`NoSuchMethodError: Grib2RecordScanner.isValidFile` the first time both
shared a classpath. That was fixed at the root instead: `grib-4.3.jar`
was trimmed down to just the JJ2000 codec classes `App.java` actually
uses (`app/libs/jj2000-grib2-decoder.jar` - see `app/libs/README.md`),
which removed the colliding classes entirely rather than isolating
around them, so this test could move back onto the normal `test`
classpath and recover its `Grib2Projection.getIxIy()` reuse along with
the ring0 check.

Could not be resolved or compiled in the sandbox that wrote it - both
Maven Central and the Unidata repository were unreachable there, the
same class of network restriction `wgrib2` hit in this same
investigation before its own first CI run (see "CI confirmation"
above). **`cross-decoder-agreement.yml`'s `java-cross-decoder-test` job
confirmed it on its first real run (2026-12-14): both
`hrdps_ring1CornersAndRing0_agreeWithNetcdfJava()` and
`hrrr_ring1CornersAndRing0_agreeWithNetcdfJava()` passed**, so all 4
ring1 corners and both ring0 estimates, for both HRDPS and HRRR, are now
independently re-derived and agreeing across eccodes, GDAL, wgrib2 and
netCDF-Java - four unrelated codebases, not just this project's own JS
sibling.

## Where this is enforced going forward

- `app/src/test/java/grib2_solarchvision/Grib2CrossDecoderAgreementTest.java` -
  decodes the real committed `HRDPS.grib2`/`HRRR.grib2` end-to-end
  (`GribTestSupport.newApp()`, same pattern as
  `Grib2RealDataDecodeTest.java`) and asserts the ring1 corner
  geography/values and the ring0 bilinear result against the literals
  above. Runs as part of the normal Gradle `test` task (so also inside
  `ci-cd.yml`'s `./gradlew build`), and on its own in
  `cross-decoder-agreement.yml`'s `java-cross-decoder-test` job.
- `.github/scripts/cross_decoder_agreement.py` +
  `.github/workflows/cross-decoder-agreement.yml`'s
  `independent-tool-cross-check` job - re-derives the same corners from
  the same committed sample files via pinned eccodes/GDAL/wgrib2/
  grib2class on every push, catching drift from a future sample refresh
  or a regression in any of the four tools' own output before it reaches
  this doc or the Java test's literals.
- `app/src/test/java/grib2_solarchvision/Grib2NetcdfJavaCrossCheckTest.java` -
  re-derives the same ring1 corners and ring0 estimate via Unidata's
  netCDF-Java. A normal part of the Gradle `test` task (so also inside
  `ci-cd.yml`'s `./gradlew build`), and alongside
  `Grib2CrossDecoderAgreementTest` in
  `cross-decoder-agreement.yml`'s `java-cross-decoder-test` job. See
  "netCDF-Java (CI-confirmed 2026-12-14)" above.

If `test/grib2_samples/HRDPS.grib2` or `HRRR.grib2` are refreshed again,
both the Java test's literals and this script's `DOMAINS` floor-index
expectations need regenerating together, the same way
`test/grib2_samples_ground_truth.md` already documents for the other
real-data tests in this suite.
