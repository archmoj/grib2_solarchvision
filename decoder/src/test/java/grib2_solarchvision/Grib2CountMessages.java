package grib2_solarchvision;

// Test-support helper (not itself a @Test class, same role as
// grib2class.js's own countGribMessages.js - this is a direct,
// mechanical port of that file's algorithm, kept private to the test
// sources since nothing in the decoder's own production parsing needs
// it: GRIB2CLASS.readGrib2Members(int) already takes the member count
// as an explicit argument, so only *test* callers that want to decode a
// real downloaded file without hand-knowing its member count in advance
// (GEPS/REPS are 21-member ensembles; every other real domain is 1)
// need this at all.
//
// Counts how many consecutive GRIB2 messages at the start of `bytes`
// are further members of the SAME field (ensemble members), as opposed
// to the file bundling several different parameters back to back: walks
// into each message's own Section 4 to read its parameter
// category+number (bytes 9/10 of that section, same offset
// countGribMessages.js reads), and keeps counting only while consecutive
// messages match the first. Stops at the first mismatch, truncated file,
// or unrecognized section layout - same stopping conditions as the JS
// original, for the same reason (never loop forever on a malformed or
// unexpected file).
final class Grib2CountMessages {

  private Grib2CountMessages () {}

  // Section 0 is a fixed 16 bytes: 4-byte "GRIB", 2 reserved bytes, 1
  // discipline byte, 1 edition byte, then an 8-byte total message
  // length - same layout countGribMessages.js's own readUint32/length
  // arithmetic relies on.
  private static long readUint64 (byte[] bytes, int offset) {
    long length = 0;
    for (int i = 0; i < 8; i++) {
      length = (length << 8) | (bytes[offset + i] & 0xFFL);
    }
    return length;
  }

  // Returns {category, number} from this message's Section 4, or null
  // if any section in between doesn't have the shape this walk expects
  // (not Section 1 right after Section 0, Section 3 missing, etc) - the
  // same "give up, don't guess" behavior as the JS original's
  // readParameter returning null.
  private static int[] readParameter (byte[] bytes, int messageStart) {
    int offset = messageStart + 16; // Section 0 is a fixed 16 bytes
    if (offset + 5 > bytes.length) return null;

    if ((bytes[offset + 4] & 0xFF) != 1) return null; // Section 1: Identification
    offset += (int) readUint64Section(bytes, offset);
    if (offset + 5 > bytes.length) return null;

    if ((bytes[offset + 4] & 0xFF) == 2) { // Section 2: Local Use (optional)
      offset += (int) readUint64Section(bytes, offset);
      if (offset + 5 > bytes.length) return null;
    }

    if ((bytes[offset + 4] & 0xFF) != 3) return null; // Section 3: Grid Definition
    offset += (int) readUint64Section(bytes, offset);
    if (offset + 11 > bytes.length) return null;

    if ((bytes[offset + 4] & 0xFF) != 4) return null; // Section 4: Product Definition
    return new int[] { bytes[offset + 9] & 0xFF, bytes[offset + 10] & 0xFF };
  }

  // Inner sections (1/2/3/4...) use a 4-byte big-endian length, not
  // Section 0's 8-byte one - same uNumX4 bit math GRIB2CLASS's own
  // section-walking uses elsewhere, just inlined here to keep this
  // helper dependency-free.
  private static long readUint64Section (byte[] bytes, int offset) {
    return ((bytes[offset] & 0xFFL) << 24)
         | ((bytes[offset + 1] & 0xFFL) << 16)
         | ((bytes[offset + 2] & 0xFFL) << 8)
         | (bytes[offset + 3] & 0xFFL);
  }

  static int countGribMessages (byte[] bytes) {
    int count = 0;
    int offset = 0;
    int[] firstParameter = null;

    while (offset + 16 <= bytes.length
        && bytes[offset] == 0x47 && bytes[offset + 1] == 0x52
        && bytes[offset + 2] == 0x49 && bytes[offset + 3] == 0x42) {
      int[] parameter = readParameter(bytes, offset);
      if (parameter == null) break;

      if (firstParameter == null) {
        firstParameter = parameter;
      } else if (parameter[0] != firstParameter[0] || parameter[1] != firstParameter[1]) {
        break; // a different field entirely, not another member of this one
      }
      count++;

      long length = readUint64(bytes, offset + 8);
      if (length <= 0 || length > Integer.MAX_VALUE) break; // malformed - stop rather than loop forever
      offset += (int) length;
    }

    return count > 0 ? count : 1;
  }
}
