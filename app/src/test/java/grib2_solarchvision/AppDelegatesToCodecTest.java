package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * App.java's wantsRing1/wantsRing2/ringPointCount/sin_ang/cos_ang/
 * tan_ang/asin_ang/acos_ang/atan_ang/atan2_ang/dist_lon_lat/
 * destinationPoint/bearingBetween/formatYYYYMMDDHH/validTimeString/
 * xmlEscape are thin wrappers delegating to Grib2RingSelection/
 * Grib2Geodesy/Grib2TimeFormat/Grib2XmlUtil (see each one's own
 * "- see GribXxx" comment in App.java).
 * RingSelectionTest, Grib2GeodesyTest, Grib2TimeFormatTest and
 * Grib2XmlUtilTest test the real logic directly against those classes
 * (and can run fully offline - see test/run_pure_tests_offline.sh);
 * this file is the separate, narrow guard that App's wrappers haven't
 * drifted from what they delegate to - e.g. someone editing one copy of
 * a formula without the other. Needs a real App instance
 * (GribTestSupport), so unlike the tests above, this one is
 * Gradle-only, not part of the offline fallback.
 *
 * U_NUMx2/S_NUMx2/U_NUMx4/S_NUMx4/U_NUMx8/U_NUMxI/S_NUMxI/getNthBit/
 * IntToBinary32/IEEE32 used to have the same kind of App-level wrapper,
 * guarded here the same way - removed along with those wrappers once
 * GRIB2CLASS (their only caller) moved to the decoder module and
 * started calling Grib2NumericCodec directly via a static import
 * instead. NumericDecodeHelpersTest still tests Grib2NumericCodec
 * itself directly, now from decoder/src/test.
 */
class AppDelegatesToCodecTest {

  @Test
  void ringSelection_delegatesToGrib2RingSelection () {
    App app = GribTestSupport.newApp();

    for (float km : new float[]{0, -1, -5, 10}) {
      for (boolean isEnsemble : new boolean[]{false, true}) {
        assertEquals(Grib2RingSelection.wantsRing1(km), app.wantsRing1(km),
          "wantsRing1 mismatch at km=" + km);
        assertEquals(Grib2RingSelection.wantsRing2(km, isEnsemble), app.wantsRing2(km, isEnsemble),
          "wantsRing2 mismatch at km=" + km + " isEnsemble=" + isEnsemble);
        assertEquals(Grib2RingSelection.ringPointCount(km, isEnsemble), app.ringPointCount(km, isEnsemble),
          "ringPointCount mismatch at km=" + km + " isEnsemble=" + isEnsemble);
      }
    }
  }

  @Test
  void geodesyHelpers_delegateToGrib2Geodesy () {
    App app = GribTestSupport.newApp();

    // Grib2Geodesy is double now (2026-12); App's wrappers narrow each
    // result back to float (see e.g. App.sin_ang). Comparing the raw
    // double against the narrowed float with no delta is too strict -
    // e.g. sinAng(30) is 0.49999999999999994 in double but rounds to
    // exactly 0.5f in float, so both sides are narrowed here the same
    // way App itself narrows them before comparing.
    assertEquals((float) Grib2Geodesy.sinAng(30), app.sin_ang(30));
    assertEquals((float) Grib2Geodesy.cosAng(60), app.cos_ang(60));
    assertEquals((float) Grib2Geodesy.tanAng(45), app.tan_ang(45));
    assertEquals((float) Grib2Geodesy.asinAng(1), app.asin_ang(1));
    assertEquals((float) Grib2Geodesy.acosAng(0), app.acos_ang(0));
    assertEquals((float) Grib2Geodesy.atanAng(1), app.atan_ang(1));
    assertEquals((float) Grib2Geodesy.atan2Ang(1, 1), app.atan2_ang(1, 1));
    assertEquals((float) Grib2Geodesy.distLonLat(0, 0, 1, 1), app.dist_lon_lat(0, 0, 1, 1));

    // Grib2Geodesy is double now (2026-12); App's own wrapper narrows
    // back to float at the boundary (see App.destinationPoint), so the
    // comparison here narrows the same way, not a looser delta.
    double[] expectedDest = Grib2Geodesy.destinationPoint(-79.4f, 43.7f, 230, 50);
    float[] actualDest = app.destinationPoint(-79.4f, 43.7f, 230, 50);
    assertArrayEquals(new float[] { (float) expectedDest[0], (float) expectedDest[1] }, actualDest, 0.0f);

    assertEquals((float) Grib2Geodesy.bearingBetween(0, 0, 1, 1), app.bearingBetween(0, 0, 1, 1));
  }

  @Test
  void timeFormatHelpers_delegateToGrib2TimeFormat () {
    App app = GribTestSupport.newApp();

    assertEquals(Grib2TimeFormat.formatYYYYMMDDHH(2026, 1, 1, 6), app.formatYYYYMMDDHH(2026, 1, 1, 6));
    assertEquals(
      Grib2TimeFormat.validTimeString(App.DATA_ModelYear, App.DATA_ModelMonth, App.DATA_ModelDay, App.DATA_ModelRun, 24),
      app.validTimeString(24)
    );
  }

  @Test
  void xmlEscape_delegatesToGrib2XmlUtil () {
    App app = GribTestSupport.newApp();

    assertEquals(Grib2XmlUtil.xmlEscape("A & B <tag>"), app.xmlEscape("A & B <tag>"));
  }

  @Test
  void mathUtilHelpers_delegateToGrib2MathUtil () {
    App app = GribTestSupport.newApp();

    assertEquals(Grib2MathUtil.roundTo(7.3f, 5), app.roundTo(7.3f, 5));
    assertEquals(Grib2MathUtil.isInside(5, 5, 0, 0, 10, 10), app.isInside(5, 5, 0, 0, 10, 10));
  }

  @Test
  void projectionHelpers_delegateToGrib2Projection () {
    App app = GribTestSupport.newApp();
    // App's grid fields default to projection 0 with gridNx/gridNy = 0
    // (unset until a real GRIB2 message is decoded) - set a plain 1-degree
    // global grid directly so getLonLat/getIxIy have something real to
    // divide by, matching Grib2ProjectionTest's own plainLatLonGrid().
    app.gridTypeOfProjection = 0;
    app.gridLa1 = -90; app.gridLo1 = -180;
    app.gridLa2 = 90;  app.gridLo2 = 180;
    app.gridNx = 360;  app.gridNy = 180;

    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      0, -90, -180, 90, 180, 360, 180,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );

    // Grib2Projection is double now too; App's own wrappers narrow back
    // to float at the boundary (see App.getLonLat/getIxIy), so the
    // comparison narrows the same way here.
    double[] expectedLonLat = Grib2Projection.getLonLat(180, 90, g);
    double[] expectedIxIy = Grib2Projection.getIxIy(0, 0, g);
    assertArrayEquals(new float[] { (float) expectedLonLat[0], (float) expectedLonLat[1] }, app.getLonLat(180, 90), 0.0f);
    assertArrayEquals(new float[] { (float) expectedIxIy[0], (float) expectedIxIy[1] }, app.getIxIy(0, 0), 0.0f);
  }
}
