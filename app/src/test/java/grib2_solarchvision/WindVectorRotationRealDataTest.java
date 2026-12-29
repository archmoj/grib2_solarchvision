package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Real-ground-truth regression coverage for App.windVectorsAreGridRelative()
 * and App.gridRelativeToEarthRelativeWind() - unit-tested only against
 * synthetic hand-built grids so far, in WindVectorRotationTest - plus the
 * WIND_SPEED/WIND_DIR formula that follows them (App.java's own
 * DOWNLOAD_DATA_GRID wind post-processing loop, around lines 6610-6621:
 * {@code WIND_SPEED = pow(WIND_U*WIND_U + WIND_V*WIND_V, 0.5f)},
 * {@code WIND_DIR = (atan2_ang(-WIND_U, -WIND_V) + 360) % 360}), which has
 * no standalone method of its own to call and is reproduced here using
 * App's own atan2_ang(), the same helper that formula itself calls.
 *
 * Checked against real CMC MSC Datamart data - the exact same 4 files
 * grib2class's own sibling project (test/windDerive.test.js) verifies its
 * own JS port of this same algorithm against:
 *   HRDPS UGRD_AGL-10m / VGRD_AGL-10m / WIND_AGL-10m / WDIR_AGL-10m,
 *   run 2026-12-26 12Z, forecast hour 006 (test/grib2_samples/
 *   HRDPS-wind-verify-{UGRD,VGRD,WIND,WDIR}.grib2).
 *
 * CMC genuinely publishes WIND/WDIR as their own GRIB2 fields for HRDPS
 * (same DATA_ParameterLevel table rows as UGRD/VGRD), but
 * DOWNLOAD_DATA_GRID deliberately never fetches them, always deriving
 * speed/direction from UGRD/VGRD instead (see the windU/windV layer-skip
 * comment around DOWNLOAD_DATA_GRID). This test is what makes that
 * choice trustworthy: it decodes WIND/WDIR directly - independently of
 * App's own derivation path - purely as ground truth to check the
 * derivation against, point by point across the full real grid, the same
 * way grib2class's own test does.
 *
 * Tolerances started as a mirror of grib2class's own windDerive.test.js,
 * which measured (full-grid, not sampled) speed error mean 0.009 m/s /
 * max 0.045 m/s and direction error (circular distance, gated to native
 * speed >= 1 m/s to exclude near-calm points where direction is
 * mathematically ill-defined) mean 0.24 degrees / max 2.19 degrees against
 * these same files - residual error consistent with GRIB2 packing/
 * quantization noise, not a rotation/convention bug.
 *
 * First real run (full Gradle build/test, 2026-12-26, 3,276,600 grid
 * points, 3,031,521 past the >= 1 m/s gate) came back with speed
 * essentially identical to the JS port - mean 0.00899 m/s / max 0.0453
 * m/s, matching 0.009/0.045 to three digits - but direction markedly
 * worse: mean 1.559 degrees / max 10.282 degrees, 6x and 5x the JS
 * numbers. Since speed (sqrt(u^2+v^2)) is invariant under rotation and
 * came back fine while direction (which depends on nothing else) didn't,
 * the gap had to be in the rotation angle itself, not a convention bug -
 * a swapped component or missing negation would show up as tens of
 * degrees across a large fraction of the grid, not ~1.6 degrees with
 * isolated points near 10.
 *
 * gridRelativeToEarthRelativeWind() estimates that angle numerically (no
 * closed-form rotation formula per projection): a synthetic step in iy,
 * two getLonLat() calls, and bearingBetween() on the resulting lon/lat
 * delta. That step used to be 0.01 grid units - small enough that, in
 * App's all-`float` (32-bit) grid/geodesy pipeline, computing the delta
 * between the two nearly-identical getLonLat() results lost most of its
 * precision to cancellation (grib2class's windDerive.js ports this same
 * method but runs in `double`, which has enough headroom at 0.01 to not
 * hit this). Sweeping the step from 0.0001 to 10 against this same real
 * data (see App.java's gridRelativeToEarthRelativeWind() comment for the
 * full sweep) showed mean direction error falling from 27 degrees at
 * 0.0001, to 1.56 degrees at the old 0.01, to 0.144 degrees by step=1.0 -
 * then flat (0.143-0.144) all the way to step=10, a wide plateau rather
 * than a sharp optimum. App.java's step is now 1.0 (one full grid cell)
 * for that reason. Re-run after that change: mean 0.14399 degrees / max
 * 1.9407 degrees - better than the JS/double-precision port's own
 * 0.24/2.19, since a real grid cell (km-scale or coarser on every domain
 * this decoder handles) is now far enough past `float`'s cancellation
 * threshold that truncation error (not precision loss) is what's left,
 * and that's smaller here than at the JS port's original 0.01 step. The
 * bounds below carry a working margin over that measurement (about 7x on
 * the mean, 2.6x on the max) rather than being set flush against it.
 *
 * Compiles and runs for real in this environment as of 2026-12-26 (Gradle
 * 9.2.0, via services.gradle.org + plugins.gradle.org +
 * plugins-artifacts.gradle.org for the wrapper/toolchain plugin, and
 * repo.maven.apache.org/repo1.maven.org + artifacts.unidata.ucar.edu for
 * Processing core, Guava, JUnit Jupiter and the Unidata grib jar) once
 * those hosts were added to this workspace's network allowlist - see
 * test/fallback-junit/README.md for the general offline fallback this
 * project otherwise relies on. Re-run `./gradlew :app:test` after any
 * future change to the derivation path to confirm these bounds still hold.
 */
