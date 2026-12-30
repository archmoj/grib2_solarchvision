# Cross-decoder agreement: 5 decoders, 7 domains, 2026-12-13/14 data

Answers, with a permanent test and CI job rather than only a chat
transcript, the question: *"does grib2_solarchvision agree with other
GRIB2 decoders, not just grib2class, for a real station?"*

This continues (and supersedes, for the domains below) the ad hoc
investigation in `test/grib2_projection_toronto_crosscheck.md`, which
pre-dates the 2026-12-13 sample refresh and the Finding 2 / Earth-radius
fixes. The numbers for HRDPS and HRRR were regenerated after both
fixes; GDPS, GFS, RAP, IFS and RDPA were added afterward, to cover every
GRIB2 Data Representation Template and map projection this project
decodes, not just the two domains that happened to be checked first.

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
cross-checked against grib2class v2.5.1's own, separately-implemented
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
| wgrib2 | not obtainable in the sandbox this investigation ran in; **3.8.0** via conda-forge, pinned in CI | NOAA/NCEP | independent reference decoder - confirmed agreeing with the others on every CI run since 2026-12-13 |
| grib2class | **2.5.1**, exact match of this repo's own sibling project's current npm release | this project's own JS port | non-independent 4th check (ring0 interpolation + ring1 corners) |
| netCDF-Java | **5.11.0** (`edu.ucar:cdm-core`/`edu.ucar:grib`, resolved from Unidata's own Nexus) | Unidata | independent reference decoder - ring1 corners and (for HRDPS/HRRR/GDPS/GFS/RAP) ring0, CI-confirmed 2026-12-14 for all 7 domains (see "netCDF-Java" below) |

Pins differ slightly between what was hand-run once in this
investigation (eccodes/GDAL versions available in this sandbox) and what
`.github/workflows/cross-decoder-agreement.yml` pins via conda-forge -
conda-forge and PyPI track separate release cadences for the same
project. The CI job's pins are the ones that matter going forward, since
that job re-runs this check on every push.

## Position: floor(ix, iy) corner

`Grib2Projection.getIxIy(lon, lat, grid)` resolves each domain's own
station to:

| Domain | Station | floor(ix) | floor(iy) |
| --- | --- | --- | --- |
| HRDPS | Toronto Pearson | 1752 | 364 |
| HRRR | Toronto Pearson | 1377 | 767 |
| GDPS | Toronto Pearson | 1869 | 891 |
| GFS | Toronto Pearson | 1121 | 185 |
| RAP | Toronto Pearson | 342 | 205 |
| IFS | Toronto Pearson | 401 | 185 |
| RDPA | Vancouver | 379 | 490 |

(eccodes' and GDAL's own *nearest grid point* search independently land
one cell further for several of these - expected and not a discrepancy:
`floor()` here picks the corner ring0/ring1 interpolate *from*, which is
a different, equally valid question from "which single vertex is
closest". RDPA uses Vancouver, not Toronto Pearson, because Toronto
Pearson's own 4 nearest grid points all read exactly 0 precipitation for
this file's valid time - a real reading, not a bug (the grid overall
ranges 0-82mm, 75% of points nonzero) - but a less diagnostic value for
confirming the decode path actually ran. IFS's own Lo1 is exactly 180,
which `App.java`'s own parse flips to -180
(`if (this.Lo1 == 180) this.Lo1 = -180;`), so unlike every other domain
here, the station longitude passed to `getIxIy()` is native
(-79.630833), not +360 - IFS's own Lo1/Lo2 span -180..179.75, not
0..359.x.)

## HRDPS (rotated lat/lon, Template 5.40 JPEG 2000)

Ring1 corners (`(ix0,iy0)`, `(ix0+1,iy0)`, `(ix0,iy0+1)`, `(ix0+1,iy0+1)`):

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.658448 | 43.680276 | 2.329 | 2.329 | 2.329 |
| 1 | -79.630984 | 43.669836 | 2.863 | 2.863 | 2.863 |
| 2 | -79.643976 | 43.700192 | 3.507 | 3.507 | 3.507 |
| 3 | -79.616504 | 43.689748 | 4.182 | 4.182 | 4.182 |

Ring0 (bilinear estimate at the exact station coordinate):

