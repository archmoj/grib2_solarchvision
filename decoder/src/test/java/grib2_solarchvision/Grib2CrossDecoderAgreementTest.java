package grib2_solarchvision;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ucar.ma2.Array;
import ucar.nc2.dt.GridCoordSystem;
import ucar.nc2.dt.GridDatatype;
import ucar.nc2.dt.grid.GridDataset;
import ucar.unidata.geoloc.LatLonPoint;

// Cross-decoder EXTRACTION (not assertion - see 2026-12-14 note below) for
// this project's own end-to-end decode (real GRIB2CLASS byte parsing, not
// a hand-picked fixture) and its projection math for a real station,
// decoded here alongside a fourth independent codebase and compared
// against FOUR MORE independently-maintained decoders reading the exact
// same committed test/grib2_samples/ files - not just this project's own
// code checked against itself:
//
//   - eccodes     (ECMWF's official C library, via its Python bindings)
//   - GDAL's own GRIB2 driver (a third, separate codebase with NOAA
//     degrib heritage - not ECMWF's)
//   - wgrib2      (NOAA/NCEP's own reference GRIB2 tool)
//   - netCDF-Java (Unidata's own library, via its in-process "Grid
//     Feature Type" API - ucar.nc2.dt.grid.GridDataset - rather than a
//     CLI subprocess the way wgrib2/GDAL are invoked from
//     .github/scripts/cross_decoder_agreement.py; a fourth genuinely
//     independent codebase, separate from eccodes' C, GDAL's C++ and
//     wgrib2's C, and - unlike grib2class below - not a sibling port of
//     this project's own code either)
//
// grib2class v2.5.0 (this project's own JS sibling port, published on
// npm) is checked too where it supports the domain's own template, as a
// fifth, useful-but-not-independent cross-check: a from-scratch port in
// a different language would not reproduce a Java-specific typo, but it
// shares this project's own forward/inverse projection formulas and
// reasoning, so the two of them quietly agreeing has already produced
// false confidence once before (see test/finding2_failing_tests.md and
// test/grib2_projection_ground_truth.md - both the Nx/Ny-vs-(Nx-1)/
// (Ny-1) divisor bug and the Mercator-unsupported gap were things this
// project and grib2class got equally wrong, until checked against
// eccodes/GDAL). grib2class is therefore never the sole reference for
// anything checked here.
//
// 2026-12-14: this class no longer asserts cross-tool agreement itself.
// It decodes this project's own GRIB2CLASS/Grib2Projection AND
// netCDF-Java's own GridCoordSystem/GridDatatype for each domain below,
// writes what each one found to test/cross_decoder_extractions/
// java_extraction.csv, and stops - it does not compare either source's
// result to a literal, and it does not look at what eccodes/GDAL/
// wgrib2/grib2class found. That comparison now happens in exactly one
// place for ALL SIX sources - this project's own decode, netCDF-Java,
// eccodes, GDAL, wgrib2 and grib2class - against one shared table of
// expected values: .github/scripts/compare_cross_decoder_extractions.py,
// reading test/grib2_cross_decoder_expected.json. Before this split,
// this file and cross_decoder_agreement.py were two separate silos of
// agreement (this file checked its own two in-process sources against
// its own hardcoded literals; that script checked its four tools against
// EACH OTHER, pivoted on eccodes, never against this file's literals at
// all) that could each pass while quietly disagreeing with one another.
// See compare_cross_decoder_extractions.py's own doc comment for the
// full rationale.
//
// What stays here, deliberately NOT moved to the shared comparison
// script, is a small set of cheap, in-process sanity assertions that
// need no cross-tool data at all - grid dimensions (Nx/Ny) and the
// floor(ix)/floor(iy) corner Grib2Projection.getIxIy() resolves the
// station to. A regression in either of those means this project's own
// decode or projection math broke outright, which ci-cd.yml's normal
// `./gradlew build` should still catch on every commit, not just when
// cross-decoder-agreement.yml's own conda/npm environment happens to be
// available.
//
// netCDF-Java was originally its own separate test class
// (Grib2NetcdfJavaCrossCheckTest.java), merged into this one 2026-12-14
// (the same day as the extraction/comparison split above) to stop the
// same ix0/iy0 literals from having to be kept in sync by hand across
// two files on every fixture refresh. The genuine independence that
// matters - each tool decoding the actual bytes through its own,
// separate code path - is unaffected by sharing ix0/iy0 or by writing to
// a shared extraction file: netCDF-Java's own corner lon/lat still comes
// from its own GridCoordSystem.getLatLon(), and its own corner value
// from its own GridDatatype.readDataSlice(), never from this project's
// Grib2Projection/GRIB2CLASS output. A real decode disagreement in
// either tool still shows up, just as a mismatch in the shared
// comparison script rather than as an assertion failure inline here.
// What IS intentionally shared, because it is pure, already
// independently-tested geometry rather than anything being
// cross-checked here: Grib2Projection.getIxIy()'s own fracX/fracY (see
// Grib2ProjectionTest) and the bilinear() blend itself.
//
// Coverage, by domain and template (see test/grib2_cross_decoder_agreement.md
// for the full methodology, numbers and known gaps):
//
//   HRDPS (rotated lat/lon, Template 5.40 JPEG 2000)    - ring1 + ring0, all 6 sources, Toronto Pearson
//   HRRR  (Lambert conformal, Template 5.3)             - ring1 + ring0, all 6 sources, Toronto Pearson
//   GDPS  (regular lat/lon, Template 5.40 JPEG 2000)    - ring1 + ring0, all 6 sources, Toronto Pearson
//   GFS   (regular lat/lon, Template 5.3)               - ring1 + ring0, all 6 sources, Toronto Pearson
//   RAP   (Lambert conformal, Template 5.40 JPEG 2000)  - ring1 + ring0, all 6 sources, Toronto Pearson
//   IFS   (regular lat/lon, Template 5.42 CCSDS/AEC)    - ring1 + ring0 as of grib2class 2.3.0, all 6
//                                                          sources, Toronto Pearson (grib2class had no
//                                                          Template 5.42 decoder before that release - see
//                                                          cross_decoder_agreement.py's own DOMAINS comment)
//   RDPA  (rotated lat/lon, Template 5.41 PNG)          - ring1 only, project+eccodes+GDAL+wgrib2+netCDF-Java,
//                                                          Vancouver (Toronto Pearson's own 4 nearest points
//                                                          all read exactly 0 precipitation for this file's
//                                                          valid time - a real reading, not a bug, per
//                                                          the grid-wide 0-82mm/75%-nonzero distribution -
//                                                          but Vancouver's genuinely nonzero corners give
//                                                          a more diagnostic value-agreement check)
//
// RDPA is ring1-only; IFS used to be too, for a reason that no longer
// holds, and neither one is a Lambert/rotated-grid math limitation (RAP
// proves that math reproduces correctly: see below):
//
//   - IFS: WAS ring1-only because grib2class had no Template 5.42
//     (CCSDS/AEC) decoder at all, so there was no independent bilinear
//     implementation to check a ring0 literal against. grib2class 2.3.0
//     added one (see ccsdsDecoder.js and the "Pin bump: grib2class
//     2.2.0 -> 2.3.0" entry in grib2_cross_decoder_agreement.md), so
//     cross_decoder_agreement.py now extracts IFS's ring0 through it
//     too - this Java test's own IFS extraction below is unaffected
//     (it never called grib2class in the first place; only the Python
//     side's DOMAINS/use_grib2class config and
//     grib2_cross_decoder_expected.json's ring0_value changed).
//   - RDPA: grib2class's own PNG decode path (Template 5.41) returned
//     wildly wrong values when checked outside this suite - hundreds,
//     where eccodes/GDAL/wgrib2 all agree on hundredths - a real bug in
//     grib2class's own code (since fixed upstream as of v2.0.1, but
//     this suite still has no independent ring0 literal for RDPA to
//     check against, so it stays ring1-only). RDPA's ring1 extraction
//     below is cross-checked against eccodes/GDAL/wgrib2/netCDF-Java
//     only, not grib2class.
//
// Getting RAP's and GDPS/GFS's own ring0 right (Lambert conformal and
// regular lat/lon respectively) required actually running
// Grib2Projection.getIxIy()/getLonLat() against each domain's real
// decoded grid parameters - not approximating the bilinear fraction
// from lon/lat proportions, which only happens to be exact for a
// regular lat/lon grid. Doing that surfaced two of App.java's own
// grid-parsing quirks that these new domains exercise for the first
// time in this suite: IFS's Lo1 of exactly 180 gets flipped to -180
// (see App.java's own `if (this.Lo1 == 180) this.Lo1 = -180;"), and
// RDPA's Lo2 (48.99) being numerically less than its Lo1 (306.14) gets
// +360'd (`if (this.Lo2 < this.Lo1) this.Lo2 += 360;`) so the grid's
// own longitude span is interpreted correctly across the antimeridian.
// Both are exercised correctly by the literals in the shared comparison
// JSON.
//
// Two different kinds of question are checked, deliberately kept
// separate:
//
//   ring1 (the 4 raw grid vertices surrounding the station - the same
//   points a real `stationAndNearbyPoints+=-1,...` export would return
//   alongside ring0) is an unambiguous, non-interpolated lookup: every
//   decoder is reading the exact same stored byte at the exact same
//   grid index, so they must agree on both the real-world geography AND
//   the decoded value, to float32 precision. This is the genuinely
//   "exact match" claim.
//
//   ring0 (the bilinear estimate AT the station's exact coordinates) is
//   NOT compared against eccodes/GDAL/wgrib2 directly - none of them
//   perform bilinear interpolation at an arbitrary point by default, so
//   there is no independent ring0 number from those three to check
//   against. It's instead cross-checked against grib2class's own,
//   separately-implemented bilinear interpolation (ringSamples.js) and
//   netCDF-Java's own independently-decoded corners run through the
//   same bilinear() blend here, built from the same 4
//   cross-decoder-verified corners - different codebases combining the
//   same independently-known inputs the same documented way.
//
// See test/grib2_cross_decoder_agreement.md for the exact commands,
// pinned tool versions, and raw output every number in the shared
// comparison JSON was read from. The .github/workflows/cross-decoder-
// agreement.yml CI workflow re-derives these same numbers on its own
// (pinning wgrib2, GDAL and eccodes via conda-forge, grib2class via npm,
// and netCDF-Java via Maven), so a future change to a
// test/grib2_samples/*.grib2 fixture - or a regression in any of these
// six sources' own output - gets caught there, rather than silently
// going stale in test/grib2_cross_decoder_expected.json's own literals
// forever (the same risk test/grib2_samples_ground_truth.md's own
// "regenerate after refreshing samples" note already flags for the
// hand-maintained literals elsewhere in this test suite).
class Grib2CrossDecoderAgreementTest {

