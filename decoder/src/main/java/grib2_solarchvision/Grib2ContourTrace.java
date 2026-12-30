package grib2_solarchvision;

import java.util.ArrayList;
import java.util.List;

// Pure, rendering-library-free marching-squares tracer, ported from
// grib2class.js's postprocess.js traceContourCell. Extracted into the
// decoder module (2026-12) rather than App.java so the actual contour
// logic - the saddle-case disambiguation especially - gets the same
// independently-unit-testable treatment as Grib2WindDerive, instead of
// only being reachable through a Processing-coupled drawing loop.
//
// Deliberately decoupled from any drawing surface: unlike the JS
// version, which mutates a CanvasRenderingContext2D directly
// (ctx.moveTo/ctx.lineTo), traceCell below only *returns* the resulting
// segment endpoints as plain data. The caller (App.java) decides what
// pixel each grid corner maps to for its own current viewport/zoom, and
// does the actual Processing line() calls - matching this project's
// existing decoder/app split (see Grib2WindDerive, Grib2RingSelection:
// pure math in the decoder, drawing stays in App.java).
//
// Corner naming/winding matches traceContourCell exactly: 0=(ix,iy),
// 1=(ix+1,iy), 2=(ix+1,iy+1), 3=(ix,iy+1) - v00/p00 is the cell's first
// corner, v10/p10 its second, and so on around it; edges are named by
// which pair of corners they join (eTop joins corner 0 and 1, etc.),
// not by screen position - whether "top" ends up visually on top
// depends on the caller's own corner-to-pixel mapping (e.g. whichever
// way iy increases on screen), same as in JS.
//
// p00/p10/p11/p01 are each a {x, y} pair in whatever coordinate space
// the caller likes - grid-index space, already-zoomed screen-pixel
// space, projected map space - the geometry below is purely affine
// (linear interpolation between two given points), so it works
// identically in any of them. grib2_solarchvision's App.java only has a
// flat, unprojected view for now (see Grib2WindDerive's own notes on
// that view's native-pixel rendering), so unlike traceContourCell this
// has no p00===null-style "point is on the globe's far side" case to
// skip - there is no globe view here to produce one.
final class Grib2ContourTrace {

  private Grib2ContourTrace () {}

  // One contour line segment: two endpoints, each a {x, y} pair.
  static final class Segment {
    final double[] a;
    final double[] b;

    Segment (double[] a, double[] b) {
      this.a = a;
      this.b = b;
    }
  }

  // Traces this one 2x2 cell's contour segment(s) at valueThreshold,
  // given its 4 corner values and already-positioned corner
  // coordinates. Returns an empty (never null) list for a cell with any
  // NaN corner value, or whose corners don't straddle the threshold at
  // all. The "saddle" case - all 4 edges crossing, i.e. opposite corners
  // on the same side of the threshold - resolves by comparing the
  // cell's own average value against the threshold, rather than always
  // picking the same diagonal pairing, exactly as traceContourCell's
  // own comment explains: picking a fixed diagonal would otherwise
  // disconnect the line inconsistently from one cell to its neighbor.
  static List<Segment> traceCell (double threshold,
                                   double v00, double v10, double v11, double v01,
                                   double[] p00, double[] p10, double[] p11, double[] p01) {
    List<Segment> segments = new ArrayList<Segment>();

    if (Double.isNaN(v00) || Double.isNaN(v10) || Double.isNaN(v11) || Double.isNaN(v01)) return segments;

    boolean a0 = v00 >= threshold;
    boolean a1 = v10 >= threshold;
    boolean a2 = v11 >= threshold;
    boolean a3 = v01 >= threshold;

    boolean eTop = a0 != a1; // between corner 0 (ix, iy) and corner 1 (ix+1, iy)
    boolean eRight = a1 != a2; // between corner 1 and corner 2 (ix+1, iy+1)
    boolean eBottom = a3 != a2; // between corner 3 (ix, iy+1) and corner 2
    boolean eLeft = a0 != a3; // between corner 0 and corner 3

    if (!eTop && !eRight && !eBottom && !eLeft) return segments;

    double[] pTop = eTop ? lerpPoint((threshold - v00) / (v10 - v00), p00, p10) : null;
    double[] pRight = eRight ? lerpPoint((threshold - v10) / (v11 - v10), p10, p11) : null;
    double[] pBottom = eBottom ? lerpPoint((threshold - v01) / (v11 - v01), p01, p11) : null;
    double[] pLeft = eLeft ? lerpPoint((threshold - v00) / (v01 - v00), p00, p01) : null;

    if (eTop && eRight && eBottom && eLeft) {
      double avg = (v00 + v10 + v11 + v01) / 4.0;
      if (a0 == (avg >= threshold)) {
        segments.add(new Segment(pTop, pLeft));
        segments.add(new Segment(pRight, pBottom));
      } else {
        segments.add(new Segment(pTop, pRight));
        segments.add(new Segment(pLeft, pBottom));
      }
    } else {
      List<double[]> active = new ArrayList<double[]>();
      if (eTop) active.add(pTop);
      if (eRight) active.add(pRight);
      if (eBottom) active.add(pBottom);
      if (eLeft) active.add(pLeft);
      segments.add(new Segment(active.get(0), active.get(1)));
    }

    return segments;
  }

  private static double[] lerpPoint (double t, double[] q0, double[] q1) {
    return new double[] { q0[0] + (q1[0] - q0[0]) * t, q0[1] + (q1[1] - q0[1]) * t };
  }
}
