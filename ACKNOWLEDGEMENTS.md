# Acknowledgements

grib2_solarchvision exists on top of other people's and
organizations' open data and software. This is a short, human
version of that list - see `solarchvision_bim`'s own
[ACKNOWLEDGEMENTS.md](../../ACKNOWLEDGEMENTS.md) for the fuller
acknowledgement of the solar-climatic research this project's own
[post-processing](README.md#post-processing) step is built on.

## Mr. Lewis Poulin, Canadian Meteorological Centre

If one person deserves a section of his own here rather than a line
in a list, it's Lewis Poulin. Between 2014 and 2016, Mr. Poulin, of
the Canadian Meteorological Centre, gave the author his time to help
make sense of deterministic and ensemble numerical weather forecast
datasets - the same CMC domains this project exists to fetch and
decode: GDPS, GEPS, RDPS, REPS, and HRDPS among them. That assistance
is summarized in part in his own presentation,
["Weather Forecast Data an Important Input into Building Management
Systems"](https://oaktrust.library.tamu.edu/server/api/core/bitstreams/7097814d-d58f-444b-a978-e1ae4dd6523e/content)
(ESL-IC-13-10-34), given at the 2013 International Conference for
Enhanced Building Operations in Montreal - archived by Texas A&M's
Energy Systems Laboratory, since the original
`collaboration.cmc.ec.gc.ca` link (Environment Canada's internal
collaboration portal) is no longer reachable from outside
Environment Canada's own network.

Everything this project does - the domain table in `App.java`, the
forecast-hour windows, the retry and optional-layer logic, the whole
premise that these datasets are worth decoding at their own native
resolution rather than settling for a bulletin - rests on an
understanding of deterministic and ensemble forecast data that
started with his willingness to explain it. Thank you, Mr. Poulin.

## Other thanks

- **Environment and Climate Change Canada (ECCC)** and the
  **Meteorological Service of Canada (MSC)**, for publishing
  CanSIPS, GDPS/GEPS, RDPS/REPS, HRDPS, GDWPS/RDWPS, RDPA/HRDPA, and
  the Montreal-Trois-Rivières SHOP hydrological data openly on MSC
  Datamart, free of charge.
- **NOAA/NCEP**, for publishing GFS, HRRR, the NAM nests, RAP, GEFS,
  and GLWU openly on NOMADS, free of charge.
- **ECMWF**, for publishing IFS openly through its own open-data
  program.
- The **[Processing Foundation](https://processingfoundation.org/)**,
  for the language and platform this application is written in, and
  the **[JogAmp](https://jogamp.org/)** community, whose JOGL library
  Processing's own P2D/P3D renderer runs on under the hood.
- **Patrick Meister (Extrapixel)**, for the
  **[gifAnimation](https://github.com/extrapixel/gif-animation)**
  Processing library this project's own GIF export (`GifMaker`)
  depends on, **Kevin Weiner**, for the `GIFEncoder`/`GIFDecoder`
  classes it's built on, and **Jerome Saint-Clair**, for porting the
  library to Processing 3.x.
- **UCAR (University Corporation for Atmospheric Research)** and its
  **[Unidata](https://www.unidata.ucar.edu/)** program, for
  publishing the GRIB2 decoding dependencies this project builds
  on - `app/libs/jj2000-grib2-decoder.jar` (the JPEG2000,
  `ucar.jpeg.jj2000`, codec this project vendors locally, trimmed from
  their original `grib-4.3.jar` down to just the classes `App.java`
  actually uses - see `app/libs/README.md`), and `edu.ucar:cdm-core`/
  `edu.ucar:grib` (netCDF-Java), used as an independent cross-check
  decoder in `Grib2CrossDecoderAgreementTest.java` - through their own
  Maven repository (`artifacts.unidata.ucar.edu`), free of charge.
  `edu.ucar:grib` also transitively pulls in UCAR's own `libaec-jna`/
  `libaec-native` (AEC/CCSDS decompression via native `libaec`, through
  JNA) - but purely for that same independent netCDF-Java cross-check,
  `testImplementation`-only; see below and
  `CcsdsDecoder.java`'s own header comment for why that's no longer
  this project's own GRIB2 decode path. These libraries' own role is
  narrower than "GRIB2 decoding" might suggest, though: this project
  parses every GRIB2 section itself (locating Section 0-8 boundaries,
  reading the grid definition, product definition, and data
  representation fields, and converting decoded samples to physical
  values via its own projection math) for every domain, regardless of
  compression. UCAR's JPEG 2000 code is handed only the
  already-located Section 7 payload bytes - and only for the one Data
  Representation Template that needs it, JPEG 2000 (Template 5.40) -
  purely to decompress them back into raw samples, which this
  project's own code then converts the same way regardless of which
  template produced them. Templates that don't need JPEG 2000/PNG at
  all - simple packing (Template 5.0), complex packing (Templates
  5.2/5.3, used by HRRR and GFS among others), and, as of 2026-12-27,
  CCSDS/AEC (Template 5.42, used by ECMWF's IFS) - are decoded entirely
  by this project's own code, with no UCAR or other vendored
  dependency involved anywhere in the process; see the grib2class
  credit just below for where Template 5.42's own decoder,
  `CcsdsDecoder.java`, comes from. PNG (Template 5.41) sits in
  between: its own section parsing is this project's code same as
  every other template, but its payload decompression goes through the
  JDK's own `javax.imageio.ImageIO`, not UCAR's code.
- **[grib2class](https://github.com/archmoj/grib2class)** and its own
  `ccsdsDecoder.js` - a from-scratch, pure-JS/ES5 port of the CCSDS
  121.0-B-3 (adaptive entropy/Rice coding) algorithm that UCAR's native
  `libaec` also implements - `app/src/main/java/grib2_solarchvision/
  CcsdsDecoder.java` is itself a line-for-line Java port of that
  decoder, replacing this project's former native-`libaec`-via-JNA
  decode path for Template 5.42 (see above). Also thanks to
  **[libaec](https://github.com/MathisRosenhauer/libaec)** and its
  author, **Mathis Rosenhauer**, for the official CCSDS 121B2 reference
  test vector corpus that library bundles and publishes - a compact
  subset of it, vendored by way of grib2class's own `test/
  ccsds_vectors/`, is what `CcsdsDecoderTest.java` validates this
  port's own correctness against.
- **The JJ2000 Partners** - École Polytechnique Fédérale de Lausanne
  (EPFL), Ericsson Radio Systems AB, and Canon Research Centre France
  S.A - for developing the JJ2000 JPEG 2000 reference codec itself
  (`app/libs/jj2000-grib2-decoder.jar`'s contents) while implementing
  the JPEG 2000 standard; UCAR/Unidata only redistributed it inside
  `grib-4.3.jar`. It carries its own license, separate from this
  project's GPL v2 - see `app/libs/LICENSE-JJ2000.txt` and the
  "License" section of `app/libs/README.md`.
- **[JNA (Java Native Access)](https://github.com/java-native-access/jna)**,
  the community project behind the native-interop library UCAR's own
  `libaec-jna` is itself built on - no longer a dependency of
  `App.java`'s own GRIB2 decode (see the CCSDS/AEC note above), but
  still pulled in, `testImplementation`-only, as part of netCDF-Java's
  own independent AEC decompression in the cross-check test.
- **[SLF4J](https://www.slf4j.org/)**, for the logging facade the
  Unidata grib/netCDF dependencies above require at runtime.
- **[Java](https://dev.java/)**, the **[OpenJDK](https://openjdk.org/)**
  community, and **[Gradle](https://gradle.org/)**, for the runtime
  and build tooling this project's own Java/Gradle port runs on.
- **The [JUnit](https://junit.org/junit5/) team**, for JUnit 5
  (JUnit Jupiter) and the JUnit Platform this project's test suite
  is built on, and **the [JaCoCo](https://www.jacoco.org/jacoco/)
  team**, for the code-coverage tool its own coverage reporting
  (`./gradlew jacocoTestReport`) runs on.
- **[GitHub](https://github.com/)** and
  **[GitHub Actions](https://github.com/features/actions)**, for
  hosting this repository and running its export, render, and test
  workflows free of charge for a public repository.
- **[Claude](https://www.anthropic.com/claude)**, Anthropic's AI
  model, for assistance across this project's development - fixing
  bugs, hardening the CI pipeline, adding features, and writing
  documentation and inline code comments.
- And everyone who files an issue, opens a pull request, or just uses
  this project and shares feedback. Thank you.

This list is kept by hand and likely incomplete somewhere. If your
name, project, or work should be here and isn't, please open an
issue or a pull request - it'll be added.
