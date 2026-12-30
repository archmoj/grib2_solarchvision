package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for App's two small contour-drawing helpers added alongside
 * Grib2ContourTrace (see that class's own header comment, and
 * App.java's own "Contour/isoline overlay" block in draw() that calls
 * these): contourScreenPos (native grid point -> on-screen pixel,
 * accounting for the viewport's zoom/pan) and contourValueAt (the
 * scalar to contour at a native grid point - the layer's own decoded
 * value, or wind speed for a flowX* layer). The actual marching-squares
 * logic these feed into is Grib2ContourTraceTest's job, not this file's
 * - these two helpers are pure coordinate/lookup plumbing, kept
 * independently testable the same way AppDelegatesToCodecTest guards
 * App's other thin wrappers.
 */
class AppContourTest {

  private static final float EPS = 1e-4f;

  // ---- contourScreenPos ----------------------------------------------

  @Test
  void contourScreenPos_noZoomOrPan_mapsToNativePixelSpace () {
    App app = GribTestSupport.newApp();
    app.gridNx = 10;
    app.gridNy = 10;
    app.gridLa1 = -90; // south-first grid (La2 >= La1), same as GDPS/HRDPS
    app.gridLa2 = 90;
    app.DATA_Viewport_Width = 100;
    app.DATA_Viewport_Height = 100;
    app.DATA_Viewport_Zoom = 1;
    app.DATA_Viewport_CenX = 0;
    app.DATA_Viewport_CenY = 0;

    // (0,0) is the grid's own first row - gridIyToScreenY flips a
    // south-first grid's row order, so iy=0 lands at the BOTTOM of the
    // viewport (screen y = (gridNy-1-0)*H/gridNy = 90), not the top.
    double[] p00 = app.contourScreenPos(0, 0);
    assertEquals(0, p00[0], EPS);
    assertEquals(90, p00[1], EPS);

    double[] pMid = app.contourScreenPos(5, 5);
    assertEquals(50, pMid[0], EPS);
    assertEquals(40, pMid[1], EPS); // (10-1-5)*100/10 = 40
  }

  @Test
  void contourScreenPos_withZoomAndPan_appliesSameAffineAsGraticule () {
    App app = GribTestSupport.newApp();
    app.gridNx = 10;
    app.gridNy = 10;
    app.gridLa1 = -90;
    app.gridLa2 = 90;
    app.DATA_Viewport_Width = 100;
    app.DATA_Viewport_Height = 100;
    app.DATA_Viewport_Zoom = 2;
    app.DATA_Viewport_CenX = 10;
    app.DATA_Viewport_CenY = -5;

    // Native pixel for (5,5): x=50, y=(10-1-5)*100/10=40 (same as the
    // no-zoom case above) - then the shared zoom/pan affine step:
    // x' = (x - W/2)*Zoom + W/2 + CenX = (50-50)*2+50+10 = 60
    // y' = (y - H/2)*Zoom + H/2 + CenY = (40-50)*2+50-5 = 25
    double[] p = app.contourScreenPos(5, 5);
    assertEquals(60, p[0], EPS);
    assertEquals(25, p[1], EPS);
  }

  @Test
  void contourScreenPos_northFirstGrid_doesNotFlipRows () {
    App app = GribTestSupport.newApp();
    app.gridNx = 10;
    app.gridNy = 10;
    app.gridLa1 = 90; // north-first grid (La2 < La1), same as GFS/GEFS
    app.gridLa2 = -90;
    app.DATA_Viewport_Width = 100;
    app.DATA_Viewport_Height = 100;
    app.DATA_Viewport_Zoom = 1;
    app.DATA_Viewport_CenX = 0;
    app.DATA_Viewport_CenY = 0;

    // gridIyToScreenY's own "else" branch: iy=0 -> screen y=0 (no flip).
    double[] p00 = app.contourScreenPos(0, 0);
    assertEquals(0, p00[1], EPS);
  }

  // ---- contourValueAt: ordinary scalar layer --------------------------

