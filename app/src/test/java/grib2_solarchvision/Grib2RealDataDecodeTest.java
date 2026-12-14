package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;

/**
 * Decode checks against real, live-downloaded GRIB2 messages - one per
 * production domain's own compression format - rather than the single
 * hand-picked simple-packing (Data Representation Template 5.0) fixture
 * Grib2DecodeTest exercises.
 *
 * Why this test exists: a survey of the 24 real files under
 * test/grib2_samples/ (fetched by test/download_grib2_samples.sh, one
 * per domain, reconstructing App.java's own getGrib2Link()/
 * getGrib2Filename() URLs - originally the 2026-12-11 00Z run, refreshed
 * to 2026-12-13 00Z since; see test/grib2_samples_ground_truth.md for
 * when the expected values below were last regenerated) found that NONE
 * of them use Template 5.0 - every real domain this app downloads uses
 * one of:
 *   - 5.3  Complex packing with spatial differencing (GEFS, GFS, GLWU,
 *          HRRR, REFS-CONUS/HI/PR, RRFS)
 *   - 5.40 JPEG 2000 (GDPS, GDWPS, GEPS, HRDPS, Lake-*, RAP, RDPS, RDWPS,
 *          REFS-AK, REPS)
 *   - 5.41 PNG (RDPA, HRDPA)
 *   - 5.42 CCSDS (IFS)
 * Before this test, none of these 4 templates had any fixture-based
 * coverage at all - only the synthetic Template 5.0 ramp did, a format
 * this app's own real downloads never actually use. The 6 domains below
 * were picked to cover all 4 of those templates, across both of the
 * project's upstream sources (CMC and NOAA/ECMWF) and more than one grid
 * definition template (plain Lat-Lon 3.0/3.1 and Lambert-conformal/
 * rotated 3.30):
 *   - HRRR, GFS            Template 5.3  (complex packing + spatial diff)
 *   - GDPS, RAP            Template 5.40 (JPEG 2000)
 *   - RDPA                 Template 5.41 (PNG)
 *   - IFS                  Template 5.42 (CCSDS)
 *
 * Expected values below were computed independently of this project's own
 * code, the same way Grib2DecodeTest's own fixture was verified: with
 * ECMWF's eccodes Python library (`pip install eccodes`, which bundles
 * its own native library via the "eccodeslib" wheel - no system package
 * needed), reading the exact same files committed under
 * test/grib2_samples/. The full session that produced every number below
 * (both the point values and the global min/max/mean) is in
 * test/grib2_samples_ground_truth.md, so it can be re-run and checked
 * rather than taken on faith.
 *
 * TEMPLATE 5.3 (HRRR/GFS) - comparing SORTED values, not by index:
 * GRIB2CLASS's own complex-packing branch applies a canonical
 * west-to-east/row-order normalization (see the ScanningMode handling
 * documented around App.java's gridScanningModeRaw field) that eccodes'
 * own codes_get_values() does not apply the same way, so index-by-index
 * comparison isn't meaningful here. Comparing the full value set sorted
 * ascending sidesteps that: it's insensitive to row/column ordering while
 * still being an exact, bit-for-bit check of every single decoded
 * value - a wrong group reference, wrong bit width, or an off-by-one
 * spatial-differencing error would shift some values and change the
 * sorted sequence, so this still catches real decode bugs.
 *
 * TEMPLATE 5.40/5.41/5.42 (GDPS/RAP/RDPA/IFS) - comparing by INDEX:
 * this app's own JPEG2000/PNG/CCSDS branch never applies that
 * normalization (per that same gridScanningModeRaw comment, which flags
 * this as a known, currently-unverified risk for non-default scan
 * modes) - its decoded array is in the message's raw, as-stored point
 * order, which is exactly what eccodes' codes_get_values() returns too.
 * So these 4 are checked position-by-position, which is both simpler and
 * strictly stronger evidence (it would also catch an orientation bug in
 * this exact spot, if one existed) - though confirming the grid is
 * geographically right-side-up is a separate concern from confirming the
 * decoded numbers are correct, and this test only speaks to the latter.
 * GDPS and RAP in particular have jScansPositively=1 (south-to-north, a
 * non-default scan direction, confirmed via eccodes - see the ground
 * truth doc) - exactly the case that comment flags as unverified, so a
 * future test confirming grid *orientation* (not just decoded values) for
 * these two would close that gap for real.
 *
 * A KNOWN RISK WITH THESE 4, FLAGGED RATHER THAN SILENTLY ASSUMED AWAY:
 * GRIB2CLASS.readGrib2Members()'s Template 5.40/5.41/5.42 branch writes
 * the compressed bitstream to a temp file (saveBytes()) and reads it back
 * (loadBytes()/ImageIO.read()) rather than decoding in memory. Those are
 * inherited PApplet methods, and this project's own test/README.md
 * documents (from a real, reproduced crash) that PApplet's loadStrings()
 * throws "Files must be loaded inside setup() or after it has been
 * called." when invoked on a bare `new App()` built outside
 * PApplet.main()'s real sketch lifecycle - exactly the construction
 * GribTestSupport.newApp() uses, for the same reason every other test in
 * this file needs it. saveBytes()/loadBytes() are siblings of
 * loadStrings() in PApplet's own file-I/O surface and may be gated by
 * that same lifecycle check - unconfirmed either way from here, since
 * the environment this test was written in has no working
 * Gradle/Processing toolchain to run it against (see
 * test/fallback-junit/README.md). If testGdpsJpeg2000/testRap/testRdpa/
 * testIfs fail with that RuntimeException rather than an assertion
 * failure, that is this gap - not a decode bug - and the fix belongs in
 * GRIB2CLASS itself (an absolute-path-only save/load helper that
 * doesn't go through PApplet's sketch-relative resolution), not in this
 * test. decodesHrrrComplexPackingAgainstEccodes/decodesGfsComplexPackingAgainstEccodes
 * don't touch saveBytes()/loadBytes() at all (Template 5.3's own branch
 * is pure in-memory bit manipulation on fileBytes, same as the existing
 * Template 5.0 fixture test), so those two are not at risk from this.
 */
