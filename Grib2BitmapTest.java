package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

// Tests Grib2Bitmap, the extraction of App.java's Section 6 (Bit-Map
// Section) handling - previously the one GRIB2 section this project reads
// with zero direct test coverage (see the "Wave/precip domains needed a
// real point with actual, unmasked data" comment in
// Grib2ProjectionTest.java: those tests only ever steered AROUND masked
// points when picking a test coordinate, they never decoded or checked
// the mask itself).
//
// Every unpackFlags expectation below is a short, real window of Section 6
// bytes pulled directly out of this project's own real sample files (the
// same test/grib2_samples/*.grib2 fixtures Grib2ProjectionTest uses),
// independently cross-checked against eccodes' own codes_get_array(gid,
// "bitmap") - not hand-invented bit patterns. Of this project's 24
// domains, exactly 7 ever set bitMapIndicator=0 (confirmed via eccodes on
// every sample file): RDWPS, GDWPS, the 4 Lake wave domains, and REFS-AK -
// every other domain's Section 6 is BITMAP_DOES_NOT_APPLY (255), so a mask
// never applies to them at all.
class Grib2BitmapTest {

  // ---- bitmapIndicator --------------------------------------------------

  @Test
  void bitmapIndicator_readsOctet6 () {
    // sectionNumbers[0] unused, [1..5] length/section-number octets
    // (irrelevant to this method, left as 0), [6] = the indicator octet.
    assertEquals(0, Grib2Bitmap.bitmapIndicator(new int[]{0, 0, 0, 0, 0, 0, 0}));
    assertEquals(254, Grib2Bitmap.bitmapIndicator(new int[]{0, 0, 0, 0, 0, 0, 254}));
    assertEquals(255, Grib2Bitmap.bitmapIndicator(new int[]{0, 0, 0, 0, 0, 0, 255}));
  }

  @Test
  void bitmapIndicatorConstants_matchGrib2CodeTable6 () {
    assertEquals(0, Grib2Bitmap.BITMAP_SPECIFIED_IN_THIS_SECTION);
    assertEquals(254, Grib2Bitmap.BITMAP_REUSED_FROM_EARLIER_MESSAGE);
    assertEquals(255, Grib2Bitmap.BITMAP_DOES_NOT_APPLY);
  }

  // Builds a sectionNumbers array exactly like App.getGrib2Section(6)
  // would return it, from indicator + the raw bitmap bytes alone (the
  // length/section-number octets at [1..5] are never read by
  // unpackFlags/bitmapIndicator, so they're left as 0 here).
  private static int[] section6 (int indicator, int... bitmapBytes) {
    int[] s = new int[7 + bitmapBytes.length];
    s[6] = indicator;
    for (int i = 0; i < bitmapBytes.length; i++) s[7 + i] = bitmapBytes[i];
    return s;
  }

  // ---- unpackFlags, checked against real eccodes-decoded bitmaps -------

  @Test
  void unpackFlags_matchesRealEccodesBitmap_rdwpsCoastlineEdge () {
    // RDWPS (Nx*Ny = 3,261,296, a multiple of 8, so no padding), Section 6
    // bytes[39..44] = {255,255,254,0,0,0} - straddles a real land/water
    // edge (byte 41 = 0b11111110 is the only non-0x00/0xFF byte in RDWPS's
    // first 42 bytes). codes_get_array(gid,"bitmap")[312:360] on the real
    // file gives exactly 23 ones, then 25 zeros.
    int[] sn = section6(Grib2Bitmap.BITMAP_SPECIFIED_IN_THIS_SECTION, 255, 255, 254, 0, 0, 0);
    int[] flags = Grib2Bitmap.unpackFlags(sn);

    assertEquals(48, flags.length);
    int[] expected = new int[48];
    for (int i = 0; i < 23; i++) expected[i] = 1; // rest already 0
    assertArrayEquals(expected, flags, "RDWPS bytes[39..44] vs real eccodes bitmap[312:360]");
  }

  @Test
  void unpackFlags_matchesRealEccodesBitmap_gdwpsOpenWaterPatch () {
    // GDWPS (global wave), Section 6 bytes[8375..8380] = {0,0,6,0,0,0}.
    // codes_get_array(gid,"bitmap")[67000:67048] on the real file: all
    // zero except bits 21-22 of this window (byte 8377 = 0b00000110).
    int[] sn = section6(Grib2Bitmap.BITMAP_SPECIFIED_IN_THIS_SECTION, 0, 0, 6, 0, 0, 0);
    int[] flags = Grib2Bitmap.unpackFlags(sn);

    int[] expected = new int[48];
    expected[21] = 1;
    expected[22] = 1;
    assertArrayEquals(expected, flags, "GDWPS bytes[8375..8380] vs real eccodes bitmap[67000:67048]");
  }

