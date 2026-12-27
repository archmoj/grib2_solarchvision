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
 * Tolerances mirror grib2class's own windDerive.test.js exactly, since
 * it's the same algorithm against the same files: a full-grid (not
 * sampled) comparison there measured speed error mean 0.009 m/s /
 * max 0.045 m/s, and direction error (circular distance, gated to native
 * speed >= 1 m/s to exclude near-calm points where direction is
 * mathematically ill-defined) mean 0.24 degrees / max 2.19 degrees -
 * residual error consistent with GRIB2 packing/quantization noise, not a
 * rotation/convention bug. The asserted bounds below are set several
 * times looser than those measured values, same reasoning as the JS
 * test's own tolerances: tight enough to catch a real regression, loose
 * enough not to flake on quantization noise alone.
 *
 * NOT RUN IN THIS SANDBOX: like every other test in this file that
 * constructs a real App/GRIB2CLASS, this needs the real Gradle build
 * (Processing core, Guava, etc. - see test/fallback-junit/README.md),
 * which needs network access this sandbox's egress allowlist blocks
 * (confirmed by trying: `./gradlew :app:compileTestJava --offline` fails
 * downloading the Gradle wrapper distribution itself, before even
 * reaching the project's own dependencies). Every field name, method
 * signature and formula below was checked directly against App.java's
 * own source (not assumed), including by reusing the exact field list
 * DOWNLOAD_DATA_GRID's own GRIB2CLASS-to-App-fields copy uses (see
 * loadGridMetadata() below) and the exact two-line formula
 * DOWNLOAD_DATA_GRID's own wind post-processing loop uses - but this has
 * not been compiled or executed, unlike grib2class's own JS counterpart,
 * which was run and confirmed passing. Run `./gradlew :app:test` (where
 * network access allows it) to confirm.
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

  private static App.GRIB2CLASS decodeSingleMessage (App app, String fixtureName) throws IOException {
    App.GRIB2CLASS grid = app.new GRIB2CLASS();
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
  private static void loadGridMetadata (App app, App.GRIB2CLASS grid) {
    app.gridTypeOfProjection = grid.TypeOfProjection;

    app.gridLa1 = grid.La1;
    app.gridLo1 = grid.Lo1;
    app.gridLa2 = grid.La2;
    app.gridLo2 = grid.Lo2;

    app.gridLaD = grid.LaD;
    app.gridLoV = grid.LoV;
    app.gridDx = grid.Dx;
    app.gridDy = grid.Dy;

    app.gridFirstLatIn = grid.FirstLatIn;
    app.gridSecondLatIn = grid.SecondLatIn;
    app.gridSouthLat = grid.SouthLat;
    app.gridSouthLon = grid.SouthLon;
    app.gridRotation = grid.Rotation;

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

    App.GRIB2CLASS ugrd = decodeSingleMessage(app, "HRDPS-wind-verify-UGRD");
    App.GRIB2CLASS vgrd = decodeSingleMessage(app, "HRDPS-wind-verify-VGRD");
    App.GRIB2CLASS wind = decodeSingleMessage(app, "HRDPS-wind-verify-WIND");
    App.GRIB2CLASS wdir = decodeSingleMessage(app, "HRDPS-wind-verify-WDIR");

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
    float[] uValues = ugrd.DataValues[0];
    float[] vValues = vgrd.DataValues[0];
    float[] windValues = wind.DataValues[0];
    float[] dirValues = wdir.DataValues[0];

    double speedErrSum = 0;
    double speedErrMax = 0;
    double dirErrFastSum = 0;
    int dirFastCount = 0;
    double dirErrFastMax = 0;

    for (int i = 0; i < n; i++) {
      int ix = i % nx;
      int iy = i / nx;

      float[] earthWind = app.gridRelativeToEarthRelativeWind(ix, iy, uValues[i], vValues[i]);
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
    assertTrue(dirErrFastMax < 10.0,
      "max wind direction error (native speed >= 1 m/s) too high: " + dirErrFastMax + " degrees");
  }
}
