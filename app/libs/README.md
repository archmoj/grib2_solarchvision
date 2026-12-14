# `app/libs/` - vendored jars not available (or not wanted whole) from Maven

## `jj2000-grib2-decoder.jar`

Just the `ucar/jpeg/**` package tree (247 classes - the JJ2000 JPEG 2000
codec, including `ucar.jpeg.jj2000.j2k.decoder.Grib2JpegDecoder`, the one
class `App.java` actually imports from it) extracted byte-for-byte from
UCAR/Unidata's old `grib-4.3.jar` (Common Data Model (CDM) GRIB library,
version `4.3.20110729.2124`, built 2011-07-29 by `caron`).

`grib-4.3.jar` itself also shipped `ucar.grib`, `ucar.grib.grib1/grib2`,
`ucar.nc2.grib*`, `ucar.nc2.iosp.gempak`, `ucar.nc2.iosp.grib`,
`ucar.nc2.wmo` and `thredds.catalog` (264 more classes) - none of which
this project ever used (confirmed by grepping `app/src/main/java/` for
`^import ucar\.` - `Grib2JpegDecoder` is the only hit). Worse, those
unused classes collided with the `edu.ucar:grib`/`edu.ucar:cdm-core`
modules added later for `Grib2NetcdfJavaCrossCheckTest.java` (Unidata's
netCDF-Java, used as a cross-decoder-agreement check): both jars define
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

To regenerate (e.g. if `grib-4.3.jar` is ever replaced with a newer
UCAR release that needs re-trimming the same way):

```sh
mkdir /tmp/jj2000-extract && cd /tmp/jj2000-extract
jar xf /path/to/grib-X.Y.jar ucar/jpeg
jar cf jj2000-grib2-decoder.jar -C . ucar
```

Because of this trim, `App.java`'s own
`import ucar.jpeg.jj2000.j2k.decoder.Grib2JpegDecoder;` needed no change
- the fully-qualified class name, and the class itself, are unchanged;
only which jar supplies it (and how much else rides along) changed.