  @Test
  void contourValueAt_ordinaryLayer_returnsItsOwnDecodedValue () {
    App app = GribTestSupport.newApp();
    app.gridNx = 3;
    app.gridNy = 3;
    app.Current_timeID = 0;
    app.Current_layerID = 0;
    app.Current_levelID = 0;
    app.Current_memberID = 0;
    app.allDataValues = new float[1][1][1][1][9];
    app.allDataValues[0][0][0][0][1 * 3 + 2] = 42; // iy=1, ix=2

    float v = app.contourValueAt(false, -1, -1, 2, 1);
    assertEquals(42, v, EPS);
  }

  @Test
  void contourValueAt_ordinaryLayer_undefinedSentinelBecomesNaN () {
    App app = GribTestSupport.newApp();
    app.gridNx = 3;
    app.gridNy = 3;
    app.allDataValues = new float[1][1][1][1][9];
    app.allDataValues[0][0][0][0][0] = app.FLOAT_undefined;

    float v = app.contourValueAt(false, -1, -1, 0, 0);
    assertTrue(Float.isNaN(v), "FLOAT_undefined's own sentinel must read as NaN, not as a huge real value");
  }

  // ---- contourValueAt: flowX* layers (wind speed) ---------------------

  @Test
  void contourValueAt_flowXLayer_computesWindSpeedFromUAndV () {
    App app = GribTestSupport.newApp();
    app.gridNx = 3;
    app.gridNy = 3;
    app.Current_timeID = 0;
    app.Current_levelID = 0;
    app.Current_memberID = 0;

    int windULayerID = 0;
    int windVLayerID = 1;
    app.allDataValues = new float[1][2][1][1][9];
    app.allDataValues[0][windULayerID][0][0][0] = 3;
    app.allDataValues[0][windVLayerID][0][0][0] = 4;

    float speed = app.contourValueAt(true, windULayerID, windVLayerID, 0, 0);
    assertEquals(5, speed, EPS, "sqrt(3^2+4^2) = 5");
  }

  @Test
  void contourValueAt_flowXLayer_eitherComponentUndefined_returnsNaN () {
    App app = GribTestSupport.newApp();
    app.gridNx = 3;
    app.gridNy = 3;

    int windULayerID = 0;
    int windVLayerID = 1;
    app.allDataValues = new float[1][2][1][1][9];
    app.allDataValues[0][windULayerID][0][0][0] = app.FLOAT_undefined;
    app.allDataValues[0][windVLayerID][0][0][0] = 4;

    float speed = app.contourValueAt(true, windULayerID, windVLayerID, 0, 0);
    assertTrue(Float.isNaN(speed), "a flowX wind-speed contour must skip a point with either component missing");
  }

  @Test
  void contourValueAt_flowXLayer_magnitudeIsSameRegardlessOfComponentRotation () {
    // Direct check of the rotation-invariance argument behind skipping
    // windVectorsAreGridRelative() here (see contourValueAt's own
    // header comment): rotating (u, v) by any angle must leave
    // sqrt(u^2+v^2) unchanged.
    App app = GribTestSupport.newApp();
    app.gridNx = 1;
    app.gridNy = 1;

    int windULayerID = 0;
    int windVLayerID = 1;

    double theta = 37; // arbitrary rotation angle, degrees
    double u = 6, v = -2.5;
    double rotatedU = u * Math.cos(Math.toRadians(theta)) - v * Math.sin(Math.toRadians(theta));
    double rotatedV = u * Math.sin(Math.toRadians(theta)) + v * Math.cos(Math.toRadians(theta));

    app.allDataValues = new float[1][2][1][1][1];
    app.allDataValues[0][windULayerID][0][0][0] = (float) u;
    app.allDataValues[0][windVLayerID][0][0][0] = (float) v;
    float speedBefore = app.contourValueAt(true, windULayerID, windVLayerID, 0, 0);

    app.allDataValues[0][windULayerID][0][0][0] = (float) rotatedU;
    app.allDataValues[0][windVLayerID][0][0][0] = (float) rotatedV;
    float speedAfter = app.contourValueAt(true, windULayerID, windVLayerID, 0, 0);

    assertEquals(speedBefore, speedAfter, EPS);
  }
}
