# Image regression tests

`Grib2ImageRenderSamplesTest` (decoder module, run as part of
`./gradlew test`) renders all 22 real sample domains in
`test/grib2_samples/` through `Grib2BasicPlotRender` and pixel-compares
each one against its committed baseline here, to catch an unintended
regression in the decoder (a scan-direction flip, a projection or
packing bug that silently changes the output, etc) - the same idea as
grib2class.js's own `test/imageRenderSamples.test.js` / `test/image/`
pipeline (that project's `test/image/README.md` is the model this one
follows), adapted to plain `java.awt.image.BufferedImage` +
`javax.imageio.ImageIO` instead of `canvas`/`pngjs`/`pixelmatch`.

Unlike the JS pipeline, no pluggable JPEG2000/PNG/CCSDS decoder options
are needed: `GRIB2CLASS` decodes all of Template 5.3 (complex packing),
5.40 (JPEG 2000), 5.41 (PNG) and 5.42 (CCSDS) natively, already
confirmed real-sample-by-real-sample in `Grib2RealDataDecodeTest`.

`Grib2BasicPlotRender` lives in `decoder/src/test/java/` (not
`src/main/`) since nothing in the decoder's own production code needs
it - it is a direct, mechanical port of grib2class.js's own
`test-support/basicPlotRender.js`: each ensemble member's `DataValues`
is independently min/max-normalized to a 0..1 ratio, ratios are
averaged across members, then colored via a small red/white/blue
diverging colorscale (missing values - `GRIB2CLASS.FLOAT_undefined` -
drawn as mid-gray). Needs nothing but a `GRIB2CLASS`'s own decoded
`DataValues`/`Nx`/`Ny` and `Grib2Projection.getLonLat` - no `App.java`,
no Processing, no palette/statistics machinery, which is exactly why
this covers every real domain without the heavier app-side image-test
entanglement `AppContourImageTest`'s own header comment discusses
avoiding.

`Grib2CountMessages` (also decoder test-support) is a direct port of
grib2class.js's own `countGribMessages.js`, needed only because GEPS and
REPS are 21-member ensembles bundled as consecutive GRIB2 messages in
one file - every other real domain is 1 member, and `GRIB2CLASS.
readGrib2Members(int)` itself takes the member count as an explicit
argument rather than working it out from the file.

This pipeline is just as deterministic as the JS one - a plain numeric
decode plus a fixed colorscale, no fonts, no antialiasing, no
GPU-dependent rasterization anywhere in it - so a passing run is
expected to match its baseline **exactly**, pixel for pixel: the
default comparison asserts zero differing pixels, not a tolerance
threshold, and the diff is a plain RGBA-equality check (no
`pixelmatch`-style perceptual tolerance needed, so no new Gradle
dependency either).

- **`baseline/`** - the committed reference PNG per domain, full native
  resolution (one pixel per grid point).
- **`actual/`** - not committed (see `.gitignore`). Written only when a
  domain's fresh render doesn't match its baseline, so there's a real
  file to look at; not cleaned up automatically, but harmless to delete
  between runs.
- **`diff/`** - not committed either. A hand-rolled diff image (opaque
  red where pixels differed, opaque black elsewhere), written alongside
  `actual/` on the same mismatch.
- **`new-baseline/`** - not committed either. The review-ready candidate
  set: exactly the domains that failed (a real pixel mismatch *or* no
  baseline existing yet), each written under the same
  `<domain>.render.png` name `baseline/` itself uses, so the ones worth
  a look drop straight in.

## Reviewing a failure

A missing baseline (a brand new domain) and a notable diff (a real
regression, *or* a rendering change that's actually fine) both make
`Grib2ImageRenderSamplesTest` fail, which is exactly when there's
something worth a human looking at. When that happens, the same test
also writes that domain's fresh render into
`test/image/new-baseline/<domain>.render.png` - named to drop straight
into `test/image/baseline/` once reviewed. Look at the images (and
`diff/` for context on what changed, if a baseline did already exist),
and commit the ones that are actually correct into
`test/image/baseline/` - a bug would otherwise get silently baked in as
"correct" if this weren't reviewed by eye first.

## Updating a baseline on purpose

When a change is expected to change every (or most) render - a real
decode fix, say - reviewing one `new-baseline/` candidate at a time is
more friction than this pipeline's full determinism calls for. Review
the new output in `actual/`/`diff/`/`new-baseline/` from a normal run
first, then regenerate every baseline in one go instead:

```sh
UPDATE_BASELINE=1 ./gradlew :decoder:test --tests "grib2_solarchvision.Grib2ImageRenderSamplesTest"
```

This writes straight to `baseline/<domain>.render.png` instead of
comparing against it (the test still passes either way - this mode is
for deliberately accepting new output, not for detecting a regression).
Review the diff with `git diff --stat test/image/baseline/` and the
images themselves before committing.
