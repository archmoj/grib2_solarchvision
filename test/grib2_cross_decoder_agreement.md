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
cross-checked against grib2class v2.4.0's own, separately-implemented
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
| grib2class | **2.4.0**, exact match of this repo's own sibling project's current npm release | this project's own JS port | non-independent 4th check (ring0 interpolation + ring1 corners) |
| netCDF-Java | **5.11.0** (`edu.ucar:cdm-core`/`edu.ucar:grib`, resolved from Unidata's own Nexus) | Unidata | independent reference decoder - ring1 corners and (for HRDPS/HRRR/GDPS/GFS/RAP) ring0, CI-confirmed 2026-12-14 for all 7 domains (see "netCDF-Java" below) |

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

`.github/workflows/cross-decoder-agreement.yml`'s own
`cross-decoder-agreement` job (its "independent-tool side" steps - see
that file's own header comment for the 2026-12-14 merge of what used to
be two separate jobs) installs wgrib2 3.8.0 via conda-forge
(alongside pinned GDAL and eccodes, and `libgdal-grib`/
`libgdal-jp2openjpeg` - conda-forge's GDAL splits those drivers into
separate plugin packages the plain `gdal` metapackage does not pull in,
unlike the monolithic apt build used in the original investigation) and
runs `.github/scripts/cross_decoder_agreement.py` on every push. **That
job's first run (2026-12-13) confirmed all four sources - eccodes, GDAL,
wgrib2 and grib2class (whichever version was pinned at the time - see
the workflow file's own history; this section intentionally doesn't
restate a specific one here, since that run predates several of this
pin's own later bumps) - agree within tolerance for every ring1 corner
and both ring0 estimates, closing the gap.** If a future run disagrees,
that job fails with the tool's own stdout/stderr in the log (see
`cross_decoder_agreement.py`'s `run()` helper) and this doc plus
`Grib2CrossDecoderAgreementTest.java`'s literals need revisiting.

## Pin bump: grib2class 2.0.2 -> 2.0.3 (2026-12-16)

grib2class 2.0.3 was reverified locally against this project's own
`test/grib2_cross_decoder_expected.json` before bumping the pin above
and in `.github/workflows/cross-decoder-agreement.yml`/
`.github/scripts/cross_decoder_agreement.py`: every file
`cross_decoder_agreement.py` actually loads from grib2class
(`grib2class.js`, `ringSamples.js`, `jpeg2000decoder.js`, `info.js`) is
byte-identical between v2.0.1 and v2.0.3 except for one line in
`grib2class.js` (`grib2class_type_valid_time`, 2026-12-15) that corrects
a `TypeOfData` octet-index bug - a metadata field this cross-check never
reads. Running `grib2class_ring0_and_corners()` from a local checkout
against grib2class@2.0.3 for all 5 domains that use it (HRDPS, HRRR,
GDPS, GFS, RAP) reproduced every ring0 value and all 4 ring1 corners
already recorded in `test/grib2_cross_decoder_expected.json`, within
that file's own tolerances (largest observed difference: 0.0005, against
a 0.01 tolerance) - confirming the bump changes no numeric expectation
anywhere in this suite.

## Pin bump: grib2class 2.0.3 -> 2.0.4 (2026-12-24)

grib2class 2.0.4 adds circular-mean (not plain bilinear) interpolation
for wind/wave/current-direction fields, plus nearest-corner (not
bilinear) interpolation for categorical fields, to `ringSamples()`'s own
`distRing=0` sample - the same fix this project's own
`buildInterpolatedSampleXML`/`isCircularDirectionParameter` already got
(see `Grib2Geodesy.bilinearCircularMeanDeg`/`Grib2XmlUtil
.isCircularDirectionNameAndUnit` above). Of the four files
`cross_decoder_agreement.py` actually loads from grib2class
(`grib2class.js`, `ringSamples.js`, `jpeg2000decoder.js`, `info.js`),
only `grib2class.js` and `ringSamples.js` changed between v2.0.3 and
v2.0.4, and both changes are behind field-type checks
(`isCategoricalVariable`/`isCircularDirectionVariable`) that this
cross-check's own field - 2m temperature, `is_temp: true` for every
domain `use_grib2class` applies to (HRDPS, HRRR, GDPS, GFS, RAP) - never
matches: `grib2class.js`'s new `method === "circular"` branch is reached
only when a caller explicitly opts in (this cross-check never does), and
`ringSamples.js`'s ring0 selection falls through to its unchanged plain
bilinear `else` branch for a non-categorical, non-circular parameter
name/unit like `"Temperature(K)"`. Re-running `ringSamples()` locally
against grib2class@2.0.4 for GFS (the one domain with a real sample file
on hand) reproduced `test/grib2_cross_decoder_expected.json`'s exact
recorded corners (4.755/5.635/6.905/7.415 C) and ring0 value (5.753 C,
down to the same float32 bits once converted from the raw Kelvin DataValues)
- confirming, together with the diff-based reasoning above for the other
4 domains, that this bump changes no numeric expectation anywhere in
this suite.

## Pin bump: grib2class 2.0.4 -> 2.0.7 (2026-12-25)

grib2class fixes a JPEG2000 decode bug in `vendor/jpeg2000/jpx.js`: the
decoder hardcoded a 16-bit output buffer regardless of a component's own
declared precision, silently truncating (mod 65536) any field packed at
more than 16 bits/value. **Both 2.0.5 and 2.0.6 are skipped here
deliberately**, for two different reasons: the version actually published
to npm as `grib2class@2.0.5` does not contain the fix at all (confirmed
directly against the published tarball), despite an earlier draft of this
entry assuming it would; `2.0.6` does contain a fix, but only checks
`components[0].precision` rather than the max precision across all
components, and drops the `multipleComponentTransform` gate a different,
earlier in-repo draft of the fix had used. `2.0.7` restores that broader,
multi-component-safe form - checking every component's own declared
precision, and leaving a transformed multi-component image at the
original, narrower buffer rather than risk mis-sizing it - so this
project's pin jumps straight from `2.0.4` to `2.0.7` rather than stopping
at either intermediate release.

None of this affects what this project's own cross-check actually sees:
every GRIB2 JPEG2000 field grib2class (or this project) has ever
encountered is single-component (one band of data, never a multi-band
color image), and for a single-component image `components[0].precision`
and the max across all components are the same value by construction, and
`multipleComponentTransform` is never set (there is nothing to transform
between). The two forms of the fix - and un-fixed 2.0.4, for fields under
the 16-bit threshold - are only capable of disagreeing for a genuinely
multi-component image, which is also why this bump changes no numeric
expectation anywhere in this suite regardless of which npm release
actually carries it.

Of the three domains this cross-check routes through `jpeg2000decoder`
(HRDPS, GDPS, RAP - GDPS/GFS/HRRR are not all JPEG2000, see the table
above), none are affected by the bug itself: their 2m-temperature fields
are packed at 16, 12 and 10 bits/value respectively (confirmed via each
sample's own `NumberOfBitsUsedForEachPackedValue`), all under the 16-bit
threshold the bug required. Decoding all three domains with
grib2class@2.0.7's `jpx.js` swapped in locally reproduced byte-identical
`DataValues` against grib2class@2.0.4 (0 differing elements across
2,882,400 / 3,276,600 / 151,987 points) - confirming, as with the prior
two bumps, that this one changes no numeric expectation anywhere in this
suite.

## Pin bump: grib2class 2.0.7 -> 2.1.0 (2026-12-26)

grib2class 2.1.0 is almost entirely a demo/browser-side release (a local
drag-pan/scroll-zoom view, a globe overlay, URL-state plumbing for its
GitHub Pages demo, and two new files - `postprocess.js`, `describe.js` -
of rendering/description helpers for that demo). The only change inside
`grib2class.js` itself is additive: two new lazy-getter subpath exports,
`require("grib2class").postprocess`/`.describe`, added to the tail of
`module.exports` alongside the existing `.ringSamples`/`.jpeg2000decoder`
getters, so the demo can reach them without a second require path. No
existing line of `grib2class.js` changed.

Of the files `cross_decoder_agreement.py`'s inline Node driver actually
loads - `grib2class.js`, `ringSamples.js`, `jpeg2000decoder.js`, and (via
`grib2class.js`'s own top-of-file requires) `info.js`, `nf0.js`,
`logger.js`, plus (via `jpeg2000decoder.js`) `vendor/jpeg2000/jpx.js` -
every single one is byte-identical between v2.0.7 and v2.1.0 except for
that one additive block at the end of `grib2class.js`. Unlike the prior
two bumps, this isn't a case of a changed line sitting behind a field-type
guard this cross-check's own fields never trigger (2.0.3 -> 2.0.4) or a
decode-path fix this cross-check's own bit depths never reach (2.0.4 ->
2.0.7) - there is no changed decode-path line at all to reason about. No
re-run against a local checkout was needed to confirm this bump changes
no numeric expectation anywhere in this suite; the diff itself already
shows there is nothing in it capable of doing so.

## Pin bump: grib2class 2.1.0 -> 2.2.0 (2026-12-26)

grib2class 2.2.0 adds a new `windDerive.js` module (derives wind
speed/direction from decoded `UGRD`/`VGRD` grids, for that project's own
scheduled-render pipeline - unrelated to anything this repo's cross-check
touches) and a new `trigDeg.js` module that factors the degree-based
trig helpers (`sinDeg`/`cosDeg`/`tanDeg`/`asinDeg`/`atanDeg`/`atan2Deg`)
`grib2class.js` and `ringSamples.js` each used to define as their own
private, hand-duplicated copies, out into one shared file both now
`require()` instead. Also a third new lazy-getter subpath export,
`require("grib2class").windDerive`, added the same way `.postprocess`/
`.describe` were in the 2.1.0 bump above.

Of the files `cross_decoder_agreement.py`'s inline Node driver actually
loads - `grib2class.js`, `ringSamples.js`, `jpeg2000decoder.js`, and (via
`grib2class.js`'s own top-of-file requires) `info.js`, `nf0.js`,
`logger.js`, plus (via `jpeg2000decoder.js`) `vendor/jpeg2000/jpx.js` -
`jpeg2000decoder.js`, `info.js`, `nf0.js`, `logger.js` and
`vendor/jpeg2000/jpx.js` are byte-identical between v2.1.0 and v2.2.0.
`grib2class.js` and `ringSamples.js` both changed, but only in the
trig-helper extraction described above: each of the six (`grib2class.js`)
or four (`ringSamples.js`, which only ever needed `sinDeg`/`cosDeg`/
`asinDeg`/`atan2Deg`) functions now reads `var sinDeg = trigDeg.sinDeg;`
(etc.) in place of its own `function sinDeg (a) { return Math.sin(a *
Math.PI / 180); }`-style body - same formula, same inputs, same outputs,
just relocated. `grib2class.js`'s own top-of-file requires now also pull
in `trigDeg.js` itself (new in 2.2.0, and now transitively loaded by this
cross-check's driver for the first time), which is nothing more than
those same six function bodies, confirmed identical to the ones they
replace by direct diff against the removed code. No decode path, no
projection formula and no interpolation changed - the diff is scoped
entirely to where six pure trig functions' bodies live, not what they
compute.

Unlike the 2.0.7 -> 2.1.0 bump, this one does touch existing lines
inside `grib2class.js`/`ringSamples.js` (not purely additive), so rather
than rely on that reasoning alone, this was re-run directly: the exact
`ringSamples(g, { name, lon, lat, km: -1 })` call
`grib2class_ring0_and_corners()` above makes, against this repo's own
real `test/grib2_samples/{HRDPS,HRRR,GDPS,GFS,RAP}.grib2` fixtures at the
same Toronto Pearson station, through grib2class@2.1.0 and grib2class@2.2.0
side by side. All 5 domains' ring0 (bilinear) and all 4 ring1 corners
each - lon, lat and value - came back byte-identical (not just
numerically close) between the two versions.

## Pin bump: grib2class 2.2.0 -> 2.3.0 (2026-12-27)

grib2class 2.3.0 adds a decode path for Data Representation Template
5.42 ("Grid point data - CCSDS recommended lossless compression" -
ECMWF's own IFS/AIFS open-data packing) via a new `ccsdsDecoder.js`
module, plus a third lazy-getter subpath export,
`require("grib2class").ccsdsDecoder`, added the same way `.postprocess`/
`.describe`/`.windDerive` were in earlier bumps. It also adds
`describeAttribution()` to `describe.js` (a data-centre credit line for
that project's own demo), a `SCOPE`/`SUPPORTED_FLAGS` pair of
documentation properties on `ccsdsDecoder` itself, and some
keywords/README/demo changes with no decode-path effect at all.

Of the files `cross_decoder_agreement.py`'s inline Node driver actually
loads - `grib2class.js`, `ringSamples.js`, `jpeg2000decoder.js`, and (via
`grib2class.js`'s own top-of-file requires) `info.js`, `nf0.js`,
`logger.js`, plus (via `jpeg2000decoder.js`) `vendor/jpeg2000/jpx.js` -
and the ones `cross_decoder_wind_agreement.py`'s driver additionally
loads - `windDerive.js` - every single one is byte-identical between
v2.2.0 and v2.3.0 except for `grib2class.js` itself. `describe.js`
changed too, but neither driver ever touches `grib2class.describe` (the
lazy getter is never accessed), so that change is unreachable from this
suite regardless of its own content.

`grib2class.js`'s diff is new `else if (this.DataRepresentationTemplateNumber
=== 42)` branches (Section 5 parsing, Section 7 dispatch, and the final
reconstruction formula) added in three existing functions, plus the new
`ccsdsDecoder` getter appended after the existing `.windDerive` one - no
existing line inside any of those three functions' other branches was
touched, only new branches inserted alongside them. None of this suite's
own fixtures use Template 42: `DOMAINS`'s own `decoder` column is
`"jpeg2000"` (HRDPS, GDPS, RAP), `"png"` (RDPA) or `None`/simple-or-complex
packing (HRRR, GFS, IFS) - `IFS` is still pinned `"use_grib2class": False`
precisely because, until this release, grib2class had no Template 5.42
decode at all (see that field's own doc comment above `DOMAINS`). So the
new branches are dead code from this suite's point of view, the same
"nothing in the diff capable of changing an existing numeric expectation"
reasoning as the 2.0.7 -> 2.1.0 bump.

Confirmed directly rather than resting on that reasoning alone: both
drivers' exact inline Node scripts, run side by side against
grib2class@2.2.0 and grib2class@2.3.0 (`npm pack` of each from the
registry). `cross_decoder_agreement.py`'s `ringSamples(g, { name, lon,
lat, km: -1 })` call for all 5 real domains (HRDPS, HRRR, GDPS, GFS, RAP)
at the same Toronto Pearson station came back byte-identical - ring0 and
all 4 ring1 corners, lon/lat/value each. `cross_decoder_wind_agreement.py`'s
raw `(u, v)` reads and `windDerive.deriveWindSpeedDirection()` call came
back byte-identical too, at all 4 real stations (Toronto Pearson,
Montreal Trudeau, Vancouver YVR, Calgary YYC).

Flagged above as new scope, not folded into this version bump - acted on
separately, same day: see "IFS: grib2class now in scope (Template 5.42
decoder added in 2.3.0)" below.

## IFS: grib2class now in scope (Template 5.42 decoder added in 2.3.0)

`IFS`'s `"use_grib2class": False` was never a permanent exclusion - the
DOMAINS comment always framed it as "doesn't implement the Template at
all", a statement about grib2class's own capability, not about this
fixture or this suite's methodology. grib2class 2.3.0 made that
statement false, so `cross_decoder_agreement.py`'s `DOMAINS["IFS"]` now
reads `"decoder": "ccsds", "use_grib2class": True`, and
`grib2class_ring0_and_corners()` gained a third `elif decoder ==
"ccsds":` branch requiring `ccsdsDecoder.js` - identical in shape to the
existing `"jpeg2000"` branch (a bare function reference as the
`ccsdsDecoder` option; the extra Section-5 params `ccsdsDecoder` needs
are supplied by `grib2class.js`'s own dispatch, never by this driver).

Validated directly before wiring it in, not just asserted: the exact
driver code `grib2class_ring0_and_corners("IFS", station, "ccsds",
grib2class_dir)` now runs, exercised against the real published
`grib2class@2.3.0` npm package and this repo's own `IFS.grib2` fixture.
All 4 ring1 corners came back matching
`test/grib2_cross_decoder_expected.json`'s existing `IFS.corners`
literals (themselves eccodes/GDAL/wgrib2-derived, unchanged by this
edit) to 3-decimal Celsius precision - 5.065, 5.565, 7.065, 8.315 -
confirming grib2class's CCSDS decode agrees with this suite's own
pre-established ground truth at this fixture's exact points, not just
with itself. ring0 (bilinear at Toronto Pearson) came back
279.14519651458204 K = 5.99519651458204 C, recorded as `"ring0_value":
5.995` (3-decimal convention, matching every other domain's own
`ring0_value`) in place of the previous `null`.

`test/grib2_cross_decoder_expected.json` also lost `"IFS"` from
`cross_tool_skip_grib2class` (now `["RDPA"]` only) - `compare_cross_
decoder_extractions.py`'s own "grib2class reported data but this domain
is in cross_tool_skip_grib2class" check would otherwise fail the moment
grib2class starts reporting IFS data. Re-ran `compare()` directly (not
just read) against a synthetic extraction built from the real numbers
above: zero IFS-related failures.

This is Python/JSON-only - `Grib2CrossDecoderAgreementTest.java`'s own
IFS extraction (this project's own decode + netCDF-Java) never called
grib2class and is unchanged; only its doc comment was updated to stop
saying grib2class can't decode Template 5.42. netCDF-Java's own ring0
for IFS is still skipped (`netcdfJavaExtract("IFS", ix0, iy0, null,
null, false)` still passes null fracX/fracY) - that's this Java test
never having computed a bilinear fraction for IFS's own decode, an
unrelated, still-open gap, not something this change touches.

## Pin bump: grib2class 2.3.0 -> 2.3.1 (2026-12-27)

grib2class 2.3.1 adds exactly one functional change to `grib2class.js`
itself: for ECMWF-originated messages (`IdentificationOfCentre === 98`)
whose Section 4 is `ParameterCategory 6` (Cloud) and `ParameterNumber`
1/3/4/5 (Total/Low/Medium/High Cloud Cover), decoded values are now
multiplied by 100 after every Data Representation Template's own decode
- the same real-world encoder quirk (ECMWF reports these as a 0-1
fraction despite GRIB2's own table entry saying "(%)") this project's own
`App.java` has long compensated for via `SCALE_PERCENT_LAYERS_ECMWF()`,
now ported to grib2class so its own IFS users get the same correction.
Everything else in the release - `fetchLinks.js`, a new build-pipeline
module for byte-range-fetching individual IFS/CMC/NOAA fields, and the
`build-domain-layers.yml` wiring that consumes it - is grib2class's own
internal CI tooling, confirmed absent from the published npm package
entirely (`npm pack grib2class@2.3.1`'s own file list has no
`fetchLinks.js`/`scripts/`), so it is simply not reachable from this
project's own npm-pinned usage at all.

None of this suite's own domains (`DOMAINS`'s `is_temp` column is always
the only field actually compared) ever reads a Cloud-category field -
HRDPS/HRRR/GDPS/GFS/RAP/IFS all compare dry-bulb temperature
(`ParameterCategory` 0), RDPA compares precipitation (and is pinned
`"use_grib2class": False` regardless) - so the new branch is dead code
from this suite's point of view, on inspection alone, the same
"nothing in the diff capable of changing an existing numeric expectation"
reasoning as the 2.2.0 -> 2.3.0 and 2.0.7 -> 2.1.0 bumps before it.

Confirmed directly, not just reasoned about: `npm pack` of
`grib2class@2.3.0` and `grib2class@2.3.1` from the registry, diffed file
by file - only `grib2class.js`, its pre-built `dist/grib2class.browser*.js`
bundles, and `package.json`'s own version field differ; `ringSamples.js`,
`jpeg2000decoder.js`, `ccsdsDecoder.js`, `windDerive.js`, `info.js`,
`nf0.js`, `logger.js` and `vendor/jpeg2000/jpx.js` are byte-identical.
Both `cross_decoder_agreement.py`'s and `cross_decoder_wind_agreement.py`'s
exact inline Node drivers, run side by side against the two packed
versions, came back byte-identical for every real fixture this suite
uses: all 6 `use_grib2class` domains' ring0 + all 4 ring1 corners
(HRDPS, HRRR, GDPS, GFS, RAP, IFS - lon/lat/value each), and all 4 real
wind-verification stations' raw `(u, v)` reads plus
`windDerive.deriveWindSpeedDirection()` output (Toronto Pearson,
Montreal Trudeau, Vancouver YVR, Calgary YYC).

## Pin bump: grib2class 2.3.1 -> 2.4.0 (2026-12-28)

grib2class 2.4.0 makes two functional changes to `grib2class.js`, both
decode-precision fixes rather than new features: `DataValues` (and the
raw simple/complex-packing unpack buffers feeding it) move from
`Float32Array` to `Float64Array`, so the final physical value is no
longer rounded to float32's ~7 significant digits before being handed
back; and `uNumXI`/`sNumXI` - the general-purpose MSB-first bit-array
assemblers Section 5 uses for packed values, group widths/lengths/
references, and the spatial-differencing first-values/overall-minimum
fields - now assemble via `BigInt` instead of `<<`, the same fix
`uNumX8` already had, because JS's `<<` silently masks its shift to 32
bits and a wide enough packed field (nothing in GRIB2 itself caps it at
32) would otherwise wrap into the wrong value instead of extending past
it.

**Unlike every prior bump in this section, this one is not a no-op for
this project's own cross-check** - it was confirmed, not just reasoned
about, by running the exact same inline Node drivers
`cross_decoder_agreement.py`/`cross_decoder_wind_agreement.py` use,
side by side against `npm pack`-extracted `grib2class@2.3.1` and
`grib2class@2.4.0`:

- All 6 `use_grib2class` domains' ring0 + all 4 ring1 corners (HRDPS,
  HRRR, GDPS, GFS, RAP, IFS): 5 of 6 domains changed in their low-order
  digits (RAP alone came back byte-identical); the largest absolute
  difference across every domain and point was `1.53e-5`, against
  `grib2_cross_decoder_expected.json`'s own tightest `value_tolerance`
  for any of these domains (IFS's `0.0002`) - two orders of magnitude
  of headroom, and far more against the others' `0.01` and the
  `cross_tool_value_tolerance` of `0.05`.
- All 4 real wind-verification stations' raw `(u, v)` reads plus
  `windDerive.deriveWindSpeedDirection()` output (Toronto Pearson,
  Montreal Trudeau, Vancouver YVR, Calgary YYC): the largest absolute
  difference across every station and metric was `9.83e-7`, against
  `grib2_wind_derivation_expected.json`'s tightest tolerance
  (`u_v_tolerance_ms`, `0.001`) - three orders of magnitude of
  headroom, and far more against `speed_tolerance_ms` (`0.05`) and
  `direction_tolerance_deg` (`0.5`).

This is exactly the expected shape of the Float64Array change: it
removes float32 rounding/truncation noise from every value it touches,
so almost everything shifts by a tiny amount in its last few digits
without changing which decoded value is being reported. The `uNumXI`/
`sNumXI` BigInt fix contributes none of this measured difference - none
of the 6 domains above come close to the 32-bit width it guards against
(the widest bit-width this project's own decode ever reaches is
REFS-CONUS at 22 bits, and REFS-CONUS is not one of the `use_grib2class`
domains to begin with) - so it is dead code from this suite's point of
view, the same "nothing in the diff capable of changing an existing
numeric expectation" reasoning as the bumps before it, just for that one
half of this release.

**`GLWU` - the one domain where grib2class's own test suite found this
exact Float64Array change exposes a genuine, separate, pre-existing bug
in Template 3's spatial-differencing reconstruction (the running
cumulative sum overflows to tens of millions for that file's ~8M-point
grid, well past physically plausible wave heights either way) - is not
used anywhere in this project's own cross-check.** It is absent from
both `DOMAINS` (`cross_decoder_agreement.py`) and `STATIONS`
(`cross_decoder_wind_agreement.py`), so that bug, real as it is, has no
way to reach this project's own expectations through this pin.

Confirmed directly, not just reasoned about: `npm pack` of
`grib2class@2.3.1` and `grib2class@2.4.0` from the registry, diffed file
by file - only `grib2class.js`, its pre-built `dist/grib2class.browser*.js`
bundles, and `package.json`'s own version field differ; `ringSamples.js`,
`jpeg2000decoder.js`, `ccsdsDecoder.js`, `windDerive.js`, `info.js`,
`nf0.js`, `logger.js` and `vendor/jpeg2000/jpx.js` are byte-identical.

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

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class v2.0.4 (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.658448 | 43.680276 | 2.329 | 2.329 | 2.329 |
| 1 | -79.630984 | 43.669836 | 2.863 | 2.863 | 2.863 |
| 2 | -79.643976 | 43.700192 | 3.507 | 3.507 | 3.507 |
| 3 | -79.616504 | 43.689748 | 4.182 | 4.182 | 4.182 |

Ring0 (bilinear estimate at the exact station coordinate):

| Source | Value (C) |
| --- | --- |
| This project's own Java bilinear (hand-replicated in Python, matches `Grib2Geodesy`/`Grib2Projection` formulas) | 3.142 |
| grib2class v2.0.4 `ringSamples()` | 3.142 |

## HRRR (Lambert conformal, Template 5.3 complex packing)

Ring1 corners:

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class v2.0.4 (C) |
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
| grib2class v2.0.4 `ringSamples()` | 2.884 |

## GDPS, GFS, RAP, IFS, RDPA (added 2026-12-14)

Verified directly against eccodes, GDAL and grib2class (where used) in
the sandbox that wrote this section - the same tools, same versions
listed above, run by hand rather than through
`cross_decoder_agreement.py`'s own subprocess calls (wgrib2 wasn't
installable there either, same gap HRDPS/HRRR had before their own
first CI run - see "CI confirmation" above). **Not yet confirmed by an
actual run of `cross-decoder-agreement.yml`** - that happens the same
way it did for HRDPS/HRRR's own wgrib2 gap and for netCDF-Java below,
the next time this branch runs in CI.

### GDPS (regular lat/lon, Template 5.40 JPEG 2000)

Ring1 corners (Toronto Pearson):

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class v2.0.4 (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.650024 | 43.649994 | 3.888 | 3.888 | 3.888 |
| 1 | -79.5 | 43.649994 | 4.588 | 4.588 | 4.588 |
| 2 | -79.650024 | 43.800003 | 3.088 | 3.088 | 3.088 |
| 3 | -79.5 | 43.800003 | 2.988 | 2.988 | 2.988 |

Ring0:

| Source | Value (C) |
| --- | --- |
| This project's own Java bilinear (`Grib2Projection.getIxIy()`, run standalone - see below) | 3.817 |
| grib2class v2.0.4 `ringSamples()` | 3.817 |

### GFS (regular lat/lon, Template 5.3 complex packing + spatial differencing)

Ring1 corners (Toronto Pearson):

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class v2.0.4 (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.75 | 43.75 | 4.755 | 4.755 | 4.755 |
| 1 | -79.5 | 43.75 | 5.635 | 5.635 | 5.635 |
| 2 | -79.75 | 43.5 | 6.905 | 6.905 | 6.905 |
| 3 | -79.5 | 43.5 | 7.415 | 7.415 | 7.415 |

Ring0:

| Source | Value (C) |
| --- | --- |
| This project's own Java bilinear | 5.753 |
| grib2class v2.0.4 `ringSamples()` | 5.753 |

### RAP (Lambert conformal, Template 5.40 JPEG 2000)

Ring1 corners (Toronto Pearson):

| Corner | lon | lat | eccodes (C) | GDAL (C) | grib2class v2.0.4 (C) |
| --- | --- | --- | --- | --- | --- |
| 0 | -79.703809 | 43.660739 | 2.024 | 2.024 | 2.024 |
| 1 | -79.545833 | 43.647721 | 3.024 | 3.024 | 3.024 |
| 2 | -79.685886 | 43.774997 | 1.649 | 1.649 | 1.649 |
| 3 | -79.527728 | 43.761973 | 2.024 | 2.024 | 2.024 |

Ring0:

| Source | Value (C) |
| --- | --- |
| This project's own Java bilinear | 2.341 |
| grib2class v2.0.4 `ringSamples()` | 2.341 |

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

### IFS (regular lat/lon, Template 5.42 CCSDS/AEC) - ring1 only

Ring1 corners (Toronto Pearson):

| Corner | lon | lat | eccodes (C) | GDAL (C) |
| --- | --- | --- | --- | --- |
| 0 | -79.75 | 43.75 | 5.065 | 5.065 |
| 1 | -79.5 | 43.75 | 5.565 | 5.565 |
| 2 | -79.75 | 43.5 | 7.065 | 7.065 |
| 3 | -79.5 | 43.5 | 8.315 | 8.315 |

No grib2class column - grib2class v2.0.4 doesn't implement Template
5.42 (CCSDS/AEC) at all, so there's no independent bilinear
implementation to check a ring0 literal against here. No ring0 row,
for the same reason.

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

**Extended to all 7 domains (2026-12-14), CI-confirmed** -
`Grib2NetcdfJavaCrossCheckTest.java` now has `gdps_...()`, `gfs_...()`,
`rap_...()` (ring1 + ring0, same pattern as `hrdps_...()`/`hrrr_...()`),
and `ifs_...()`/`rdpa_...()` (ring1 only, same reasoning as
`Grib2CrossDecoderAgreementTest`'s own `ifs_...()`/`rdpa_...()`: no
independently-established ring0 literal to check netCDF-Java's own
bilinear estimate against). All 7 reuse the exact corner/value literals
already in this doc - no new expected numbers. Written and only
syntax/type-checked against stub classes in the sandbox that added it
(same network gap as before - no access to Maven Central/Unidata's
repository there), including the open question of whether netCDF-Java's
Template 5.42 (CCSDS/AEC, IFS) support - which depends on the
`libaec-jna`/`libaec-native` dependency noted above, not just the base
`edu.ucar:cdm-core`/`grib` jars - and Template 5.41 (PNG, RDPA) support
actually work. **`cross-decoder-agreement.yml`'s
`java-cross-decoder-test` job confirmed all 5 new methods pass on its
first real run**, same day: netCDF-Java decodes GDPS/GFS/RAP/IFS/RDPA
correctly too, not just HRDPS/HRRR.

**Merged into `Grib2CrossDecoderAgreementTest.java` (2026-12-14)** -
this was `Grib2NetcdfJavaCrossCheckTest.java`, a separate test class,
from when it was first added through the "extended to all 7 domains"
paragraph above. By that point its own per-domain literals
(ix0/iy0/expectedLon/expectedLat/expectedCelsius) were a verbatim
duplicate of `Grib2CrossDecoderAgreementTest`'s own - every fixture
refresh meant updating both files in lockstep, by hand, with nothing
enforcing they stayed in sync. Folded into one file: each domain is now
a single `@Test` method that asserts this project's own decode AND (via
two small shared helpers, `netcdfJavaRing1Only()`/
`netcdfJavaRing1AndRing0()`) netCDF-Java's independent decode against
the same literal arrays, declared once. The method names above
(`hrdps_ring1CornersAndRing0_agreeWithNetcdfJava()`, etc.) no longer
exist as such - that assertion now lives inside
`hrdps_ring1CornersAndRing0_agreeWithEccodesGdalWgrib2Grib2classAndNetcdfJava()`
and its siblings. Genuine independence is unaffected by the merge:
netCDF-Java still decodes through its own, separate
`GridCoordSystem`/`GridDatatype` API, never through
`Grib2Projection`/`GRIB2CLASS` - only the expected literals and the
already cross-decoder-verified `ix0`/`iy0` integer indices are shared,
which is what makes the merge safe rather than a shortcut.

## Split into extraction + one shared comparison (2026-12-14)

Until this point, the numbers above were checked in two separate
places that never checked each other: `Grib2CrossDecoderAgreementTest
.java` asserted this project's own decode AND netCDF-Java against its
own hardcoded literals; `cross_decoder_agreement.py` asserted eccodes,
GDAL, wgrib2 and grib2class against *each other* (pivoted on eccodes),
never against the Java side's literals at all. Both could pass while
quietly disagreeing with one another - nothing checked that, say,
eccodes' own corner value actually matched the literal
`Grib2CrossDecoderAgreementTest.java` asserted this project's own
decode against.

Both files now do extraction only - each decodes its own sources
(unchanged: same ix0/iy0, same tools, same real sample files) and
writes what it found to a CSV instead of asserting anything:
`test/cross_decoder_extractions/java_extraction.csv` and
`.../python_extraction.csv`. A new script,
`.github/scripts/compare_cross_decoder_extractions.py`, reads both CSVs
plus a new single source of truth,
`test/grib2_cross_decoder_expected.json` (the ring1/ring0 literals and
tolerances this doc's tables above record, now machine-readable and
shared rather than duplicated across the two languages), and checks
every one of the 6 sources - this project's own decode, netCDF-Java,
eccodes, GDAL, wgrib2, grib2class - against it directly. A real decode
disagreement in any source still fails the run exactly as before; the
difference is that every source is now checked against the same
numbers, not just the ones that happened to share a process.
`Grib2CrossDecoderAgreementTest.java` keeps a few cheap, in-process
sanity assertions that need no cross-tool data at all (grid dimensions,
floor(ix)/floor(iy)), so a gross regression there still fails
`ci-cd.yml`'s own `./gradlew build` on every commit, not only
`cross-decoder-agreement.yml`'s own conda/npm run.

## Where this is enforced going forward

- `app/src/test/java/grib2_solarchvision/Grib2CrossDecoderAgreementTest.java` -
  decodes the real committed sample file for each of the 7 domains above
  end-to-end (`GribTestSupport.newApp()`, same pattern as
  `Grib2RealDataDecodeTest.java`), through BOTH this project's own
  decode and Unidata's netCDF-Java (see "Merged into
  Grib2CrossDecoderAgreementTest.java" above), and writes the ring1
  corner geography/values (and, for HRDPS/HRRR/GDPS/GFS/RAP, the ring0
  bilinear result) to `test/cross_decoder_extractions/
  java_extraction.csv` - see "Split into extraction + one shared
  comparison" above. Runs as part of the normal Gradle `test` task (so
  also inside `ci-cd.yml`'s `./gradlew build`), and on its own in
  `cross-decoder-agreement.yml`'s `cross-decoder-agreement` job (its
  "Java side" steps).
- `.github/scripts/cross_decoder_agreement.py` - re-derives the same
  corners from the same committed sample files via pinned eccodes/GDAL/
  wgrib2/grib2class, writing them to
  `test/cross_decoder_extractions/python_extraction.csv`. Run from
  `.github/workflows/cross-decoder-agreement.yml`'s own
  `cross-decoder-agreement` job (its "independent-tool side" steps -
  this and the Java steps above used to be two separate jobs,
  `java-cross-decoder-test` and `independent-tool-cross-check`, merged
  into one 2026-12-14 for the same reason the two Java test classes
  were: one definition to maintain instead of two, at the cost of
  running sequentially rather than in parallel).
- `.github/scripts/compare_cross_decoder_extractions.py` +
  `test/grib2_cross_decoder_expected.json` - the one place both CSVs
  above get checked, against the one shared literal/tolerance table.
  Run from the same `cross-decoder-agreement.yml` job, after both
  extraction steps, catching drift from a future sample refresh or a
  regression in any of the six sources' own output before it reaches
  this doc or `test/grib2_cross_decoder_expected.json`'s own literals.

If any `test/grib2_samples/*.grib2` fixture used above is refreshed
again, `test/grib2_cross_decoder_expected.json`'s literals, both
extractors' `ix0`/`iy0` floor-index expectations, and this doc's own
tables need regenerating together, the same way
`test/grib2_samples_ground_truth.md` already documents for the other
real-data tests in this suite.

## Wind-derivation cross-check: a deliberately separate sibling (2026-12-27)

`WindVectorRotationRealDataTest`'s full-grid regression caught a real
float32 cancellation bug in `App.gridRelativeToEarthRelativeWind()`'s
finite-difference `step` constant (`0.01f` was too small; retuned to
`1.0f` - see that test's own doc comment for the step-size sweep that
found this). That full-grid check is a strong regression test, but it
only exercises this project's own rotation code against itself - it
can't say whether an *independent* tool, decoding the same raw GRIB2
bytes with its own code, would derive the same wind direction. The
ring1/ring0 cross-decoder check above answers that question for a
single stored scalar field; wind needs two decoded fields (U, V) run
through a rotation step, checked against a third, independently stored
field (native WIND/WDIR) - not a variant of the ring1/ring0 shape, so it
is built as a clearly-named sibling rather than forced into
`cross_decoder_agreement.py`/`compare_cross_decoder_extractions.py`/
`grib2_cross_decoder_expected.json`'s existing schema, the same
"one function, one public home" reasoning behind every other split in
this doc.

4 real HRDPS stations (chosen across the domain's own ix/iy range, one
of them - Toronto Pearson - reusing the existing `DOMAINS` dict's own
ix0/iy0) are decoded by this project's own code, netCDF-Java, eccodes,
GDAL, wgrib2 and grib2class v2.3.0. A real finding from building this
check: GDAL's own GRIB2 driver returns HRDPS's U/V exactly as stored
(grid-relative - HRDPS's own `resolutionAndComponentFlags` says so),
applying no rotation of its own. Comparing GDAL's raw output directly
against a naive `atan2(u, v)` would therefore silently compare the wrong
thing on any grid where `windVectorsAreGridRelative()` is true. To keep
the comparison meaningful, every source's raw `(u, v)` - however each
tool decoded it - is piped through the exact same shared formula,
grib2class's own already-validated `windDerive.deriveWindSpeedDirection`,
rather than six independent rotation implementations:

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

`App.java`'s own Template 5.42 (CCSDS/AEC) decode previously called out
to native libaec via JNA: `implementation 'edu.ucar:libaec-jna:5.9.1'` +
`implementation 'edu.ucar.unidata:libaec-native:1.1.7.0'` in
`app/build.gradle`, and `com.sun.jna.Memory`/`AecStream.create(...)`/
`LibAec.aec_buffer_decode(...)` directly in `App.java`'s Template-42
branch. That native/JNA dependency is now gone, replaced by
`app/src/main/java/grib2_solarchvision/CcsdsDecoder.java` - a pure Java
1:1 port of grib2class's own `ccsdsDecoder.js` (the same decoder this
repo's own grib2class-driven checks above already exercise against IFS),
following this project's own established "pull pure logic out of
App.java into its own zero-external-import file" pattern (see
`Grib2NumericCodec.java`/`Grib2RingSelection.java` and friends, and
`test/run_pure_tests_offline.sh`, which `CcsdsDecoder.java` and its own
`CcsdsDecoderTest.java` were added to).

Validated in layers, each one checked directly rather than assumed from
the one before:

1. **Official CCSDS 121B2 reference vectors.** The same compact,
   structurally diverse 7-case subset of the standard's own published
   test vector corpus that `ccsdsDecoder.test.js` validates the JS
   decoder against (1/9/17/32 bits/sample, RESTRICTED, the low-entropy
   option's two sub-branches including the reference-sample-vs-sub-id
   ordering case, and PAD_RSI) - vendored into this repo at
   `test/ccsds_vectors/` and exercised by `CcsdsDecoderTest.java`. All 7
   decode bit-exact; a truncated-input case throws rather than silently
   zero-padding.
2. **Bit-exact end-to-end comparison against the native path it
   replaces.** Before touching `App.java`, a throwaway test decoded the
   real `IFS.grib2` fixture through the *existing* native-libaec path and
   recorded a SHA-256 over the full 1,038,240-element decoded
   `DataValues[0]` array plus its 4 ring1 corner values. After swapping
   in `CcsdsDecoder.decode(...)`, the same capture was re-run: identical
   SHA-256 (`09dae38940b21bd82247d41cd186b5e86e0e7ea1b23a7a89933b61567
   735b04a`) and identical corners (278.21533, 278.71533, 280.21533,
   281.46533 K) - this is a behavioral no-op from the decoded data's own
   point of view, not just "it compiles".
3. **The real `Grib2CrossDecoderAgreementTest` suite**, IFS case
   included, passes unchanged after the swap - this project's own decode
   now goes through `CcsdsDecoder.java` instead of native libaec, and
   still agrees with netCDF-Java/eccodes/GDAL/wgrib2/grib2class per the
   IFS section above.
4. **The full `./gradlew :app:test` suite**, initially run after removing
   both `libaec-jna`/`libaec-native` lines from `app/build.gradle`
   entirely - which passed locally (217/217), seemingly confirming
   netCDF-Java's own (test-only) Template 5.42 decode, used by
   `Grib2CrossDecoderAgreementTest`'s IFS case, didn't need them either.
   **That conclusion was wrong, and real CI (GitHub Actions) caught it**:
   the same test failed there with `RuntimeException: libaec C library
   not found` - `edu.ucar:grib:5.11.0` (already `testImplementation`)
   transitively pulls in `edu.ucar:libaec-jna:5.11.0` (the JNA *binding*
   classes) but not `edu.ucar.unidata:libaec-native` (the actual native
   `.so` jar), so `LibAec`'s own `<clinit>` has nothing to load unless
   libaec happens to be installed as a system package. It had been, in
   the sandbox this port was developed in (`libaec0` via `dpkg`) - a
   false negative, not a real pass. Reproduced and fixed properly, not
   just reasoned about: temporarily moved that sandbox's own
   `libaec.so.0.1.2` aside to match CI's actual environment, confirmed
   the same `ifs_extractsRing1CornersForProjectAndNetcdfJava()` failure
   reproduced locally, then added `testImplementation
   'edu.ucar:libaec-jna:5.11.0'` + `testImplementation
   'edu.ucar.unidata:libaec-native:1.1.7.0'` back to `app/build.gradle`
   (test-scope only - `App.java` itself still needs neither), confirmed
   the test now passes with the system library still hidden, then
   restored it and re-ran the complete suite (228/228) for good measure.

Net effect: `App.java` no longer depends on libaec/JNA/native code at
all for GRIB2 decode (Templates 5.3/5.40/5.41/5.42 are now all pure
Java) - that part of the original goal holds. But `libaec-jna`/
`libaec-native` are NOT fully gone from the project: they're still
needed, and present, as `testImplementation`-only dependencies, purely
for netCDF-Java's own independent Template 5.42 decode inside
`Grib2CrossDecoderAgreementTest`'s IFS cross-check - a different decoder
than this project's own, which is the entire point of using it as a
cross-check in the first place. `Grib2NumericCodec.java`'s and
`test/fallback-junit/README.md`'s own doc comments (which listed
`libaec-jna` as part of why `App.java` can't be vendored into the
offline pure-test setup) were updated to match - App.java's own
compile-time dependency graph is what they describe, and that part is
accurate.
