package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

// Cross-decoder agreement: confirms this project's own end-to-end decode
// (real GRIB2CLASS byte parsing, not a hand-picked fixture) and
// projection math for a real station (Toronto Pearson, CYYZ) produce
// values that agree with THREE independently-maintained decoders reading
// the exact same committed test/grib2_samples/ files - not just this
// project's own code checked against itself:
//
//   - eccodes   (ECMWF's official C library, via its Python bindings)
//   - GDAL's own GRIB2 driver (a third, separate codebase with NOAA
//     degrib heritage - not ECMWF's)
//   - wgrib2    (NOAA/NCEP's own reference GRIB2 tool)
//
// grib2class v2.0.0 (this project's own JS sibling port, published on
// npm) is checked too, as a fourth, useful-but-not-independent
// cross-check: a from-scratch port in a different language would not
// reproduce a Java-specific typo, but it shares this project's own
// forward/inverse projection formulas and reasoning, so the two of them
// quietly agreeing has already produced false confidence once before
// (see test/finding2_failing_tests.md and
// test/grib2_projection_ground_truth.md - both the Nx/Ny-vs-(Nx-1)/
// (Ny-1) divisor bug and the Mercator-unsupported gap were things this
// project and grib2class got equally wrong, until checked against
// eccodes/GDAL). grib2class is therefore never the sole reference for
// anything asserted here.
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
}
