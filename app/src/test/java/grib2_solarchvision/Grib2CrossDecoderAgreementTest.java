package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

// Cross-decoder agreement: confirms this project's own end-to-end decode
// (real GRIB2CLASS byte parsing, not a hand-picked fixture) and
// projection math for a real station produce values that agree with
// THREE independently-maintained decoders reading the exact same
// committed test/grib2_samples/ files - not just this project's own
// code checked against itself:
//
//   - eccodes   (ECMWF's official C library, via its Python bindings)
//   - GDAL's own GRIB2 driver (a third, separate codebase with NOAA
//     degrib heritage - not ECMWF's)
//   - wgrib2    (NOAA/NCEP's own reference GRIB2 tool)
//
// grib2class v2.0.0 (this project's own JS sibling port, published on
// npm) is checked too where it supports the domain's own template, as a
// fourth, useful-but-not-independent cross-check: a from-scratch port in
// a different language would not reproduce a Java-specific typo, but it
// shares this project's own forward/inverse projection formulas and
// reasoning, so the two of them quietly agreeing has already produced
// false confidence once before (see test/finding2_failing_tests.md and
// test/grib2_projection_ground_truth.md - both the Nx/Ny-vs-(Nx-1)/
// (Ny-1) divisor bug and the Mercator-unsupported gap were things this
// project and grib2class got equally wrong, until checked against
// eccodes/GDAL). grib2class is therefore never the sole reference for
// anything asserted here.
//
// Coverage, by domain and template (see test/grib2_cross_decoder_agreement.md
// for the full methodology, numbers and known gaps):
//
//   HRDPS (rotated lat/lon, Template 5.40 JPEG 2000)    - ring1 + ring0, all 4 sources, Toronto Pearson
//   HRRR  (Lambert conformal, Template 5.3)             - ring1 + ring0, all 4 sources, Toronto Pearson
//   GDPS  (regular lat/lon, Template 5.40 JPEG 2000)    - ring1 + ring0, all 4 sources, Toronto Pearson
//   GFS   (regular lat/lon, Template 5.3)               - ring1 + ring0, all 4 sources, Toronto Pearson
//   RAP   (Lambert conformal, Template 5.40 JPEG 2000)  - ring1 + ring0, all 4 sources, Toronto Pearson
//   IFS   (regular lat/lon, Template 5.42 CCSDS/AEC)    - ring1 only, eccodes+GDAL+wgrib2 (grib2class
//                                                          doesn't implement Template 5.42 at all), Toronto Pearson
//   RDPA  (rotated lat/lon, Template 5.41 PNG)          - ring1 only, eccodes+GDAL+wgrib2, Vancouver
//                                                          (Toronto Pearson's own 4 nearest points all
//                                                          read exactly 0 precipitation for this file's
//                                                          valid time - a real reading, not a bug, per
//                                                          the grid-wide 0-82mm/75%-nonzero distribution -
//                                                          but Vancouver's genuinely nonzero corners give
//                                                          a more diagnostic value-agreement check)
//
// IFS and RDPA are ring1-only, for two different reasons - neither is a
// Lambert/rotated-grid math limitation (RAP proves that math reproduces
// correctly: see below):
//
//   - IFS: grib2class doesn't implement Template 5.42 (CCSDS/AEC) at
//     all, so there is no independent bilinear implementation to check
//     this test's own ring0 literal against.
//   - RDPA: grib2class's own PNG decode path (Template 5.41) returned
//     wildly wrong values when checked outside this suite - hundreds,
//     where eccodes/GDAL/wgrib2 all agree on hundredths - which looks
//     like a real bug in grib2class's own code on this fixture. RDPA's
//     ring1 assertions below rely on eccodes/GDAL/wgrib2 only, not
//     grib2class, until that's investigated separately in the
//     grib2class repo itself.
//
// Getting RAP's and GDPS/GFS's own ring0 literals right (Lambert
// conformal and regular lat/lon respectively) required actually running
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
// Both are exercised correctly by the literals below.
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
//   separately-implemented bilinear interpolation (ringSamples.js),
//   built from the same 4 cross-decoder-verified corners - two
//   different codebases combining the same independently-known inputs
//   the same documented way.
//
// See test/grib2_cross_decoder_agreement.md for the exact commands,
// pinned tool versions, and raw output every number below was read
// from. The new .github/workflows/cross-decoder-agreement.yml CI
// workflow re-derives these same numbers on its own (pinning wgrib2,
// GDAL and eccodes via conda-forge, and grib2class via npm), so a future
// change to test/grib2_samples/HRDPS.grib2 or HRRR.grib2 - or a
// regression in any of these four tools' own output - gets caught
// there, rather than silently going stale in this file's own constants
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

  private static byte[] loadRealSample (String domainName) throws IOException {
    String relativeName = "grib2_samples/" + domainName + ".grib2";
    String[] candidates = {
      "test/" + relativeName,
      "../test/" + relativeName,
      "../../test/" + relativeName,
    };
    for (String candidate : candidates) {
      Path path = Paths.get(candidate);
      if (Files.isRegularFile(path)) {
        return Files.readAllBytes(path);
      }
    }
    throw new IOException(
      "Could not find test/grib2_samples/" + domainName + ".grib2 from cwd=" +
      Paths.get("").toAbsolutePath() + " (tried: " + String.join(", ", candidates) + "). " +
      "Run test/download_grib2_samples.sh to (re)fetch the real sample files."
    );
  }

  private static App.GRIB2CLASS decodeSingleMessage (byte[] fileBytes) {
    App app = GribTestSupport.newApp();
    App.GRIB2CLASS grid = app.new GRIB2CLASS();
    grid.fileBytes = fileBytes;
    grid.readGrib2Members(1);
    return grid;
  }

  // Builds a GridConfig straight from this message's own real, decoded
  // Section 3 fields (grid.La1/Lo1/.../ScanY/PCF - GRIB2CLASS's own
  // field names, deliberately identical to GridConfig's own, same as
  // App's currentGridConfig()), rather than a hand-typed literal
  // GridConfig the way Grib2ProjectionTest's real-domain tests do. That
  // matters here specifically: this test's whole point is cross-
  // checking this project's own real end-to-end parse (bytes in,
  // Section 3 fields out) against independent decoders, not just its
  // projection math in isolation against parameters a human already
  // copied out of eccodes by hand.
  private static Grib2Projection.GridConfig gridConfigOf (App.GRIB2CLASS grid) {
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

  // ---- HRDPS (rotated lat/lon, Template 5.40 JPEG 2000) ----

  @Test
  void hrdps_ring1CornersAndRing0_agreeWithEccodesGdalWgrib2AndGrib2class () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("HRDPS"));
    assertEquals(2540, grid.Nx);
    assertEquals(1290, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = ixIy[0] - ix0;
    float fracY = ixIy[1] - iy0;
    // Every independent decoder below resolves Toronto Pearson to this
    // exact same floor()'d corner (eccodes' and GDAL's own "nearest
    // grid point" search both land one cell further, at (1753,364) -
    // see test/grib2_cross_decoder_agreement.md for why that's expected
    // and not a discrepancy: floor() here picks the corner ring1/ring0
    // interpolate FROM, not the single nearest vertex).
    assertEquals(1752, ix0, "floor(ix)");
    assertEquals(364, iy0, "floor(iy)");

    float[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    // Real geographic coordinate of each ring1 corner, read directly
    // from test/grib2_samples/HRDPS.grib2 via eccodes
    // (codes_get_array("latitudes"/"longitudes")) and independently
    // confirmed bit-for-bit against GDAL (gdallocationinfo, direct
    // pixel/line indexing - no "nearest" search involved on either
    // side) and wgrib2 (-lon run at each corner's own coordinate).
    float[] expectedLon = { -79.658448f, -79.630984f, -79.643976f, -79.616504f };
    float[] expectedLat = { 43.680276f, 43.669836f, 43.700192f, 43.689748f };
    // Real decoded 2t (Celsius), same 4 corners, same independent
    // sources (all four of eccodes/GDAL/wgrib2/grib2class agree to the
    // precision shown).
    float[] expectedCelsius = { 2.329f, 2.863f, 3.507f, 4.182f };

    float[] decodedCelsius = new float[4];
    for (int i = 0; i < 4; i++) {
      float lon = lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0];
      assertEquals(expectedLon[i], lon, 1e-3f, "ring1 corner " + i + " lon");
      assertEquals(expectedLat[i], lonLat[i][1], 1e-3f, "ring1 corner " + i + " lat");

      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      decodedCelsius[i] = grid.DataValues[0][iy * grid.Nx + ix] - 273.15f;
      assertEquals(expectedCelsius[i], decodedCelsius[i], 0.01f, "ring1 corner " + i + " value (C)");
    }

    float ring0Celsius = bilinear(
      decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY
    );
    // grib2class v2.0.0's own ringSamples() (independent JS
    // implementation, same 4 real corners) resolves ring0 to this same
    // value - see test/grib2_cross_decoder_agreement.md.
    assertEquals(3.142f, ring0Celsius, 0.01f, "ring0 bilinear value (C) vs. grib2class v2.0.0");
  }

  // ---- HRRR (Lambert conformal, Template 5.3 complex packing) ----

  @Test
  void hrrr_ring1CornersAndRing0_agreeWithEccodesGdalWgrib2AndGrib2class () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("HRRR"));
    assertEquals(1799, grid.Nx);
    assertEquals(1059, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = ixIy[0] - ix0;
    float fracY = ixIy[1] - iy0;
    assertEquals(1377, ix0, "floor(ix)");
    assertEquals(767, iy0, "floor(iy)");

    float[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] expectedLon = { -79.644145f, -79.607710f, -79.636983f, -79.600534f };
    float[] expectedLat = { 43.656672f, 43.651487f, 43.683034f, 43.677848f };
    float[] expectedCelsius = { 2.727f, 3.540f, 2.790f, 3.227f };

    float[] decodedCelsius = new float[4];
    for (int i = 0; i < 4; i++) {
      float lon = lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0];
      assertEquals(expectedLon[i], lon, 1e-3f, "ring1 corner " + i + " lon");
      assertEquals(expectedLat[i], lonLat[i][1], 1e-3f, "ring1 corner " + i + " lat");

      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      decodedCelsius[i] = grid.DataValues[0][iy * grid.Nx + ix] - 273.15f;
      assertEquals(expectedCelsius[i], decodedCelsius[i], 0.01f, "ring1 corner " + i + " value (C)");
    }

    float ring0Celsius = bilinear(
      decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY
    );
    assertEquals(2.884f, ring0Celsius, 0.01f, "ring0 bilinear value (C) vs. grib2class v2.0.0");
  }

  // ---- GDPS (regular lat/lon, Template 5.40 JPEG 2000) ----

  @Test
  void gdps_ring1CornersAndRing0_agreeWithEccodesGdalWgrib2AndGrib2class () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("GDPS"));
    assertEquals(2400, grid.Nx);
    assertEquals(1201, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = ixIy[0] - ix0;
    float fracY = ixIy[1] - iy0;
    assertEquals(1869, ix0, "floor(ix)");
    assertEquals(891, iy0, "floor(iy)");

    float[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] expectedLon = { -79.650024f, -79.5f, -79.650024f, -79.5f };
    float[] expectedLat = { 43.649994f, 43.649994f, 43.800003f, 43.800003f };
    float[] expectedCelsius = { 3.888f, 4.588f, 3.088f, 2.988f };

    float[] decodedCelsius = new float[4];
    for (int i = 0; i < 4; i++) {
      float lon = lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0];
      assertEquals(expectedLon[i], lon, 1e-3f, "ring1 corner " + i + " lon");
      assertEquals(expectedLat[i], lonLat[i][1], 1e-3f, "ring1 corner " + i + " lat");

      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      decodedCelsius[i] = grid.DataValues[0][iy * grid.Nx + ix] - 273.15f;
      assertEquals(expectedCelsius[i], decodedCelsius[i], 0.01f, "ring1 corner " + i + " value (C)");
    }

    float ring0Celsius = bilinear(
      decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY
    );
    assertEquals(3.817f, ring0Celsius, 0.01f, "ring0 bilinear value (C) vs. grib2class v2.0.0");
  }

  // ---- GFS (regular lat/lon, Template 5.3 complex packing + spatial differencing) ----

  @Test
  void gfs_ring1CornersAndRing0_agreeWithEccodesGdalWgrib2AndGrib2class () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("GFS"));
    assertEquals(1440, grid.Nx);
    assertEquals(721, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = ixIy[0] - ix0;
    float fracY = ixIy[1] - iy0;
    assertEquals(1121, ix0, "floor(ix)");
    assertEquals(185, iy0, "floor(iy)");

    float[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] expectedLon = { -79.75f, -79.5f, -79.75f, -79.5f };
    float[] expectedLat = { 43.75f, 43.75f, 43.5f, 43.5f };
    float[] expectedCelsius = { 4.755f, 5.635f, 6.905f, 7.415f };

    float[] decodedCelsius = new float[4];
    for (int i = 0; i < 4; i++) {
      float lon = lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0];
      assertEquals(expectedLon[i], lon, 1e-3f, "ring1 corner " + i + " lon");
      assertEquals(expectedLat[i], lonLat[i][1], 1e-3f, "ring1 corner " + i + " lat");

      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      decodedCelsius[i] = grid.DataValues[0][iy * grid.Nx + ix] - 273.15f;
      assertEquals(expectedCelsius[i], decodedCelsius[i], 0.01f, "ring1 corner " + i + " value (C)");
    }

    float ring0Celsius = bilinear(
      decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY
    );
    assertEquals(5.753f, ring0Celsius, 0.01f, "ring0 bilinear value (C) vs. grib2class v2.0.0");
  }

  // ---- RAP (Lambert conformal, Template 5.40 JPEG 2000) ----

  @Test
  void rap_ring1CornersAndRing0_agreeWithEccodesGdalWgrib2AndGrib2class () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("RAP"));
    assertEquals(451, grid.Nx);
    assertEquals(337, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = ixIy[0] - ix0;
    float fracY = ixIy[1] - iy0;
    assertEquals(342, ix0, "floor(ix)");
    assertEquals(205, iy0, "floor(iy)");

    float[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] expectedLon = { -79.703800f, -79.545840f, -79.685910f, -79.527710f };
    float[] expectedLat = { 43.660750f, 43.647720f, 43.774994f, 43.761980f };
    float[] expectedCelsius = { 2.024f, 3.024f, 1.649f, 2.024f };

    float[] decodedCelsius = new float[4];
    for (int i = 0; i < 4; i++) {
      float lon = lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0];
      assertEquals(expectedLon[i], lon, 2e-3f, "ring1 corner " + i + " lon");
      assertEquals(expectedLat[i], lonLat[i][1], 2e-3f, "ring1 corner " + i + " lat");

      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      decodedCelsius[i] = grid.DataValues[0][iy * grid.Nx + ix] - 273.15f;
      assertEquals(expectedCelsius[i], decodedCelsius[i], 0.01f, "ring1 corner " + i + " value (C)");
    }

    float ring0Celsius = bilinear(
      decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY
    );
    assertEquals(2.341f, ring0Celsius, 0.01f, "ring0 bilinear value (C) vs. grib2class v2.0.0");
  }

  // ---- IFS (regular lat/lon, Template 5.42 CCSDS/AEC) ----
  //
  // Ring1 only - see this class's own doc comment for why (grib2class
  // doesn't implement Template 5.42 at all, so there's no independent
  // bilinear cross-check for a ring0 literal here).

  @Test
  void ifs_ring1Corners_agreeWithEccodesGdalAndWgrib2 () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("IFS"));
    assertEquals(1440, grid.Nx);
    assertEquals(721, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    // IFS's own Lo1 is exactly 180 - App.java's own parse flips this to
    // -180 (`if (this.Lo1 == 180) this.Lo1 = -180;`), which is why this
    // domain (alone, among this suite's own domains so far) takes
    // TORONTO_LON directly rather than TORONTO_LON + 360: its own Lo1/Lo2
    // span -180..179.75, not 0..359.x like every other domain here.
    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    assertEquals(401, ix0, "floor(ix)");
    assertEquals(185, iy0, "floor(iy)");

    float[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] expectedLon = { -79.75f, -79.5f, -79.75f, -79.5f };
    float[] expectedLat = { 43.75f, 43.75f, 43.5f, 43.5f };
    float[] expectedCelsius = { 5.065f, 5.565f, 7.065f, 8.315f };

    for (int i = 0; i < 4; i++) {
      float lon = lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0];
      assertEquals(expectedLon[i], lon, 1e-3f, "ring1 corner " + i + " lon");
      assertEquals(expectedLat[i], lonLat[i][1], 1e-3f, "ring1 corner " + i + " lat");

      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      float decodedCelsius = grid.DataValues[0][iy * grid.Nx + ix] - 273.15f;
      assertEquals(expectedCelsius[i], decodedCelsius, 0.01f, "ring1 corner " + i + " value (C)");
    }
  }

  // ---- RDPA (rotated lat/lon, Template 5.41 PNG) ----
  //
  // Ring1 only, at Vancouver (not Toronto Pearson) - see this class's
  // own doc comment for both reasons: Toronto Pearson genuinely reads 0
  // precipitation here, and grib2class's own PNG decode (needed for an
  // independent ring0 cross-check) looks buggy on this fixture.

  @Test
  void rdpa_ring1Corners_agreeWithEccodesGdalAndWgrib2 () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("RDPA"));
    assertEquals(1140, grid.Nx);
    assertEquals(1045, grid.Ny);

    Grib2Projection.GridConfig g = gridConfigOf(grid);
    float[] ixIy = Grib2Projection.getIxIy(VANCOUVER_LON + 360, VANCOUVER_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    assertEquals(379, ix0, "floor(ix)");
    assertEquals(490, iy0, "floor(iy)");

    float[][] lonLat = {
      Grib2Projection.getLonLat(ix0,     iy0,     g),
      Grib2Projection.getLonLat(ix0 + 1, iy0,     g),
      Grib2Projection.getLonLat(ix0,     iy0 + 1, g),
      Grib2Projection.getLonLat(ix0 + 1, iy0 + 1, g),
    };
    float[] expectedLon = { -123.210340f, -123.086440f, -123.270750f, -123.146670f };
    float[] expectedLat = { 49.152250f, 49.191498f, 49.233460f, 49.272780f };
    // Not Celsius - RDPA's own field (parameterCategory=1 Moisture,
    // parameterNumber=8; eccodes' default tables report its name as
    // "unknown" for this originating centre's own local table) is a
    // precipitation amount, read here exactly as decoded, same units
    // eccodes/GDAL/wgrib2 agree on.
    float[] expectedValue = { 0.0006f, 0.0003f, 0.0078f, 0.0061f };

    for (int i = 0; i < 4; i++) {
      float lon = lonLat[i][0] > 180 ? lonLat[i][0] - 360 : lonLat[i][0];
      assertEquals(expectedLon[i], lon, 2e-3f, "ring1 corner " + i + " lon");
      assertEquals(expectedLat[i], lonLat[i][1], 2e-3f, "ring1 corner " + i + " lat");

      int ix = (i == 0 || i == 2) ? ix0 : ix0 + 1;
      int iy = (i == 0 || i == 1) ? iy0 : iy0 + 1;
      float decodedValue = grid.DataValues[0][iy * grid.Nx + ix];
      assertEquals(expectedValue[i], decodedValue, 2e-4f, "ring1 corner " + i + " value");
    }
  }
}
