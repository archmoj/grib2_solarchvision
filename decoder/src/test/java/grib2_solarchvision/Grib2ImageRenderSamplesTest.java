package grib2_solarchvision;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

// Java counterpart of grib2class.js's own test/imageRenderSamples.test.js
// (see test/image/README.md in that project, and this file's own
// Grib2BasicPlotRender/Grib2CountMessages for the ported pieces) -
// renders all 22 real sample domains in test/grib2_samples/ (same
// fixture files that project's own test suite - and this project's own
// Grib2RealDataDecodeTest/Grib2CrossDecoderAgreementTest - already use)
// through Grib2BasicPlotRender and pixel-compares each one against a
// committed baseline at test/image/baseline/<domain>.render.png, to
// catch an unintended regression in the decoder (a scan-direction flip,
// a projection or packing bug that silently changes the output, etc) -
// a real correctness check on top of the purely-numeric ones in
// Grib2RealDataDecodeTest: a decode bug that preserved array
// length/dtype but corrupted the data, or scrambled the spatial layout,
// could still pass those, but would visibly show up here (this is
// exactly the class of bug App.java's own wind-arrow-rotation gap this
// session was - see AppContourImageTest's own header comment for the
// app-side version of this same argument).
//
// Unlike the JS original, no pluggable jpeg2000decoder/pngdecoder/
// ccsdsDecoder options are needed here at all - GRIB2CLASS decodes
// Template 5.3 (complex packing), 5.40 (JPEG 2000, via the vendored JJ2000
// codec), 5.41 (PNG, via javax.imageio.ImageIO) and 5.42 (CCSDS, via
// CcsdsDecoder.java) natively, confirmed already by
// Grib2RealDataDecodeTest's own per-template real-sample tests.
//
// Two separate checks per domain, same split as the JS original:
//
// 1. Structural, independent of any baseline (as a decode bug that
//    preserved array length/dtype but corrupted the data could still
//    produce a pixel-perfect match against a baseline generated from
//    that same bug): decoded values show real variation, and the
//    rendered image isn't blank, uniform, or entirely undefined.
//
// 2. A real regression test: see test/image/README.md (this project's
//    own copy, not grib2class.js's) for the full baseline/actual/diff
//    pipeline and how to update a baseline on purpose. This pipeline is
//    fully deterministic (plain numeric decode + a fixed colorscale, no
//    fonts/antialiasing/GPU rasterization anywhere in it), so a passing
//    run matches its baseline exactly, pixel for pixel - not a tolerance
//    threshold, same as the JS original's own default comparison.
//
// @TestFactory/DynamicTest (rather than this project's usual plain
// @Test methods) is used deliberately here, the one place in this test
// suite it is: it reproduces the JS original's own per-domain named
// tests ("image render: <domain> ...") so a failure names exactly which
// domain broke without needing to read the assertion message first,
// which matters more here than anywhere else in this suite given how
// many domains (22) share this exact same test body.
class Grib2ImageRenderSamplesTest {

  // Same 22 domains as grib2class.js's own imageRenderSamples.test.js
  // DOMAINS list (REFS-HI/REFS-PR are skipped there too - genuinely
  // unsupported Mercator grids - and the HRDPS-wind-verify-* files under
  // test/grib2_samples/ are a different test's fixtures, not one of
  // these 22 named domains).
  private static final String[] DOMAINS = {
    "GDPS", "GDWPS", "GEFS", "GEPS", "GFS", "GLWU", "HRDPA", "HRDPS",
    "HRRR", "IFS", "Lake-Erie", "Lake-Huron-Michigan", "Lake-Ontario",
    "Lake-Superior", "RAP", "RDPA", "RDPS", "RDWPS", "REFS-AK",
    "REFS-CONUS", "REPS", "RRFS"
  };

  private static Path findExisting (String relativeName) {
    String[] candidates = {
      relativeName,               // repo root as cwd
      "../" + relativeName,       // app/ or decoder/ as cwd (Gradle's default for :<module>:test)
      "../../" + relativeName,
    };
    for (String candidate : candidates) {
      Path path = Paths.get(candidate);
      if (Files.exists(path)) return path;
    }
    return null;
  }

  private static byte[] loadRealSample (String domainName) throws IOException {
    Path path = findExisting("test/grib2_samples/" + domainName + ".grib2");
    if (path == null) {
      fail(
        "Could not find test/grib2_samples/" + domainName + ".grib2 from cwd=" +
        Paths.get("").toAbsolutePath() + ". Run test/download_grib2_samples.sh to (re)fetch the real sample files."
      );
    }
    return Files.readAllBytes(path);
  }

