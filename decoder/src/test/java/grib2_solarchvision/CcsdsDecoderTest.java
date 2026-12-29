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

  private static final int FLAG_PREPROCESS = 8;
  private static final int FLAG_RESTRICTED = 16;
  private static final int FLAG_PAD_RSI = 32;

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
}