class WindVectorRotationRealDataTest {

  private static byte[] loadRealSample (String fixtureName) throws IOException {
    String relativeName = "grib2_samples/" + fixtureName + ".grib2";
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
      "Could not find test/grib2_samples/" + fixtureName + ".grib2 from cwd=" +
      Paths.get("").toAbsolutePath() + " (tried: " + String.join(", ", candidates) + ")."
    );
  }

  private static GRIB2CLASS decodeSingleMessage (App app, String fixtureName) throws IOException {
    GRIB2CLASS grid = new GRIB2CLASS();
    grid.fileBytes = loadRealSample(fixtureName);
    grid.readGrib2Members(1);
    return grid;
  }

  // Populates an App instance's own grid-metadata fields from a real
  // decoded message - the exact same field list (and field names)
  // DOWNLOAD_DATA_GRID's own copy from a freshly decoded GRIB2CLASS onto
  // App's own gridXxx fields uses (App.java, right after readGrib2Members()
  // in the main download loop). Needed because
  // windVectorsAreGridRelative()/gridRelativeToEarthRelativeWind()/
  // getLonLat() all read App's own instance fields via currentGridConfig(),
  // not a GRIB2CLASS instance directly - see Grib2CrossDecoderAgreementTest's
  // own gridConfigOf() for the equivalent mapping onto a bare GridConfig
  // instead of App's own fields.
  private static void loadGridMetadata (App app, GRIB2CLASS grid) {
    app.gridTypeOfProjection = grid.TypeOfProjection;

    // GRIB2CLASS decodes these in double now (see GRIB2CLASS/
    // Grib2NumericCodec's own comments), but App's own grid* fields stay
    // float - same explicit narrowing App.java's own glue code does.
    app.gridLa1 = (float) grid.La1;
    app.gridLo1 = (float) grid.Lo1;
    app.gridLa2 = (float) grid.La2;
    app.gridLo2 = (float) grid.Lo2;

    app.gridLaD = (float) grid.LaD;
    app.gridLoV = (float) grid.LoV;
    app.gridDx = (float) grid.Dx;
    app.gridDy = (float) grid.Dy;

    app.gridFirstLatIn = (float) grid.FirstLatIn;
    app.gridSecondLatIn = (float) grid.SecondLatIn;
    app.gridSouthLat = (float) grid.SouthLat;
    app.gridSouthLon = (float) grid.SouthLon;
    app.gridRotation = (float) grid.Rotation;

    app.gridPCF = grid.PCF;

    app.gridResolutionAndComponentFlags = grid.ResolutionAndComponentFlags;

    app.gridScanX = grid.ScanX;
    app.gridScanY = grid.ScanY;

    app.gridNx = grid.Nx;
    app.gridNy = grid.Ny;
  }

  @Test
  void deriveWindSpeedDirection_matchesCmcOwnHrdpsWindWdirAcrossFullRealGrid () throws IOException {
    App app = GribTestSupport.newApp();

    GRIB2CLASS ugrd = decodeSingleMessage(app, "HRDPS-wind-verify-UGRD");
    GRIB2CLASS vgrd = decodeSingleMessage(app, "HRDPS-wind-verify-VGRD");
    GRIB2CLASS wind = decodeSingleMessage(app, "HRDPS-wind-verify-WIND");
    GRIB2CLASS wdir = decodeSingleMessage(app, "HRDPS-wind-verify-WDIR");

    // Guard the comparison's own meaningfulness: all 4 messages must be
    // the same grid shape before comparing point-by-point by raw index.
    assertEquals(ugrd.Nx, vgrd.Nx); assertEquals(ugrd.Ny, vgrd.Ny);
    assertEquals(ugrd.Nx, wind.Nx); assertEquals(ugrd.Ny, wind.Ny);
    assertEquals(ugrd.Nx, wdir.Nx); assertEquals(ugrd.Ny, wdir.Ny);

    loadGridMetadata(app, ugrd);

    // Guards the rest of this test's own meaningfulness: if HRDPS's own
    // Resolution-and-component-flags bit ever stopped saying
    // grid-relative, gridRelativeToEarthRelativeWind() below would
    // silently stop being exercised at all.
    assertTrue(app.windVectorsAreGridRelative(),
      "expected HRDPS's own Resolution-and-component-flags to say grid-relative");

    int nx = ugrd.Nx;
    int ny = ugrd.Ny;
    int n = nx * ny;
    // GRIB2CLASS decodes these in double now (see GRIB2CLASS/
    // Grib2NumericCodec's own comments); kept as double[] here rather
    // than narrowed up front, with a (float) cast only at the one call
    // site below that genuinely needs float (App's own
    // gridRelativeToEarthRelativeWind()) - every other use below
    // (windValues[i]/dirValues[i] in the error comparisons) works
    // unchanged against double.
    double[] uValues = ugrd.DataValues[0];
    double[] vValues = vgrd.DataValues[0];
    double[] windValues = wind.DataValues[0];
    double[] dirValues = wdir.DataValues[0];

    double speedErrSum = 0;
    double speedErrMax = 0;
    double dirErrFastSum = 0;
    int dirFastCount = 0;
    double dirErrFastMax = 0;

    for (int i = 0; i < n; i++) {
      int ix = i % nx;
      int iy = i / nx;

      float[] earthWind = app.gridRelativeToEarthRelativeWind(ix, iy, (float) uValues[i], (float) vValues[i]);
      float u = earthWind[0];
      float v = earthWind[1];

      float speed = (float) Math.sqrt(u * u + v * v);
      // Same formula as App.java's own WIND_DIR line, using the exact
      // same atan2_ang() helper it calls.
      float direction = (app.atan2_ang(-u, -v) + 360) % 360;

      double speedErr = Math.abs(speed - windValues[i]);
      speedErrSum += speedErr;
      if (speedErr > speedErrMax) speedErrMax = speedErr;

      double dirDiff = Math.abs(direction - dirValues[i]);
      if (dirDiff > 180) dirDiff = 360 - dirDiff; // circular distance

      // Excludes near-calm points, where direction is mathematically
      // ill-defined and dominates the error otherwise - same gating
      // grib2class's own test applies, for the same reason.
      if (windValues[i] >= 1.0f) {
        dirErrFastSum += dirDiff;
        dirFastCount++;
        if (dirDiff > dirErrFastMax) dirErrFastMax = dirDiff;
      }
    }

    double speedErrMean = speedErrSum / n;
    double dirErrFastMean = dirErrFastSum / dirFastCount;

    assertTrue(speedErrMean < 0.05,
      "mean wind speed error too high: " + speedErrMean + " m/s");
    assertTrue(speedErrMax < 0.5,
      "max wind speed error too high: " + speedErrMax + " m/s");
    assertTrue(dirErrFastMean < 1.0,
      "mean wind direction error (native speed >= 1 m/s) too high: " + dirErrFastMean + " degrees");
    assertTrue(dirErrFastMax < 5.0,
      "max wind direction error (native speed >= 1 m/s) too high: " + dirErrFastMax + " degrees");
  }
}
