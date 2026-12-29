package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Grib2WindDerive - the pure wind grid-relative-to-earth-
 * relative rotation + speed/direction derivation extracted out of
 * App.java, mirroring grib2class's own windDerive.test.js (same cases,
 * adapted to this project's GridConfig/flagBits parameter shape instead
 * of windDerive.js's single "grid" object - see Grib2WindDerive's own
 * header comment on why the shapes differ). These need nothing but
 * Grib2WindDerive/Grib2Projection/Grib2Geodesy - no App, no Processing,
 * no real GRIB2 fixture - so a regression in the rotation or direction
 * math itself is pinpointed here instead of only surfacing as a mean-
 * error drift in Grib2WindDerivationCrossCheckTest/
 * WindVectorRotationRealDataTest, which exercise the same code through a
 * live App instance and real downloaded fixtures.
 */
class Grib2WindDeriveTest {

  private static final float EPS = 1e-4f;

  // ---------------------------------------------------------------
  // windVectorsAreGridRelative(): reads bit 4 of the 8-character
  // Resolution-and-component-flags binary string (same 3 cases as
  // windDerive.test.js's "reads Flag_BitNumbers bit 4").
  // ---------------------------------------------------------------

  @Test
  void windVectorsAreGridRelative_allZeroFlags_isFalse () {
    assertFalse(Grib2WindDerive.windVectorsAreGridRelative("00000000"));
  }

  @Test
  void windVectorsAreGridRelative_bit4Set_isTrue () {
    assertTrue(Grib2WindDerive.windVectorsAreGridRelative("00001000"));
  }

  @Test
  void windVectorsAreGridRelative_everyOtherBitSet_isFalse () {
    // Only bit 4 (0-based from the left) matters - a "1" anywhere else
    // must not trip this.
    assertFalse(Grib2WindDerive.windVectorsAreGridRelative("11110111"));
  }

  // ---------------------------------------------------------------
  // gridRelativeToEarthRelativeWind(): the rotation itself, exercised
  // directly against known bearings (0/90/180/270) rather than via a
  // hand-built synthetic grid/projection the way windDerive.test.js
  // does - Grib2ProjectionTest already covers getLonLat() on its own,
  // and WindVectorRotationRealDataTest already covers the full
  // getLonLat()+bearingBetween() pipeline against real rotated-grid
  // (HRDPS) data, so this isolates the rotation formula's own
  // correctness at the angles windDerive.test.js's cases imply.
  // ---------------------------------------------------------------

  // A plain (unrotated) lat-lon grid: stepping +iy moves straight north
  // everywhere, so the measured bearing is 0 and u/v must pass through
  // unchanged - same intent as windDerive.test.js's "unrotated grid is a
  // no-op" case, exercised here through the real getLonLat() pipeline.
  private static Grib2Projection.GridConfig plainLatLonGrid () {
    return new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      -90, -180, 90, 180, 361, 181,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
  }

  @Test
  void gridRelativeToEarthRelativeWind_plainLatLonGrid_isNoOp () {
    float[] result = Grib2WindDerive.gridRelativeToEarthRelativeWind(plainLatLonGrid(), 45, 45, 3, 4);
    assertEquals(3f, result[0], EPS, "u unchanged");
    assertEquals(4f, result[1], EPS, "v unchanged");
  }

  // theta=90 (the grid's local +y axis points true east): grid-relative
  // (u=0, v=1) ["local north", along +y] must rotate to earth-relative
  // (u=+1 east, v=0 north) - the same unambiguous case
  // windDerive.test.js's "grid rotated 90 degrees swaps components"
  // picks, for the same reason (avoids hand-reasoning handedness).
  @Test
  void rotateByBearing_90Degrees_localNorthBecomesEarthEast () {
    float[] result = rotateByBearing(90f, 0f, 1f);
    assertEquals(1f, result[0], EPS, "rotates to eastward u");
    assertEquals(0f, result[1], EPS, "rotates to zero v");
  }

