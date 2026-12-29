package grib2_solarchvision;

/**
 * Byte- and bit-level numeric decode helpers for GRIB2's own octet/bit-
 * array conventions - pulled out of App itself into their own small file
 * with **no Processing/Guava/Unidata/etc. imports** - nothing beyond
 * java.lang.
 *
 * Why: these were already pure (no field reads, result depends only on
 * the arguments), but lived inside App.java, a ~12,000-line file that
 * also imports Processing's core, Guava and slf4j-simple - so compiling
 * App.java at all needs that whole dependency graph, even just to
 * exercise one of these self-contained functions. Moving them here - a
 * file with zero external imports - means this one file (plus a JUnit
 * stand-in; see test/fallback-junit/) can be compiled and tested with
 * nothing but a plain javac/java, anywhere, including inside a sandboxed
 * coding-agent session with no network access at all.
 *
 * App keeps a same-named, same-signature instance method for each of
 * these that just delegates here, so every existing call site inside
 * App.java/GRIB2CLASS is unchanged - see AppDelegatesToCodecTest, which
 * spot-checks that App's wrappers and this class agree.
 *
 * U_NUMx2/S_NUMx2/U_NUMx4/S_NUMx4/U_NUMxI/S_NUMxI decode GRIB2's sign-and-
 * magnitude octet convention: for the *signed* variants, the most
 * significant bit of the first octet (or, for U_NUMxI/S_NUMxI, the first
 * element of a bit array rather than a full octet) is a sign flag (1 =
 * negative), not part of a two's-complement value - e.g. S_NUMx2(129, 44)
 * is NOT (129<<8)+44 interpreted as two's complement; it's "sign bit set,
 * magnitude (129-128)<<8 + 44 = 300" -> -300.
 */
final class Grib2NumericCodec {

  private Grib2NumericCodec () {} // not instantiable - every member is static

  static int U_NUMx2 (int m2, int m1) {
    return ((m2 << 8) + m1);
  }

  static int S_NUMx2 (int m2, int m1) {
    long v = 0;

    if (m2 < 128) {
      v = (m2 << 8) + m1;
    }
    else {
      m2 -= 128;
      v = (m2 << 8) + m1;
      v *= -1;
    }

    return (int) v;
  }

  static int U_NUMx4 (int m4, int m3, int m2, int m1) {
    return ((m4 << 24) + (m3 << 16) + (m2 << 8) + m1);
  }

  static int S_NUMx4 (int m4, int m3, int m2, int m1) {
    long v = 0;

    if (m4 < 128) {
      v = ((m4 << 24) + (m3 << 16) + (m2 << 8) + m1);
    }
    else {
      m4 -= 128;
      v = ((m4 << 24) + (m3 << 16) + (m2 << 8) + m1);
      v *= -1;
    }

    return (int) v;
  }

  // Must widen each argument to long BEFORE shifting it (not "m8 << 56"
  // while still an int - Java masks an int shift's distance to its low 5
  // bits, so that would actually compute "m8 << 24", colliding with the
  // m4 << 24 term): see NumericDecodeHelpersTest's
  // uNumX8_largeMessageLength_needsHighBytes. "|" instead of "+" to
  // combine the non-overlapping byte fields, since no two terms ever
  // share a bit position.
  static long U_NUMx8 (int m8, int m7, int m6, int m5, int m4, int m3, int m2, int m1) {
    return (((long) m8) << 56) | (((long) m7) << 48) | (((long) m6) << 40) | (((long) m5) << 32)
         | (((long) m4) << 24) | (((long) m3) << 16) | (((long) m2) << 8) | ((long) m1);
  }

  // Unlike the Nx-octet helpers above, these decode an array of
  // individual 0/1 bits, not full octets - used where a value spans an
  // arbitrary, non-octet-aligned bit width. (Note the argument order:
  // m[0] is the most significant bit.)
  //
  // Same widen-before-shift requirement as U_NUMx8 above: "m[i] << (...)"
  // on a still-int value wraps for m.length >= 32 instead of extending
  // past 32 bits - see NumericDecodeHelpersTest's
  // uNumXI_wideBitArray_needsLongAssembly. Still a hard ceiling at 64
  // bits (unlike grib2class's own JS sibling, which uses BigInt with no
  // ceiling) - no real or plausible GRIB2 field gets remotely close to 64
  // bits, so this matches U_NUMx8's own 64-bit scope. The return type is
  // long, not int, since an int return would silently truncate a
  // correctly-assembled value back down to 32 bits - App.java's own
  // group-width/group-length call sites keep an explicit (int) cast,
  // since those are bounded well under 2^31 and Java's array-size API
  // requires int regardless.
  static long U_NUMxI (int[] m) {
    long v = 0;

    for (int i = 0; i < m.length; i++) {
      v |= ((long) m[i]) << (m.length - 1 - i);
    }

    return v;
  }

  static long S_NUMxI (int[] m) {
    long v = 0;
    int v_sign = 1;

    if (m[0] < 1) {
      v |= ((long) m[0]) << (m.length - 1);
    }
    else {
      v |= ((long) (m[0] - 1)) << (m.length - 1);
      v_sign = -1;
    }

    for (int i = 1; i < m.length; i++) {
      v |= ((long) m[i]) << (m.length - 1 - i);
    }

    v *= v_sign;

    return v;
  }

  static int getNthBit (Byte valByte, int posBit) {
    int valInt = valByte >> (8 - (posBit + 1)) & 0x0001;

    return valInt;
  }

  static String IntToBinary32 (int n) {
    String s1 = Integer.toBinaryString(n);

    String s2 = "";
    for (int i = 0; i < 32 - s1.length(); i++) {
      s2 += "0";
    }
    for (int i = 0; i < s1.length(); i++) {
      s2 += s1.substring(i, i + 1);
    }

    return s2;
  }

  // Decodes GRIB2's ReferenceValue (Section 5), stored as a raw IEEE-754
  // single-precision float packed into 32 individual '0'/'1' characters -
  // i.e. the bit pattern itself only ever encodes a 32-bit value, so this
  // cannot recover precision the file never had. What double buys here is
  // a more faithful RECONSTRUCTION of that same 32-bit value: the sign/
  // exponent/fraction math below (23 summed terms of q * 2^-(i+1), each
  // its own Math.pow call) now accumulates in double precision instead of
  // float, so this reconstruction's own rounding error - previously on
  // the same order as the 32-bit value's own precision - drops well below
  // it, and every caller downstream of ReferenceValue/the two
  // ComplexPacking_*MissingValueSubstitute fields (decodeValue's "+ RR"
  // term, scaling, projection/ring math built on top of decoded values)
  // keeps that extra margin instead of re-truncating to float at each
  // step. Used to match Processing's own pow(float, float), which was
  // just (float) Math.pow(...) under the hood - no longer relevant now
  // that this class has no Processing dependency.
  static double IEEE32 (String s) {
    double v_sign = Math.pow(-1, Integer.parseInt(s.substring(0, 1), 2));

    double v_exponent = Integer.parseInt(s.substring(1, 9), 2) - 127;

    double v_fraction = 0;
    for (int i = 0; i < 23; i++) {
      int q = Integer.parseInt(s.substring(9 + i, 10 + i), 2);
      v_fraction += q * Math.pow(2, -(i + 1));
    }
    v_fraction += 1;

    return v_sign * v_fraction * Math.pow(2, v_exponent);
  }
}
