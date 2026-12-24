package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

// Regression guard for Grib2Geodesy. destinationPoint/bearingBetween place
// ring2's actual sample points and compute the XML "dist_angle" attribute,
// but before this extraction RingSelectionTest only ever checked ring
// point *counts* - never that a point lands at the right position or
// bearing. Every expected value here was independently verified via a
// standalone javac/java run (known trig identities, a known ~111.1
// km-per-degree equatorial longitude spacing, and destinationPoint/
// bearingBetween checked as inverses of each other) before this test was
// written - see Grib2Geodesy's own doc comment.
class Grib2GeodesyTest {

  private static final float EPS = 1e-4f;

  @Test
  void trigHelpers_matchKnownAngleIdentities () {
    assertEquals(0.5f, Grib2Geodesy.sinAng(30), EPS);
    assertEquals(0.5f, Grib2Geodesy.cosAng(60), EPS);
    assertEquals(1.0f, Grib2Geodesy.tanAng(45), EPS);
    assertEquals(90.0f, Grib2Geodesy.asinAng(1), EPS);
    assertEquals(90.0f, Grib2Geodesy.acosAng(0), EPS);
    assertEquals(45.0f, Grib2Geodesy.atan2Ang(1, 1), EPS);
  }

  @Test
  void distLonLat_sameSamePoint_isZero () {
    assertEquals(0.0f, Grib2Geodesy.distLonLat(45, 45, 45, 45), 0.0f);
  }

  @Test
  void distLonLat_oneEquatorialDegree_isAboutOneHundredElevenKm () {
    // One degree of longitude at the equator is ~111.1 km at Earth's mean
    // radius - a standard, independently-known reference figure.
    float d = Grib2Geodesy.distLonLat(0, 0, 1, 0);
    assertEquals(111.13f, d, 0.1f);
  }

  @Test
  void destinationPoint_dueEast_oneEquatorialDegree () {
    float oneDegKm = (2 * (float) Math.PI * Grib2Geodesy.EARTH_RADIUS_KM) / 360.0f;
    float[] dest = Grib2Geodesy.destinationPoint(0, 0, 90, oneDegKm);
    assertEquals(1.0f, dest[0], EPS);
    assertEquals(0.0f, dest[1], 1e-5f);
  }

  @Test
  void destinationPoint_dueNorth_oneEquatorialDegree () {
    float oneDegKm = (2 * (float) Math.PI * Grib2Geodesy.EARTH_RADIUS_KM) / 360.0f;
    float[] dest = Grib2Geodesy.destinationPoint(10, 0, 0, oneDegKm);
    assertEquals(10.0f, dest[0], EPS);
    assertEquals(1.0f, dest[1], EPS);
  }

  @Test
  void bearingBetween_isInverseOf_destinationPoint_east () {
    float oneDegKm = (2 * (float) Math.PI * Grib2Geodesy.EARTH_RADIUS_KM) / 360.0f;
    float[] dest = Grib2Geodesy.destinationPoint(0, 0, 90, oneDegKm);
    assertEquals(90.0f, Grib2Geodesy.bearingBetween(0, 0, dest[0], dest[1]), EPS);
  }

  @Test
  void bearingBetween_isInverseOf_destinationPoint_north () {
    float oneDegKm = (2 * (float) Math.PI * Grib2Geodesy.EARTH_RADIUS_KM) / 360.0f;
    float[] dest = Grib2Geodesy.destinationPoint(10, 0, 0, oneDegKm);
    assertEquals(0.0f, Grib2Geodesy.bearingBetween(10, 0, dest[0], dest[1]), EPS);
  }

  @Test
  void roundTrip_destinationPoint_thenDistLonLat_recoversDistance () {
    // A bearing that isn't a cardinal direction, to exercise the general
    // case rather than just the N/E axis-aligned ones above.
    float[] dest = Grib2Geodesy.destinationPoint(-79.4f, 43.7f, 230, 50);
    float roundTripDist = Grib2Geodesy.distLonLat(-79.4, 43.7, dest[0], dest[1]);
    assertEquals(50.0f, roundTripDist, 0.01f);
  }

  // bilinearCircularMeanDeg: see App.isCircularDirectionParameter/
  // buildInterpolatedSampleXML for why wind/wave/current direction needs
  // this instead of the ordinary bilinear blend used for every other
  // field - the worked example below (350/10 averaging to 180 under plain
  // linear blending, the exact opposite of the right answer) is this
  // method's whole reason to exist.

  @Test
  void bilinearCircularMeanDeg_allFourCornersEqual_returnsThatAngle () {
    // Degenerate case: no actual blending needed, just confirms the
    // round trip (angle -> unit vector -> angle) is lossless at an
    // arbitrary non-cardinal angle.
    assertEquals(123.0f, Grib2Geodesy.bilinearCircularMeanDeg(123, 123, 123, 123, 0.37f, 0.81f), EPS);
  }

  @Test
  void bilinearCircularMeanDeg_wraparound_350and10_equalWeight_givesNorth () {
    // The motivating case: two corners either side of the 0/360 seam,
    // equal weight. The correct circular mean is due north (0, i.e.
    // 360) - plain linear averaging of the raw numbers would instead
    // give 180 (due south), the exact opposite answer.
    float result = Grib2Geodesy.bilinearCircularMeanDeg(350, 10, 350, 10, 0.5f, 0.5f);
    // 0 and 360 are the same heading - accept either, since the (+360)%360
    // normalization could legitimately land on exactly 0 here given the
    // corners are symmetric around the seam.
    float distanceFromNorth = Math.min(result, 360 - result);
    assertEquals(0.0f, distanceFromNorth, EPS);
  }

  @Test
  void bilinearCircularMeanDeg_wraparound_350and10_unequalWeight_leansTowardHeavierCorner () {
    // Same two corners as above, but weighted 90% toward the 350 corner -
    // the correct circular mean (351.97, independently computed via
    // Python's math.atan2 on the same weighted sin/cos sums) leans toward
    // 350 (i.e. just west of due north), not toward 10, and nowhere near
    // the plain-arithmetic-mean answer (316, which a naive weighted
    // average of 350*0.9 + 10*0.1 would wrongly give).
    float result = Grib2Geodesy.bilinearCircularMeanDeg(350, 10, 350, 10, 0.1f, 0.5f);
    assertEquals(351.97f, result, 0.01f);
  }

  @Test
  void bilinearCircularMeanDeg_noWraparound_ordinaryCase_matchesPlainBilinear () {
    // Away from the 0/360 seam, the circular mean and the ordinary
    // (plain-number) bilinear blend should agree closely - circular
    // averaging isn't "different" from ordinary averaging in general,
    // it only diverges specifically at the wraparound.
    float circular = Grib2Geodesy.bilinearCircularMeanDeg(80, 100, 80, 100, 0.5f, 0.5f);
    assertEquals(90.0f, circular, 0.1f);
  }

  @Test
  void bilinearCircularMeanDeg_exactOpposites_doesNotThrow () {
    // Degenerate/ambiguous case (e.g. a near-calm spot where the 4
    // corners' headings roughly cancel): sin/cos both land near 0,
    // Math.atan2(0, 0) is mathematically undefined but Java defines it as
    // exactly 0 rather than throwing - this just confirms no exception
    // and a value in the valid [0, 360) range, not a specific number.
    float result = Grib2Geodesy.bilinearCircularMeanDeg(0, 180, 90, 270, 0.5f, 0.5f);
    assertEquals(true, (result >= 0.0f) && (result < 360.0f));
  }
}