  @Test
  void unpackFlags_matchesRealEccodesBitmap_lakeHuronMichiganShoreline () {
    // Lake-Huron-Michigan, Section 6 bytes[1926..1931] = {0,0,126,0,0,0}.
    // codes_get_array(gid,"bitmap")[15408:15456] on the real file: a run
    // of six 1s (byte 1928 = 0b01111110) framed by zeros on both sides -
    // the shape of a lake's open-water band between two masked shores.
    int[] sn = section6(Grib2Bitmap.BITMAP_SPECIFIED_IN_THIS_SECTION, 0, 0, 126, 0, 0, 0);
    int[] flags = Grib2Bitmap.unpackFlags(sn);

    int[] expected = new int[48];
    for (int i = 17; i <= 22; i++) expected[i] = 1;
    assertArrayEquals(expected, flags, "Lake-Huron-Michigan bytes[1926..1931] vs real eccodes bitmap[15408:15456]");
  }

  @Test
  void unpackFlags_matchesRealEccodesBitmap_refsAkIncludingTrailingPaddingByte () {
    // REFS-AK: the one domain among these 7 whose Nx*Ny (1,822,145) isn't
    // a multiple of 8, so its real bitmap has 7 padding bits appended
    // after the last real grid point to reach a byte boundary (GRIB2
    // requires the bit-map to end on an octet boundary). Its real
    // Section 6 bytes[0..15] are all zero except byte 15 = 63 (0b00111111)
    // - a genuine mix of masked/unmasked within one byte, confirmed
    // against codes_get_array(gid,"bitmap")[0:128] on the real file.
    int[] bitmapBytes = new int[16];
    bitmapBytes[15] = 63;
    int[] sn = section6(Grib2Bitmap.BITMAP_SPECIFIED_IN_THIS_SECTION, bitmapBytes);
    int[] flags = Grib2Bitmap.unpackFlags(sn);

    assertEquals(128, flags.length);
    int[] expected = new int[128];
    for (int i = 122; i < 128; i++) expected[i] = 1; // 63 = 0b00111111: top 2 bits 0, bottom 6 bits 1
    assertArrayEquals(expected, flags, "REFS-AK bytes[0..15] vs real eccodes bitmap[0:128]");
  }

  @Test
  void unpackFlags_lengthIsAlwaysAMultipleOf8_callerMustTrimToGridPointCount () {
    // REFS-AK's real last Section 6 byte is byte 227768 of 227769 (0-based),
    // value 0x00: Nx*Ny=1,822,145 means only its single most-significant
    // bit (index 1,822,144) is a real grid point - confirmed 0 by eccodes
    // (codes_get_array(gid,"bitmap")[1822144] == 0) - and the other 7 bits
    // are GRIB2 padding with no grid-point meaning at all. unpackFlags
    // itself doesn't know Nx*Ny, so it has no way to drop them; it's
    // documented (see Grib2Bitmap.unpackFlags's own comment) that the
    // caller must only read the first numberOfGridPoints entries.
    int[] sn = section6(Grib2Bitmap.BITMAP_SPECIFIED_IN_THIS_SECTION, 0);
    int[] flags = Grib2Bitmap.unpackFlags(sn);

    assertEquals(8, flags.length, "one source byte unpacks to a full 8 bits regardless of how many are real grid points");
    assertEquals(0, flags[0], "REFS-AK's real last valid grid point (index 1,822,144) per eccodes");
    // flags[1..7] are the 7 padding bits - not asserted against anything,
    // since GRIB2 gives them no defined meaning.
  }

  // ---- applyBitmap: the mask-apply reconstruction loop ------------------

  @Test
  void applyBitmap_insertsUndefinedAtMaskedPointsAndConsumesPackedValuesInOrder () {
    // Mirrors App.java's own reconstruction loop exactly (readGrib2Members,
    // every "if (Bitmap_Indicator == 0) ... else { i += 1; ... }" call
    // site): 5 grid points, 2 masked (land), 3 unmasked (real decoded
    // values consumed from packedValues in grid order).
    float[] packedValues = {10f, 20f, 30f};
    int[] flags           = {1,    0,   1,   1,   0};
    float undefined = -9999f;

    float[] result = Grib2Bitmap.applyBitmap(packedValues, flags, 5, undefined);

    assertArrayEquals(new float[]{10f, undefined, 20f, 30f, undefined}, result, 0.0f);
  }

  @Test
  void applyBitmap_allMasked_everyPointIsUndefined () {
    float[] result = Grib2Bitmap.applyBitmap(new float[0], new int[]{0, 0, 0}, 3, -9999f);
    assertArrayEquals(new float[]{-9999f, -9999f, -9999f}, result, 0.0f);
  }

