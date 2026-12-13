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
}
