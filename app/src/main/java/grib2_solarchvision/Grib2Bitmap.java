package grib2_solarchvision;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters).
//
// Pulled out of App.java's readGrib2Members, the GRIB2 Section 6 (Bit-Map
// Section) handling: the bit-unpacking loop ("NullBitmapFlags[i * 8 + j] =
// PApplet.parseInt(binary(SectionNumbers[7 + i], 8).substring(j, j + 1))",
// around line 11499-11511) and the mask-apply reconstruction loop that
// consumes it ("if (this.NullBitmapFlags[q] == 0) { ... FLOAT_undefined }
// else { ... decodeValue(data[i], ...) }", repeated at the plain/
// JPEG2000/PNG/CCSDS decode call sites). Both are pure integer/float
// bit-and-array logic with zero Processing dependency, but before this
// extraction they had zero direct test coverage: the only domains this
// project decodes that actually set bitMapIndicator=0 (RDWPS, GDWPS, the
// 4 Lake wave domains, REFS-AK) are the wave/precip models whose masked
// land/out-of-domain points were only ever worked AROUND when choosing
// Grib2ProjectionTest's location_* test points (see the comment above
// location_rdps_ring0_... there), never decoded and checked directly.
final class Grib2Bitmap {

  private Grib2Bitmap () {}

  // GRIB2 Code Table 6.0 values for octet 6 of Section 6.
  static final int BITMAP_SPECIFIED_IN_THIS_SECTION = 0;
  static final int BITMAP_REUSED_FROM_EARLIER_MESSAGE = 254;
  static final int BITMAP_DOES_NOT_APPLY = 255;

  // sectionNumbers follows App.getGrib2Section(6)'s own return convention:
  // sectionNumbers[0] is an unused leading 0, octets are 1-indexed from
  // there, so sectionNumbers[1..4] = length of section, [5] = section
  // number (6), [6] = the bit-map indicator (octet 6, GRIB2 Code Table
  // 6.0), and - only when that indicator is 0 - [7..] = the packed
  // bitmap bytes themselves, one bit per grid point, most-significant-bit
  // first within each byte, in the same row-major scan order as the data
  // values.
  static int bitmapIndicator (int[] sectionNumbers) {
    return sectionNumbers[6];
  }

  // Unpacks sectionNumbers[7..] (only meaningful when
  // bitmapIndicator(sectionNumbers) == BITMAP_SPECIFIED_IN_THIS_SECTION)
  // into one int (0 or 1) per bit, MSB-first per byte - matching GRIB2's
  // own bit-map octet order exactly, confirmed against eccodes'
  // codes_get_array(gid, "bitmap") for RDWPS/GDWPS/all 4 Lake wave
  // domains/REFS-AK's real sample files (see Grib2BitmapTest). The
  // returned array's length is always a multiple of 8 (one full byte's
  // worth of bits per source byte); GRIB2 pads the bit-map with zero bits
  // to the next octet boundary when the grid's point count isn't a
  // multiple of 8 (REFS-AK: 1,822,145 points, 7 padding bits), so callers
  // must only read the first numberOfGridPoints entries, never the whole
  // array.
  static int[] unpackFlags (int[] sectionNumbers) {
    int numBytes = sectionNumbers.length - 7;
    int[] flags = new int[numBytes * 8];
    for (int i = 0; i < numBytes; i++) {
      int b = sectionNumbers[7 + i];
      for (int j = 0; j < 8; j++) {
        flags[i * 8 + j] = (b >> (7 - j)) & 1;
      }
    }
    return flags;
  }

  // Reassembles the full per-grid-point value array from the bitmap-
  // compacted decoded values (packedValues holds only the unmasked
  // points' decoded values, in grid order), applying the mask exactly as
  // App.java's own reconstruction loop does at every decode-path call
  // site (plain, JPEG2000, PNG, CCSDS): a masked point (flags[q] == 0,
  // read from only the first numberOfGridPoints entries of flags) becomes
  // undefinedValue; an unmasked point consumes the next entry of
  // packedValues, in order.
  static float[] applyBitmap (float[] packedValues, int[] flags, int numberOfGridPoints, float undefinedValue) {
    float[] result = new float[numberOfGridPoints];
    int i = -1;
    for (int q = 0; q < numberOfGridPoints; q++) {
      if (flags[q] == 0) {
        result[q] = undefinedValue;
      } else {
        i += 1;
        result[q] = packedValues[i];
      }
    }
    return result;
  }
}