  private static final float TORONTO_LAT = 43.676667f;
  private static final float TORONTO_LON = -79.630833f;

  // RDPA only - see this class's own doc comment for why Toronto Pearson
  // isn't used there (reads exactly 0 precipitation at this file's valid
  // time - a real but less diagnostic value).
  private static final float VANCOUVER_LAT = 49.1939f;
  private static final float VANCOUVER_LON = -123.1844f;

  private static final String[] RING1_POINTS = { "corner0", "corner1", "corner2", "corner3" };

  // Collected by every @Test method below, written out once by
  // writeExtractionCsv() after all of them have run - a single clean
  // write instead of N methods (whose execution order JUnit does not
  // guarantee) all appending to the same open file handle.
  private static final List<String[]> EXTRACTED_ROWS = Collections.synchronizedList(new ArrayList<>());

  private static void recordRow (String domain, String source, String point, String metric, float value) {
    EXTRACTED_ROWS.add(new String[] { domain, source, point, metric, Float.toString(value) });
  }

  private static Path realSamplePath (String domainName) throws IOException {
    String relativeName = "grib2_samples/" + domainName + ".grib2";
    String[] candidates = {
      "test/" + relativeName,
      "../test/" + relativeName,
      "../../test/" + relativeName,
    };
    for (String candidate : candidates) {
      Path path = Paths.get(candidate);
      if (Files.isRegularFile(path)) {
        return path;
      }
    }
    throw new IOException(
      "Could not find test/grib2_samples/" + domainName + ".grib2 from cwd=" +
      Paths.get("").toAbsolutePath() + " (tried: " + String.join(", ", candidates) + "). " +
      "Run test/download_grib2_samples.sh to (re)fetch the real sample files."
    );
  }

