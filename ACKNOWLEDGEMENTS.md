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
  actually uses - see `app/libs/README.md`), the `libaec-jna`/
  `libaec-native` libraries used to decode AEC-compressed GRIB2
  messages, and `edu.ucar:cdm-core`/`edu.ucar:grib` (netCDF-Java),
  used as an independent cross-check decoder in
  `Grib2CrossDecoderAgreementTest.java` - through their own Maven
  repository (`artifacts.unidata.ucar.edu`), free of charge. These
  libraries' own role is narrower than "GRIB2 decoding" might suggest,
  though: this project parses every GRIB2 section itself (locating
  Section 0-8 boundaries, reading the grid definition, product
  definition, and data representation fields, and converting decoded
  samples to physical values via its own projection math) for every
  domain, regardless of compression. UCAR's JPEG 2000 and AEC code is
  handed only the already-located Section 7 payload bytes - and only
  for the two Data Representation Templates that need it, JPEG 2000
  (Template 5.40) and CCSDS/AEC (Template 5.42) - purely to decompress
  them back into raw samples, which this project's own code then
  converts the same way regardless of which template produced them.
  Templates that don't need JPEG 2000/AEC/PNG at all - simple packing
  (Template 5.0) and complex packing (Templates 5.2/5.3, used by HRRR
  and GFS among others) - are decoded entirely by this project's own
  code, with no UCAR or other vendored dependency involved anywhere in
  the process. PNG (Template 5.41) sits in between: its own section
  parsing is this project's code same as every other template, but its
  payload decompression goes through the JDK's own
  `javax.imageio.ImageIO`, not UCAR's code.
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
  `libaec-jna` is itself built on, for the AEC decompression support
  above.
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