| Source | Value (C) |
| --- | --- |
| This project's own Java bilinear (hand-replicated in Python, matches `Grib2Geodesy`/`Grib2Projection` formulas) | 3.142 |
| grib2class `ringSamples()` | 3.142 |

## HRRR (Lambert conformal, Template 5.3 complex packing)

Ring1 corners:

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class (C) |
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
| grib2class `ringSamples()` | 2.884 |

## GDPS, GFS, RAP, IFS, RDPA (added 2026-12-14)

Verified against eccodes, GDAL and grib2class (where used), the same
tools and pinned versions listed above. Now enforced the same way as
HRDPS/HRRR: `cross-decoder-agreement.yml` re-runs this check on every
push.

### GDPS (regular lat/lon, Template 5.40 JPEG 2000)

Ring1 corners (Toronto Pearson):

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.650024 | 43.649994 | 3.888 | 3.888 | 3.888 |
| 1 | -79.5 | 43.649994 | 4.588 | 4.588 | 4.588 |
| 2 | -79.650024 | 43.800003 | 3.088 | 3.088 | 3.088 |
| 3 | -79.5 | 43.800003 | 2.988 | 2.988 | 2.988 |

Ring0:

| Source | Value (C) |
| --- | --- |
| This project's own Java bilinear (`Grib2Projection.getIxIy()`, run standalone - see below) | 3.817 |
| grib2class `ringSamples()` | 3.817 |

### GFS (regular lat/lon, Template 5.3 complex packing + spatial differencing)

Ring1 corners (Toronto Pearson):

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.75 | 43.75 | 4.755 | 4.755 | 4.755 |
| 1 | -79.5 | 43.75 | 5.635 | 5.635 | 5.635 |
| 2 | -79.75 | 43.5 | 6.905 | 6.905 | 6.905 |
| 3 | -79.5 | 43.5 | 7.415 | 7.415 | 7.415 |

Ring0:

| Source | Value (C) |
| --- | --- |
| This project's own Java bilinear | 5.753 |
| grib2class `ringSamples()` | 5.753 |

### RAP (Lambert conformal, Template 5.40 JPEG 2000)

Ring1 corners (Toronto Pearson):

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.703809 | 43.660739 | 2.024 | 2.024 | 2.024 |
| 1 | -79.545833 | 43.647721 | 3.024 | 3.024 | 3.024 |
| 2 | -79.685886 | 43.774997 | 1.649 | 1.649 | 1.649 |
| 3 | -79.527728 | 43.761973 | 2.024 | 2.024 | 2.024 |

Ring0:

| Source | Value (C) |
| --- | --- |
| This project's own Java bilinear | 2.341 |
| grib2class `ringSamples()` | 2.341 |

