package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import processing.awt.PGraphicsJava2D;

/**
 * "Image tests" for App.drawContourOverlay - render it against a real,
 * headless Processing PGraphics (PGraphicsJava2D, constructed directly
 * rather than through PApplet.createGraphics, which needs a running
 * sketch's own this.g to already exist - see drawContourOverlay's own
 * header comment) and assert the actual drawn pixel colors, not just
 * the segment/coordinate math feeding into it (that part is already
 * covered, separately, by Grib2ContourTraceTest and AppContourTest).
 *
 * This is this project's counterpart to grib2class.js's own
 * test/imageRender.test.js: a decode/draw bug that gets every number
 * right but puts it in the wrong place on screen - a transposed grid, a
 * flipped row, a drawing call that silently never ran - passes a purely
 * numeric test but is wrong the moment you actually look at the
 * picture. The wind-arrow bug fixed earlier this project (the arrow-
 * drawing loop never checking windVectorsAreGridRelative()) is exactly
 * that shape of bug: every function it called was already correct and
 * already unit-tested, and nothing but looking at an actual rendered
 * frame caught it.
 *
 * PGraphicsJava2D needs no display/Xvfb at all - setSize()/beginDraw()/
 * endDraw()/loadPixels() all work in a plain headless JVM, confirmed
 * against this exact Processing version before writing these tests.
 *
 * Expected pixel values below were captured from an actual run of this
 * exact code (not hand-derived from the alpha formula), same fixture
 * discipline as every other fixture-based test in this repo - though
 * the alpha-blend arithmetic does check out exactly: stroke(0,
 * CONTOUR_STROKE_OPACITY) over an opaque white background blends to
 * 255 * (1 - CONTOUR_STROKE_OPACITY/255) = 255 * (1 - 217/255) = 38
 * per channel (0x26), which is exactly what came back.
 *
 * Every test uses a tiny 2x2-point (one cell) grid on a plain,
 * unrotated lat/lon layout (gridLa1=90 > gridLa2=-90, so
 * contourScreenPos does not flip rows - see
 * AppContourTest.contourScreenPos_northFirstGrid_doesNotFlipRows) on a
 * 20x20 canvas with no zoom/pan, so the one cell's 4 corners land at
 * screen pixels (0,0)/(10,0)/(10,10)/(0,10) exactly - hand-traceable
 * the same way Grib2ContourTraceTest's unit-square cases are.
 *
 * App mutates several static fields (DATA_allLayers,
 * DATA_layerContourThresholds, and - for the flowX* tests, which scan
 * DATA_allLayers[0 .. DATA_numLayers) to find WindU/WindV - DATA_numLayers
 * itself) that other test classes also touch - same caution AppTest's
 * own header documents for parseArgs(). Every test here saves and
 * restores all of them in a try/finally, so it can never leak state
 * into another test regardless of run order.
 */
class AppContourImageTest {

  private static final int CANVAS_SIZE = 20;

  private static PGraphicsJava2D newCanvas () {
    PGraphicsJava2D pg = new PGraphicsJava2D();
    pg.setSize(CANVAS_SIZE, CANVAS_SIZE);
    pg.beginDraw();
    pg.background(255);
    return pg;
  }

  private static int pixelAt (PGraphicsJava2D pg, int x, int y) {
    pg.loadPixels();
    return pg.pixels[y * CANVAS_SIZE + x];
  }

  private static App newAppWithOneCellGrid () {
    App app = GribTestSupport.newApp();
    app.gridNx = 2;
    app.gridNy = 2;
    app.gridLa1 = 90;  // north-first: contourScreenPos does not flip rows
    app.gridLa2 = -90;
    app.DATA_Viewport_Width = CANVAS_SIZE;
    app.DATA_Viewport_Height = CANVAS_SIZE;
    app.DATA_Viewport_Zoom = 1;
    app.DATA_Viewport_CenX = 0;
    app.DATA_Viewport_CenY = 0;
    app.Current_timeID = 0;
    app.Current_levelID = 0;
    app.Current_memberID = 0;
    return app;
  }

  // ---- ordinary scalar layer ------------------------------------------

