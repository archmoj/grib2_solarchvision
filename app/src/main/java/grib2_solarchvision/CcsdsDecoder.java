package grib2_solarchvision;

/**
 * Decodes a GRIB2 Data Representation Template 5.42 ("Grid point data -
 * CCSDS recommended lossless compression") Section 7 payload into raw
 * integer samples - the packing ECMWF's IFS (and AIFS) open-data GRIB2
 * files use (https://codes.ecmwf.int/grib/format/grib2/templates/5/42).
 *
 * This is a line-by-line Java port of grib2_solarchvision's own JS
 * sibling project's ccsdsDecoder.js (grib2class, added in 2.3.0) -
 * itself an original, from-scratch implementation of CCSDS 121.0-B-3 (an
 * adaptive Golomb-Rice entropy coder with an optional predictive
 * preprocessor), cross-checked while being written against libaec (the C
 * reference implementation eccodes links against; the primary structural
 * reference for the block/RSI loop and the postprocessor's inverse-
 * folding arithmetic below) and shyrmapp/aec (a from-scratch pure-Go
 * port). See ccsdsDecoder.js's own header comment for the full
 * derivation notes this port doesn't repeat.
 *
 * Replaces this project's previous dependency on edu.ucar:libaec-jna /
 * edu.ucar.unidata:libaec-native (a JNA binding to the native libaec C
 * library) for App.java's own Template 5.42 decode - see app/build.gradle
 * and test/grib2_cross_decoder_agreement.md's own "CCSDS decoder ported
 * to pure Java" entry for why. Unlike that native path (which serializes
 * decoded samples back into a packed byte buffer the way libaec's own C
 * API does, then has App.java re-parse that buffer with a ByteBuffer),
 * this returns plain long samples directly - there is no byte-
 * serialization step to go through or back out of, the same
 * simplification ccsdsDecoder.js's own FLAG_3BYTE/FLAG_MSB note makes.
 *
 * Deliberately has no Processing/Guava/Unidata/JNA imports - nothing
 * beyond java.lang - same reasoning as Grib2NumericCodec.java's own
 * header comment: this is pure, self-contained logic that shouldn't need
 * App.java's whole dependency graph just to compile or test.
 */
final class CcsdsDecoder {

  private CcsdsDecoder () {} // not instantiable - every member is static

  // GRIB2 Section 5 octet 22 ("CCSDS compression options mask") is a
  // direct, same-bit-position passthrough of libaec's own AEC_DATA_*
  // flags - see ccsdsDecoder.js's own header comment for the full
  // bit-to-flag mapping this mirrors. Only bits 0, 3, 4 and 5 affect
  // anything decoded here (see FLAG_3BYTE/FLAG_MSB below for why).
  static final int FLAG_SIGNED     = 1;  // AEC_DATA_SIGNED
  static final int FLAG_3BYTE      = 2;  // AEC_DATA_3BYTE - read but never tested; see ccsdsDecoder.js
  static final int FLAG_MSB        = 4;  // AEC_DATA_MSB - read but never tested; see ccsdsDecoder.js
  static final int FLAG_PREPROCESS = 8;  // AEC_DATA_PREPROCESS
  static final int FLAG_RESTRICTED = 16; // AEC_RESTRICTED
  static final int FLAG_PAD_RSI    = 32; // AEC_PAD_RSI

  // Second-extension option lookup table (CCSDS 121.0-B-3's low-entropy
  // "second extension" codes jointly encode PAIRS of samples as a single
  // triangular-number-indexed unary code). Ported 1:1 from libaec's
  // create_se_table() in decode.c, same as ccsdsDecoder.js's own
  // buildSecondExtensionTable(): table[2k] holds the row index i and
  // table[2k+1] holds that row's starting cumulative index, for the
  // triangular arrangement of (i, j) pairs with 0 <= j <= i <= 12. Built
  // once at class-load, not per decode call.
  private static final int SE_TABLE_SIZE = 90;
  private static final int[] SE_TABLE = buildSecondExtensionTable(SE_TABLE_SIZE);