Getting RAP's own ring0 literal right required running
`Grib2Projection.getIxIy()`/`getLonLat()` standalone (`javac`/`java`,
no Gradle - `Grib2Projection.java`/`Grib2Geodesy.java` are dependency-
free, see `app/libs/README.md`'s own description of that same technique
used for the JJ2000 jar trims) against RAP's real Lambert conformal
parameters, rather than approximating the bilinear fraction from
lon/lat proportions - that approximation is exact for a regular lat/lon
grid (GDPS, GFS, IFS) but not for Lambert conformal. Doing this
correctly needed one more of `App.java`'s own quirks: its Lambert
branch scales `Dx`/`Dy` by `0.000001`, the same factor used for every
*angular* field elsewhere in the same parse - since GRIB2's own Lambert
template encodes `Dx`/`Dy` in units of 10⁻³ m, that factor works out to
`Dx`/`Dy` in **kilometres**, not the raw metres eccodes' own
`DxInMetres`/`DyInMetres` report (RAP's real 13545 m becomes `13.545`).

### IFS (regular lat/lon, Template 5.42 CCSDS/AEC)

Ring1 corners (Toronto Pearson):

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.75 | 43.75 | 5.065 | 5.065 | 5.065 |
| 1 | -79.5 | 43.75 | 5.565 | 5.565 | 5.565 |
| 2 | -79.75 | 43.5 | 7.065 | 7.065 | 7.065 |
| 3 | -79.5 | 43.5 | 8.315 | 8.315 | 8.315 |

Ring0:

| Source | Value (C) |
| --- | --- |
| grib2class `ringSamples()` (`ccsdsDecoder`, Template 5.42 support added in grib2class 2.3.0) | 5.995 |

No row for this project's own Java bilinear - `Grib2CrossDecoderAgreementTest`'s
own IFS extraction never computed a ring0 fraction for it (see
"netCDF-Java" below), an unrelated, still-open gap.

### RDPA (rotated lat/lon, Template 5.41 PNG) - ring1 only, Vancouver

Ring1 corners (Vancouver, 49.1939N -123.1844W - see "Position" above
for why not Toronto Pearson):

| Corner | lon | lat | eccodes | GDAL |
| --- | --- | --- | --- | --- |
| 0 | -123.210464 | 49.152324 | 0.0006 | 0.0006 |
| 1 | -123.086568 | 49.191572 | 0.0003 | 0.0003 |
| 2 | -123.270872 | 49.233532 | 0.0078 | 0.0078 |
| 3 | -123.146808 | 49.272852 | 0.0061 | 0.0061 |

Not Celsius - RDPA's own field (`parameterCategory`=1 Moisture,
`parameterNumber`=8; eccodes' default tables report its name as
"unknown" for this originating centre's own local table) is a
precipitation amount, read here exactly as decoded.

No grib2class column, no ring0 row: grib2class's own PNG decode path
(needed for Template 5.41) returned wildly wrong values when checked
directly against this fixture - hundreds (e.g. 511.18, 399.77), where
eccodes/GDAL agree on hundredths (0.0003-0.0078). Position (lon/lat) came
back correct, so this isn't a projection-math issue; it looks like a
real bug in grib2class's own `pngdecoder`-handling or Section 7 payload
assembly for PNG packing, specific to this fixture or to PNG decoding
in general. Worth investigating separately, in the grib2class repo
itself - not blocking here, since RDPA's own ring1-only coverage doesn't
depend on it.

## netCDF-Java (CI-confirmed 2026-12-14)

A fifth source: Unidata's own netCDF-Java, re-deriving both the 4 ring1
corners and the ring0 bilinear estimate via its "Grid Feature Type" API
(`ucar.nc2.dt.grid.GridDataset`) rather than as a CLI subprocess the way
wgrib2/GDAL are invoked from `cross_decoder_agreement.py`. Like
`Grib2CrossDecoderAgreementTest.java`, it locates the ring1 corners via
`Grib2Projection.getIxIy()` (pure geometry, already independently
cross-checked) and reuses the exact same `fracX`/`fracY` for its own
ring0 bilinear blend - but every decoded lon/lat/value going into that
blend comes from netCDF-Java's own decode, not this project's. It
reuses the same corner/value literals already in the tables above for
all 7 domains - no separate expected numbers of its own.

It is a normal part of `app/src/test/java/` and the default `test`
Gradle task: each domain is a single `@Test` method in
`Grib2CrossDecoderAgreementTest.java` that asserts this project's own
decode AND, via two shared helpers (`netcdfJavaRing1Only()`/
`netcdfJavaRing1AndRing0()`), netCDF-Java's independent decode against
the same literal arrays. netCDF-Java decodes through its own, separate
`GridCoordSystem`/`GridDatatype` API, never through
`Grib2Projection`/`GRIB2CLASS` - only the expected literals and the
already cross-decoder-verified `ix0`/`iy0` indices are shared. Unidata's
`edu.ucar:grib` module once collided at the classpath level with this
project's own `grib-4.3.jar` (both defined classes in the same
`ucar.nc2.grib.grib2` package); fixed by trimming `grib-4.3.jar` down to
just the JJ2000 codec classes `App.java` actually needs
(`app/libs/jj2000-grib2-decoder.jar` - see `app/libs/README.md`), which
removes the collision rather than isolating around it.

