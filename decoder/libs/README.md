# `decoder/libs/` - vendored jars not available (or not wanted whole) from Maven

## `jj2000-grib2-decoder.jar`

The JJ2000 JPEG 2000 decoder, extracted byte-for-byte from UCAR/Unidata's
old `grib-4.3.jar` (Common Data Model (CDM) GRIB library, version
`4.3.20110729.2124`, built 2011-07-29 by `caron`), in two successive
trims - first down to just the `ucar/jpeg/**` package tree (247 classes,
including `ucar.jpeg.jj2000.j2k.decoder.Grib2JpegDecoder`, the one class
`GRIB2CLASS` actually imports from it - `App.java` itself no longer
does, since `GRIB2CLASS` moved out of `App.java` into this module),
then further to the 202 classes
actually reachable from that class's own `decode()` method (see "Second
trim" below). The jar currently in this directory is the second,
202-class trim.

`grib-4.3.jar` itself also shipped `ucar.grib`, `ucar.grib.grib1/grib2`,
`ucar.nc2.grib*`, `ucar.nc2.iosp.gempak`, `ucar.nc2.iosp.grib`,
`ucar.nc2.wmo` and `thredds.catalog` (264 more classes) - none of which
this project ever used (confirmed by grepping `app/src/main/java/` for
`^import ucar\.` - `Grib2JpegDecoder` is the only hit). Worse, those
unused classes collided with the `edu.ucar:grib`/`edu.ucar:cdm-core`
modules added later for `Grib2CrossDecoderAgreementTest.java`'s own
netCDF-Java cross-check (Unidata's netCDF-Java; that test now lives
in this module too, same reason): both jars define
classes in the same `ucar.nc2.grib.grib2` package, and a classloader
can't let two jars each supply a different version of one class name on
the same classpath - see `git log` / `test/grib2_cross_decoder_agreement.md`
around the `NoSuchMethodError` on `Grib2RecordScanner.isValidFile` this
produced the first time both jars shared a classpath.

Verified via `jdeps -cp . -s ucar/jpeg` (run from a directory the whole
original jar was extracted into) that the `ucar.jpeg` subtree depends on
nothing outside `java.base`/`java.desktop` - no references into
`ucar.grib`, `ucar.nc2`, or `thredds` - so extracting it alone is safe
and self-contained. It also carries no non-`.class` resources (no ICC
profile data files, etc.) - a plain `jar xf grib-4.3.jar ucar/jpeg` plus
`jar cf` is the whole extraction.

### Second trim: decode-only (202 classes)

`GRIB2CLASS`'s only call into this jar is `Grib2JpegDecoder.decode(byte[])`
- a decoder, never an encoder. Disassembling that method
(`javap -c -p`) shows it wraps the input `byte[]` in a
`java.io.ByteArrayInputStream`, then a `ucar.jpeg.jj2000.j2k.util.
ISRandomAccessIO` - an in-memory `RandomAccessIO` implementation. It
never constructs `ucar.jpeg.jj2000.j2k.io.BEBufferedRandomAccessFile`
(or its siblings `BufferedRandomAccessFile`/`LEBufferedRandomAccessFile`)
at all - those are JJ2000's own file-based I/O classes, used only by
JJ2000's own CLI encode/decode tool, never by this project's call path.

So a second trim removed, on top of the first: `BEBufferedRandomAccessFile`,
`BufferedRandomAccessFile`, `LEBufferedRandomAccessFile`, and every
encoder-only package - `ucar.jpeg.jj2000.j2k.encoder`,
`.j2k.codestream.writer`, `.j2k.fileformat.writer`, `.j2k.roi.encoder`,
`.j2k.quantization.quantizer`, `.j2k.entropy.encoder`,
`.j2k.image.forwcomptransf`, and `ucar.jpeg.jj2000.disp` (JJ2000's own
demo/display app). 247 -> 202 classes.

This wasn't just reasoned about statically - it was run. A standalone
harness (`javac`/`java`, no Gradle, no Processing/App, just this jar on
the classpath) extracted the real JPEG 2000 codestream straight out of
Section 7 of each of this project's three real Template-5.40 fixtures
(`test/grib2_samples/HRDPS.grib2`, `GDPS.grib2`, `RAP.grib2`, located by
walking GRIB2's own section-length framing, independent of this
project's own parser) and fed each one to `Grib2JpegDecoder.decode()`
against the 202-class jar. All three decoded to the expected
`Nx*Ny` length, and HRDPS's four ring1 corner values, run through this
project's own decode formula, matched the literals already cross-checked
against eccodes/GDAL/wgrib2/grib2class in
`test/grib2_cross_decoder_agreement.md` to the exact Celsius value
(2.329, 2.863, 3.507, 4.182) - not just "didn't crash."

To regenerate both trims (e.g. if `grib-4.3.jar` is ever replaced with a
newer UCAR release that needs re-trimming the same way):

```sh
mkdir /tmp/jj2000-extract && cd /tmp/jj2000-extract
jar xf /path/to/grib-X.Y.jar ucar/jpeg

# First trim (just the JJ2000 subtree) stops here:
#   jar cf jj2000-grib2-decoder.jar -C . ucar

# Second trim (decode-only) additionally removes the encoder-only
# packages and the file-based RandomAccessFile classes - re-verify with
# a standalone decode (as above) against real fixtures before trusting
# this on a new JJ2000 release, since the exact classes touched by
# decode() could differ between versions.
rm -rf ucar/jpeg/jj2000/j2k/encoder \
       ucar/jpeg/jj2000/j2k/codestream/writer \
       ucar/jpeg/jj2000/j2k/fileformat/writer \
       ucar/jpeg/jj2000/j2k/roi/encoder \
       ucar/jpeg/jj2000/j2k/quantization/quantizer \
       ucar/jpeg/jj2000/j2k/entropy/encoder \
       ucar/jpeg/jj2000/j2k/image/forwcomptransf \
       ucar/jpeg/jj2000/disp
rm -f ucar/jpeg/jj2000/j2k/io/BEBufferedRandomAccessFile.class \
      ucar/jpeg/jj2000/j2k/io/BufferedRandomAccessFile.class \
      ucar/jpeg/jj2000/j2k/io/LEBufferedRandomAccessFile.class
jar cf jj2000-grib2-decoder.jar -C . ucar
```

Because of both trims, the
`import ucar.jpeg.jj2000.j2k.decoder.Grib2JpegDecoder;` statement (now
in `GRIB2CLASS.java`, this project's own GRIB2 decode core - see
decoder/src/main/java/grib2_solarchvision/GRIB2CLASS.java) needed no
change - the fully-qualified class name, and the class itself, are
unchanged; only which jar supplies it (and how much else rides
along) changed.

### License

`jj2000-grib2-decoder.jar`'s contents carry their own license, separate
from this project's GPL v2 - see `LICENSE-JJ2000.txt` in this directory
for the full text (the authoritative copy for this project's purposes;
the original `grib-4.3.jar` didn't ship it as a separate file). In
short: copyright is held jointly by the "JJ2000 Partners" (EPFL,
Ericsson Radio Systems AB, and Canon Research Centre France S.A), who
agree not to assert it against products conforming to the JPEG 2000
Standard - no license is granted otherwise, and there's no warranty.
This project's use (decoding standard JPEG 2000 codestreams from GRIB2
Section 7) reads as conforming use, but that's not a legal opinion -
check `LICENSE-JJ2000.txt`, or with counsel, for anything definitive.