  // Same candidate-prefix search as realSamplePath(), applied to find
  // where "test/" itself resolves from the current working directory
  // (repo root when run via `./gradlew test` from the module dir, or
  // repo root directly if run from there), so the extraction CSV lands
  // next to test/grib2_samples/ regardless of which directory Gradle
  // happens to run this from.
  private static Path extractionOutputDir () throws IOException {
    String[] candidates = { "test", "../test", "../../test" };
    for (String candidate : candidates) {
      if (Files.isDirectory(Paths.get(candidate, "grib2_samples"))) {
        return Paths.get(candidate, "cross_decoder_extractions");
      }
    }
    throw new IOException(
      "Could not locate test/grib2_samples/ from cwd=" + Paths.get("").toAbsolutePath() +
      " to place the extraction CSV next to it."
    );
  }

  @AfterAll
  static void writeExtractionCsv () throws IOException {
    Path dir = extractionOutputDir();
    Files.createDirectories(dir);
    Path outFile = dir.resolve("java_extraction.csv");
    try (PrintWriter pw = new PrintWriter(new FileWriter(outFile.toFile()))) {
      pw.println("domain,source,point,metric,value");
      for (String[] row : EXTRACTED_ROWS) {
        pw.println(String.join(",", row));
      }
    }
    System.out.println("Wrote " + EXTRACTED_ROWS.size() + " extracted rows to " + outFile);
  }