  @Test
  void applyBitmap_noneMasked_everyPointTakenInOrder () {
    float[] packedValues = {1.5f, 2.5f, 3.5f};
    float[] result = Grib2Bitmap.applyBitmap(packedValues, new int[]{1, 1, 1}, 3, -9999f);
    assertArrayEquals(packedValues, result, 0.0f);
  }

  @Test
  void applyBitmap_ignoresFlagEntriesBeyondNumberOfGridPoints () {
    // Real shape of the REFS-AK padding case: unpackFlags hands back 8
    // flags for 1 real grid point; applyBitmap must read only flags[0].
    int[] flags = Grib2Bitmap.unpackFlags(section6(Grib2Bitmap.BITMAP_SPECIFIED_IN_THIS_SECTION, 0b10000000));
    float[] result = Grib2Bitmap.applyBitmap(new float[]{42f}, flags, 1, -9999f);
    assertArrayEquals(new float[]{42f}, result, 0.0f);
  }

  // ---- real grid corners, every real bitmap-bearing domain --------------
  //
  // Of this project's 24 domains, exactly 7 real sample files ever set
  // bitMapIndicator=0 (see this file's class comment): RDWPS, GDWPS, the 4
  // Lake wave domains, and REFS-AK. For each, this is the single raw
  // Section 6 byte that covers each of its 4 grid corners in row-major
  // scan order (flatIndex = iy*Nx + ix, confirmed the correct convention
  // for every one of this project's domains via eccodes in earlier
  // Grib2Projection work) - TL=(0,0), TR=(Nx-1,0), BL=(0,Ny-1),
  // BR=(Nx-1,Ny-1) - plus the corner's bit position within that byte.
  // expectedFlag is eccodes' own codes_get_array(gid,"bitmap") value at
  // that exact flat index on the real file: ground truth, not invented.
  // Every domain here is masked (flag=0, land or outside the lake/domain's
  // real shape) at all 4 corners except RDWPS, whose open-water bounding
  // box happens to reach 3 of its 4 corners and only excludes the bottom-
  // left (Nova Scotia/Gulf of St. Lawrence coastline) - a genuinely mixed
  // real case in one domain, not just 7 uniform all-masked ones.
  private static final Object[][] REAL_CORNERS = {
    // domain,                corner,            raw byte, bit-in-byte (0=MSB), expected flag
    {"RDWPS",                 "TL(0,0)",              255, 0, 1},
    {"RDWPS",                 "TR(Nx-1,0)",           255, 7, 1},
    {"RDWPS",                 "BL(0,Ny-1)",             0, 0, 0},
    {"RDWPS",                 "BR(Nx-1,Ny-1)",        255, 7, 1},
    {"GDWPS",                 "TL(0,0)",                0, 0, 0},
    {"GDWPS",                 "TR(Nx-1,0)",             0, 7, 0},
    {"GDWPS",                 "BL(0,Ny-1)",             0, 0, 0},
    {"GDWPS",                 "BR(Nx-1,Ny-1)",          0, 7, 0},
    {"Lake-Ontario",          "TL(0,0)",                0, 0, 0},
    {"Lake-Ontario",          "TR(Nx-1,0)",             0, 3, 0},
    {"Lake-Ontario",          "BL(0,Ny-1)",             0, 4, 0},
    {"Lake-Ontario",          "BR(Nx-1,Ny-1)",          0, 7, 0},
    {"Lake-Erie",             "TL(0,0)",                0, 0, 0},
    {"Lake-Erie",             "TR(Nx-1,0)",             0, 5, 0},
    {"Lake-Erie",             "BL(0,Ny-1)",             0, 6, 0},
    {"Lake-Erie",             "BR(Nx-1,Ny-1)",          0, 3, 0},
    {"Lake-Huron-Michigan",   "TL(0,0)",                0, 0, 0},
    {"Lake-Huron-Michigan",   "TR(Nx-1,0)",             0, 1, 0},
    {"Lake-Huron-Michigan",   "BL(0,Ny-1)",             0, 0, 0},
    {"Lake-Huron-Michigan",   "BR(Nx-1,Ny-1)",          0, 1, 0},
    {"Lake-Superior",         "TL(0,0)",                0, 0, 0},
    {"Lake-Superior",         "TR(Nx-1,0)",             0, 1, 0},
    {"Lake-Superior",         "BL(0,Ny-1)",             0, 2, 0},
    {"Lake-Superior",         "BR(Nx-1,Ny-1)",          0, 3, 0},
    {"REFS-AK",               "TL(0,0)",                0, 0, 0},
    {"REFS-AK",               "TR(Nx-1,0)",             0, 0, 0},
    {"REFS-AK",               "BL(0,Ny-1)",             0, 0, 0},
    {"REFS-AK",               "BR(Nx-1,Ny-1)",          0, 0, 0},
  };

