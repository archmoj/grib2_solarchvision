package grib2_solarchvision;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters). Pulled out
// of App.java's roundTo/isInside, two small pure utility methods.
final class Grib2MathUtil {

  private Grib2MathUtil () {}

  // Rounds a to the nearest multiple of b, ties going to the higher
  // multiple - see roundTo_exactTie_roundsUp in Grib2MathUtilTest for
  // the documented behavior at a clean tie.
  static float roundTo (float a, float b) {
    float a_floor = ((float) Math.floor(a / (1.0f * b))) * b;
    float a_ceil = ((float) Math.ceil(a / (1.0f * b))) * b;
    float c;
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
  static int isInside (float x, float y, float x1, float y1, float x2, float y2) {
    if ((x1 < x) && (x < x2) && (y1 < y) && (y < y2)) return 1;
    else return 0;
  }
}