  private static int[] buildSecondExtensionTable (int size) {
    int[] table = new int[2 * (size + 1)];
    int k = 0;
    for (int i = 0; i < 13; i++) {
      int rowStart = k;
      for (int j = 0; j <= i; j++) {
        table[2 * k] = i;
        table[2 * k + 1] = rowStart;
        k++;
      }
    }
    return table;
  }

  // MSB-first bit reader over the Section 7 payload bytes, same as
  // ccsdsDecoder.js's own BitReader. Always has the whole compressed
  // payload in memory already (no streaming, no bounded-buffer
  // fast/slow-path split like libaec's own dual BUFFERSPACE()-gated code
  // paths), so a plain bit-at-a-time cursor is simplest and fast enough
  // at the sample counts GRIB2 fields use (single-digit millions).
  private static final class BitReader {
    private final byte[] bytes;
    private final int byteLength;
    private int bytePos = 0;
    private int bitPos = 0; // next bit to read within bytes[bytePos], 0 = MSB (bit 7)

    BitReader (byte[] bytes) {
      this.bytes = bytes;
      this.byteLength = bytes.length;
    }

    int readBit () {
      if (bytePos >= byteLength) {
        throw new IllegalStateException("CcsdsDecoder: unexpected end of CCSDS/AEC input");
      }
      // bytes[bytePos] is a signed Java byte - mask to 0..255 before
      // shifting, or a high-bit-set byte (value < 0) would sign-extend
      // through >> and corrupt every bit read from it. ccsdsDecoder.js
      // has no equivalent concern: its bytes are a Uint8Array, already
      // unsigned.
      int unsignedByte = bytes[bytePos] & 0xFF;
      int bit = (unsignedByte >> (7 - bitPos)) & 1;
      bitPos++;
      if (bitPos == 8) {
        bitPos = 0;
        bytePos++;
      }
      return bit;
    }

    // Reads an n-bit unsigned integer, MSB first. n is always <= 32 here
    // (bits-per-sample or a Rice parameter k, both well within that
    // bound). Returned as a long (not int) purely so the n=32 case can't
    // be misread as a negative int by a caller that forgets to widen it;
    // ccsdsDecoder.js's own `value * 2 + bit` double-arithmetic trick
    // (needed there to dodge JS's 32-bit bitwise-operator wraparound) has
    // no Java equivalent to port - long's 64 bits make `(value << 1) |
    // bit` exact outright.
    long readBits (int n) {
      long value = 0;
      for (int i = 0; i < n; i++) {
        value = (value << 1) | readBit();
      }
      return value;
    }

    // Reads a CCSDS "fundamental sequence": counts zero bits until (and
    // consuming) the terminating one bit. This is the unary prefix of
    // every Golomb-Rice code and the run-length code used by the
    // zero-block and second-extension options. Guards against runaway
    // loops on truncated/corrupt input by way of readBit() itself
    // throwing once the input is exhausted, rather than silently padding
    // with zeros forever.
    int readUnary () {
      int count = 0;
      while (readBit() == 0) {
        count++;
      }
      return count;
    }

    // AEC_PAD_RSI: discards any partial byte so the next reference
    // sample interval starts on a byte boundary.
    void alignToByte () {
      if (bitPos != 0) {
        bitPos = 0;
        bytePos++;
      }
    }
  }

