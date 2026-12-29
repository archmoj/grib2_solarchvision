package grib2_solarchvision;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters). Pulled out
// of App.java's mouseWheel(MouseEvent), exactly as it was (same
// operations, same order) rather than algebraically simplified, so this
// has no behavior difference from what mouseWheel() already did - only a
// name and a way to call it without a GUI.
final class Grib2ViewportMath {

  private Grib2ViewportMath () {}

  /**
   * The new viewport center that keeps (pointX, pointY) visually fixed
   * after scaling the view by zoomFactor around it - the standard
   * "zoom toward the cursor" transform. (pointX, pointY) is already in
   * the same "centered on the viewport" coordinate space as (cenX, cenY)
   * (mouseWheel()'s own x0/y0: mouse position minus half the viewport's
   * width/height) - converting into that space is the caller's job.
   *
   * zoomFactor > 1 zooms in, < 1 zooms out, == 1 is a no-op. This does
   * not touch the zoom level itself - DATA_Viewport_Zoom *= zoomFactor
   * is the caller's own, separate update.
   */
  static float[] zoomedCenter (float cenX, float cenY, float pointX, float pointY, float zoomFactor) {
    float dx = pointX - cenX;
    float dy = pointY - cenY;

    float newPointX = cenX + dx * zoomFactor;
    float newPointY = cenY + dy * zoomFactor;

    float newCenX = cenX + (pointX - newPointX);
    float newCenY = cenY + (pointY - newPointY);

    return new float[] {newCenX, newCenY};
  }
}
