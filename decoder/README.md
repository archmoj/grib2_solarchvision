# grib2_solarchvision decoder

`decoder` is [`grib2_solarchvision`](../README.md)'s own GRIB2 decode
core, as its own Gradle module with **no dependency on Processing,
Guava, slf4j, or any of the `app` module's own fetch/render/export/GUI
code** (see [`build.gradle`](build.gradle)'s own header comment - this
module is deliberately `java-library`, not `application`: it has no main
class and isn't meant to be run on its own, `app` depends on it, not the
other way around). It's the Java-side counterpart to
[`grib2class`](https://github.com/archmoj/grib2class)'s own
dependency-free decode core - in fact the original: `grib2class` is a
direct JS port of this module's own `GRIB2CLASS`.

Checked against four independent decoders - eccodes, GDAL, wgrib2, and
Unidata's netCDF-Java - not just against itself; see
[Testing](#testing) below for the full cross-decoder-agreement setup
and what it's caught.

**This is not a published, cross-package library the way `grib2class`'s
npm package is.** Every class here - `GRIB2CLASS`, `Grib2Projection`,
`Grib2WindDerive`, and the rest - is package-private (no `public`
modifier at all, on the class or its members), deliberately: this
module was extracted out of `app`'s own `App.java` keeping the exact
same `grib2_solarchvision` package name specifically so `app` could go
on calling it unchanged. On a plain classpath (which is how this
project's own Gradle build links the two modules - no Java Platform
Module System involved) that's enough for code compiled into the same
`grib2_solarchvision` package to call straight in, but it also means
there is currently no `import grib2_solarchvision.GRIB2CLASS;` from some
other package `com.example.foo` - every usage example below is written
as code living inside this same package, the way `app`'s own code does,
not as an external consumer. If you want to call this decoder from your
own, differently-named package, the classes/methods actually needed
would need `public` added first.

# Table of contents

-   [What is GRIB2?](#what-is-grib2)
-   [Build](#build)
-   [Usage](#usage)
    -   [Coordinate lookups (`getLonLat`/`getIxIy`)](#coordinate-lookups-getlonlatgetixiy)
-   [Example renders](#example-renders)
    -   [Global models](#global-models)
    -   [CMC regional models](#cmc-regional-models)
    -   [NOAA/NCEP regional models](#noaancep-regional-models)
    -   [Great Lakes wave models](#great-lakes-wave-models)
-   [Station sampling building blocks (`Grib2RingSelection`/`Grib2Geodesy`)](#station-sampling-building-blocks-grib2ringselectiongrib2geodesy)
-   [Deriving wind speed/direction (`Grib2WindDerive`)](#deriving-wind-speeddirection-grib2winddrive)
-   [Contour tracing (`Grib2ContourTrace`)](#contour-tracing-grib2contourtrace)
-   [Supported GRIB2 formats](#supported-grib2-formats)
-   [Module layout](#module-layout)
-   [grib2class and the full app](#grib2class-and-the-full-app)
-   [Testing](#testing)

------------------------------------------------------------------------

## What is GRIB2?

GRIB2 is the second edition of GRIB, a file format for the storage and
transport of gridded meteorological data, such as Numerical Weather
Prediction model output. It's designed to be self-describing, compact
and portable across computer architectures. The GRIB standard was
designed and is maintained by the World Meteorological Organization.
[More info](https://weather.gc.ca/grib/what_is_GRIB_e.html)

## Build

This module is part of the parent project's own Gradle multi-module
build (see [the root README's own Installation section](../README.md#installation)
for cloning) - there's no separate package to install:

```sh
./gradlew :decoder:build
```

builds just this module (compiles `decoder/src/main/java/`, runs its own
test suite, and produces `decoder/build/libs/decoder.jar`), independently
of `app`.

## Usage

```java
package grib2_solarchvision; // same package as GRIB2CLASS itself - see the note above

import java.nio.file.Files;
import java.nio.file.Paths;

byte[] fileBytes = Files.readAllBytes(Paths.get("some-file.grib2"));

GRIB2CLASS grid = new GRIB2CLASS();
grid.fileBytes = fileBytes;
grid.readGrib2Members(1); // 1 for a deterministic model, 21 for GEPS/REPS (see below)

System.out.println(grid.Nx + " " + grid.Ny);     // grid dimensions
System.out.println(grid.La1 + " " + grid.Lo1);   // first grid point's lat/lon
System.out.println(grid.DataValues[0].length);   // decoded data values for member 0
```

`readGrib2Members(int numberOfMembers)` takes the member count as an
explicit argument rather than working it out from the file - `1` for
every deterministic domain this project decodes, `21` for CMC's GEPS/
REPS ensembles (a "20+1" design: 20 perturbed members plus one
unperturbed control run - see the root README's own
[Supported forecast models](../README.md#supported-forecast-models)
table). A missing/masked value decodes to the sentinel
`GRIB2CLASS.FLOAT_undefined` (`2000000000d`), not `NaN` - check against
that constant, not `Double.isNaN`.

No pluggable JPEG2000/PNG/CCSDS decoder options are needed, unlike
`grib2class`'s own `jpeg2000decoder`/`pngdecoder`/`ccsdsDecoder`
constructor options - `readGrib2Members` decodes all of Template 5.3
(complex packing + spatial differencing), 5.40 (JPEG 2000, via a
vendored JJ2000 codec), 5.41 (PNG, via `javax.imageio.ImageIO`) and 5.42
(CCSDS, via [`CcsdsDecoder.java`](src/main/java/grib2_solarchvision/CcsdsDecoder.java))
natively - see [Supported GRIB2 formats](#supported-grib2-formats) below.

### Coordinate lookups (`getLonLat`/`getIxIy`)

For "what's the real lon/lat of grid point (ix,iy)" or "which grid index
is closest to this coordinate," with no interpolation involved, the
grid's own coordinate transform
([`Grib2Projection.java`](src/main/java/grib2_solarchvision/Grib2Projection.java))
is available directly, given a `GridConfig` built from the decoded
grid's own Section 3 fields (deliberately the same field names
`GRIB2CLASS` itself uses, so there's no ambiguity translating between
them):

```java
Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
  grid.TypeOfProjection,
  grid.La1, grid.Lo1, grid.La2, grid.Lo2,
  grid.Nx, grid.Ny,
  grid.SouthLon, grid.SouthLat, grid.Rotation,
  grid.LaD, grid.LoV, grid.Dx, grid.Dy,
  grid.ScanX, grid.ScanY, grid.PCF,
  grid.FirstLatIn, grid.SecondLatIn
);

double[] lonLat = Grib2Projection.getLonLat(0, 0, g); // [lon, lat] of grid point (0,0)

double[] ixIy = Grib2Projection.getIxIy(-79.630833, 43.676667, g); // [ix, iy] (fractional - not rounded or snapped)
int ix = (int) Math.round(ixIy[0]);
int iy = (int) Math.round(ixIy[1]);
double nearest = grid.DataValues[0][iy * grid.Nx + ix]; // nearest grid point's raw value
```

`getIxIy`'s own input is forgiving regardless of projection - pass
longitude in either -180..180 or native 0-360 and it normalizes
internally. `getLonLat`'s *output* convention is uniform across every
projection type: always -180..180, regardless of what convention a
grid's own `Lo1`/`Lo2` happen to be stored in - confirmed for Plain
Lat/Lon (`TypeOfProjection 0`), Rotated Lat/Lon (`1`), Mercator (`10`),
Polar Stereographic (`20`), and Lambert Conformal (`30`) alike (see
[`Grib2ProjectionTest.java`](src/test/java/grib2_solarchvision/Grib2ProjectionTest.java)).

## Example renders

Real output from
[`Grib2ImageRenderSamplesTest`](src/test/java/grib2_solarchvision/Grib2ImageRenderSamplesTest.java)
(see [Testing](#testing) below) - each domain's own real sample file in
[`test/grib2_samples/`](../test/grib2_samples/), decoded with this
module and plotted with
[`Grib2BasicPlotRender`](src/test/java/grib2_solarchvision/Grib2BasicPlotRender.java)'s
small red/white/blue colorscale, one pixel per grid point, at full
native resolution. Click a thumbnail for the full-size original. Each
one also doubles as a pixel-perfect regression baseline - see
[`../test/image/README.md`](../test/image/README.md).

### Global models

<table>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/GDPS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/GDPS.render.png" width="390"></a><br><sub>GDPS</sub></td>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/GDWPS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/GDWPS.render.png" width="390"></a><br><sub>GDWPS</sub></td>
</tr>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/GEFS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/GEFS.render.png" width="390"></a><br><sub>GEFS</sub></td>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/GEPS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/GEPS.render.png" width="390"></a><br><sub>GEPS</sub></td>
</tr>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/GFS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/GFS.render.png" width="390"></a><br><sub>GFS</sub></td>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/IFS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/IFS.render.png" width="390"></a><br><sub>IFS</sub></td>
</tr>
</table>

### CMC regional models

<table>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/HRDPA.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/HRDPA.render.png" width="390"></a><br><sub>HRDPA</sub></td>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/HRDPS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/HRDPS.render.png" width="390"></a><br><sub>HRDPS</sub></td>
</tr>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/RDPA.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/RDPA.render.png" width="390"></a><br><sub>RDPA</sub></td>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/RDPS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/RDPS.render.png" width="390"></a><br><sub>RDPS</sub></td>
</tr>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/RDWPS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/RDWPS.render.png" width="390"></a><br><sub>RDWPS</sub></td>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/REPS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/REPS.render.png" width="390"></a><br><sub>REPS</sub></td>
</tr>
</table>

### NOAA/NCEP regional models

<table>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/HRRR.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/HRRR.render.png" width="390"></a><br><sub>HRRR</sub></td>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/RAP.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/RAP.render.png" width="390"></a><br><sub>RAP</sub></td>
</tr>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/REFS-AK.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/REFS-AK.render.png" width="390"></a><br><sub>REFS-AK</sub></td>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/REFS-CONUS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/REFS-CONUS.render.png" width="390"></a><br><sub>REFS-CONUS</sub></td>
</tr>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/RRFS.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/RRFS.render.png" width="390"></a><br><sub>RRFS</sub></td>
<td></td>
</tr>
</table>

### Great Lakes wave models

<table>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/Lake-Erie.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/Lake-Erie.render.png" width="390"></a><br><sub>Lake Erie</sub></td>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/Lake-Huron-Michigan.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/Lake-Huron-Michigan.render.png" width="390"></a><br><sub>Lake Huron-Michigan</sub></td>
</tr>
<tr>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/Lake-Ontario.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/Lake-Ontario.render.png" width="390"></a><br><sub>Lake Ontario</sub></td>
<td align="center"><a href="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/Lake-Superior.render.png"><img src="https://raw.githubusercontent.com/archmoj/grib2_solarchvision/refs/heads/master/test/image/baseline/Lake-Superior.render.png" width="390"></a><br><sub>Lake Superior</sub></td>
</tr>
</table>

## Station sampling building blocks (`Grib2RingSelection`/`Grib2Geodesy`)

Most real uses actually want the forecast *at a named place* - a city,
an airport, a project site - not the raw grid. Unlike `grib2class`'s own
single ready-to-call `ringSamples()` function, this module exposes the
*building blocks* rather than one bundled convenience: the full
station-sampling pipeline (bilinear-blend-vs-nearest-corner-vs-circular-
mean selection by parameter type, the actual ring1/ring2 point geometry,
and the XML writing) still lives in `app`'s own
`App.exportRunSamplesXML` - see the root README's own
[Output format](../README.md#output-format) and
[Why `dist_ring=0`/`1`/`2`...](../README.md#why-dist_ring012-instead-of-a-plain-nearest-point)
sections for the full story and the cross-decoder verification behind
it.

What *is* here, pulled out specifically so it's independently
unit-testable:

-   [`Grib2RingSelection.java`](src/main/java/grib2_solarchvision/Grib2RingSelection.java) -
    the ring-inclusion decision itself: `wantsRing1(stationKm)`,
    `wantsRing2(stationKm, isEnsemble)`, and `ringPointCount(stationKm,
    isEnsemble)` - whether a `stationAndNearbyPoints+=km,...` request
    gets 1 point (ring0 only), 5 (ring0+ring1), or 13
    (ring0+ring1+ring2), including the ensemble-domain cap (ring2 stays
    off on GEPS/REPS regardless of `km`, since each ring2 point there
    already costs ~21 samples).
-   [`Grib2Geodesy.java`](src/main/java/grib2_solarchvision/Grib2Geodesy.java) -
    `distLonLat`, `bearingBetween`, `destinationPoint` - great-circle
    distance/bearing/destination, the general-purpose geodesy
    `Grib2Projection`'s own map-projection math does *not* use (that
    uses `GRIB2_SPHERE_RADIUS_KM`, GRIB2's own specified sphere radius
    for projected grids, kept deliberately separate from this file's
    `EARTH_RADIUS_KM`, a different generic mean-radius value - mixing
    the two would introduce a real, if small, geometric scale error).

## Deriving wind speed/direction (`Grib2WindDerive`)

A decoded wind field only ever gives you U/V components (`windU`/
`windV`) - eastward/northward, or grid-relative, depending on the
message's own `ResolutionAndComponentFlags` - never speed/direction
directly. [`Grib2WindDerive.java`](src/main/java/grib2_solarchvision/Grib2WindDerive.java)
is this project's own decoder-module counterpart of `grib2class`'s
`windDerive.js` - same three operations, same formulas, same
meteorological "blowing FROM" direction convention:

-   `windVectorsAreGridRelative(flagBitNumbers)` - reads a decoded
    grid's own `Flag_BitNumbers` to say whether its U/V components need
    rotating before they mean anything in compass terms. Read per
    message, never assumed from the domain name - the same message
    shape can publish either convention depending on the producer.
-   `gridRelativeToEarthRelativeWind(gridConfig, ix, iy, u, v)` -
    rotates one grid-relative `(u, v)` sample into earth-relative
    `(u, v)` (east, north), returned as a `double[]{u, v}`. Works for
    any projection `Grib2Projection.getLonLat` supports, with no
    per-projection special-casing: it measures the true compass bearing
    of a tiny step in the grid's own local "+y" direction via
    `Grib2Geodesy.bearingBetween` - that's exactly the angle to rotate
    by at that point.
-   `deriveWindSpeedDirection(gridConfig, flagBitNumbers, ix, iy, u, v)` -
    the one function most callers want: rotates only when
    `windVectorsAreGridRelative` says to, then returns a
    `double[]{speed, direction}` - speed in the same units as `u`/`v`
    (m/s for CMC/NOAA's own `UGRD`/`VGRD`), direction in degrees
    (0-360, meteorological convention).

This is exactly the fix [`App.java`'s own arrow-drawing loop](../app/src/main/java/grib2_solarchvision/App.java)
needed this project's own wind-arrow rendering for (a real bug:
grid-relative vectors were being drawn as if already earth-relative on
a rotated-grid domain) - and, independently, verified against real
data: CMC's HRDPS domain also publishes real `WIND`/`WDIR` fields of its
own (alongside `UGRD`/`VGRD`), and decoding those and comparing them
point-for-point against what `deriveWindSpeedDirection` computes from
that same run's `UGRD`/`VGRD` alone matches CMC's own published numbers
to within GRIB2 packing precision (see
[`Grib2WindDeriveTest.java`](src/test/java/grib2_solarchvision/Grib2WindDeriveTest.java)
and its own real fixtures,
[`test/grib2_samples/HRDPS-wind-verify-*.grib2`](../test/grib2_samples/)).

## Contour tracing (`Grib2ContourTrace`)

[`Grib2ContourTrace.java`](src/main/java/grib2_solarchvision/Grib2ContourTrace.java)
is a pure, rendering-free marching-squares implementation -
`traceCell(threshold, v00, v10, v11, v01, p00, p10, p11, p01)` returns
the line segment(s), if any, where a requested threshold crosses one
grid cell's own 4 corner values. Coordinate-space agnostic (works
equally for grid-index positions or real screen-pixel positions, so the
same function serves both a raw-grid export and a zoomed/panned on-screen
render), and the decoder-module counterpart of `grib2class`'s own
`traceContourCell` (part of its `postprocess.js`) - `app`'s own isoline
overlay (`App.drawContourOverlay`, the `layers+=NAME|threshold,...` CLI
syntax) iterates grid cells and calls this once per cell/threshold.

## Supported GRIB2 formats

Verified directly against this module's own section-decoding code (not
assumed) - the grid types (Section 3) and packing types (Section 5,
"Data Representation Template") `GRIB2CLASS.readGrib2Members` switches
on:

| Supported | Not supported |
| --- | --- |
| Grid: Lat/Lon (Template 3.0), Rotated Lat/Lon (3.1), Mercator (3.10), Polar Stereographic (3.20), Lambert Conformal (3.30) | Grid: Gaussian / rotated / stretched Gaussian (3.40-3.42), and any other grid template |
| Packing: Simple (5.0), Complex (5.2), Complex + spatial differencing (5.3), JPEG2000 (5.40), PNG (5.41), CCSDS recommended lossless compression (5.42) | Packing: any other packing template |

Unlike `grib2class`'s own pure-JS `ccsdsDecoder.js` (an independent,
from-scratch port of the CCSDS 121.0-B-3 algorithm, no native binding),
this module's own CCSDS (5.42) decode path
([`CcsdsDecoder.java`](src/main/java/grib2_solarchvision/CcsdsDecoder.java))
wraps the real C `libaec` via `LibAec`/`AecStream`, a native JNA binding
- see [`CcsdsDecoderTest.java`](src/test/java/grib2_solarchvision/CcsdsDecoderTest.java)
for its own verification against real IFS data.

Mercator (3.10) support is checked against real downloaded GRIB2 files
(REFS-HI, REFS-PR - see
[`Grib2ProjectionTest.java`](src/test/java/grib2_solarchvision/Grib2ProjectionTest.java)'s
own `REAL_CORNERS` table) and a real-world-point check against REFS-HI's
own independently-known grid parameters and a reference point near
Hawaii (also in `Grib2ProjectionTest.java`). It only implements the
`Orientation = 0` case (the grid's i axis running due east-west), which
is what every real Mercator GRIB2 product checked while building this
(regional marine/wave models) actually uses.

## Module layout

| File | What it is |
| --- | --- |
| `GRIB2CLASS.java` | The decoder itself - byte parsing, Section 0-7 walking, and the plain/JPEG2000/PNG/CCSDS data-decode branches |
| `Grib2Projection.java` | Forward/inverse coordinate transforms (`getLonLat`/`getIxIy`) for all 5 supported map projections, bundled behind `GridConfig` |
| `Grib2Geodesy.java` | Degree-based trig helpers and great-circle geodesy (`distLonLat`, `bearingBetween`, `destinationPoint`) |
| `Grib2WindDerive.java` | Grid-relative/earth-relative wind rotation and speed/direction derivation |
| `Grib2RingSelection.java` | The `stationAndNearbyPoints+=` ring-inclusion decision (ring0/1/2 point counts) |
| `Grib2ContourTrace.java` | Pure marching-squares cell tracing for isoline/contour overlays |
| `Grib2NumericCodec.java` | Byte/bit-level numeric decode helpers for GRIB2's own octet/bit-array conventions |
| `Grib2DataDecode.java` | GRIB2's standard `Y = (X * 2^E + R) / 10^D` unpacking formula |
| `Grib2Bitmap.java` | Section 6 (Bit-Map Section) unpacking and mask-apply reconstruction |
| `CcsdsDecoder.java` | Template 5.42 (CCSDS) Section 7 payload decode, via a native `libaec` (JNA) binding |
| `Grib2MathUtil.java` | Small pure numeric utilities (`roundTo`, `isInside`) |
| `Grib2Format.java` | Processing-compatible `nf`/`binary` display-string formatting (for fields like `ParameterNameAndUnit` that are set from these) |
| `Grib2TimeFormat.java` | Calendar arithmetic for a run's valid/forecast time (`formatYYYYMMDDHH`, month/year/leap-year rollovers) |
| `Grib2XmlUtil.java` | XML escaping and the `"Name(unit)"` display-string split used by the exported XML |
| `Grib2DebugTrace.java` | Optional console decode-trace output (`printMore()`-style), no effect on any decoded value |

## grib2class and the full app

This module is the decoder half of the parent project - see the root
README's own
[This project and grib2class](../README.md#this-project-and-grib2class)
section for the fuller three-way comparison (this decoder module,
`grib2class`'s own JS port, and the full `app` module's desktop
GUI/CLI/pipeline built on top of it). In short: `grib2class` ports this
exact decode core to run anywhere JavaScript does (a browser tab, a
Node script); `app` adds the ensemble/level/time overlays, solar
derivation, live data fetching, rendering, and automated export pipeline
that make this a full study tool rather than just a parser. Both
`grib2class` and this module get checked against the same independent
decoders (see [Testing](#testing) below), so picking a decoder over the
other is a question of what you're building, not which one to trust.

## Testing

```sh
./gradlew :decoder:test
```

runs this module's own unit test suite (JUnit 5), independently of
`app`'s.

-   [`Grib2RealDataDecodeTest.java`](src/test/java/grib2_solarchvision/Grib2RealDataDecodeTest.java) -
    decode checks against real GRIB2 files, one per packing template
    this project's real domains actually use (5.3/5.40/5.41/5.42),
    verified against values independently computed with ECMWF's eccodes
    Python library reading the exact same committed files.
-   [`Grib2CrossDecoderAgreementTest.java`](src/test/java/grib2_solarchvision/Grib2CrossDecoderAgreementTest.java) -
    this project's own decode and projection math extracted alongside
    Unidata's netCDF-Java reading the same real files, compared against
    four independent decoders (eccodes, GDAL, wgrib2, netCDF-Java) in
    [`.github/scripts/compare_cross_decoder_extractions.py`](../.github/scripts/compare_cross_decoder_extractions.py) -
    see that script's own doc comment and
    [`test/grib2_cross_decoder_agreement.md`](../test/grib2_cross_decoder_agreement.md)
    for the full story.
-   [`Grib2ImageRenderSamplesTest.java`](src/test/java/grib2_solarchvision/Grib2ImageRenderSamplesTest.java) -
    the pixel-level regression pipeline behind [Example renders](#example-renders)
    above - see [`../test/image/README.md`](../test/image/README.md).
-   `CcsdsDecoderTest.java` - bit-exact verification against the
    official CCSDS 121B2 reference test vectors
    ([`test/ccsds_vectors/`](../test/ccsds_vectors/)), plus the real IFS
    end-to-end round trip `Grib2RealDataDecodeTest.java` also covers.
-   Every other `*Test.java` here targets one of the dependency-free
    files in [Module layout](#module-layout) above directly - the same
    "pull a small, pure piece of logic out into its own file and test
    that directly" pattern the root README's own
    [Testing](../README.md#testing) section describes for `app`.

See the root README's own [Testing](../README.md#testing) section for
`app`'s own test suite, and `./run_test.sh` at the repository root for
running both modules' suites together with coverage.
