package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

// Regression guard for Grib2DebugTrace.hex() - Processing's own
// PApplet.hex(byte,int) reproduced without a Processing dependency (see
// Grib2DebugTrace's own header comment: console-trace output only,
// gated behind GRIB2CLASS's own debug-log flag, so no test ever
// exercised it before now). The _print/_println overloads are plain
// System.out passthroughs with no logic of their own - not worth
// asserting against captured stdout - so this file covers hex() only.
// Every expected value here is plain, independently-checkable hex/
// two's-complement arithmetic.
class Grib2DebugTraceTest {

  @Test
  void hex_padsShorterValueWithLeadingZeros () {
    // (byte) 0x0A = 10 -> "0A", padded to 4 digits.
    assertEquals("000A", Grib2DebugTrace.hex((byte) 0x0A, 4));
  }

  @Test
  void hex_exactWidth_neitherPadsNorTruncates () {
    assertEquals("FF", Grib2DebugTrace.hex((byte) 0xFF, 2));
  }

  @Test
  void hex_negativeByte_signExtendsThenMasksToRequestedDigits () {
    // A Java byte is signed: (byte) 0xFF is -1. Masking to 1 hex digit
    // (4 bits) must still yield "F" - the low nibble of -1's full
    // sign-extended two's-complement pattern - matching Processing's
    // own documented "zero/sign-extend to an int, mask to the requested
    // nibble count" behavior (see Grib2DebugTrace's own header comment),
    // not some other representation of a negative byte.
    assertEquals("F", Grib2DebugTrace.hex((byte) 0xFF, 1));
  }

  @Test
  void hex_negativeByte_fullByteWidth () {
    assertEquals("FF", Grib2DebugTrace.hex((byte) -1, 2));
  }
}
