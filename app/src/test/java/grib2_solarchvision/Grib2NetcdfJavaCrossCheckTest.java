package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import ucar.ma2.Array;
import ucar.nc2.dt.GridCoordSystem;
import ucar.nc2.dt.GridDatatype;
import ucar.nc2.dt.grid.GridDataset;
import ucar.unidata.geoloc.LatLonPoint;

// A fifth source in this project's cross-decoder-agreement testing
// system (alongside eccodes/GDAL/wgrib2 in
// .github/scripts/cross_decoder_agreement.py, and grib2class in this
// package's own Grib2CrossDecoderAgreementTest.java): Unidata's
// netCDF-Java (https://github.com/Unidata/netcdf-java), a fourth
// genuinely INDEPENDENT codebase - separate from eccodes' C, GDAL's
// C++, and wgrib2's C, and (unlike grib2class) not a sibling port of
// this project's own code either. See
// test/grib2_cross_decoder_agreement.md for why grib2class alone was
// never treated as independent ground truth.
//
// Checked here in-process, via netCDF-Java's own "Grid Feature Type"
// API (ucar.nc2.dt.grid.GridDataset), rather than shelled out to as a
// CLI the way wgrib2/GDAL are from cross_decoder_agreement.py - this
// project is already a Gradle/Java build with the Unidata Maven
// repository already configured in app/build.gradle (for
// libaec-jna/libaec-native), so a JVM-native dependency
// (edu.ucar:cdm-core/grib, testImplementation-scoped - see
// app/build.gradle) is a more direct fit.
//
// Shares the default "test" classpath with App/Grib2Projection (and so
// with libs/jj2000-grib2-decoder.jar) without the classpath collision
// an earlier draft of this file hit running the much larger
// grib-4.3.jar alongside edu.ucar:grib - see app/libs/README.md for why
// that jar was trimmed down to just the JJ2000 codec it's actually used
// for, which removed the collision rather than needing a separate,
// isolated source set to work around it.
//
// Same real fixtures, same stations, same ring1 corners and (where
// established) ring0 bilinear estimate as Grib2CrossDecoderAgreementTest
// - this file independently re-derives the exact same literals that
// file and test/grib2_cross_decoder_agreement.md hardcode, via
// netCDF-Java's own decode instead of this project's own
// GRIB2CLASS/Grib2Projection code. ring1 corner lon/lat/value come
// straight from netCDF-Java's own GridCoordSystem.getLatLon()/
// GridDatatype.readDataSlice(); ring0 reuses Grib2Projection.getIxIy()'s
// own fracX/fracY (pure geometry, already cross-checked independently
// of value-decoding in Grib2CrossDecoderAgreementTest and
// Grib2ProjectionTest) applied to netCDF-Java's own 4
// independently-decoded corner values, not this project's own decoded
// values - so a real decode disagreement would still show up as a ring0
// mismatch even though the interpolation weights are shared.
//
// Coverage, by domain (extended 2026-12-14 from HRDPS/HRRR-only to all
// 7 of Grib2CrossDecoderAgreementTest's own domains):
//   HRDPS (Template 5.40 JPEG 2000)  - ring1 + ring0
//   HRRR  (Template 5.3)             - ring1 + ring0
//   GDPS  (Template 5.40 JPEG 2000)  - ring1 + ring0
//   GFS   (Template 5.3)             - ring1 + ring0
//   RAP   (Template 5.40 JPEG 2000)  - ring1 + ring0
//   IFS   (Template 5.42 CCSDS/AEC)  - ring1 only, same reason as
//           Grib2CrossDecoderAgreementTest: no other tool in this
//           project's suite can decode Template 5.42 either, so there's
//           no independently-established ring0 literal to check
//           netCDF-Java's own bilinear estimate against (netCDF-Java
//           decoding Template 5.42 at all relies on the libaec-jna/
//           libaec-native dependency noted above, not just the base
//           edu.ucar:cdm-core/grib jar)
//   RDPA  (Template 5.41 PNG)        - ring1 only, at Vancouver, raw
//           value (not Celsius) - same reasons as
//           Grib2CrossDecoderAgreementTest's own rdpa_...() test: no
//           established ring0 literal, and Toronto Pearson reads 0
//           precipitation on this fixture
class Grib2NetcdfJavaCrossCheckTest {

  private static final float TORONTO_LAT = 43.676667f;
  private static final float TORONTO_LON = -79.630833f;
  private static final float VANCOUVER_LAT = 49.1939f;
  private static final float VANCOUVER_LON = -123.1844f;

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