  private static GRIB2CLASS decodeSingleMessage (String domainName) throws IOException {
    GRIB2CLASS grid = new GRIB2CLASS();
    grid.fileBytes = Files.readAllBytes(realSamplePath(domainName));
    grid.readGrib2Members(1);
    return grid;
  }

  // Builds a GridConfig straight from this message's own real, decoded
  // Section 3 fields (grid.La1/Lo1/.../ScanY/PCF - GRIB2CLASS's own
  // field names, deliberately identical to GridConfig's own, same as
  // App's currentGridConfig()), rather than a hand-typed literal
  // GridConfig the way Grib2ProjectionTest's real-domain tests do. That
  // matters here specifically: this test's whole point is extracting
  // this project's own real end-to-end parse (bytes in, Section 3
  // fields out) for comparison against independent decoders, not just
  // its projection math in isolation against parameters a human already
  // copied out of eccodes by hand.
  private static Grib2Projection.GridConfig gridConfigOf (GRIB2CLASS grid) {
    // Grib2Projection is double now too (2026-12, alongside
    // Grib2Geodesy/Grib2MathUtil/Grib2RingSelection/Grib2WindDerive - see
    // Grib2Projection's own header comment), so GRIB2CLASS's own double
    // fields plug in directly, no narrowing cast needed.
    return new Grib2Projection.GridConfig(
      grid.TypeOfProjection,
      grid.La1, grid.Lo1, grid.La2, grid.Lo2,
      grid.Nx, grid.Ny,
      grid.SouthLon, grid.SouthLat, grid.Rotation,
      grid.LaD, grid.LoV, grid.Dx, grid.Dy,
      grid.ScanX, grid.ScanY, grid.PCF,
      grid.FirstLatIn, grid.SecondLatIn
    );
  }

  private static float bilinear (float v00, float v10, float v01, float v11, float fracX, float fracY) {
    return v00 * (1 - fracX) * (1 - fracY)
         + v10 * fracX * (1 - fracY)
         + v01 * (1 - fracX) * fracY
         + v11 * fracX * fracY;
  }

  // readDataSlice's own index order is (t, z, y, x) - see
  // GridDatatype's own javadoc - and a negative index there means "all
  // of this dimension," so x/y must both be >= 0 to pin a single point.
  private static float celsiusAt (GridDatatype grid, int x, int y) throws IOException {
    Array data = grid.readDataSlice(0, 0, y, x);
    return (float) (data.getDouble(0) - 273.15);
  }

  // Same as celsiusAt() but without the Kelvin->Celsius conversion -
  // RDPA's own field is a precipitation amount, not a temperature.
  private static float rawValueAt (GridDatatype grid, int x, int y) throws IOException {
    Array data = grid.readDataSlice(0, 0, y, x);
    return (float) data.getDouble(0);
  }

  // ---- HRDPS (rotated lat/lon, Template 5.40 JPEG 2000) ----