  @Test
  void drawContourOverlay_ordinaryLayer_drawsLineAtExactExpectedPixels () {
    int[] savedLayers = App.DATA_allLayers;
    float[][] savedThresholds = App.DATA_layerContourThresholds;
    try {
      App.DATA_allLayers = new int[]{ App.LAYER_drybulb };
      App.DATA_layerContourThresholds = new float[][]{ new float[]{ 5 } };

      App app = newAppWithOneCellGrid();
      app.Current_layerID = 0;

      // Same (0,0,10,10) corner pattern as
      // Grib2ContourTraceTest.traceCell_topRowAboveThreshold_... -
      // threshold=5 crosses only the left/right edges, giving one
      // horizontal segment at screen y=5 spanning x=0..10.
      app.allDataValues = new float[1][1][1][1][4];
      app.allDataValues[0][0][0][0][0 * 2 + 0] = 0;  // ix=0,iy=0
      app.allDataValues[0][0][0][0][0 * 2 + 1] = 0;  // ix=1,iy=0
      app.allDataValues[0][0][0][0][1 * 2 + 1] = 10; // ix=1,iy=1
      app.allDataValues[0][0][0][0][1 * 2 + 0] = 10; // ix=0,iy=1

      PGraphicsJava2D pg = newCanvas();
      app.drawContourOverlay(pg);
      pg.endDraw();

      int onLine1 = pixelAt(pg, 5, 5);
      int onLine2 = pixelAt(pg, 2, 5);
      int offLineAbove = pixelAt(pg, 5, 2);
      int offLineBelow = pixelAt(pg, 5, 15);

      // 0xff262626: opaque, (38,38,38) per channel - see this class's
      // own header comment for the alpha-blend arithmetic.
      assertEquals(0xff262626, onLine1, "pixel on the drawn contour line must show the blended stroke color");
      assertEquals(0xff262626, onLine2, "every pixel along the horizontal line must match, not just one sample point");
      assertEquals(0xffffffff, offLineAbove, "a pixel above the line must be untouched background white");
      assertEquals(0xffffffff, offLineBelow, "a pixel below the line must be untouched background white");
    } finally {
      App.DATA_allLayers = savedLayers;
      App.DATA_layerContourThresholds = savedThresholds;
    }
  }

  @Test
  void drawContourOverlay_noThresholdsRequested_canvasStaysUntouched () {
    int[] savedLayers = App.DATA_allLayers;
    float[][] savedThresholds = App.DATA_layerContourThresholds;
    try {
      App.DATA_allLayers = new int[]{ App.LAYER_drybulb };
      App.DATA_layerContourThresholds = new float[][]{ new float[0] }; // no "|" suffix

      App app = newAppWithOneCellGrid();
      app.Current_layerID = 0;
      app.allDataValues = new float[1][1][1][1][4];
      app.allDataValues[0][0][0][0][1] = 10; // some real data present, just no thresholds requested

      PGraphicsJava2D pg = newCanvas();
      app.drawContourOverlay(pg);
      pg.endDraw();

      for (int y = 0; y < CANVAS_SIZE; y++) {
        for (int x = 0; x < CANVAS_SIZE; x++) {
          assertEquals(0xffffffff, pixelAt(pg, x, y),
            "with no '|thresholds' requested, drawContourOverlay must draw nothing at all, at (" + x + "," + y + ")");
        }
      }
    } finally {
      App.DATA_allLayers = savedLayers;
      App.DATA_layerContourThresholds = savedThresholds;
    }
  }

  // ---- flowX* layer (contours wind speed) -----------------------------