  private static App.GRIB2CLASS decodeSingleMessage (String domainName) throws IOException {
    App app = GribTestSupport.newApp();
    App.GRIB2CLASS grid = app.new GRIB2CLASS();
    grid.fileBytes = Files.readAllBytes(realSamplePath(domainName));
    grid.readGrib2Members(1);
    return grid;
  }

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

  // Same formula as Grib2CrossDecoderAgreementTest's own private
  // bilinear() - duplicated rather than shared across test classes,
  // since this file is meant to stand alone as an independent check,
  // not share plumbing with the thing it's cross-checking.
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
  // RDPA's own field is a precipitation amount, not a temperature (see
  // Grib2CrossDecoderAgreementTest.rdpa_...()'s own comment).
  private static float rawValueAt (GridDatatype grid, int x, int y) throws IOException {
    Array data = grid.readDataSlice(0, 0, y, x);
    return (float) data.getDouble(0);
  }

  // ---- HRDPS (rotated lat/lon, Template 5.40 JPEG 2000) ----

  @Test
  void hrdps_ring1CornersAndRing0_agreeWithNetcdfJava () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage("HRDPS");
    Grib2Projection.GridConfig g = gridConfigOf(grid);

    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = ixIy[0] - ix0;
    float fracY = ixIy[1] - iy0;
    assertEquals(1752, ix0, "floor(ix)");
    assertEquals(364, iy0, "floor(iy)");

    // Same 4 corners, same expected values Grib2CrossDecoderAgreementTest
    // already asserts against this project's own decode and
    // test/grib2_cross_decoder_agreement.md documents cross-checked
    // against eccodes/GDAL/wgrib2/grib2class.
    float[] expectedLon = { -79.658448f, -79.630984f, -79.643976f, -79.616504f };
    float[] expectedLat = { 43.680276f, 43.669836f, 43.700192f, 43.689748f };
    float[] expectedCelsius = { 2.329f, 2.863f, 3.507f, 4.182f };