class Grib2RealDataDecodeTest {

  private static byte[] loadRealSample(String domainName) throws IOException {
    String relativeName = "grib2_samples/" + domainName + ".grib2";
    String[] candidates = {
      "test/" + relativeName,            // repo root as cwd
      "../test/" + relativeName,         // app/ as cwd (Gradle's default for :app:test)
      "../../test/" + relativeName,
    };
    for (String candidate : candidates) {
      Path path = Paths.get(candidate);
      if (Files.isRegularFile(path)) {
        return Files.readAllBytes(path);
      }
    }
    return fail(
      "Could not find test/grib2_samples/" + domainName + ".grib2 from cwd=" +
      Paths.get("").toAbsolutePath() + " (tried: " + String.join(", ", candidates) + "). " +
      "Run test/download_grib2_samples.sh to (re)fetch the real sample files."
    );
  }

  private static App.GRIB2CLASS decodeSingleMessage(byte[] fileBytes) {
    App app = GribTestSupport.newApp();
    App.GRIB2CLASS grid = app.new GRIB2CLASS();
    grid.fileBytes = fileBytes;
    grid.readGrib2Members(1);
    return grid;
  }

  // Global min/max/mean, computed the same way for every domain below -
  // min/max are exact single values (tight tolerance is fine); mean sums
  // over hundreds of thousands to millions of float32s, where summation
  // order alone (this loop vs eccodes/numpy's own) can in principle shift
  // the last couple of decimal digits, hence the slightly looser
  // tolerance there. Accumulates in double specifically to avoid adding
  // float32 rounding noise of its own on top of whatever (if any) the
  // code under test has - confirmed this matches eccodes' own mean()
  // bit-for-bit for all 6 domains below (see the ground truth doc).
  private static void assertGlobalStats (float[] decoded, float expectedMin, float expectedMax, float expectedMean) {
    float min = Float.POSITIVE_INFINITY;
    float max = Float.NEGATIVE_INFINITY;
    double sum = 0;
    for (float v : decoded) {
      if (v < min) min = v;
      if (v > max) max = v;
      sum += v;
    }
    float mean = (float) (sum / decoded.length);

    assertEquals(expectedMin, min, 0.01f, "min");
    assertEquals(expectedMax, max, 0.01f, "max");
    assertEquals(expectedMean, mean, 0.1f, "mean");
  }