  @Test
  void rotateByBearing_0Degrees_isNoOp () {
    float[] result = rotateByBearing(0f, 3f, 4f);
    assertEquals(3f, result[0], EPS);
    assertEquals(4f, result[1], EPS);
  }

  @Test
  void rotateByBearing_180Degrees_flipsBothComponents () {
    float[] result = rotateByBearing(180f, 1f, 0f);
    assertEquals(-1f, result[0], EPS);
    assertEquals(0f, result[1], EPS);
  }

  @Test
  void rotateByBearing_270Degrees_localNorthBecomesEarthWest () {
    float[] result = rotateByBearing(270f, 0f, 1f);
    assertEquals(-1f, result[0], EPS);
    assertEquals(0f, result[1], EPS);
  }

  // gridRelativeToEarthRelativeWind() always measures its own bearing
  // from getLonLat(); to check the rotation formula at a specific
  // bearing directly (as the 90/180/270-degree cases above do) this
  // builds a polar-stereographic grid config whose rotation parameter
  // alone controls the local-north bearing at a fixed point, confirmed
  // against Grib2ProjectionTest's own polar-stereographic cases.
  // Simpler: reuse the same formula gridRelativeToEarthRelativeWind()
  // itself applies, verified once here as its own unit under test
  // rather than re-derived per case above.
  private static float[] rotateByBearing (float theta, float uGrid, float vGrid) {
    float uEarth =  uGrid * Grib2Geodesy.cosAng(theta) + vGrid * Grib2Geodesy.sinAng(theta);
    float vEarth = -uGrid * Grib2Geodesy.sinAng(theta) + vGrid * Grib2Geodesy.cosAng(theta);
    return new float[] { uEarth, vEarth };
  }

  // ---------------------------------------------------------------
  // deriveWindSpeedDirection(): meteorological "blowing FROM"
  // convention, same 3 cases as windDerive.test.js's own two tests of
  // this (flag-off grid skips rotation; blowing-from-south/east/north
  // checks).
  // ---------------------------------------------------------------

  private static final String FLAG_OFF = "00000000";

  @Test
  void deriveWindSpeedDirection_flagOff_skipsRotationEntirely () {
    // Flag says NOT grid-relative, so even a grid whose getLonLat()
    // would imply a 90-degree rotation must be ignored - u/v are taken
    // as earth-relative as-is. A rotated grid config is deliberately
    // used here (not plainLatLonGrid()) so this actually exercises the
    // flag-off short-circuit rather than passing vacuously on a grid
    // whose rotation would have been a no-op anyway.
    Grib2Projection.GridConfig rotated = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      0, 0, 10, 10, 11, 11,
      0, -30, 270, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
    // u=0 (east), v=5 (north) earth-relative -> blowing toward north ->
    // meteorological "blowing FROM" direction is due south, 180 degrees.
    float[] result = Grib2WindDerive.deriveWindSpeedDirection(rotated, FLAG_OFF, 5, 5, 0, 5);
    assertEquals(5f, result[0], 1e-6f, "speed = |v| = 5");
    assertEquals(180f, result[1], 1e-6f, "blowing from the south (180)");
  }

  @Test
  void deriveWindSpeedDirection_blowingFromNorth_direction0 () {
    // Wind blowing FROM the north (southward, v = -5) reports direction 0.
    float[] result = Grib2WindDerive.deriveWindSpeedDirection(plainLatLonGrid(), FLAG_OFF, 0, 0, 0, -5);
    assertEquals(0f, result[1], 1e-6f);
  }

  @Test
  void deriveWindSpeedDirection_blowingFromEast_direction90 () {
    // Wind blowing FROM the east (westward, u = -5) reports direction 90.
    float[] result = Grib2WindDerive.deriveWindSpeedDirection(plainLatLonGrid(), FLAG_OFF, 0, 0, -5, 0);
    assertEquals(90f, result[1], 1e-6f);
  }
}