    GridDataset gds = GridDataset.open(realSamplePath("HRDPS").toString());
    try {
      assertFalse(gds.getGrids().isEmpty(), "netCDF-Java found no grids in HRDPS.grib2");
      GridDatatype gridVar = gds.getGrids().get(0);
      GridCoordSystem gcs = gridVar.getCoordinateSystem();

      int[] cornerIx = { ix0, ix0 + 1, ix0, ix0 + 1 };
      int[] cornerIy = { iy0, iy0, iy0 + 1, iy0 + 1 };
      float[] decodedCelsius = new float[4];

      for (int i = 0; i < 4; i++) {
        LatLonPoint ll = gcs.getLatLon(cornerIx[i], cornerIy[i]);
        float lon = (float) (ll.getLongitude() > 180 ? ll.getLongitude() - 360 : ll.getLongitude());
        assertEquals(expectedLon[i], lon, 1e-3f, "HRDPS ring1 corner " + i + " lon (netCDF-Java)");
        assertEquals(expectedLat[i], (float) ll.getLatitude(), 1e-3f, "HRDPS ring1 corner " + i + " lat (netCDF-Java)");

        decodedCelsius[i] = celsiusAt(gridVar, cornerIx[i], cornerIy[i]);
        assertEquals(expectedCelsius[i], decodedCelsius[i], 0.01f, "HRDPS ring1 corner " + i + " value (C) (netCDF-Java)");
      }

      float ring0Celsius = bilinear(decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY);
      // Same literal Grib2CrossDecoderAgreementTest.hrdps_...() and
      // test/grib2_cross_decoder_agreement.md already assert (grib2class
      // v2.0.0's own ringSamples() also resolves to this exact value).
      assertEquals(3.142f, ring0Celsius, 0.01f, "HRDPS ring0 bilinear value (C) (netCDF-Java)");
    } finally {
      gds.close();
    }
  }

  // ---- HRRR (Lambert conformal, Template 5.3 complex packing) ----

  @Test
  void hrrr_ring1CornersAndRing0_agreeWithNetcdfJava () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage("HRRR");
    Grib2Projection.GridConfig g = gridConfigOf(grid);

    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = ixIy[0] - ix0;
    float fracY = ixIy[1] - iy0;
    assertEquals(1377, ix0, "floor(ix)");
    assertEquals(767, iy0, "floor(iy)");

    float[] expectedLon = { -79.644145f, -79.607710f, -79.636983f, -79.600534f };
    float[] expectedLat = { 43.656672f, 43.651487f, 43.683034f, 43.677848f };
    float[] expectedCelsius = { 2.727f, 3.540f, 2.790f, 3.227f };

    GridDataset gds = GridDataset.open(realSamplePath("HRRR").toString());
    try {
      assertFalse(gds.getGrids().isEmpty(), "netCDF-Java found no grids in HRRR.grib2");
      GridDatatype gridVar = gds.getGrids().get(0);
      GridCoordSystem gcs = gridVar.getCoordinateSystem();

      int[] cornerIx = { ix0, ix0 + 1, ix0, ix0 + 1 };
      int[] cornerIy = { iy0, iy0, iy0 + 1, iy0 + 1 };
      float[] decodedCelsius = new float[4];

      for (int i = 0; i < 4; i++) {
        LatLonPoint ll = gcs.getLatLon(cornerIx[i], cornerIy[i]);
        float lon = (float) (ll.getLongitude() > 180 ? ll.getLongitude() - 360 : ll.getLongitude());
        assertEquals(expectedLon[i], lon, 1e-3f, "HRRR ring1 corner " + i + " lon (netCDF-Java)");
        assertEquals(expectedLat[i], (float) ll.getLatitude(), 1e-3f, "HRRR ring1 corner " + i + " lat (netCDF-Java)");

        decodedCelsius[i] = celsiusAt(gridVar, cornerIx[i], cornerIy[i]);
        // 0.02 C, not the 0.01 C used everywhere else in this file:
        // cross_decoder_agreement.py's own HRRR table already documents
        // corner 0/3 showing a 0.001-0.0005 C spread between eccodes,
        // GDAL and grib2class on this exact domain (ordinary float32 vs.
        // float64 rounding noise between toolchains), so a fourth
        // independent toolchain is given the same breathing room rather
        // than a tolerance tuned to only the three already measured.
        assertEquals(expectedCelsius[i], decodedCelsius[i], 0.02f, "HRRR ring1 corner " + i + " value (C) (netCDF-Java)");
      }

      float ring0Celsius = bilinear(decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY);
      assertEquals(2.884f, ring0Celsius, 0.02f, "HRRR ring0 bilinear value (C) (netCDF-Java)");
    } finally {
      gds.close();
    }
  }

  // ---- GDPS (regular lat/lon, Template 5.40 JPEG 2000) ----

  @Test
  void gdps_ring1CornersAndRing0_agreeWithNetcdfJava () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage("GDPS");
    Grib2Projection.GridConfig g = gridConfigOf(grid);

    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = ixIy[0] - ix0;
    float fracY = ixIy[1] - iy0;
    assertEquals(1869, ix0, "floor(ix)");
    assertEquals(891, iy0, "floor(iy)");

    float[] expectedLon = { -79.650024f, -79.5f, -79.650024f, -79.5f };
    float[] expectedLat = { 43.649994f, 43.649994f, 43.800003f, 43.800003f };
    float[] expectedCelsius = { 3.888f, 4.588f, 3.088f, 2.988f };

    GridDataset gds = GridDataset.open(realSamplePath("GDPS").toString());
    try {
      assertFalse(gds.getGrids().isEmpty(), "netCDF-Java found no grids in GDPS.grib2");
      GridDatatype gridVar = gds.getGrids().get(0);
      GridCoordSystem gcs = gridVar.getCoordinateSystem();

      int[] cornerIx = { ix0, ix0 + 1, ix0, ix0 + 1 };
      int[] cornerIy = { iy0, iy0, iy0 + 1, iy0 + 1 };
      float[] decodedCelsius = new float[4];

      for (int i = 0; i < 4; i++) {
        LatLonPoint ll = gcs.getLatLon(cornerIx[i], cornerIy[i]);
        float lon = (float) (ll.getLongitude() > 180 ? ll.getLongitude() - 360 : ll.getLongitude());
        assertEquals(expectedLon[i], lon, 1e-3f, "GDPS ring1 corner " + i + " lon (netCDF-Java)");
        assertEquals(expectedLat[i], (float) ll.getLatitude(), 1e-3f, "GDPS ring1 corner " + i + " lat (netCDF-Java)");

        decodedCelsius[i] = celsiusAt(gridVar, cornerIx[i], cornerIy[i]);
        assertEquals(expectedCelsius[i], decodedCelsius[i], 0.01f, "GDPS ring1 corner " + i + " value (C) (netCDF-Java)");
      }

      float ring0Celsius = bilinear(decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY);
      assertEquals(3.817f, ring0Celsius, 0.01f, "GDPS ring0 bilinear value (C) (netCDF-Java)");
    } finally {
      gds.close();
    }
  }

  // ---- GFS (regular lat/lon, Template 5.3 complex packing) ----

  @Test
  void gfs_ring1CornersAndRing0_agreeWithNetcdfJava () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage("GFS");
    Grib2Projection.GridConfig g = gridConfigOf(grid);

    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = ixIy[0] - ix0;
    float fracY = ixIy[1] - iy0;
    assertEquals(1121, ix0, "floor(ix)");
    assertEquals(185, iy0, "floor(iy)");

    float[] expectedLon = { -79.75f, -79.5f, -79.75f, -79.5f };
    float[] expectedLat = { 43.75f, 43.75f, 43.5f, 43.5f };
    float[] expectedCelsius = { 4.755f, 5.635f, 6.905f, 7.415f };

    GridDataset gds = GridDataset.open(realSamplePath("GFS").toString());
    try {
      assertFalse(gds.getGrids().isEmpty(), "netCDF-Java found no grids in GFS.grib2");
      GridDatatype gridVar = gds.getGrids().get(0);
      GridCoordSystem gcs = gridVar.getCoordinateSystem();

      int[] cornerIx = { ix0, ix0 + 1, ix0, ix0 + 1 };
      int[] cornerIy = { iy0, iy0, iy0 + 1, iy0 + 1 };
      float[] decodedCelsius = new float[4];

      for (int i = 0; i < 4; i++) {
        LatLonPoint ll = gcs.getLatLon(cornerIx[i], cornerIy[i]);
        float lon = (float) (ll.getLongitude() > 180 ? ll.getLongitude() - 360 : ll.getLongitude());
        assertEquals(expectedLon[i], lon, 1e-3f, "GFS ring1 corner " + i + " lon (netCDF-Java)");
        assertEquals(expectedLat[i], (float) ll.getLatitude(), 1e-3f, "GFS ring1 corner " + i + " lat (netCDF-Java)");

        decodedCelsius[i] = celsiusAt(gridVar, cornerIx[i], cornerIy[i]);
        assertEquals(expectedCelsius[i], decodedCelsius[i], 0.01f, "GFS ring1 corner " + i + " value (C) (netCDF-Java)");
      }

      float ring0Celsius = bilinear(decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY);
      assertEquals(5.753f, ring0Celsius, 0.01f, "GFS ring0 bilinear value (C) (netCDF-Java)");
    } finally {
      gds.close();
    }
  }

  // ---- RAP (Lambert conformal, Template 5.40 JPEG 2000) ----

  @Test
  void rap_ring1CornersAndRing0_agreeWithNetcdfJava () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage("RAP");
    Grib2Projection.GridConfig g = gridConfigOf(grid);

    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = ixIy[0] - ix0;
    float fracY = ixIy[1] - iy0;
    assertEquals(342, ix0, "floor(ix)");
    assertEquals(205, iy0, "floor(iy)");

    float[] expectedLon = { -79.703800f, -79.545840f, -79.685910f, -79.527710f };
    float[] expectedLat = { 43.660750f, 43.647720f, 43.774994f, 43.761980f };
    float[] expectedCelsius = { 2.024f, 3.024f, 1.649f, 2.024f };

    GridDataset gds = GridDataset.open(realSamplePath("RAP").toString());
    try {
      assertFalse(gds.getGrids().isEmpty(), "netCDF-Java found no grids in RAP.grib2");
      GridDatatype gridVar = gds.getGrids().get(0);
      GridCoordSystem gcs = gridVar.getCoordinateSystem();

      int[] cornerIx = { ix0, ix0 + 1, ix0, ix0 + 1 };
      int[] cornerIy = { iy0, iy0, iy0 + 1, iy0 + 1 };
      float[] decodedCelsius = new float[4];

      for (int i = 0; i < 4; i++) {
        LatLonPoint ll = gcs.getLatLon(cornerIx[i], cornerIy[i]);
        float lon = (float) (ll.getLongitude() > 180 ? ll.getLongitude() - 360 : ll.getLongitude());
        assertEquals(expectedLon[i], lon, 2e-3f, "RAP ring1 corner " + i + " lon (netCDF-Java)");
        assertEquals(expectedLat[i], (float) ll.getLatitude(), 2e-3f, "RAP ring1 corner " + i + " lat (netCDF-Java)");

        decodedCelsius[i] = celsiusAt(gridVar, cornerIx[i], cornerIy[i]);
        assertEquals(expectedCelsius[i], decodedCelsius[i], 0.01f, "RAP ring1 corner " + i + " value (C) (netCDF-Java)");
      }

      float ring0Celsius = bilinear(decodedCelsius[0], decodedCelsius[1], decodedCelsius[2], decodedCelsius[3], fracX, fracY);
      assertEquals(2.341f, ring0Celsius, 0.01f, "RAP ring0 bilinear value (C) (netCDF-Java)");
    } finally {
      gds.close();
    }
  }

  // ---- IFS (regular lat/lon, Template 5.42 CCSDS/AEC) ----
  //
  // Ring1 only - see this class's own doc comment for why.

  @Test
  void ifs_ring1Corners_agreeWithNetcdfJava () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage("IFS");
    Grib2Projection.GridConfig g = gridConfigOf(grid);

    // Same Lo1==180->-180 quirk noted in Grib2CrossDecoderAgreementTest:
    // TORONTO_LON directly, not +360.
    float[] ixIy = Grib2Projection.getIxIy(TORONTO_LON, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    assertEquals(401, ix0, "floor(ix)");
    assertEquals(185, iy0, "floor(iy)");

    float[] expectedLon = { -79.75f, -79.5f, -79.75f, -79.5f };
    float[] expectedLat = { 43.75f, 43.75f, 43.5f, 43.5f };
    float[] expectedCelsius = { 5.065f, 5.565f, 7.065f, 8.315f };

    GridDataset gds = GridDataset.open(realSamplePath("IFS").toString());
    try {
      assertFalse(gds.getGrids().isEmpty(), "netCDF-Java found no grids in IFS.grib2");
      GridDatatype gridVar = gds.getGrids().get(0);
      GridCoordSystem gcs = gridVar.getCoordinateSystem();

      int[] cornerIx = { ix0, ix0 + 1, ix0, ix0 + 1 };
      int[] cornerIy = { iy0, iy0, iy0 + 1, iy0 + 1 };

      for (int i = 0; i < 4; i++) {
        LatLonPoint ll = gcs.getLatLon(cornerIx[i], cornerIy[i]);
        float lon = (float) (ll.getLongitude() > 180 ? ll.getLongitude() - 360 : ll.getLongitude());
        assertEquals(expectedLon[i], lon, 1e-3f, "IFS ring1 corner " + i + " lon (netCDF-Java)");
        assertEquals(expectedLat[i], (float) ll.getLatitude(), 1e-3f, "IFS ring1 corner " + i + " lat (netCDF-Java)");

        float decodedCelsius = celsiusAt(gridVar, cornerIx[i], cornerIy[i]);
        assertEquals(expectedCelsius[i], decodedCelsius, 0.01f, "IFS ring1 corner " + i + " value (C) (netCDF-Java)");
      }
    } finally {
      gds.close();
    }
  }

  // ---- RDPA (rotated lat/lon, Template 5.41 PNG) ----
  //
  // Ring1 only, at Vancouver, raw (not Celsius) value - see this class's
  // own doc comment for why.

  @Test
  void rdpa_ring1Corners_agreeWithNetcdfJava () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage("RDPA");
    Grib2Projection.GridConfig g = gridConfigOf(grid);

    float[] ixIy = Grib2Projection.getIxIy(VANCOUVER_LON + 360, VANCOUVER_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    assertEquals(379, ix0, "floor(ix)");
    assertEquals(490, iy0, "floor(iy)");

    float[] expectedLon = { -123.210340f, -123.086440f, -123.270750f, -123.146670f };
    float[] expectedLat = { 49.152250f, 49.191498f, 49.233460f, 49.272780f };
    float[] expectedValue = { 0.0006f, 0.0003f, 0.0078f, 0.0061f };

    GridDataset gds = GridDataset.open(realSamplePath("RDPA").toString());
    try {
      assertFalse(gds.getGrids().isEmpty(), "netCDF-Java found no grids in RDPA.grib2");
      GridDatatype gridVar = gds.getGrids().get(0);
      GridCoordSystem gcs = gridVar.getCoordinateSystem();

      int[] cornerIx = { ix0, ix0 + 1, ix0, ix0 + 1 };
      int[] cornerIy = { iy0, iy0, iy0 + 1, iy0 + 1 };

      for (int i = 0; i < 4; i++) {
        LatLonPoint ll = gcs.getLatLon(cornerIx[i], cornerIy[i]);
        float lon = (float) (ll.getLongitude() > 180 ? ll.getLongitude() - 360 : ll.getLongitude());
        assertEquals(expectedLon[i], lon, 2e-3f, "RDPA ring1 corner " + i + " lon (netCDF-Java)");
        assertEquals(expectedLat[i], (float) ll.getLatitude(), 2e-3f, "RDPA ring1 corner " + i + " lat (netCDF-Java)");

        float decodedValue = rawValueAt(gridVar, cornerIx[i], cornerIy[i]);
        assertEquals(expectedValue[i], decodedValue, 2e-4f, "RDPA ring1 corner " + i + " value (netCDF-Java)");
      }
    } finally {
      gds.close();
    }
  }
}
