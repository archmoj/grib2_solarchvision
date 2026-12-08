package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * App.windVectorsAreGridRelative() and
 * App.gridRelativeToEarthRelativeWind(ix, iy, u, v) - both already pure
 * (no refactor needed: everything they touch is either a plain instance
 * field or another already-tested pure method - getLonLat/bearingBetween/
 * sin_ang/cos_ang), but with zero test coverage before this file.
 *
 * windVectorsAreGridRelative() reads bit 5 (GRIB2's own 1-based, MSB-
 * first numbering - see WMO Table 3.3/3.4 "Resolution and component
 * flags") of gridResolutionAndComponentFlags - that is bit index 4 in
 * an 8-character left-to-right binary string, i.e. the "8" place
 * value.
 *
 * gridRelativeToEarthRelativeWind() rotates by the compass bearing of
 * one small step in the +iy direction, which Grib2ProjectionTest's own
 * plainLatLonGrid() already established depends on the sign of
 * (gridLa2 - gridLa1) (see screenYToGridIy()'s own comment in App.java).
 * Two cases below use that fact directly rather than guessing at it:
 *  - a south-first grid (La1=-90, La2=90, same as GDPS/HRDPS/etc.),
 *    where +iy moves north, giving an exact (not approximate) 0 degree
 *    bearing - sin/cos of exactly 0 degrees have no floating-point
 *    rounding at all (Math.sin(0.0)==0.0, Math.cos(0.0)==1.0 exactly,
 *    and atan2(0, positive)==0 exactly - none of the three involve
 *    Math.PI, unlike every other angle), so the rotation is an exact
 *    no-op: earth-relative must equal grid-relative bit for bit.
 *  - a north-first grid (La1=90, La2=-90, same as GFS/GEFS/RRFS/IFS),
 *    where +iy moves south, giving a 180 degree bearing - here
 *    Math.sin(180 degrees in radians) is not exactly 0 in floating
 *    point (confirmed by hand with a standalone script before writing
 *    this: about -8.7e-8 at float precision), so this one uses a loose
 *    delta rather than exact equality.
 */
class WindVectorRotationTest {

  private static App plainLatLonGrid (float la1, float la2) {
    App app = GribTestSupport.newApp();
    app.gridTypeOfProjection = 0;
    app.gridLa1 = la1; app.gridLo1 = -180;
    app.gridLa2 = la2; app.gridLo2 = 180;
    app.gridNx = 360;  app.gridNy = 180;
    return app;
  }

  // ---- windVectorsAreGridRelative ------------------------------------

  @Test
  void flagsZero_meansEarthRelative () {
    App app = GribTestSupport.newApp();
    app.gridResolutionAndComponentFlags = 0; // "00000000"
    assertFalse(app.windVectorsAreGridRelative());
  }

  @Test
  void bit5Set_meansGridRelative () {
    App app = GribTestSupport.newApp();
    app.gridResolutionAndComponentFlags = 8; // "00001000" - bit index 4
    assertTrue(app.windVectorsAreGridRelative());
  }

  @Test
  void allFlagsSet_meansGridRelative () {
    App app = GribTestSupport.newApp();
    app.gridResolutionAndComponentFlags = 255; // "11111111"
    assertTrue(app.windVectorsAreGridRelative());
  }

  @Test
  void aDifferentBitSet_isNotMistakenForBit5 () {
    App app = GribTestSupport.newApp();
    app.gridResolutionAndComponentFlags = 16; // "00010000" - bit index 3, not 4
    assertFalse(app.windVectorsAreGridRelative(),
      "only bit index 4 (value 8) should flip this - not any nonzero flags value");
  }

  // ---- gridRelativeToEarthRelativeWind --------------------------------

  @Test
  void southFirstGrid_exactZeroBearing_isANoOpRotation () {
    App app = plainLatLonGrid(-90, 90); // La2 > La1: +iy moves north, same as GDPS/HRDPS/etc.

    float[] result = app.gridRelativeToEarthRelativeWind(180, 90, 5, 3);
    assertEquals(5f, result[0], 0.0f);
    assertEquals(3f, result[1], 0.0f);
  }

  @Test
  void northFirstGrid_180degreeBearing_negatesBothComponents () {
    App app = plainLatLonGrid(90, -90); // La2 < La1: +iy moves south, same as GFS/GEFS/RRFS/IFS

    float[] result = app.gridRelativeToEarthRelativeWind(180, 90, 5, 3);
    assertEquals(-5f, result[0], 1e-3f);
    assertEquals(-3f, result[1], 1e-3f);
  }
}
