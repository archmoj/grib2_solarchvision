package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Unit tests for CcsdsDecoder - App.java's own pure-Java Template 5.42
 * (CCSDS/AEC) decoder, moved into its own zero-external-import file
 * specifically so this test file needs nothing but CcsdsDecoder itself
 * and a JUnit jar - no App, no Processing, no Guava, no Unidata, no JNA,
 * no network. See CcsdsDecoder's own doc comment for why, and
 * test/run_pure_tests_offline.sh for running this file (plus
 * NumericDecodeHelpersTest and friends) with nothing but a plain
 * javac/java, anywhere.
 *
 * Fixtures (test/ccsds_vectors/): a compact, structurally diverse subset
 * of the official CCSDS 121B2 reference test vector corpus bundled with
 * libaec (https://github.com/MathisRosenhauer/libaec,
 * data/121B2TestData/{AllOptions,LowEntropyOptions,ExtendedParameters}) -
 * the same corpus CCSDS itself publishes to validate any implementation
 * of the 121.0-B-2/B-3 standard against, and the identical subset
 * grib2class's own ccsdsDecoder.test.js uses (this port's own JS
 * sibling), chosen there to exercise every structurally distinct code
 * path at least once:
 *
 * - test_p256n01{-basic,-restricted}.rz / test_p256n01.dat: smallest
 *   possible bit depth (1 bit/sample), both with and without the
 *   RESTRICTED flag (which changes idLen's computation for
 *   bitsPerSample <= 4 - see CcsdsDecoder's own header comment).
 * - test_p256n09.rz / test_p256n09.dat: bitsPerSample=9, matching the
 *   real ECMWF IFS.grib2 fixture's own bit depth (see
 *   Grib2CrossDecoderAgreementTest's own ifs_... test, which exercises
 *   this same decoder end-to-end through App.java/GRIB2CLASS against
 *   that real file).
 * - test_p512n17.rz / test_p512n17.dat: bitsPerSample=17, the first
 *   value where idLen jumps from 4 to 5 bits (aec_decode_init's own
 *   bitsPerSample>16 threshold).
 * - Lowset2_8bit.n01-basic.rz, Lowset2_8bit.n05.rz / Lowset2_8bit.dat:
 *   data patterns specifically designed to trigger the low-entropy code
 *   option (id===0, both its second-extension and zero-block-run-length
 *   sub-branches) - the branch containing the subtle reference-sample/
 *   sub-id ordering bug ccsdsDecoder.js's own development caught and
 *   fixed (see CcsdsDecoder's id==0 branch comment).
 * - sar32bit.j16.r256.rz / sar32bit.dat: bitsPerSample=32 (exercises the
 *   long-arithmetic path at its widest) with the PAD_RSI flag set
 *   (byte-aligns at the end of every RSI), block size 16, RSI 256.
 *
 * All .rz files are compressed CCSDS/AEC bitstreams; all .dat files are
 * the plain decoded reference output, little-endian multi-byte samples.
 */
class CcsdsDecoderTest {

  private static final int FLAG_SIGNED = 1;
  private static final int FLAG_PREPROCESS = 8;
  private static final int FLAG_RESTRICTED = 16;
  private static final int FLAG_PAD_RSI = 32;

  // Hand-builds an MSB-first bitstream, byte-aligned/zero-padded at the
  // end - the same bit order CcsdsDecoder's own BitReader reads in. Used
  // below only where a correctness-independent ground truth exists
  // without needing a real CCSDS reference vector: the "uncompressed"
  // code option and a !FLAG_PREPROCESS payload are both pure bit
  // pass-throughs with no entropy coding or predictive folding to get
  // wrong, so a hand-built payload's expected output is just the raw
  // values written in, not anything borrowed from CcsdsDecoder's own
  // logic - and a deliberately out-of-range unary code is, by
  // construction, out of range, regardless of what it's supposed to
  // decode to.
  private static final class BitWriter {
    private final StringBuilder bits = new StringBuilder();

    BitWriter writeBits (long value, int n) {
      for (int i = n - 1; i >= 0; i--) {
        bits.append((value >> i) & 1);
      }
      return this;
    }

    byte[] toByteArray () {
      int totalBits = bits.length();
      byte[] out = new byte[(totalBits + 7) / 8];
      for (int i = 0; i < totalBits; i++) {
        if (bits.charAt(i) == '1') {
          out[i / 8] |= (byte) (1 << (7 - (i % 8)));
        }
      }
      return out;
    }
  }

  // Same multi-candidate-prefix search Grib2CrossDecoderAgreementTest's
  // own realSamplePath() uses: Gradle's :app:test task and
  // run_pure_tests_offline.sh's own plain-java invocation have different
  // working directories, so this tries every candidate rather than
  // assuming one.
  private static Path fixture (String name) throws IOException {
    String relativeName = "ccsds_vectors/" + name;
    String[] candidates = {
      "test/" + relativeName,
      "../test/" + relativeName,
      "../../test/" + relativeName,
    };
    for (String candidate : candidates) {
      Path path = Path.of(candidate);
      if (Files.isRegularFile(path)) {
        return path;
      }
    }
    throw new IOException(
      "Could not find test/ccsds_vectors/" + name + " from cwd=" +
      Path.of("").toAbsolutePath() + " (tried: " + String.join(", ", candidates) + ")."
    );
  }

  private static long[] loadDat (String name, int bitsPerSample) throws IOException {
    byte[] buf = Files.readAllBytes(fixture(name));
    int bytesPerSample = bitsPerSample > 16 ? 4 : (bitsPerSample > 8 ? 2 : 1);
    int n = buf.length / bytesPerSample;
    long[] out = new long[n];
    for (int i = 0; i < n; i++) {
      long v = 0;
      for (int b = bytesPerSample - 1; b >= 0; b--) {
        v = v * 256 + (buf[i * bytesPerSample + b] & 0xFF);
      }
      out[i] = v;
    }
    return out;
  }

  private static void assertDecodesTo (
      String label, String rzName, String datName, int bitsPerSample, int blockSize, int rsi, int flags
  ) throws IOException {
    byte[] payload = Files.readAllBytes(fixture(rzName));
    long[] expected = loadDat(datName, bitsPerSample);
    long[] got = CcsdsDecoder.decode(payload, expected.length, bitsPerSample, blockSize, rsi, flags);

    assertEquals(expected.length, got.length, label + ": sample count");
    for (int i = 0; i < expected.length; i++) {
      assertEquals(expected[i], got[i], label + ": mismatch at sample " + i);
    }
  }

  @Test
  void decode_1BitPerSample_basicCodeOptions_officialCcsds121B2Vector () throws IOException {
    assertDecodesTo("p256n01-basic", "test_p256n01-basic.rz", "test_p256n01.dat", 1, 16, 16, FLAG_PREPROCESS);
  }

  @Test
  void decode_1BitPerSample_restrictedCodeOptions_officialCcsds121B2Vector () throws IOException {
    assertDecodesTo("p256n01-restricted", "test_p256n01-restricted.rz", "test_p256n01.dat", 1, 16, 16, FLAG_PREPROCESS | FLAG_RESTRICTED);
  }

  @Test
  void decode_9BitsPerSample_sameBitDepthAsRealEcmwfIfsFixture_officialCcsds121B2Vector () throws IOException {
    assertDecodesTo("p256n09", "test_p256n09.rz", "test_p256n09.dat", 9, 16, 16, FLAG_PREPROCESS);
  }

  @Test
  void decode_17BitsPerSample_idLenFourToFiveBitThreshold_officialCcsds121B2Vector () throws IOException {
    assertDecodesTo("p512n17", "test_p512n17.rz", "test_p512n17.dat", 17, 16, 32, FLAG_PREPROCESS);
  }

  @Test
  void decode_lowEntropyCodeOption_basic_officialCcsds121B2LowEntropyOptionsVector () throws IOException {
    assertDecodesTo("Lowset2-n01-basic", "Lowset2_8bit.n01-basic.rz", "Lowset2_8bit.dat", 1, 16, 64, FLAG_PREPROCESS);
  }

  @Test
  void decode_lowEntropyCodeOption_5BitsPerSample_referenceSampleReadAfterSubIdBit_officialCcsds121B2LowEntropyOptionsVector () throws IOException {
    // This is exactly the bug real-world ECMWF IFS data caught (see
    // CcsdsDecoder's own comment on the id==0 branch, and
    // Grib2CrossDecoderAgreementTest's IFS test below) - libaec's own
    // m_low_entropy_ref() reads the 1-bit sub-id BEFORE the reference
    // sample, not after. None of the official vectors happen to combine
    // "low-entropy option as a RSI's first (reference-bearing) block",
    // so this alone wouldn't have caught the bug either - it's kept here
    // as a basic low-entropy-path regression, with the real ordering bug
    // covered end-to-end by the real IFS.grib2 fixture instead (see
    // Grib2CrossDecoderAgreementTest.ifs_extractsRing1CornersForProjectAndNetcdfJava).
    assertDecodesTo("Lowset2-n05", "Lowset2_8bit.n05.rz", "Lowset2_8bit.dat", 5, 16, 64, FLAG_PREPROCESS);
  }

  @Test
  void decode_32BitsPerSample_withPadRsi_officialCcsds121B2ExtendedParametersVector () throws IOException {
    assertDecodesTo("sar32bit-j16-r256", "sar32bit.j16.r256.rz", "sar32bit.dat", 32, 16, 256, FLAG_PREPROCESS | FLAG_PAD_RSI);
  }

  @Test
  void decode_throwsRatherThanSilentlyZeroPaddingOnTruncatedInput () throws IOException {
    byte[] payload = Files.readAllBytes(fixture("test_p256n09.rz"));
    byte[] truncated = new byte[payload.length - 10];
    System.arraycopy(payload, 0, truncated, 0, truncated.length);

    IllegalStateException thrown = assertThrows(IllegalStateException.class, () ->
      CcsdsDecoder.decode(truncated, 256, 9, 16, 16, FLAG_PREPROCESS)
    );
    assertTrue(thrown.getMessage().contains("unexpected end of CCSDS/AEC input"));
  }

  @Test
  void decode_rejectsOutOfRangeBitsPerSample () {
    IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, () ->
      CcsdsDecoder.decode(new byte[]{0}, 1, 33, 16, 16, 0)
    );
    assertTrue(thrown.getMessage().contains("bitsPerSample must be 1-32"));
  }

  @Test
  void decode_restrictedCodeOptionSet_rejectsBitsPerSampleAboveFour () {
    IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, () ->
      CcsdsDecoder.decode(new byte[]{0}, 1, 5, 16, 16, FLAG_RESTRICTED)
    );
    assertTrue(thrown.getMessage().contains("restricted code-option set needs bitsPerSample <= 4"));
  }

  @Test
  void scope_documentsThisAsATemplate542DecoderNotAGeneralPurposeCcsdsImplementation () {
    assertTrue(CcsdsDecoder.SCOPE.contains("Template 5.42"));
    assertTrue(CcsdsDecoder.SCOPE.toLowerCase().contains("not a general-purpose"));
  }

  @Test
  void decode_rejectsNonPositiveBlockSizeOrRsi () {
    IllegalArgumentException thrownBlockSize = assertThrows(IllegalArgumentException.class, () ->
      CcsdsDecoder.decode(new byte[]{0}, 1, 8, 0, 16, 0)
    );
    assertTrue(thrownBlockSize.getMessage().contains("blockSize and rsi must both be positive"));

    IllegalArgumentException thrownRsi = assertThrows(IllegalArgumentException.class, () ->
      CcsdsDecoder.decode(new byte[]{0}, 1, 8, 16, 0, 0)
    );
    assertTrue(thrownRsi.getMessage().contains("blockSize and rsi must both be positive"));
  }

  @Test
  void decode_restrictedCodeOptionSet_idLenTwoUncompressedBlock_passesRawValuesThroughUnmodified () {
    // bitsPerSample=4 with FLAG_RESTRICTED selects idLen=2 (the
    // bitsPerSample<=4-but->2 branch of the restricted idLen table - see
    // CcsdsDecoder's own idLen computation) - a code path none of the
    // official vectors above happen to exercise (the bundled restricted
    // vector uses bitsPerSample=1, idLen=1). Hand-built rather than from
    // a reference vector, but self-verifying by construction - see this
    // file's own BitWriter doc comment for why.
    int bitsPerSample = 4;
    int idLen = 2;
    int uncompressedId = (1 << idLen) - 1; // 3
    BitWriter w = new BitWriter()
      .writeBits(uncompressedId, idLen)
      .writeBits(5, bitsPerSample)
      .writeBits(12, bitsPerSample)
      .writeBits(3, bitsPerSample);

    long[] got = CcsdsDecoder.decode(w.toByteArray(), 3, bitsPerSample, 3, 1, FLAG_RESTRICTED);
    assertArrayEquals(new long[] { 5, 12, 3 }, got);
  }

  @Test
  void decode_lowEntropySecondExtension_rejectsCorruptOutOfRangeCode () {
    // Defensive guard against a corrupt/truncated stream producing a
    // second-extension unary code wider than SE_TABLE's own range
    // (CCSDS 121.0-B-3's second-extension table only defines codes for
    // 0 <= j <= i <= 12, 91 total entries) - never exercised by any of
    // the official-vector-based tests above, since none of them happen
    // to contain corrupt data. Self-verifying by construction: 91 zero
    // bits before the terminating one bit is, by definition, a unary
    // code of 91 - one past SE_TABLE_SIZE (90), the exact boundary the
    // guard checks.
    BitWriter w = new BitWriter()
      .writeBits(0, 3)  // id = 0 (low-entropy)
      .writeBits(1, 1); // sub-id = 1 (second extension)
    for (int i = 0; i < 91; i++) {
      w.writeBits(0, 1);
    }
    w.writeBits(1, 1); // terminating bit -> unary code = 91

    IllegalStateException thrown = assertThrows(IllegalStateException.class, () ->
      CcsdsDecoder.decode(w.toByteArray(), 8, 8, 8, 1, 0)
    );
    assertTrue(thrown.getMessage().contains("second-extension code"));
  }

  // FLAG_SIGNED is accepted by every test above only incidentally - none
  // of them set it, since all 6 official vectors this file's own header
  // comment describes are unsigned. The test below is the first to
  // actually exercise signed decoding, but deliberately only its
  // single-sample-RSI case: a single-sample RSI isolates just the
  // reference-sample sign-extension step (CcsdsDecoder's own
  // "if (signed && lastOut >= ...)" branch) from the multi-sample
  // predictive-fold postprocessing loop below it (the "if (data < 0)"/
  // "else" branches further down the signed path), which stays
  // genuinely untested after this file: unlike the cases above, that
  // fold loop has no pure-pass-through or simple-arithmetic ground
  // truth to construct by hand, and none of the official CCSDS vectors
  // bundled with this project happen to use FLAG_SIGNED - exercising it
  // honestly would need either a real signed reference vector (not
  // present in the bundled subset) or an independent derivation from
  // the CCSDS 121.0-B-3 spec carried out as carefully as the unsigned
  // path's own vectors were, not a quick hand-rolled example checked
  // only against this file's own formula (which would just restate the
  // implementation under test rather than verify it).
  @Test
  void decode_signedSingleSampleRsi_referenceSampleSignExtendsCorrectly () {
    int bitsPerSample = 4;
    int idLen = 3;
    int uncompressedId = (1 << idLen) - 1; // 7
    BitWriter w = new BitWriter()
      .writeBits(uncompressedId, idLen)
      .writeBits(13, bitsPerSample); // 0b1101 = -3 in 4-bit two's complement

    long[] got = CcsdsDecoder.decode(w.toByteArray(), 1, bitsPerSample, 1, 1, FLAG_SIGNED | FLAG_PREPROCESS);
    assertArrayEquals(new long[] { -3 }, got);
  }
}
