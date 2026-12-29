package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

// Regression guard for Grib2DataDecode, which implements GRIB2's simple-
// packing decode formula Y = (X * 2^E + R) / 10^D. Before this extraction
// this formula was the actual numeric heart of GRIB2 decoding but had zero
// direct test coverage - only reachable indirectly through a full
// Grib2DecodeTest run against a real GRIB2 message. Expected values were
// independently computed (not hand-worked from the implementation) before
// writing this test.
class Grib2DataDecodeTest {

  @Test
  void binaryScale_zeroExponent_isOne () {
    assertEquals(1.0, Grib2DataDecode.binaryScale(0), 0.0);
  }

  @Test
  void binaryScale_negativeExponent_isFractional () {
    // 2^-3 = 1/8 = 0.125
    assertEquals(0.125, Grib2DataDecode.binaryScale(-3), 0.0);
  }

  @Test
  void binaryScale_positiveExponent () {
    assertEquals(1024.0, Grib2DataDecode.binaryScale(10), 0.0);
  }

  @Test
  void decimalScale_negativeExponent_isFractional () {
    // 10^-2 = 0.01
    assertEquals(0.01, Grib2DataDecode.decimalScale(-2), 1e-9);
  }

  @Test
  void decimalScale_positiveExponent () {
    assertEquals(100.0, Grib2DataDecode.decimalScale(2), 0.0);
  }

  @Test
  void decodeValue_typicalPackedValue () {
    // X=123, BB=2^0=1, RR=250, DD=10^1=10 -> (123*1+250)/10 = 37.3
    double BB = Grib2DataDecode.binaryScale(0);
    double DD = Grib2DataDecode.decimalScale(1);
    double RR = 250.0;
    assertEquals(37.3, Grib2DataDecode.decodeValue(123L, BB, DD, RR), 1e-9);
  }

  @Test
  void decodeValue_zeroRawValue_isReferenceOverScale () {
    // X=0 -> RR/DD exactly, same as a raw "all-zero" packed point.
    double BB = Grib2DataDecode.binaryScale(3);
    double DD = Grib2DataDecode.decimalScale(2);
    double RR = 500.0;
    assertEquals(5.0, Grib2DataDecode.decodeValue(0L, BB, DD, RR), 1e-9);
  }

  @Test
  void decodeValue_wideLongRawValue_matchesCcsdsPath () {
    // The CCSDS decode path (Template 5.42) can read up to 8-byte packed
    // values as long, unlike the other 3 decode paths which only ever pass
    // an int - make sure the formula still holds for a value that doesn't
    // fit in an int.
    double BB = Grib2DataDecode.binaryScale(-1);
    double DD = Grib2DataDecode.decimalScale(0);
    double RR = 0.0;
    long big = 5_000_000_000L;
    assertEquals(2_500_000_000.0, Grib2DataDecode.decodeValue(big, BB, DD, RR), 1e-6);
  }

  @Test
  void decodeValue_intRawValue_matchesPlainDecodePath () {
    // The PNG decode path (Template 5.41) passes an int (a decoded RGB
    // sample), not a long - this is the regression guard that the single
    // double-based decodeValue overload still agrees with the long
    // overload's result for the same inputs (same formula, same 37.3
    // result as decodeValue_typicalPackedValue). Before the float -> double
    // precision change, this used to guard a genuinely separate float
    // overload (float doesn't implicitly widen to long in Java, so a
    // second overload was needed); now both int and long widen to double
    // in one step, so there's only one method to agree with itself here -
    // still worth keeping as an explicit int-argument regression check.
    double BB = Grib2DataDecode.binaryScale(0);
    double DD = Grib2DataDecode.decimalScale(1);
    double RR = 250.0;
    assertEquals(37.3, Grib2DataDecode.decodeValue(123, BB, DD, RR), 1e-9);
  }
}
