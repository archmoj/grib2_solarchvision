package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

// Regression guard for Grib2Format's nf()/binary() - Processing's own
// PApplet.nf(int,int)/PApplet.binary(int,int) reproduced here without a
// Processing dependency (see Grib2Format's own header comment for why
// matching Processing's exact documented behavior matters: these feed
// directly into GRIB2CLASS's own decoded-field display strings). No
// dedicated test file existed for this class before now - it was only
// ever exercised indirectly through GRIB2CLASS and Grib2DebugTrace call
// sites, which never happened to hit the negative-number branch of nf()
// or the truncation branch of binary(). Every expected value here is
// plain, independently-checkable integer/string arithmetic - Processing's
// own documented nf()/binary() semantics, not anything borrowed from
// this file's own implementation.
class Grib2FormatTest {

  @Test
  void nf_padsShorterNumberWithLeadingZeros () {
    assertEquals("007", Grib2Format.nf(7, 3));
  }

  @Test
  void nf_neverTruncatesALongerNumber () {
    // Processing's own documented behavior: digits is a MINIMUM width,
    // not a fixed width - a number already longer than digits comes
    // through unpadded and untruncated.
    assertEquals("12345", Grib2Format.nf(12345, 3));
  }

  @Test
  void nf_negativeNumber_padsTheAbsoluteValueThenPrependsSign () {
    // Processing's own documented quirk: the padding targets the
    // ABSOLUTE VALUE's digit string, so a negative result's total
    // length can exceed `digits` by one (the sign) - "-7" padded to 3
    // digits is "-007" (4 characters), not "-07" (3 characters).
    assertEquals("-007", Grib2Format.nf(-7, 3));
  }

  @Test
  void nf_negativeNumber_neverTruncatesALongerAbsoluteValue () {
    assertEquals("-12345", Grib2Format.nf(-12345, 3));
  }

  @Test
  void binary_padsShorterValueWithLeadingZeros () {
    // 5 = 0b101
    assertEquals("00000101", Grib2Format.binary(5, 8));
  }

  @Test
  void binary_truncatesToTheLowDigitsBitsWhenLonger () {
    // 255 = 0b11111111 (8 bits) - truncated to the low 4 bits ("1111"),
    // matching Processing's own documented behavior (keep the LOW bits,
    // not the high ones) rather than throwing or silently returning the
    // untruncated string.
    assertEquals("1111", Grib2Format.binary(255, 4));
  }

  @Test
  void binary_negativeValue_twosComplementLowBitsSurvivePastTruncation () {
    // -1 is all-ones in two's complement (Integer.toBinaryString(-1) is
    // 32 ones) - truncating to the low 8 bits must still yield all ones,
    // confirming the truncation keeps the LOW bits of the full 32-bit
    // two's-complement pattern rather than operating on some other
    // (e.g. sign-and-magnitude) representation.
    assertEquals("11111111", Grib2Format.binary(-1, 8));
  }

  @Test
  void binary_exactWidth_neitherPadsNorTruncates () {
    assertEquals("101", Grib2Format.binary(5, 3));
  }
}
