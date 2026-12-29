package grib2_solarchvision;

// GRIB2CLASS's own byte-level decode trace (printMore(), the per-section
// "Length of section:\t"-style dump, etc.) was written against
// Processing's PApplet console helpers (_print/_println/hex) - inherited
// for free while GRIB2CLASS was still nested inside App, which extends
// PApplet. Extracted here as plain-Java equivalents with the same
// observable behavior (console output only, triggered only from
// call sites already gated by App's own `log` flag/cout()'s own check -
// see cout()'s replacement in GRIB2CLASS itself) - no Processing import
// needed. Only the overloads GRIB2CLASS actually calls are reproduced.
//
// hex(value, digits) matches Processing's own semantics for a byte:
// zero/sign-extend to an int, mask to the requested nibble count, format
// uppercase, left-pad with '0' to exactly that many digits - this is a
// console trace helper, not something any decoded VALUE depends on.
final class Grib2DebugTrace {

  private Grib2DebugTrace () {}

  static void _print (String s) {
    System.out.print(s);
  }

  static void _println () {
    System.out.println();
  }

  static void _println (String s) {
    System.out.println(s);
  }

  static void _println (int i) {
    System.out.println(i);
  }

  static void _println (long l) {
    System.out.println(l);
  }

  // Processing's multi-arg println(Object...) prints each argument
  // space-separated, then a newline. Covers every multi-arg call site
  // in GRIB2CLASS (String+int, String+long, String+String, String+
  // Exception, String+int+int+int, ...) with one overload instead of
  // enumerating each exact arity/type combination.
  static void _println (Object... args) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < args.length; i++) {
      if (i > 0) sb.append(' ');
      sb.append(args[i]);
    }
    System.out.println(sb);
  }

  static String hex (byte value, int digits) {
    long mask = (1L << (digits * 4)) - 1;
    String s = Long.toHexString(((long) value) & mask).toUpperCase();
    StringBuilder padded = new StringBuilder(s);
    while (padded.length() < digits) {
      padded.insert(0, '0');
    }
    return padded.toString();
  }
}
