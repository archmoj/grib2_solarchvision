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

    // Grib2Geodesy is double internally (2026-12), with a float (F32)
    // entry point of each method added the same month (see its own
    // "float (f32) entry points" section, including why they're named
    // distinctly rather than overloading) - App's wrappers now call
    // those F32 entry points directly (see e.g. App.sin_ang), so this
    // compares like for like with no narrowing of its own needed here.
    // (Comparing against the raw double method instead would be too
    // strict - e.g. sinAng(30) is 0.49999999999999994 in double but
    // rounds to exactly 0.5f in float - which is exactly why the F32
    // entry points, not a delta-tolerant comparison, are the right fix.)
    assertEquals(Grib2Geodesy.sinAngF32(30f), app.sin_ang(30));
    assertEquals(Grib2Geodesy.cosAngF32(60f), app.cos_ang(60));
    assertEquals(Grib2Geodesy.tanAngF32(45f), app.tan_ang(45));
    assertEquals(Grib2Geodesy.asinAngF32(1f), app.asin_ang(1));
    assertEquals(Grib2Geodesy.acosAngF32(0f), app.acos_ang(0));
    assertEquals(Grib2Geodesy.atanAngF32(1f), app.atan_ang(1));
    assertEquals(Grib2Geodesy.atan2AngF32(1f, 1f), app.atan2_ang(1, 1));
    assertEquals((float) Grib2Geodesy.distLonLat(0, 0, 1, 1), app.dist_lon_lat(0, 0, 1, 1));

    assertArrayEquals(Grib2Geodesy.destinationPointF32(-79.4f, 43.7f, 230f, 50f), app.destinationPoint(-79.4f, 43.7f, 230, 50), 0.0f);

    assertEquals(Grib2Geodesy.bearingBetweenF32(0f, 0f, 1f, 1f), app.bearingBetween(0, 0, 1, 1));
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

    assertEquals(Grib2MathUtil.roundToF32(7.3f, 5), app.roundTo(7.3f, 5));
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

    // Grib2Projection is double internally too, with a float (F32) entry
    // point of getLonLat/getIxIy added the same month - App's own
    // wrappers call those directly (see App.getLonLat/getIxIy), so this
    // compares like for like.
    assertArrayEquals(Grib2Projection.getLonLatF32(180f, 90f, g), app.getLonLat(180, 90), 0.0f);
    assertArrayEquals(Grib2Projection.getIxIyF32(0f, 0f, g), app.getIxIy(0, 0), 0.0f);
  }
}