  @Test
  void hrdps_extractsRing1CornersAndRing0ForProjectAndNetcdfJava () throws IOException {
    GRIB2CLASS grid = decodeSingleMessage("HRDPS");
    assertEquals(2540, grid.Nx);
    assertEquals(1290, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0);
    float fracY = (float) (ixIy[1] - iy0);
    // Every independent decoder resolves Toronto Pearson to this exact
    // same floor()'d corner (eccodes' and GDAL's own "nearest grid
    // point" search both land one cell further, at (1753,364) - see
    // test/grib2_cross_decoder_agreement.md for why that's expected and
    // not a discrepancy: floor() here picks the corner ring1/ring0
    // interpolate FROM, not the single nearest vertex). Kept as a hard
    // assertion - it needs no cross-tool data, just this project's own
    // Grib2Projection math staying consistent with itself.
    assertEquals(1752, ix0, "floor(ix)");
    assertEquals(364, iy0, "floor(iy)");

    double[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] decodedCelsius = new float[4];
    for (int i = 0; i < 4; i++) {
      float lon = (float) (lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0]);
      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      decodedCelsius[i] = (float) (grid.DataValues[0][iy * grid.Nx + ix] - 273.15);
      recordRow("HRDPS", "project", RING1_POINTS[i], "lon", lon);
      recordRow("HRDPS", "project", RING1_POINTS[i], "lat", (float) lonLat[i][1]);
      recordRow("HRDPS", "project", RING1_POINTS[i], "value", decodedCelsius[i]);
    }

    float ring0Celsius = bilinear(
      decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY
    );
    recordRow("HRDPS", "project", "ring0", "value", ring0Celsius);