  // test/image/ lives at the repo root, a sibling of test/grib2_samples/ -
  // same relative relationship as grib2class.js's own test/image/ to its
  // test/grib2_samples/, even though these are two separate repos with
  // no shared filesystem layout between them (deliberately mirrored, not
  // literally shared).
  private static Path imageDir (String subDir) {
    Path existing = findExisting("test/image/" + subDir);
    if (existing != null) return existing;

    // Not found under any candidate yet (nothing written there so far,
    // e.g. a fresh checkout before any UPDATE_BASELINE run) - fall back
    // to resolving it the same way findExisting's own candidates would,
    // relative to whichever of them finds test/grib2_samples/ (which IS
    // always present), so writes land next to the samples rather than
    // wherever the JVM's cwd happens to be.
    Path samplesDir = findExisting("test/grib2_samples");
    if (samplesDir == null) {
      throw new IllegalStateException("Could not locate test/grib2_samples/ to anchor test/image/" + subDir);
    }
    return samplesDir.resolveSibling("image").resolve(subDir);
  }

  private static Path imagePath (String subDir, String domain) {
    return imageDir(subDir).resolve(domain + ".render.png");
  }

  private static GRIB2CLASS parseSample (String domain) throws IOException {
    byte[] bytes = loadRealSample(domain);
    int numberOfMembers = Grib2CountMessages.countGribMessages(bytes);

    GRIB2CLASS grid = new GRIB2CLASS();
    grid.fileBytes = bytes;
    grid.readGrib2Members(numberOfMembers);
    return grid;
  }

  // Same field-for-field construction as
  // Grib2CrossDecoderAgreementTest's own gridConfigOf - straight from
  // this message's own real, decoded Section 3 fields (GRIB2CLASS's own
  // field names, deliberately identical to GridConfig's own), not a
  // hand-typed literal.
  private static Grib2Projection.GridConfig gridConfigOf (GRIB2CLASS grid) {
    return new Grib2Projection.GridConfig(
      grid.TypeOfProjection,
      grid.La1, grid.Lo1, grid.La2, grid.Lo2,
      grid.Nx, grid.Ny,
      grid.SouthLon, grid.SouthLat, grid.Rotation,
      grid.LaD, grid.LoV, grid.Dx, grid.Dy,
      grid.ScanX, grid.ScanY, grid.PCF,
      grid.FirstLatIn, grid.SecondLatIn
    );
  }

