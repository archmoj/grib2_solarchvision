package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Grib2ViewportMath.zoomedCenter() - extracted from App.java's
 * mouseWheel(MouseEvent), where this had no test at all before (it was
 * inline arithmetic that could only be exercised by a live mouse-wheel
 * event in a running GUI). Expected values below are hand-computed by
 * directly following the same three-step derivation the function itself
 * performs (dx/dy, then the scaled point, then the center shift), not
 * from any simplified or independently-derived formula - this checks
 * the actual extraction is behavior-preserving, not a different
 * (even if mathematically equivalent) version of the zoom.
 */
class Grib2ViewportMathTest {

  @Test
  void zoomFactorOne_isANoOp () {
    // dx*1 == dx and dy*1 == dy, so the scaled point equals the
    // original point, and the center shift (point - scaledPoint) is
    // exactly zero - regardless of where the point is relative to the
    // center. mouseWheel() itself never calls this with zoomFactor==1
    // (it guards with "if (refZoom != 1)"), but the function's own
    // contract should hold here too.
    float[] result = Grib2ViewportMath.zoomedCenter(100, 50, 120, 40, 1.0f);
    assertEquals(100f, result[0], 0.0f);
    assertEquals(50f, result[1], 0.0f);
  }

  @Test
  void zoomingAroundTheCurrentCenter_leavesCenterUnchanged () {
    // point == center means dx == dy == 0, so the center shift is zero
    // whatever the zoom factor is - zooming "around" the exact point
    // the view is already centered on should never pan it.
    for (float zoom : new float[]{0.1f, 1.1f, 1 / 1.1f, 5f}) {
      float[] result = Grib2ViewportMath.zoomedCenter(100, 50, 100, 50, zoom);
      assertEquals(100f, result[0], 0.0f, "zoom=" + zoom);
      assertEquals(50f, result[1], 0.0f, "zoom=" + zoom);
    }
  }

  @Test
  void zoomingIn_aroundAnOffsetPoint () {
    // cenX=100, cenY=50, point=(120, 40), zoomFactor=2:
    //   dx=20, dy=-10
    //   newPoint = (100 + 20*2, 50 + -10*2) = (140, 30)
    //   newCen   = (100 + (120-140), 50 + (40-30)) = (80, 60)
    float[] result = Grib2ViewportMath.zoomedCenter(100, 50, 120, 40, 2.0f);
    assertEquals(80f, result[0], 0.0f);
    assertEquals(60f, result[1], 0.0f);
  }

  @Test
  void zoomingOut_aroundAnOffsetPoint () {
    // Same center/point as above, zoomFactor=0.5 (mouseWheel()'s own
    // "zoom out" factor is 1/1.1, but 0.5 keeps the hand-computed
    // numbers simple and exact in float):
    //   dx=20, dy=-10
    //   newPoint = (100 + 20*0.5, 50 + -10*0.5) = (110, 45)
    //   newCen   = (100 + (120-110), 50 + (40-45)) = (110, 45)
    float[] result = Grib2ViewportMath.zoomedCenter(100, 50, 120, 40, 0.5f);
    assertEquals(110f, result[0], 0.0f);
    assertEquals(45f, result[1], 0.0f);
  }

  @Test
  void distanceFromCenterToPoint_scalesExactlyByTheZoomFactor () {
    // Algebraically, newCen = cen + dx*(1 - zoom), so (point - newCen) =
    // dx*zoom exactly - i.e. the offset between the center and the
    // point scales by precisely the zoom factor on every call. Checked
    // here against a repeated zoom-in (factor 1.1, as mouseWheel()
    // itself uses): confirmed numerically first (not assumed) that this
    // means the offset *grows* each step, not shrinks - x0/y0 here are
    // a fixed screen-pixel mouse offset, not a world-space point the
    // view is panning toward, so there is no reason to expect
    // convergence; this only checks the scaling relationship itself
    // stays exact across repeated calls.
    float cenX = 100, cenY = 50;
    final float pointX = 500, pointY = 500;
    final float zoom = 1.1f;

    float offsetX = pointX - cenX;
    float offsetY = pointY - cenY;

    for (int i = 0; i < 5; i++) {
      float[] next = Grib2ViewportMath.zoomedCenter(cenX, cenY, pointX, pointY, zoom);
      offsetX *= zoom;
      offsetY *= zoom;
      assertEquals(pointX - offsetX, next[0], 0.01f, "iteration " + i);
      assertEquals(pointY - offsetY, next[1], 0.01f, "iteration " + i);
      cenX = next[0];
      cenY = next[1];
    }
  }
}