    netcdfJavaExtract("HRDPS", ix0, iy0, fracX, fracY, false);
  }

  // ---- HRRR (Lambert conformal, Template 5.3 complex packing) ----

  @Test
  void hrrr_extractsRing1CornersAndRing0ForProjectAndNetcdfJava () throws IOException {
    GRIB2CLASS grid = decodeSingleMessage("HRRR");
    assertEquals(1799, grid.Nx);
    assertEquals(1059, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0);
    float fracY = (float) (ixIy[1] - iy0);
    assertEquals(1377, ix0, "floor(ix)");
    assertEquals(767, iy0, "floor(iy)");

    double[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] decodedCelsius = new float[4];
    for (int i = 0; i < 4; i++) {
      float lon = (float) (lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0]);
      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      decodedCelsius[i] = (float) (grid.DataValues[0][iy * grid.Nx + ix] - 273.15);
      recordRow("HRRR", "project", RING1_POINTS[i], "lon", lon);
      recordRow("HRRR", "project", RING1_POINTS[i], "lat", (float) lonLat[i][1]);
      recordRow("HRRR", "project", RING1_POINTS[i], "value", decodedCelsius[i]);
    }

    float ring0Celsius = bilinear(
      decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY
    );
    recordRow("HRRR", "project", "ring0", "value", ring0Celsius);

    // test/grib2_cross_decoder_expected.json widens HRRR's own
    // "netcdf_value_tolerance" to 0.02 C (vs. the usual 0.01): this
    // domain's own cross_decoder_agreement.py table already documents
    // corner 0/3 showing a 0.001-0.0005 C spread between eccodes, GDAL
    // and grib2class (ordinary float32 vs. float64 rounding noise
    // between toolchains), so netCDF-Java is given the same breathing
    // room there rather than a tolerance tuned to only the tools already
    // measured.
    netcdfJavaExtract("HRRR", ix0, iy0, fracX, fracY, false);
  }

  // ---- GDPS (regular lat/lon, Template 5.40 JPEG 2000) ----

  @Test
  void gdps_extractsRing1CornersAndRing0ForProjectAndNetcdfJava () throws IOException {
    GRIB2CLASS grid = decodeSingleMessage("GDPS");
    assertEquals(2400, grid.Nx);
    assertEquals(1201, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0);
    float fracY = (float) (ixIy[1] - iy0);
    assertEquals(1869, ix0, "floor(ix)");
    assertEquals(891, iy0, "floor(iy)");

    double[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] decodedCelsius = new float[4];
    for (int i = 0; i < 4; i++) {
      float lon = (float) (lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0]);
      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      decodedCelsius[i] = (float) (grid.DataValues[0][iy * grid.Nx + ix] - 273.15);
      recordRow("GDPS", "project", RING1_POINTS[i], "lon", lon);
      recordRow("GDPS", "project", RING1_POINTS[i], "lat", (float) lonLat[i][1]);
      recordRow("GDPS", "project", RING1_POINTS[i], "value", decodedCelsius[i]);
    }

    float ring0Celsius = bilinear(
      decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY
    );
    recordRow("GDPS", "project", "ring0", "value", ring0Celsius);

    netcdfJavaExtract("GDPS", ix0, iy0, fracX, fracY, false);
  }

  // ---- GFS (regular lat/lon, Template 5.3 complex packing + spatial differencing) ----

  @Test
  void gfs_extractsRing1CornersAndRing0ForProjectAndNetcdfJava () throws IOException {
    GRIB2CLASS grid = decodeSingleMessage("GFS");
    assertEquals(1440, grid.Nx);
    assertEquals(721, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0);
    float fracY = (float) (ixIy[1] - iy0);
    assertEquals(1121, ix0, "floor(ix)");
    assertEquals(185, iy0, "floor(iy)");

    double[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] decodedCelsius = new float[4];
    for (int i = 0; i < 4; i++) {
      float lon = (float) (lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0]);
      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      decodedCelsius[i] = (float) (grid.DataValues[0][iy * grid.Nx + ix] - 273.15);
      recordRow("GFS", "project", RING1_POINTS[i], "lon", lon);
      recordRow("GFS", "project", RING1_POINTS[i], "lat", (float) lonLat[i][1]);
      recordRow("GFS", "project", RING1_POINTS[i], "value", decodedCelsius[i]);
    }

    float ring0Celsius = bilinear(
      decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY
    );
    recordRow("GFS", "project", "ring0", "value", ring0Celsius);

    netcdfJavaExtract("GFS", ix0, iy0, fracX, fracY, false);
  }

  // ---- RAP (Lambert conformal, Template 5.40 JPEG 2000) ----

  @Test
  void rap_extractsRing1CornersAndRing0ForProjectAndNetcdfJava () throws IOException {
    GRIB2CLASS grid = decodeSingleMessage("RAP");
    assertEquals(451, grid.Nx);
    assertEquals(337, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0);
    float fracY = (float) (ixIy[1] - iy0);
    assertEquals(342, ix0, "floor(ix)");
    assertEquals(205, iy0, "floor(iy)");

    double[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] decodedCelsius = new float[4];
    for (int i = 0; i < 4; i++) {
      float lon = (float) (lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0]);
      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      decodedCelsius[i] = (float) (grid.DataValues[0][iy * grid.Nx + ix] - 273.15);
      recordRow("RAP", "project", RING1_POINTS[i], "lon", lon);
      recordRow("RAP", "project", RING1_POINTS[i], "lat", (float) lonLat[i][1]);
      recordRow("RAP", "project", RING1_POINTS[i], "value", decodedCelsius[i]);
    }

    float ring0Celsius = bilinear(
      decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY
    );
    recordRow("RAP", "project", "ring0", "value", ring0Celsius);

    netcdfJavaExtract("RAP", ix0, iy0, fracX, fracY, false);
  }

  // ---- IFS (regular lat/lon, Template 5.42 CCSDS/AEC) ----
  //
  // Ring1 only - see this class's own doc comment for why (grib2class
  // doesn't implement Template 5.42 at all, so there's no independent
  // bilinear cross-check for a ring0 literal here - not even
  // netCDF-Java's own corners have anything else to agree with for
  // ring0, so it stays ring1-only here too).

  @Test
  void ifs_extractsRing1CornersForProjectAndNetcdfJava () throws IOException {
    GRIB2CLASS grid = decodeSingleMessage("IFS");
    assertEquals(1440, grid.Nx);
    assertEquals(721, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    // IFS's own Lo1 is exactly 180 - App.java's own parse flips this to
    // -180 (`if (this.Lo1 == 180) this.Lo1 = -180;`), which is why this
    // domain (alone, among this suite's own domains) takes TORONTO_LON
    // directly rather than TORONTO_LON + 360: its own Lo1/Lo2 span
    // -180..179.75, not 0..359.x like every other domain here.
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    assertEquals(401, ix0, "floor(ix)");
    assertEquals(185, iy0, "floor(iy)");

    double[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    for (int i = 0; i < 4; i++) {
      float lon = (float) (lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0]);
      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      float decodedCelsius = (float) (grid.DataValues[0][iy * grid.Nx + ix] - 273.15);
      recordRow("IFS", "project", RING1_POINTS[i], "lon", lon);
      recordRow("IFS", "project", RING1_POINTS[i], "lat", (float) lonLat[i][1]);
      recordRow("IFS", "project", RING1_POINTS[i], "value", decodedCelsius);
    }

    netcdfJavaExtract("IFS", ix0, iy0, null, null, false);
  }

  // ---- RDPA (rotated lat/lon, Template 5.41 PNG) ----
  //
  // Ring1 only, at Vancouver (not Toronto Pearson) - see this class's
  // own doc comment for both reasons: Toronto Pearson genuinely reads 0
  // precipitation here, and grib2class's own PNG decode (needed for an
  // independent ring0 cross-check) has no established ring0 literal to
  // check netCDF-Java's own bilinear estimate against either.

  @Test
  void rdpa_extractsRing1CornersForProjectAndNetcdfJava () throws IOException {
    GRIB2CLASS grid = decodeSingleMessage("RDPA");
    assertEquals(1140, grid.Nx);
    assertEquals(1045, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    double[] ixIy = Grib2Projection.getIxIy(VANCOUVER_LON + 360, VANCOUVER_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    assertEquals(379, ix0, "floor(ix)");
    assertEquals(490, iy0, "floor(iy)");

    double[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    for (int i = 0; i < 4; i++) {
      float lon = (float) (lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0]);
      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      // Not Celsius - RDPA's own field (parameterCategory=1 Moisture,
      // parameterNumber=8; eccodes' default tables report its name as
      // "unknown" for this originating centre's own local table) is a
      // precipitation amount, read here exactly as decoded, same units
      // eccodes/GDAL/wgrib2/netCDF-Java agree on.
      float decodedValue = (float) grid.DataValues[0][iy * grid.Nx + ix];
      recordRow("RDPA", "project", RING1_POINTS[i], "lon", lon);
      recordRow("RDPA", "project", RING1_POINTS[i], "lat", (float) lonLat[i][1]);
      recordRow("RDPA", "project", RING1_POINTS[i], "value", decodedValue);
    }

    netcdfJavaExtract("RDPA", ix0, iy0, null, null, true);
  }

  // ---- shared netCDF-Java plumbing, used by every domain above ----
  //
  // Factored out once (rather than inlined per domain) specifically
  // because it is NOT the thing being cross-checked: every call site
  // above hands it ix0/iy0 (already independently resolved via
  // Grib2Projection/this project's own decode above) and asks netCDF-
  // Java's own, separate API (GridCoordSystem.getLatLon() /
  // GridDatatype.readDataSlice()) for the same 4 corners, recording
  // whatever it finds - a real decode disagreement in netCDF-Java still
  // shows up, as a mismatch in the shared comparison script rather than
  // an assertion failure here. fracX/fracY null means this Java test
  // never computed a bilinear fraction for this domain's own decode
  // (IFS, RDPA - see this class's own doc comment), so ring0 is skipped
  // for netCDF-Java here specifically - unrelated to whether some other
  // tool (grib2class, as of 2.3.0 for IFS) has its own independent ring0.

  private static void netcdfJavaExtract (
      String domain, int ix0, int iy0, Float fracX, Float fracY, boolean rawNotCelsius
  ) throws IOException {
    GridDataset gds = GridDataset.open(realSamplePath(domain).toString());
    try {
      assertFalse(gds.getGrids().isEmpty(), "netCDF-Java found no grids in " + domain + ".grib2");
      GridDatatype gridVar = gds.getGrids().get(0);
      GridCoordSystem gcs = gridVar.getCoordinateSystem();

      int[] cornerIx = { ix0, ix0 + 1, ix0, ix0 + 1 };
      int[] cornerIy = { iy0, iy0, iy0 + 1, iy0 + 1 };
      float[] decodedValues = new float[4];

      for (int i = 0; i < 4; i++) {
        LatLonPoint ll = gcs.getLatLon(cornerIx[i], cornerIy[i]);
        float lon = (float) (ll.getLongitude() > 180 ? ll.getLongitude() - 360 : ll.getLongitude());
        float decodedValue = rawNotCelsius ? rawValueAt(gridVar, cornerIx[i], cornerIy[i]) : celsiusAt(gridVar, cornerIx[i], cornerIy[i]);
        decodedValues[i] = decodedValue;
        recordRow(domain, "netcdfjava", RING1_POINTS[i], "lon", lon);
        recordRow(domain, "netcdfjava", RING1_POINTS[i], "lat", (float) ll.getLatitude());
        recordRow(domain, "netcdfjava", RING1_POINTS[i], "value", decodedValue);
      }

      if (fracX != null && fracY != null) {
        float ring0 = bilinear(decodedValues[0], decodedValues[1], decodedValues[2], decodedValues[3], fracX, fracY);
        recordRow(domain, "netcdfjava", "ring0", "value", ring0);
      }
    } finally {
      gds.close();
    }
  }
}