  private static void assertRealStructure (String domain, GRIB2CLASS grid, BufferedImage image) {
    int nPoints = grid.Nx * grid.Ny;
    double[] values = grid.DataValues[0];
    assertEquals(nPoints, values.length, domain + ": DataValues length matches Nx*Ny");

    double min = Double.POSITIVE_INFINITY;
    double max = Double.NEGATIVE_INFINITY;
    int definedCount = 0;
    for (double v : values) {
      if (v == GRIB2CLASS.FLOAT_undefined) continue;
      definedCount++;
      if (v < min) min = v;
      if (v > max) max = v;
    }

    assertTrue(definedCount > 0, domain + ": at least some grid points must be unmasked/decoded");
    assertTrue(min < max, domain + ": decoded values must show real variation, not a flat field (min=" + min + ", max=" + max + ")");

    assertEquals(grid.Nx, image.getWidth(), domain + ": rendered image width must match Nx");
    assertEquals(grid.Ny, image.getHeight(), domain + ": rendered image height must match Ny");

    // Confirms the rendered pixels themselves vary too (not just the
    // underlying DataValues) - a real check on Grib2BasicPlotRender's
    // own output, not a restatement of the DataValues check above.
    int firstPixel = image.getRGB(0, 0);
    boolean sawDifferentPixel = false;
    outer:
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        if (image.getRGB(x, y) != firstPixel) {
          sawDifferentPixel = true;
          break outer;
        }
      }
    }
    assertTrue(sawDifferentPixel, domain + ": rendered image must not be a single uniform color");
  }

  // UPDATE_BASELINE=1 writes straight to test/image/baseline/ instead of
  // comparing - see test/image/README.md's "Updating a baseline on
  // purpose". On a mismatch (or a missing baseline), writes the fresh
  // render into test/image/new-baseline/ as the review-ready candidate,
  // plus test/image/actual/ and test/image/diff/ (a hand-rolled
  // per-pixel diff image, red where pixels differ) so there's something
  // concrete to look at - same role, same directory names, same
  // "drop straight into baseline/ once reviewed" intent as the JS
  // original's own pipeline (ported here without pixelmatch: this
  // pipeline is just as deterministic as the JS one - a plain numeric
  // decode plus a fixed colorscale, no fonts or antialiasing anywhere in
  // it - so a plain exact RGBA-equality diff is both correct and
  // simpler than bringing in a perceptual-diff dependency for a
  // tolerance this pipeline never actually needs).
  private static void compareAgainstBaseline (String domain, BufferedImage actual) throws IOException {
    Path baselinePath = imagePath("baseline", domain);

    if (System.getenv("UPDATE_BASELINE") != null) {
      Files.createDirectories(baselinePath.getParent());
      ImageIO.write(actual, "png", baselinePath.toFile());
      return;
    }

    if (!Files.exists(baselinePath)) {
      writeNewBaselineCandidate(domain, actual);
      fail(
        domain + ": no baseline at " + baselinePath + " - this render was written to test/image/new-baseline/" +
        domain + ".render.png; review it, then copy it into test/image/baseline/ (or run UPDATE_BASELINE=1) and commit it"
      );
    }

    BufferedImage baseline = ImageIO.read(baselinePath.toFile());

    assertEquals(baseline.getWidth(), actual.getWidth(), domain + ": baseline width (" + baseline.getWidth() + ") no longer matches this render's width (" + actual.getWidth() + ") - regenerate with UPDATE_BASELINE=1 if that's expected");
    assertEquals(baseline.getHeight(), actual.getHeight(), domain + ": baseline height (" + baseline.getHeight() + ") no longer matches this render's height (" + actual.getHeight() + ") - regenerate with UPDATE_BASELINE=1 if that's expected");

    int width = actual.getWidth();
    int height = actual.getHeight();
    BufferedImage diff = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
    int numDiffPixels = 0;

    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        int a = actual.getRGB(x, y);
        int b = baseline.getRGB(x, y);
        if (a != b) {
          numDiffPixels++;
          diff.setRGB(x, y, 0xFFFF0000); // opaque red, same "highlight exactly which pixels differed" role as pixelmatch's own diff image
        } else {
          diff.setRGB(x, y, 0xFF000000); // opaque black elsewhere
        }
      }
    }

    if (numDiffPixels > 0) {
      Path actualPath = imagePath("actual", domain);
      Path diffPath = imagePath("diff", domain);
      Files.createDirectories(actualPath.getParent());
      Files.createDirectories(diffPath.getParent());
      ImageIO.write(actual, "png", actualPath.toFile());
      ImageIO.write(diff, "png", diffPath.toFile());
      writeNewBaselineCandidate(domain, actual);
    }

    assertEquals(
      0, numDiffPixels,
      domain + ": " + numDiffPixels + " pixel(s) differ from test/image/baseline/" + domain + ".render.png - see test/image/actual/, test/image/diff/" +
      domain + ".render.png, and the review-ready candidate at test/image/new-baseline/" + domain + ".render.png, or test/image/README.md if this change is expected"
    );
  }

  private static void writeNewBaselineCandidate (String domain, BufferedImage image) throws IOException {
    Path candidatePath = imagePath("new-baseline", domain);
    Files.createDirectories(candidatePath.getParent());
    ImageIO.write(image, "png", candidatePath.toFile());
  }

  @TestFactory
  Stream<DynamicTest> imageRenderSamples () {
    List<DynamicTest> tests = new ArrayList<>();

    for (String domain : DOMAINS) {
      tests.add(dynamicTest(
        "image render: " + domain + " (real sample) - real structure, not blank or scrambled",
        () -> {
          GRIB2CLASS grid = parseSample(domain);
          BufferedImage image = Grib2BasicPlotRender.render(grid, gridConfigOf(grid));
          assertRealStructure(domain, grid, image);
        }
      ));

      tests.add(dynamicTest(
        "image render: " + domain + " matches its committed baseline",
        () -> {
          GRIB2CLASS grid = parseSample(domain);
          BufferedImage image = Grib2BasicPlotRender.render(grid, gridConfigOf(grid));
          compareAgainstBaseline(domain, image);
        }
      ));
    }

    return tests.stream();
  }
}
