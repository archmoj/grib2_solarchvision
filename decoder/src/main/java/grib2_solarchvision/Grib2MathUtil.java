package grib2_solarchvision;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters). Pulled out
// of App.java's roundTo/isInside, two small pure utility methods.
//
// 2026-12: converted from float to double, alongside Grib2Geodesy/
// Grib2Projection/Grib2RingSelection - all pure App-facing math with
// zero GRIB2CLASS callers. App.java itself stays on float, narrowing
// explicitly at its roundTo/isInside call sites.
final class Grib2MathUtil {

  private Grib2MathUtil () {}

  // Rounds a to the nearest multiple of b, ties going to the higher
  // multiple - see roundTo_exactTie_roundsUp in Grib2MathUtilTest for
  // the documented behavior at a clean tie.
  static double roundTo (double a, double b) {
    double a_floor = Math.floor(a / (1.0 * b)) * b;
    double a_ceil = Math.ceil(a / (1.0 * b)) * b;
    double c;
    if ((a - a_floor) > (a_ceil - a)) {
      c = a_ceil;
    } else {
      c = a_floor;
    }
    return c;
  }

  // 1 if (x, y) is strictly inside the open rectangle (x1, y1)-(x2, y2),
  // 0 otherwise - boundary points (x == x1/x2 or y == y1/y2) count as
  // outside, since every comparison is strict.
  static int isInside (double x, double y, double x1, double y1, double x2, double y2) {
    if ((x1 < x) && (x < x2) && (y1 < y) && (y < y2)) return 1;
    else return 0;
  }
}