  /**
   * Decodes one Template 5.42 Section 7 payload into
   * {@code numberOfDataPoints} raw integer samples - the same "packed
   * but not yet reference/scale-reconstructed" values App.java's own
   * Template 5.40 (JPEG 2000) and 5.41 (PNG) branches produce, before the
   * shared {@code (X * 2^E + R) / 10^D} reconstruction step.
   *
   * @param payloadBytes      Section 7's own bytes (everything after its
   *                          6-octet section header - same slice App.java
   *                          already saves to CcsdsFolder/*.ccsds).
   * @param numberOfDataPoints Section 5 octets 6-9 (this.Np).
   * @param bitsPerSample      Section 5 octet 20 ("number of bits used
   *                           for each packed value";
   *                           this.NumberOfBitsUsedForEachPackedValue).
   * @param blockSize          Section 5 (template 5.42) octet 23
   *                           (CCSDS_BlockSize).
   * @param rsiBlocks          Section 5 (template 5.42) octets 24-25,
   *                           reference sample interval in blocks
   *                           (CCSDS_ReferenceSampleInterval).
   * @param flags              Section 5 (template 5.42) octet 22, passed
   *                           through unchanged (CCSDS_CompressionOptionsMask;
   *                           see FLAG_* above).
   */
  static long[] decode (
    byte[] payloadBytes, int numberOfDataPoints, int bitsPerSample,
    int blockSize, int rsiBlocks, int flags
  ) {
    if (bitsPerSample <= 0 || bitsPerSample > 32) {
      throw new IllegalArgumentException("CcsdsDecoder: bitsPerSample must be 1-32, got " + bitsPerSample);
    }
    if (!(blockSize > 0) || !(rsiBlocks > 0)) {
      throw new IllegalArgumentException("CcsdsDecoder: blockSize and rsi must both be positive");
    }

    boolean signed     = (flags & FLAG_SIGNED) != 0;
    boolean preprocess = (flags & FLAG_PREPROCESS) != 0;
    boolean restricted = (flags & FLAG_RESTRICTED) != 0;
    boolean padRsi     = (flags & FLAG_PAD_RSI) != 0;

    // Code-option identifier length, mirrors libaec's aec_decode_init().
    // id 0 selects the "low entropy" family (further split below into
    // the zero-block run-length and second-extension options); the
    // maximum id selects the uncompressed/literal option; everything in
    // between selects split-sample (Golomb-Rice) with k = id - 1.
    int idLen;
    if (bitsPerSample > 16) {
      idLen = 5;
    }
    else if (bitsPerSample > 8) {
      idLen = 4;
    }
    else if (restricted) {
      if (bitsPerSample <= 2) {
        idLen = 1;
      }
      else if (bitsPerSample <= 4) {
        idLen = 2;
      }
      else {
        throw new IllegalArgumentException("CcsdsDecoder: the restricted code-option set needs bitsPerSample <= 4, got " + bitsPerSample);
      }
    }
    else {
      idLen = 3;
    }
    int uncompressedId = (1 << idLen) - 1;

    // Range of a sample's predictive-residual ("theta"-folded) code,
    // used only by the preprocessor's inverse mapping below. Mirrors
    // libaec's own xmin/xmax setup exactly; plain long shifts, no
    // Math.pow-style wraparound guard needed (see readBits() above).
    long xmax, xmin;
    if (signed) {
      xmax = (1L << (bitsPerSample - 1)) - 1;
      xmin = -(xmax + 1);
    }
    else {
      xmax = (1L << bitsPerSample) - 1;
      xmin = 0;
    }

    BitReader reader = new BitReader(payloadBytes);
    long[] output = new long[numberOfDataPoints];
    int outPos = 0;
    int rsiSampleCount = rsiBlocks * blockSize;
    int ROS = 5; // "remainder of segment" zero-block marker, CCSDS 121.0-B-3 Sec. 5.4.5

    while (outPos < numberOfDataPoints) {
      // rawBlock holds this reference-sample-interval's own decoded (but
      // not yet postprocessed) codes, exactly mirroring libaec's per-RSI
      // rsi_buffer - including, at index 0, the literal reference sample
      // when preprocess is on, which the postprocessing loop below seeds
      // "data" from rather than treats as a predictive residual.
      long[] rawBlock = new long[rsiSampleCount];
      int rawPos = 0;
      int ref = preprocess ? 1 : 0; // only the RSI's first block carries a reference sample

      // A GRIB2/CCSDS stream's final reference sample interval is often
      // shorter than the nominal `rsi` blocks (numberOfDataPoints need
      // not be a multiple of rsiSampleCount - true of the very IFS.grib2
      // sample this was validated against: 1,038,240 points with
      // rsi=128/blockSize=32 leaves a final, 61-block interval, not the
      // full 128). Each block is still read as a whole unit once started
      // (a block's own id+data can't be split), but no *new* block is
      // started once enough raw samples are already queued to cover
      // everything still needed in `output` - the encoder itself stops
      // there too, so there's nothing further in the bitstream to read.
      while (rawPos < rsiSampleCount && (outPos + rawPos) < numberOfDataPoints) {
        int id = (int) reader.readBits(idLen);

        if (id == uncompressedId) {
          // Uncompressed/literal block: every one of its blockSize
          // samples - including the first, when this is the RSI's first
          // block - is a raw bitsPerSample-wide value. No separate
          // reference-sample read is needed: rawBlock[0] already *is*
          // the literal reference sample in that case, exactly as
          // libaec's own m_uncomp() ignores state->ref entirely.
          for (int u = 0; u < blockSize; u++) {
            rawBlock[rawPos++] = reader.readBits(bitsPerSample);
          }
        }
        else if (id == 0) {
          // The low-entropy sub-selector bit comes BEFORE the reference
          // sample on the wire - libaec's own m_id() dispatches id 0 to
          // m_low_entropy(), which reads this bit first; m_low_entropy_ref()
          // only reads the reference sample (via copysample()) afterward,
          // then dispatches to m_se()/m_zero_block() based on it. See
          // ccsdsDecoder.js's own comment here for why this ordering is
          // easy to get backwards relative to split-sample's own.
          int lowEntropySubId = (int) reader.readBits(1);
          if (ref != 0) {
            rawBlock[rawPos++] = reader.readBits(bitsPerSample);
          }
          if (lowEntropySubId == 1) {
            // Second extension option: decode pairs of samples from one
            // fundamental-sequence code each, via SE_TABLE. `i` tracks
            // position within this block's own blockSize-sample span
            // purely to know the pairing parity and loop bound - actual
            // writes go to rawBlock at rawPos, already advanced past the
            // reference sample above when ref is set, exactly mirroring
            // libaec's own m_se()/i-vs-rsip split.
            int i = ref;
            while (i < blockSize) {
              int m = reader.readUnary();
              if (m > SE_TABLE_SIZE) {
                throw new IllegalStateException("CcsdsDecoder: corrupt stream (second-extension code " + m + " out of range)");
              }
              int d1 = m - SE_TABLE[2 * m + 1];
              if ((i & 1) == 0) {
                rawBlock[rawPos++] = SE_TABLE[2 * m] - d1;
                i++;
              }
              rawBlock[rawPos++] = d1;
              i++;
            }
          }
          else {
            // Zero-block run-length option: one code can stand for
            // several whole blocks of all-zero residuals at once (a
            // flat/constant region needs no per-sample coding at all).
            // ROS signals "the rest of this RSI", capped to a 64-block
            // chunk per CCSDS 121.0-B-3's own rule - ported verbatim
            // from libaec's m_zero_block().
            int zeroBlocks = reader.readUnary() + 1;
            if (zeroBlocks == ROS) {
              int blocksAlreadyDone = rawPos / blockSize;
              zeroBlocks = Math.min(rsiBlocks - blocksAlreadyDone, 64 - (blocksAlreadyDone % 64));
            }
            else if (zeroBlocks > ROS) {
              zeroBlocks -= 1;
            }
            int zeroSamples = zeroBlocks * blockSize - ref;
            for (int z = 0; z < zeroSamples; z++) {
              rawBlock[rawPos++] = 0;
            }
          }
        }
        else {
          // Split-sample (Golomb-Rice) option: each sample is the
          // unary-coded high part (fundamental sequence, shifted left by
          // k) plus a literal k-bit low part, k = id - 1.
          int k = id - 1;
          if (ref != 0) {
            rawBlock[rawPos++] = reader.readBits(bitsPerSample);
          }
          int encodedBlockSize = blockSize - ref;
          int base = rawPos;
          for (int f = 0; f < encodedBlockSize; f++) {
            rawBlock[base + f] = ((long) reader.readUnary()) << k;
          }
          if (k > 0) {
            for (int s = 0; s < encodedBlockSize; s++) {
              rawBlock[base + s] += reader.readBits(k);
            }
          }
          rawPos += encodedBlockSize;
        }

        ref = 0; // only the RSI's very first block ever carries a reference sample
      }

      if (padRsi) {
        reader.alignToByte();
      }

      // Postprocessing: undoes CCSDS 121.0-B-3's predictive "theta"-folded
      // mapping (ported from libaec's FLUSH() macro in decode.c,
      // specialized to the pure sample-value case since there's no
      // byte-serialization step here). Each raw code is a signed delta
      // from the running prediction `data`, zig-zag coded as 2*delta
      // (delta >= 0) or -2*delta-1 (delta < 0), except where that delta
      // would carry `data` past the sample's own [xmin, xmax] range:
      // there the standard "folds" the code back into range instead,
      // which this reverses in the else branch of each loop below.
      if (!preprocess) {
        int directCount = Math.min(rsiSampleCount, numberOfDataPoints - outPos);
        for (int d = 0; d < directCount; d++) {
          output[outPos++] = rawBlock[d];
        }
      }
      else {
        long lastOut = rawBlock[0];
        if (signed && lastOut >= (1L << (bitsPerSample - 1))) {
          // Sign-extend the literal reference sample: it's stored as a
          // plain bitsPerSample-wide unsigned pattern even when the
          // field's own samples are signed.
          lastOut -= (1L << bitsPerSample);
        }
        if (outPos < numberOfDataPoints) {
          output[outPos++] = lastOut;
        }
        long data = lastOut;

        if (xmin == 0) {
          // Unsigned range: CCSDS's fold point is the sample range's own
          // midpoint (med = floor(xmax/2) + 1, i.e. the top bit of a
          // valid sample) - libaec computes this fold via `data &
          // med`/`mask ^ d` bit tricks that only work because xmax is
          // exactly (2^bitsPerSample - 1); the direct `data >= med`
          // comparisons below are the equivalent, clearer arithmetic.
          long med = xmax / 2 + 1;
          for (int p = 1; p < rsiSampleCount && outPos < numberOfDataPoints; p++) {
            long rawCode = rawBlock[p];
            long halfCode = (rawCode + 1) / 2; // ceil(rawCode / 2), rawCode always >= 0
            long delta = (rawCode % 2 == 0) ? (rawCode / 2) : -((rawCode + 1) / 2);
            if (data >= med) {
              data = (halfCode <= xmax - data) ? (data + delta) : (xmax - rawCode);
            }
            else {
              data = (halfCode <= data) ? (data + delta) : rawCode;
            }
            output[outPos++] = data;
          }
        }
        else {
          // Signed range: xmin = -(xmax + 1), so the fold point is
          // simply data's own sign rather than a midpoint compare.
          for (int p2 = 1; p2 < rsiSampleCount && outPos < numberOfDataPoints; p2++) {
            long rawCode2 = rawBlock[p2];
            long halfCode2 = (rawCode2 + 1) / 2;
            long delta2 = (rawCode2 % 2 == 0) ? (rawCode2 / 2) : -((rawCode2 + 1) / 2);
            if (data < 0) {
              data = (halfCode2 <= xmax + data + 1) ? (data + delta2) : (rawCode2 - xmax - 1);
            }
            else {
              data = (halfCode2 <= xmax - data) ? (data + delta2) : (xmax - rawCode2);
            }
            output[outPos++] = data;
          }
        }
      }
    }

    return output;
  }

  // What this decoder actually covers, discoverable at runtime - same
  // "constant attached to the exported unit" idiom ccsdsDecoder.js's own
  // SCOPE/SUPPORTED_FLAGS use for the identical purpose, and the same
  // text (see that file for the canonical copy this is kept in sync
  // with). Not a general-purpose CCSDS 121.0-B-3/AEC implementation: no
  // encode path, no streaming API.
  static final String SCOPE =
      "GRIB2 Data Representation Template 5.42 (CCSDS recommended lossless " +
      "compression) decode only - not a general-purpose CCSDS 121.0-B-3/AEC " +
      "implementation. No encode path. No streaming API: the whole payload " +
      "and the whole decoded output array are held in memory at once, " +
      "unlike libaec's own chunked C API.";
}