  @Test
  void unpackFlags_cornerBits_matchRealEccodesBitmap_allSevenRealBitmapBearingDomains () {
    for (Object[] c : REAL_CORNERS) {
      String domain = (String) c[0], corner = (String) c[1];
      int rawByte = (Integer) c[2], bitInByte = (Integer) c[3], expectedFlag = (Integer) c[4];

      int[] flags = Grib2Bitmap.unpackFlags(section6(Grib2Bitmap.BITMAP_SPECIFIED_IN_THIS_SECTION, rawByte));

      assertEquals(expectedFlag, flags[bitInByte],
        domain + " " + corner + ": real Section 6 byte vs eccodes bitmap ground truth");
    }
  }

  // App.java's own masked-point sentinel (App.FLOAT_undefined = 2e9 -
  // "it must be a positive big number that is not included in any data").
  // Can't reference App.FLOAT_undefined directly (App.java needs
  // Processing/Guava/Unidata, unavailable in the dependency-free offline
  // test build - see test/run_pure_tests_offline.sh's header comment), so
  // its literal value is reproduced here instead.
  private static final float APP_UNDEFINED = 2_000_000_000f;

  @Test
  void applyBitmap_realCorners_returnUndefinedExactlyWhereEccodesSaysMasked () {
    // Same 28 real corners as the unpackFlags test above, but run end to
    // end through applyBitmap too: every masked corner (flag=0) must come
    // back as App's own undefined sentinel, with nothing from
    // packedValues consumed for it; every unmasked corner (flag=1, only
    // RDWPS's 3) must come back as the one real decoded value sitting
    // at index 0 of packedValues, since a 1-element, 1-grid-point slice
    // has nothing else to consume.
    for (Object[] c : REAL_CORNERS) {
      String domain = (String) c[0], corner = (String) c[1];
      int rawByte = (Integer) c[2], bitInByte = (Integer) c[3], expectedFlag = (Integer) c[4];

      int[] allFlagsInByte = Grib2Bitmap.unpackFlags(section6(Grib2Bitmap.BITMAP_SPECIFIED_IN_THIS_SECTION, rawByte));
      int[] singlePointFlag = {allFlagsInByte[bitInByte]};

      float realDecodedValueIfUnmasked = 7.5f; // stand-in for whatever Grib2DataDecode.decodeValue would have produced
      float[] result = Grib2Bitmap.applyBitmap(new float[]{realDecodedValueIfUnmasked}, singlePointFlag, 1, APP_UNDEFINED);

      float expected = (expectedFlag == 0) ? APP_UNDEFINED : realDecodedValueIfUnmasked;
      assertEquals(expected, result[0], 0.0f, domain + " " + corner + ": applyBitmap output for this real corner");
    }
  }

  // ---- decoder-agnosticism: JPEG2000/PNG/CCSDS/plain-packing all share
  // ---- this exact same masking behaviour in App.java ---------------------

  @Test
  void applyBitmap_undefinedAtMaskedPoints_isIdenticalRegardlessOfWhichDecoderProducedThePackedValues () {
    // App.java has 4 separate decode-path call sites that each apply the
    // bitmap (plain/complex packing template 0/2/3, JPEG2000 template 40,
    // PNG template 41, CCSDS template 42) - all 4 follow the identical
    // "if (NullBitmapFlags[q] == 0) { ... FLOAT_undefined } else { i +=
    // 1; ... decodeValue(...) }" structure, differing only in how the
    // packed values upstream of that structure were decoded (int/float
    // from JPEG2000, unsigned byte from a PNG raster, long from a CCSDS
    // bit-stream). Since applyBitmap only ever sees the already-decoded
    // float[] regardless of source, the same flags pattern must mask the
    // exact same grid positions no matter which decoder produced the
    // values - this is what makes extracting ONE applyBitmap, rather than
    // 4 separate copies, correct in the first place.
    int[] flags = {1, 0, 1, 0, 1}; // 3 real points, 2 masked, same pattern for every decoder below

    float[] fromJpeg2000 = {10.1f, 20.2f, 30.3f}; // Grib2JpegDecoder-style int->decodeValue(float) output
    float[] fromPng      = {10.1f, 20.2f, 30.3f}; // unsigned-byte raster ->decodeValue(float) output
    float[] fromCcsds    = {10.1f, 20.2f, 30.3f}; // LibAec bit-stream ->decodeValue(long) output, already widened to float
    float[] fromPlain    = {10.1f, 20.2f, 30.3f}; // simple/complex packing ->decodeValue(float) output

    float[] expected = {10.1f, APP_UNDEFINED, 20.2f, APP_UNDEFINED, 30.3f};

    for (float[] packedValues : new float[][]{fromJpeg2000, fromPng, fromCcsds, fromPlain}) {
      assertArrayEquals(expected, Grib2Bitmap.applyBitmap(packedValues, flags, 5, APP_UNDEFINED), 0.0f);
    }
  }
}
