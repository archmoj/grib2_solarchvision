package grib2_solarchvision;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters). Pulled out
// of GRIB2CLASS's data-decode loops in App.java (4 call sites: the plain,
// JPEG2000, PNG and CCSDS decode paths), which all compute the same
// thing - a raw packed integer turned into a real value via GRIB2's
// standard "Y = (X * 2^E + R) / 10^D" formula (E = BinaryScaleFactor,
// D = DecimalScaleFactor, R = ReferenceValue).
final class Grib2DataDecode {

  private Grib2DataDecode () {}

  // 2^binaryScaleFactor. binaryScaleFactor is a signed octet per the GRIB2
  // spec and is commonly negative (fractional BB) for finely-quantized
  // fields.
  static double binaryScale (int binaryScaleFactor) {
    return Math.pow(2, binaryScaleFactor);
  }

  // 10^decimalScaleFactor. Also commonly negative.
  static double decimalScale (int decimalScaleFactor) {
    return Math.pow(10, decimalScaleFactor);
  }

  // The GRIB2 Data Representation Template 5.0 simple-packing formula:
  // Y = (X * 2^E + R) / 10^D. One double-based overload now covers every
  // call site's "rawValue" shape (long from the plain/CCSDS packed-bit
  // paths, int from the PNG byte-triplet path) - unlike the former
  // separate long/float overloads, both int and long widen to double in a
  // single implicit step, so there's no narrowing-conversion mismatch to
  // route around with a second overload.
  static double decodeValue (double rawValue, double BB, double DD, double RR) {
    return ((rawValue * BB) + RR) / DD;
  }
}
