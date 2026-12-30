package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

// Grib2Geodesy/Grib2Projection/Grib2MathUtil/Grib2WindDerive are double
// internally (2026-12), with a float (F32) entry point of each
// precision-carrying method added the same month for callers that are
// float-native end to end - see each class's own "float (f32) entry
// points" section for the full rationale, including why these are named
// distinctly (F32 suffix) rather than overloading the double methods'
// own names (App.java itself already uses these, see
// AppDelegatesToCodecTest).
//
// Every F32 entry point here is a pure widen-call-narrow wrapper around
// its double counterpart, so this is a narrow, mechanical guard - not a
// retest of the actual math (Grib2GeodesyTest/Grib2ProjectionTest/
// Grib2MathUtilTest/Grib2WindDeriveTest already cover that against the
// double methods directly) - just confirming each F32 entry point
// returns exactly what narrowing the double method's own result would
// give, so a future edit to one side can't silently drift from the
// other.
class Grib2FloatOverloadsTest {

  @Test
  void geodesyFloatEntryPoints_matchNarrowedDoubleResults () {
    assertEquals((float) Grib2Geodesy.sinAng(30.0), Grib2Geodesy.sinAngF32(30f));
    assertEquals((float) Grib2Geodesy.cosAng(60.0), Grib2Geodesy.cosAngF32(60f));
    assertEquals((float) Grib2Geodesy.tanAng(45.0), Grib2Geodesy.tanAngF32(45f));
    assertEquals((float) Grib2Geodesy.asinAng(1.0), Grib2Geodesy.asinAngF32(1f));
    assertEquals((float) Grib2Geodesy.acosAng(0.0), Grib2Geodesy.acosAngF32(0f));
    assertEquals((float) Grib2Geodesy.atanAng(1.0), Grib2Geodesy.atanAngF32(1f));
    assertEquals((float) Grib2Geodesy.atan2Ang(1.0, 1.0), Grib2Geodesy.atan2AngF32(1f, 1f));
    assertEquals((float) Grib2Geodesy.distLonLat(0.0, 0.0, 1.0, 1.0), Grib2Geodesy.distLonLatF32(0f, 0f, 1f, 1f));
    assertEquals((float) Grib2Geodesy.bearingBetween(0.0, 0.0, 1.0, 1.0), Grib2Geodesy.bearingBetweenF32(0f, 0f, 1f, 1f));
    assertEquals(
      (float) Grib2Geodesy.bilinearCircularMeanDeg(350.0, 10.0, 350.0, 10.0, 0.5, 0.5),
      Grib2Geodesy.bilinearCircularMeanDegF32(350f, 10f, 350f, 10f, 0.5f, 0.5f)
    );

    double[] destD = Grib2Geodesy.destinationPoint(-79.4, 43.7, 230.0, 50.0);
    float[] destF = Grib2Geodesy.destinationPointF32(-79.4f, 43.7f, 230f, 50f);
    assertArrayEquals(new float[] { (float) destD[0], (float) destD[1] }, destF, 0.0f);
  }

  @Test
  void projectionFloatEntryPoints_matchNarrowedDoubleResults () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE, -90, -180, 90, 180, 360, 180,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );

    double[] lonLatD = Grib2Projection.getLonLat(180.0, 90.0, g);
    float[] lonLatF = Grib2Projection.getLonLatF32(180f, 90f, g);
    assertArrayEquals(new float[] { (float) lonLatD[0], (float) lonLatD[1] }, lonLatF, 0.0f);

    double[] ixIyD = Grib2Projection.getIxIy(0.0, 0.0, g);
    float[] ixIyF = Grib2Projection.getIxIyF32(0f, 0f, g);
    assertArrayEquals(new float[] { (float) ixIyD[0], (float) ixIyD[1] }, ixIyF, 0.0f);
  }

  @Test
  void mathUtilFloatEntryPoint_matchesNarrowedDoubleResult () {
    assertEquals((float) Grib2MathUtil.roundTo(7.3, 5.0), Grib2MathUtil.roundToF32(7.3f, 5f));
  }

  @Test
  void windDeriveFloatEntryPoints_matchNarrowedDoubleResults () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE, -90, -180, 90, 180, 360, 180,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
    String flagBitsGridRelative = "00011000"; // bit index 4 (0-based) set - see windVectorsAreGridRelative

    double[] rotD = Grib2WindDerive.gridRelativeToEarthRelativeWind(g, 100.0, 50.0, 3.0, 4.0);
    float[] rotF = Grib2WindDerive.gridRelativeToEarthRelativeWindF32(g, 100f, 50f, 3f, 4f);
    assertArrayEquals(new float[] { (float) rotD[0], (float) rotD[1] }, rotF, 0.0f);

    double[] speedDirD = Grib2WindDerive.deriveWindSpeedDirection(g, flagBitsGridRelative, 100.0, 50.0, 3.0, 4.0);
    float[] speedDirF = Grib2WindDerive.deriveWindSpeedDirectionF32(g, flagBitsGridRelative, 100f, 50f, 3f, 4f);
    assertArrayEquals(new float[] { (float) speedDirD[0], (float) speedDirD[1] }, speedDirF, 0.0f);
  }
}
