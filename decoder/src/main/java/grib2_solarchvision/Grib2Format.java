package grib2_solarchvision;

// GRIB2CLASS's own display-string construction (member-ID suffixes,
// local-use parameter codes, bit-flag dumps) was written against two of
// Processing's PApplet number-formatting helpers (nf/binary) - inherited
// for free while GRIB2CLASS was still nested inside App, which extends
// PApplet. Unlike Grib2DebugTrace's helpers (console-only, no effect on
// any decoded value), nf()/binary() feed directly into strings this
// class's own fields (ParameterNameAndUnit, DataTitles) are set to - so
// these are reproduced to match Processing's exact documented behavior,
// not just "a reasonable zero-pad".
final class Grib2Format {

  private Grib2Format () {}

  // Processing's nf(num, digits): zero-pads the ABSOLUTE VALUE's decimal
  // digit string to at least `digits` characters (never truncates a
  // longer number), then prepends '-' for a negative num - so a
  // negative result's total length can exceed `digits` by one (the
  // sign), matching Processing's own behavior rather than a naive
  // String.format("%0Nd", num) (which pads sign-inclusive and throws on
  // a negative width).
  static String nf (int num, int digits) {
    boolean negative = num < 0;
    String digitsStr = Long.toString(Math.abs((long) num));
    StringBuilder padded = new StringBuilder(digitsStr);
    while (padded.length() < digits) {
      padded.insert(0, '0');
    }
    return negative ? "-" + padded : padded.toString();
  }

  // Processing's binary(value, digits): the two's-complement binary
  // representation of value, truncated to just the low `digits` bits if
  // Integer.toBinaryString(value) is longer than that, or zero-padded on
  // the left if shorter.
  static String binary (int value, int digits) {
    String bits = Integer.toBinaryString(value);
    if (bits.length() > digits) {
      return bits.substring(bits.length() - digits);
    }
    StringBuilder padded = new StringBuilder(bits);
    while (padded.length() < digits) {
      padded.insert(0, '0');
    }
    return padded.toString();
  }
}