Runs as part of the normal Gradle `test` task (so also inside
`ci-cd.yml`'s `./gradlew build`) and on its own in
`cross-decoder-agreement.yml`'s `java-cross-decoder-test` job, for all 7
domains.

## Where this is enforced going forward

Both the Java and Python sides do extraction only (decode their own
sources into a CSV) rather than asserting anything themselves; one
shared script then checks all 6 sources against one literal/tolerance
table, so nothing can pass by quietly disagreeing with a different
check's own hardcoded numbers:

- `app/src/test/java/grib2_solarchvision/Grib2CrossDecoderAgreementTest.java` -
  decodes the real committed sample file for each of the 7 domains above
  end-to-end (`GribTestSupport.newApp()`, same pattern as
  `Grib2RealDataDecodeTest.java`), through BOTH this project's own
  decode and Unidata's netCDF-Java (see "netCDF-Java" above), and writes
  the ring1 corner geography/values (and, for HRDPS/HRRR/GDPS/GFS/RAP,
  the ring0 bilinear result) to
  `test/cross_decoder_extractions/java_extraction.csv`. Also keeps a few
  cheap, in-process sanity assertions needing no cross-tool data (grid
  dimensions, floor(ix)/floor(iy)), so a gross regression there still
  fails `ci-cd.yml`'s own `./gradlew build` on every commit, not only
  `cross-decoder-agreement.yml`'s own conda/npm run. Runs as part of the
  normal Gradle `test` task, and on its own in
  `cross-decoder-agreement.yml`'s `cross-decoder-agreement` job (its
  "Java side" steps).
- `.github/scripts/cross_decoder_agreement.py` - re-derives the same
  corners from the same committed sample files via pinned eccodes/GDAL/
  wgrib2/grib2class, writing them to
  `test/cross_decoder_extractions/python_extraction.csv`. Run from the
  same job's "independent-tool side" steps.
- `.github/scripts/compare_cross_decoder_extractions.py` +
  `test/grib2_cross_decoder_expected.json` - the one place both CSVs
  above get checked, against the one shared literal/tolerance table
  (the ring1/ring0 literals this doc's tables above record, machine-
  readable and shared rather than duplicated across the two languages).
  Run from the same `cross-decoder-agreement.yml` job, after both
  extraction steps, catching drift from a future sample refresh or a
  regression in any of the six sources' own output.

If any `test/grib2_samples/*.grib2` fixture used above is refreshed
again, `test/grib2_cross_decoder_expected.json`'s literals, both
extractors' `ix0`/`iy0` floor-index expectations, and this doc's own
tables need regenerating together, the same way
`test/grib2_samples_ground_truth.md` already documents for the other
real-data tests in this suite.

## Wind-derivation cross-check: a deliberately separate sibling (2026-12-27)

The ring1/ring0 cross-decoder check above answers "does an independent
tool agree with this project's decode" for a single stored scalar field.
Wind needs two decoded fields (U, V) run through a rotation step,
checked against a third, independently stored field (native WIND/WDIR)
- not a variant of the ring1/ring0 shape, so it's a separate check
rather than forced into `cross_decoder_agreement.py`/
`compare_cross_decoder_extractions.py`/`grib2_cross_decoder_expected
.json`'s existing schema.

4 real HRDPS stations (chosen across the domain's own ix/iy range, one
of them - Toronto Pearson - reusing the existing `DOMAINS` dict's own
ix0/iy0) are decoded by this project's own code, netCDF-Java, eccodes,
GDAL, wgrib2 and grib2class. GDAL's own GRIB2 driver returns HRDPS's U/V
exactly as stored (grid-relative - HRDPS's own
`resolutionAndComponentFlags` says so), applying no rotation of its
own, so comparing it directly against a naive `atan2(u, v)` would
silently compare the wrong thing on any grid where
`windVectorsAreGridRelative()` is true. To keep the comparison
meaningful, every source's raw `(u, v)` - however each tool decoded it -
is piped through the exact same shared formula, grib2class's own
already-validated `windDerive.deriveWindSpeedDirection`, rather than six
independent rotation implementations:

| Station | u (m/s) | v (m/s) | derived speed (m/s) | derived direction (deg) | native WIND/WDIR |
|---|---|---|---|---|---|
| Toronto Pearson | 3.383044 | 4.812253 | 5.8824 | 242.826-242.848 | 5.900 / 242.900 |
| Montreal Trudeau | 2.408044 | 7.412253 | 7.7936 | 229.961-229.974 | 7.790 / 230.000 |
| Vancouver YVR | -6.766956 | 3.587253 | 7.6590 | 111.032-111.034 | 7.650 / 111.000 |
| Calgary YYC | 1.245544 | 2.012253 | 2.3665 | 212.286-212.293 | 2.370 / 212.200 |