  @Test
  void drawContourOverlay_flowXLayer_contoursWindSpeedAtSamePixelsAsOrdinaryLayer () {
    int[] savedLayers = App.DATA_allLayers;
    float[][] savedThresholds = App.DATA_layerContourThresholds;
    int savedNumLayers = App.DATA_numLayers;
    try {
      // 3 layers: WindU, WindV, and the flowX "layer" being drawn -
      // drawContourOverlay finds WindU/WindV by scanning
      // DATA_allLayers[0 .. DATA_numLayers), the same way the arrow-
      // drawing block in draw() does - DATA_numLayers (not
      // DATA_allLayers.length) bounds that scan, and GribTestSupport
      // leaves it at 1, so it must be set here too or WindV (index 1)
      // is never found.
      App app = newAppWithOneCellGrid();

      // Set AFTER newAppWithOneCellGrid(), not before: GribTestSupport's
      // own setMinimalDataDimensions() (called from inside it) resets
      // DATA_numLayers to 1 unconditionally, which would silently undo
      // this if set first.
      App.DATA_allLayers = new int[]{ App.LAYER_windU, App.LAYER_windV, App.LAYER_flowXonly };
      App.DATA_layerContourThresholds = new float[][]{ new float[0], new float[0], new float[]{ 5 } };
      App.DATA_numLayers = 3;

      app.Current_layerID = 2; // the flowXonly entry

      // u,v chosen so sqrt(u^2+v^2) reproduces the exact same (0,0,10,10)
      // corner pattern the ordinary-layer test above used directly -
      // (0,0) at two corners, (6,8) (magnitude 10) at the other two -
      // so the expected line position and blended pixel color are
      // identical to that test, as a cross-check that the flowX wind-
      // speed path and a plain scalar layer draw the same way once
      // their corner values agree.
      app.allDataValues = new float[1][3][1][1][4];
      int windU = 0, windV = 1;
      app.allDataValues[0][windU][0][0][0 * 2 + 0] = 0; app.allDataValues[0][windV][0][0][0 * 2 + 0] = 0; // ix=0,iy=0
      app.allDataValues[0][windU][0][0][0 * 2 + 1] = 0; app.allDataValues[0][windV][0][0][0 * 2 + 1] = 0; // ix=1,iy=0
      app.allDataValues[0][windU][0][0][1 * 2 + 1] = 6; app.allDataValues[0][windV][0][0][1 * 2 + 1] = 8; // ix=1,iy=1
      app.allDataValues[0][windU][0][0][1 * 2 + 0] = 6; app.allDataValues[0][windV][0][0][1 * 2 + 0] = 8; // ix=0,iy=1

      PGraphicsJava2D pg = newCanvas();
      app.drawContourOverlay(pg);
      pg.endDraw();

      assertEquals(0xff262626, pixelAt(pg, 5, 5), "flowX wind-speed contour must land at the same pixel as the equivalent scalar field");
      assertEquals(0xffffffff, pixelAt(pg, 5, 2), "off the contour line must stay untouched background white");
    } finally {
      App.DATA_allLayers = savedLayers;
      App.DATA_layerContourThresholds = savedThresholds;
      App.DATA_numLayers = savedNumLayers;
    }
  }

  @Test
  void drawContourOverlay_flowXLayer_missingWindVLayer_drawsNothing () {
    int[] savedLayers = App.DATA_allLayers;
    float[][] savedThresholds = App.DATA_layerContourThresholds;
    int savedNumLayers = App.DATA_numLayers;
    try {
      App app = newAppWithOneCellGrid();

      // Only WindU present, no WindV - drawContourOverlay's own
      // precondition (mirroring the arrow-drawing block's own) must
      // skip drawing entirely rather than tracing an all-NaN field. Set
      // after newAppWithOneCellGrid() for the same reason as the test
      // above (setMinimalDataDimensions() would otherwise reset
      // DATA_numLayers back to 1, making this pass for the wrong
      // reason - never actually scanning index 1 at all, rather than
      // scanning it and genuinely finding no WindV there).
      App.DATA_allLayers = new int[]{ App.LAYER_windU, App.LAYER_flowXonly };
      App.DATA_layerContourThresholds = new float[][]{ new float[0], new float[]{ 5 } };
      App.DATA_numLayers = 2;

      app.Current_layerID = 1;
      app.allDataValues = new float[1][2][1][1][4];
      app.allDataValues[0][0][0][0][1] = 6;

      PGraphicsJava2D pg = newCanvas();
      app.drawContourOverlay(pg);
      pg.endDraw();

      assertEquals(0xffffffff, pixelAt(pg, 5, 5), "with no WindV layer present, nothing should be drawn");
    } finally {
      App.DATA_allLayers = savedLayers;
      App.DATA_layerContourThresholds = savedThresholds;
      App.DATA_numLayers = savedNumLayers;
    }
  }
}
