package grib2_solarchvision;

import java.awt.image.BufferedImage;

// Test-support helper (not itself a @Test class) - a direct, mechanical
// port of grib2class.js's own test-support/basicPlotRender.js (see that
// file's own header comment for the full "based on archmoj/opengrib2's
// basic_plot.js" lineage) to a plain java.awt.image.BufferedImage,
// deliberately independent of App.java/Processing entirely: this reads
// only a GRIB2CLASS's own decoded DataValues/Nx/Ny plus
// Grib2Projection.getLonLat, the same minimal surface the JS original
// needs (grid.DataValues/Nx/Ny/getLonLat) - no PImage, no PGraphics, no
// palette/statistics machinery, which is exactly why this can cover
// every real domain without the App-side image-test entanglement
// AppContourImageTest's own header comment discusses avoiding.
//
// grid.DataValues (one array per ensemble member) is averaged into a
// single 0..1 "ratio" per point (each member's own min/max normalizes it
// first, so members are comparable before averaging), then that ratio is
// colored via a small red/white/blue diverging colorscale and written
// into a BufferedImage, one pixel per grid point. A missing value
// (GRIB2CLASS.FLOAT_undefined - this decoder's own sentinel, not NaN) is
// drawn as mid-gray, same RGBA (127,127,127,127) as the JS original's
// NaN branch.
//
// Same north-up row-flip handling as the JS original, for the same
// reason: GRIB2's own i/j scanning direction (Section 3's scanning mode
// flags) decides whether row 0 of DataValues is the grid's northern or
// southern edge, and comparing the already-validated getLonLat's own
// latitude at row 0 against row Ny-1 (rather than re-reading the raw
// scanning-mode bits here) decides whether to flip, so this stays
// correct for every grid type Grib2Projection.getLonLat supports, not
// just plain lat/lon - same reasoning, same approach as the JS original.
final class Grib2BasicPlotRender {

  private Grib2BasicPlotRender () {}

  static BufferedImage render (GRIB2CLASS grid, Grib2Projection.GridConfig gridConfig) {
    int nx = grid.Nx;
    int ny = grid.Ny;
    int nPoints = nx * ny;
    int nMembers = grid.DataValues.length;

    double[] ratios = new double[nPoints];
    boolean[] hasRatio = new boolean[nPoints];

    for (int m = 0; m < nMembers; m++) {
      double[] values = grid.DataValues[m];

      double min = Double.POSITIVE_INFINITY;
      double max = Double.NEGATIVE_INFINITY;
      for (int i = 0; i < nPoints; i++) {
        double v = values[i];
        if (v == GRIB2CLASS.FLOAT_undefined) continue;
        if (v < min) min = v;
        if (v > max) max = v;
      }

      for (int i = 0; i < nPoints; i++) {
        double v = values[i];
        if (v == GRIB2CLASS.FLOAT_undefined) continue;

        hasRatio[i] = true;
        ratios[i] += (v - min) / (max - min) / nMembers;
      }
    }

    // See this file's own header comment: decide, from
    // Grib2Projection.getLonLat, whether DataValues row 0 is north or
    // south of row Ny - 1, and flip rows on the way into the image if
    // needed so the result always comes out north-up.
    int midIx = (nx - 1) / 2;
    double latAtRow0 = Grib2Projection.getLonLat(midIx, 0, gridConfig)[1];
    double latAtLastRow = Grib2Projection.getLonLat(midIx, ny - 1, gridConfig)[1];
    boolean flipRows = latAtRow0 < latAtLastRow;

    BufferedImage image = new BufferedImage(nx, ny, BufferedImage.TYPE_INT_ARGB);

    for (int destRow = 0; destRow < ny; destRow++) {
      int srcRow = flipRows ? (ny - 1 - destRow) : destRow;
      for (int col = 0; col < nx; col++) {
        int srcIndex = srcRow * nx + col;
        int argb;
        if (!hasRatio[srcIndex]) {
          argb = argb(127, 127, 127, 127);
        } else {
          argb = colorscale(ratios[srcIndex]);
        }
        image.setRGB(col, destRow, argb);
      }
    }

    return image;
  }

  // 0..1 ratio in, 0xAARRGGBB out - same diverging red/white/blue
  // colorscale as the JS original's own colorscale(): v>0 fades toward
  // red as v->1 (sin(v*pi) rises 0->1 then falls back to 0, so alpha
  // peaks at v=1, not before - matching the JS original's own fn(v)
  // exactly), v<0 fades toward blue the same way, alpha is |v| in both
  // cases (fully transparent at the ratio's own midpoint, fully opaque
  // at either extreme).
  private static int colorscale (double ratio) { // 0 to 1
    double v = 2 * ratio - 1; // -1 to +1

    double r = v > 0 ? fn(v) : 0;
    double g = 0;
    double b = v > 0 ? 0 : fn(-v);
    double a = Math.abs(v);

    return argb(
      (int) Math.round(255 * r),
      (int) Math.round(255 * g),
      (int) Math.round(255 * b),
      (int) Math.round(255 * a)
    );
  }

  private static double fn (double v) {
    return Math.sin(v * Math.PI);
  }

  private static int argb (int r, int g, int b, int a) {
    return (a << 24) | (r << 16) | (g << 8) | b;
  }
}