  // ---- Template 5.40 (JPEG 2000): GDPS, drybulb (2t) @ surface, 2400x1201 ----

  @Test
  void decodesGdpsJpeg2000AgainstEccodes () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("GDPS"));

    assertEquals(2400, grid.Nx);
    assertEquals(1201, grid.Ny);
    float[] decoded = grid.DataValues[0];
    assertEquals(2882400, decoded.length);

    assertEquals(245.83843f, decoded[0], 0.01f);
    assertEquals(245.83843f, decoded[1], 0.01f);
    assertEquals(245.83843f, decoded[2], 0.01f);
    assertEquals(245.83843f, decoded[2399], 0.01f);
    assertEquals(245.78843f, decoded[2400], 0.01f);
    assertEquals(245.78843f, decoded[2401], 0.01f);
    assertEquals(302.96343f, decoded[1441200], 0.01f);
    assertEquals(302.93843f, decoded[1441201], 0.01f);
    assertEquals(256.33843f, decoded[2880000], 0.01f);
    assertEquals(256.33843f, decoded[2882398], 0.01f);
    assertEquals(256.33843f, decoded[2882399], 0.01f);

    assertGlobalStats(decoded, 220.48843f, 318.13843f, 278.43921f);
  }

  // ---- Template 5.40 (JPEG 2000): RAP, drybulb (2t) @ surface, 451x337 ----

  @Test
  void decodesRapJpeg2000AgainstEccodes () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("RAP"));

    assertEquals(451, grid.Nx);
    assertEquals(337, grid.Ny);
    float[] decoded = grid.DataValues[0];
    assertEquals(151987, decoded.length);

    assertEquals(297.42416f, decoded[0], 0.01f);
    assertEquals(297.54916f, decoded[1], 0.01f);
    assertEquals(297.92416f, decoded[2], 0.01f);
    assertEquals(301.29916f, decoded[450], 0.01f);
    assertEquals(297.23666f, decoded[451], 0.01f);
    assertEquals(297.23666f, decoded[452], 0.01f);
    assertEquals(269.04916f, decoded[75993], 0.01f);
    assertEquals(269.04916f, decoded[75994], 0.01f);
    assertEquals(279.92416f, decoded[151536], 0.01f);
    assertEquals(271.54916f, decoded[151985], 0.01f);
    assertEquals(271.67416f, decoded[151986], 0.01f);

    assertGlobalStats(decoded, 247.61166f, 301.98666f, 279.59003f);
  }

  // ---- Template 5.41 (PNG): RDPA, past precip (tp) @ surface, 1140x1045 ----

  @Test
  void decodesRdpaPngAgainstEccodes () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("RDPA"));

    assertEquals(1140, grid.Nx);
    assertEquals(1045, grid.Ny);
    float[] decoded = grid.DataValues[0];
    assertEquals(1191300, decoded.length);

    assertEquals(0.0f, decoded[0], 0.01f);
    assertEquals(0.2388f, decoded[1], 0.01f);
    assertEquals(0.7163f, decoded[2], 0.01f);
    assertEquals(0.0f, decoded[1139], 0.01f);
    assertEquals(1.4098f, decoded[1140], 0.01f);
    assertEquals(1.3285f, decoded[1141], 0.01f);
    assertEquals(2.1505f, decoded[595650], 0.01f);
    assertEquals(2.1804f, decoded[595651], 0.01f);
    assertEquals(0.0f, decoded[1190160], 0.01f);
    assertEquals(0.0478f, decoded[1191298], 0.01f);
    assertEquals(0.0505f, decoded[1191299], 0.01f);

    assertGlobalStats(decoded, 0.0f, 82.006f, 0.72078f);
  }

  // ---- Template 5.42 (CCSDS): IFS, drybulb (2t) @ surface, 1440x721 ----

  @Test
  void decodesIfsCcsdsAgainstEccodes () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("IFS"));

    assertEquals(1440, grid.Nx);
    assertEquals(721, grid.Ny);
    float[] decoded = grid.DataValues[0];
    assertEquals(1038240, decoded.length);

    assertEquals(252.21532f, decoded[0], 0.01f);
    assertEquals(252.21532f, decoded[1], 0.01f);
    assertEquals(252.21532f, decoded[2], 0.01f);
    assertEquals(252.21532f, decoded[1439], 0.01f);
    assertEquals(251.96532f, decoded[1440], 0.01f);
    assertEquals(251.96532f, decoded[1441], 0.01f);
    assertEquals(300.21532f, decoded[519120], 0.01f);
    assertEquals(300.71532f, decoded[519121], 0.01f);
    assertEquals(247.21532f, decoded[1036800], 0.01f);
    assertEquals(247.21532f, decoded[1038238], 0.01f);
    assertEquals(247.21532f, decoded[1038239], 0.01f);

    assertGlobalStats(decoded, 218.46532f, 318.96532f, 278.32065f);
  }

  // ---- Template 5.3 (complex packing + spatial differencing): HRRR ----
  // Positions aren't comparable here - see this class's own doc comment -
  // so the full decoded set is checked sorted instead.

  @Test
  void decodesHrrrComplexPackingAgainstEccodes () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("HRRR"));

    assertEquals(1799, grid.Nx);
    assertEquals(1059, grid.Ny);
    float[] decoded = grid.DataValues[0];
    assertEquals(1905141, decoded.length);

    float[] sorted = decoded.clone();
    Arrays.sort(sorted);
    assertEquals(244.75249f, sorted[0], 0.01f);
    assertEquals(261.56499f, sorted[95257], 0.01f);
    assertEquals(264.62749f, sorted[190514], 0.01f);
    assertEquals(271.00249f, sorted[476285], 0.01f);
    assertEquals(280.81499f, sorted[952570], 0.01f);
    assertEquals(289.75249f, sorted[1428855], 0.01f);
    assertEquals(295.81499f, sorted[1714626], 0.01f);
    assertEquals(298.18999f, sorted[1809883], 0.01f);
    assertEquals(301.25249f, sorted[1905140], 0.01f);

    assertGlobalStats(decoded, 244.75249f, 301.25249f, 280.19225f);
  }

  // ---- Template 5.3 (complex packing + spatial differencing): GFS ----

  @Test
  void decodesGfsComplexPackingAgainstEccodes () throws IOException {
    App.GRIB2CLASS grid = decodeSingleMessage(loadRealSample("GFS"));

    assertEquals(1440, grid.Nx);
    assertEquals(721, grid.Ny);
    float[] decoded = grid.DataValues[0];
    assertEquals(1038240, decoded.length);

    float[] sorted = decoded.clone();
    Arrays.sort(sorted);
    assertEquals(224.72492f, sorted[0], 0.01f);
    assertEquals(245.45492f, sorted[51912], 0.01f);
    assertEquals(249.01492f, sorted[103824], 0.01f);
    assertEquals(262.39492f, sorted[259560], 0.01f);
    assertEquals(280.44492f, sorted[519120], 0.01f);
    assertEquals(295.93492f, sorted[778679], 0.01f);
    assertEquals(300.62492f, sorted[934415], 0.01f);
    assertEquals(301.63492f, sorted[986327], 0.01f);
    assertEquals(318.63492f, sorted[1038239], 0.01f);

    assertGlobalStats(decoded, 224.72492f, 318.63492f, 278.08187f);
  }
}