All 6 sources agree on raw U/V to float32's last bit at all 4 stations
(the small direction ranges above are this project's own
`step=1.0f`-fixed rotation vs. grib2class's `step=0.01`-in-double
rotation - both already understood and expected, see
`WindVectorRotationRealDataTest`'s own doc comment), and every source's
derived speed/direction lands within 0.004-0.018 m/s / 0.03-0.09 degrees
of CMC's own independently-stored native WIND/WDIR at every station.

### Where this is enforced

- `app/src/test/java/grib2_solarchvision/Grib2WindDerivationCrossCheckTest.java` -
  decodes the real committed `HRDPS-wind-verify-{UGRD,VGRD}.grib2`
  fixtures through this project's own code and netCDF-Java, derives
  speed/direction via this project's own already-validated rotation,
  writes to `test/cross_decoder_extractions/java_wind_extraction.csv`.
  Runs as part of the normal Gradle `test` task and on its own in
  `cross-decoder-agreement.yml`'s own job.
- `.github/scripts/cross_decoder_wind_agreement.py` - re-derives the
  same 4 stations' speed/direction via pinned eccodes/GDAL/wgrib2/
  grib2class, each raw `(u, v)` piped through grib2class's own
  `windDerive.js` (a Node subprocess, not a second Python rotation
  implementation), writing to
  `test/cross_decoder_extractions/python_wind_extraction.csv`.
- `.github/scripts/compare_wind_derivation_extractions.py` +
  `test/grib2_wind_derivation_expected.json` - the one place both wind
  CSVs get checked: every source's raw `(u, v)` against the group's own
  median (robust to a single bad source, unlike a mean - confirmed by
  deliberately breaking one source while building this check), and
  every source's derived speed/direction against
  `test/grib2_wind_derivation_expected.json`'s native WIND/WDIR
  literals. Run from the same `cross-decoder-agreement.yml` job, after
  both wind-extraction steps. The existing `cross-decoder-extractions`
  artifact upload needs no changes - it already uploads the whole
  `test/cross_decoder_extractions/` directory, so the two new CSVs ride
  along automatically.

If a `HRDPS-wind-verify-*.grib2` fixture is ever refreshed,
`test/grib2_wind_derivation_expected.json`'s `native_speed_ms`/
`native_direction_deg` literals and both extractors' station ix0/iy0
need regenerating together, the same as every other real-data table in
this doc.

## CcsdsDecoder.java: Template 5.42 decode ported to pure Java, libaec dropped (2026-12-27)

`App.java`'s Template 5.42 (CCSDS/AEC) decode no longer calls out to
native libaec via JNA - it now goes through
`app/src/main/java/grib2_solarchvision/CcsdsDecoder.java`, a pure Java
1:1 port of grib2class's own `ccsdsDecoder.js` (the same decoder the
IFS checks above already exercise), following this project's own
"pull pure logic out of `App.java` into its own zero-external-import
file" pattern (see `Grib2NumericCodec.java`/`Grib2RingSelection.java`
and friends, and `test/run_pure_tests_offline.sh`, which
`CcsdsDecoder.java`/`CcsdsDecoderTest.java` were added to).

Validated against the official CCSDS 121B2 reference vector corpus
(vendored at `test/ccsds_vectors/`, exercised by `CcsdsDecoderTest.java`
- all bit-exact), a bit-exact SHA-256 comparison of `IFS.grib2`'s full
decoded `DataValues[0]` array against the native-libaec path it
replaces, and the unchanged `Grib2CrossDecoderAgreementTest` IFS case
(still agrees with netCDF-Java/eccodes/GDAL/wgrib2/grib2class per the
IFS section above).

`App.java` itself no longer depends on libaec/JNA/native code for any
GRIB2 decode. `libaec-jna`/`libaec-native` are **not** fully gone from
the project, though: they remain `testImplementation`-only dependencies
in `app/build.gradle`, needed purely for netCDF-Java's own independent
Template 5.42 decode inside `Grib2CrossDecoderAgreementTest`'s IFS
cross-check - a different decoder than this project's own, which is the
point of using it as a cross-check. (This was caught the hard way once:
removing both lines entirely passed locally, because the sandbox
happened to have libaec installed as a system package, masking that
`edu.ucar:grib`'s own transitive JNA *binding* classes have no native
`.so` to load without them - only real CI caught the resulting
`RuntimeException: libaec C library not found`. Worth remembering before
ever removing those two lines again.)
