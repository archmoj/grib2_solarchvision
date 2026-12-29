package grib2_solarchvision;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ucar.ma2.Array;
import ucar.nc2.dt.GridDatatype;
import ucar.nc2.dt.grid.GridDataset;

// Cross-decoder EXTRACTION for wind speed/direction DERIVED from raw
// UGRD/VGRD, at a few real HRDPS stations - a sibling of
// Grib2CrossDecoderAgreementTest.java, kept deliberately SEPARATE rather
// than folded into it or into compare_cross_decoder_extractions.py's own
// schema, because the question being asked here is different in kind:
//
//   Grib2CrossDecoderAgreementTest.java/cross_decoder_agreement.py ask
//   "do independent decoders read the same single stored scalar at the
//   same grid index, and does the same bilinear() blend of 4 independently
//   -read corners land on the same ring0 estimate?" - one field in, one
//   number out, checked against a single ring1/ring0 literal per domain.
//
//   This class asks "do independent decoders read the same TWO stored
//   scalars (UGRD, VGRD) at the same grid index, and does feeding them
//   through the SAME shared rotation/derivation formula produce a speed
//   and direction that matches a THIRD, independently-published field -
//   CMC's own native WIND/WDIR - at that point?" Two inputs, a different
//   ground-truth field, and (for grid-relative grids like HRDPS) a
//   rotation step with no equivalent in the scalar-field check at all.
//   Forcing that into the existing corner0-3/ring0/lon-lat-value schema
//   would mean overloading "point" to mean two different things and
//   inventing fake lon/lat rows nothing actually produces - this project's
//   own "one function, one public home" preference (see windDerive.js's
//   and App.java's gridRelativeToEarthRelativeWind() doc comments) argues
//   for a clearly separate, clearly named sibling instead.
//
// Every source below gets its raw (u, v) from its OWN separate decode,
// but every source's (u, v) is then rotated/derived through the exact
// same formula - this project's own App.gridRelativeToEarthRelativeWind()
// + App.atan2_ang() for "project" and "netcdfjava" here (both in-process,
// so no need to shell out); cross_decoder_wind_agreement.py does the same
// for eccodes/GDAL/wgrib2/grib2class, via grib2class's own windDerive.js
// (this project's own JS sibling's public API) instead of a second,
// independently-written Python rotation formula - see that script's own
// doc comment. This is deliberate: it isolates "did this tool decode the
// same raw bytes" from "does this tool apply the same meteorological
// convention", which is exactly what an ad hoc investigation of this
// question (requested in chat, 2026-12-26/27) found actually varies in
// practice - GDAL in particular returns grid-relative components with no
// rotation step of its own, so comparing ITS raw (u, v) directly against
// a naive sqrt/atan2 would conflate "GDAL decoded wrong" with "nobody
// rotated GDAL's output", two very different problems.
//
// HRDPS only, not every domain this suite's scalar-field check covers:
// it is the one domain here with real UGRD/VGRD AND native WIND/WDIR
// fixtures already committed (test/grib2_samples/HRDPS-wind-verify-
// {UGRD,VGRD,WIND,WDIR}.grib2 - the same files
// WindVectorRotationRealDataTest's full-grid regression check uses), and
// the one domain this project's own wind-derivation code
// (App.java's DOWNLOAD_DATA_GRID post-processing / windDerive.js) has
// already been validated against point by point across the whole grid.
// This class is a second, independent-tool-backed check at a handful of
// real stations, not a replacement for that full-grid one.
//
// Four stations spanning HRDPS's Canada-wide domain (not just the one
// Toronto Pearson point the scalar-field check uses) - Montreal, Vancouver
// and Calgary add geographic spread (different local grid rotation
// angles, different wind regimes) the single-station scalar check doesn't
// exercise. ix0/iy0 for each were resolved once via grib2class's own
// getIxIy(lon, lat) against this exact HRDPS run (2026-12-26 12Z, F006)
// and kept here as a plain literal - an EXTRACTION-time input (which grid
// cell to query), not a cross-tool expectation, same reasoning
// cross_decoder_agreement.py's own DOMAINS dict gives for its own ix0/iy0.
// All 4 of this domain's wind-verify fixtures share identical grid
// geometry (Nx=2540, Ny=1290, same La1/Lo1/resolutionAndComponentFlags),
// confirmed directly via eccodes before picking these, so one set of
// indices applies to UGRD, VGRD, WIND and WDIR alike.
//
// Ground truth (native WIND/WDIR at each station's exact grid cell) lives
// in test/grib2_wind_derivation_expected.json as a literal, the same way
// test/grib2_cross_decoder_expected.json's own ring1 corners/ring0_value
// do - not written here as another "source" row, since it isn't a thing
// being cross-checked, it's the number everything else is checked
// against. See that JSON's own header for exactly how each literal was
// read (eccodes, point query, no interpolation - matching the raw,
// non-bilinear point this class and cross_decoder_wind_agreement.py both
// query at).
class Grib2WindDerivationCrossCheckTest {

  private static final String[] STATION_NAMES = { "TorontoPearson", "MontrealTrudeau", "VancouverYVR", "CalgaryYYC" };
  private static final int[] STATION_IX0 = { 1752, 1874, 411, 677 };
  private static final int[] STATION_IY0 = { 364, 526, 351, 422 };

  private static final List<String[]> EXTRACTED_ROWS = Collections.synchronizedList(new ArrayList<>());

  private static void recordRow (String source, String station, String metric, float value) {
    EXTRACTED_ROWS.add(new String[] { "HRDPS_WIND", source, station, metric, Float.toString(value) });
  }

  private static Path realSamplePath (String fixtureName) throws IOException {
    String relativeName = "grib2_samples/" + fixtureName + ".grib2";
    String[] candidates = { "test/" + relativeName, "../test/" + relativeName, "../../test/" + relativeName };
    for (String candidate : candidates) {
      Path path = Paths.get(candidate);
      if (Files.isRegularFile(path)) {
        return path;
      }
    }
    throw new IOException(
      "Could not find test/grib2_samples/" + fixtureName + ".grib2 from cwd=" +
      Paths.get("").toAbsolutePath() + " (tried: " + String.join(", ", candidates) + ")."
    );
  }

  private static Path extractionOutputDir () throws IOException {
    String[] candidates = { "test", "../test", "../../test" };
    for (String candidate : candidates) {
      if (Files.isDirectory(Paths.get(candidate, "grib2_samples"))) {
        return Paths.get(candidate, "cross_decoder_extractions");
      }
    }
    throw new IOException(
      "Could not locate test/grib2_samples/ from cwd=" + Paths.get("").toAbsolutePath() +
      " to place the extraction CSV next to it."
    );
  }

  @AfterAll
  static void writeExtractionCsv () throws IOException {
    Path dir = extractionOutputDir();
    Files.createDirectories(dir);
    Path outFile = dir.resolve("java_wind_extraction.csv");
    try (PrintWriter pw = new PrintWriter(new FileWriter(outFile.toFile()))) {
      pw.println("domain,source,point,metric,value");
      for (String[] row : EXTRACTED_ROWS) {
        pw.println(String.join(",", row));
      }
    }
    System.out.println("Wrote " + EXTRACTED_ROWS.size() + " extracted wind rows to " + outFile);
  }

  private static GRIB2CLASS decode (String fixtureName) throws IOException {
    App app = GribTestSupport.newApp();
    GRIB2CLASS grid = new GRIB2CLASS();
    grid.fileBytes = Files.readAllBytes(realSamplePath(fixtureName));
    grid.readGrib2Members(1);
    return grid;
  }

  private static void loadGridMetadata (App app, GRIB2CLASS grid) {
    // GRIB2CLASS decodes these in double now (see GRIB2CLASS/
    // Grib2NumericCodec's own comments), but App's own grid* fields stay
    // float - same explicit narrowing App.java's own glue code does.
    app.gridTypeOfProjection = grid.TypeOfProjection;
    app.gridLa1 = (float) grid.La1; app.gridLo1 = (float) grid.Lo1; app.gridLa2 = (float) grid.La2; app.gridLo2 = (float) grid.Lo2;
    app.gridLaD = (float) grid.LaD; app.gridLoV = (float) grid.LoV; app.gridDx = (float) grid.Dx; app.gridDy = (float) grid.Dy;
    app.gridFirstLatIn = (float) grid.FirstLatIn; app.gridSecondLatIn = (float) grid.SecondLatIn;
    app.gridSouthLat = (float) grid.SouthLat; app.gridSouthLon = (float) grid.SouthLon; app.gridRotation = (float) grid.Rotation;
    app.gridPCF = grid.PCF; app.gridResolutionAndComponentFlags = grid.ResolutionAndComponentFlags;
    app.gridScanX = grid.ScanX; app.gridScanY = grid.ScanY; app.gridNx = grid.Nx; app.gridNy = grid.Ny;
  }

  // readDataSlice's own index order is (t, z, y, x) - see GridDatatype's
  // own javadoc.
  private static float rawValueAt (GridDatatype grid, int x, int y) throws IOException {
    Array data = grid.readDataSlice(0, 0, y, x);
    return (float) data.getDouble(0);
  }

  @Test
  void hrdps_derivesWindSpeedDirectionForProjectAndNetcdfJava () throws IOException {
    App app = GribTestSupport.newApp();
    GRIB2CLASS ugrd = decode("HRDPS-wind-verify-UGRD");
    GRIB2CLASS vgrd = decode("HRDPS-wind-verify-VGRD");
    assertEquals(2540, ugrd.Nx);
    assertEquals(1290, ugrd.Ny);
    loadGridMetadata(app, ugrd);

    // Both wind-verify fixtures must actually be grid-relative for this
    // check to exercise gridRelativeToEarthRelativeWind() at all - if a
    // future fixture refresh ever changed this, every rotation below
    // would silently become a no-op rather than failing loudly, so this
    // is asserted directly rather than assumed.
    assertTrue(app.windVectorsAreGridRelative(), "expected HRDPS to report grid-relative wind components");

    for (int i = 0; i < STATION_NAMES.length; i++) {
      int ix0 = STATION_IX0[i];
      int iy0 = STATION_IY0[i];
      int q = iy0 * ugrd.Nx + ix0;
      float u = (float) ugrd.DataValues[0][q];
      float v = (float) vgrd.DataValues[0][q];

      float[] earth = app.gridRelativeToEarthRelativeWind(ix0, iy0, u, v);
      float speed = (float) Math.sqrt(earth[0] * earth[0] + earth[1] * earth[1]);
      float direction = (app.atan2_ang(-earth[0], -earth[1]) + 360) % 360;

      recordRow("project", STATION_NAMES[i], "u", u);
      recordRow("project", STATION_NAMES[i], "v", v);
      recordRow("project", STATION_NAMES[i], "speed", speed);
      recordRow("project", STATION_NAMES[i], "direction", direction);
    }

    netcdfJavaExtract(app);
  }

  // Same shared plumbing reasoning as Grib2CrossDecoderAgreementTest
  // .java's own netcdfJavaExtract(): netCDF-Java decodes UGRD/VGRD
  // through its own, separate GridDatatype.readDataSlice() API - the
  // thing being cross-checked - but the rotation/derivation afterward
  // deliberately reuses this project's own already-validated
  // App.gridRelativeToEarthRelativeWind()/atan2_ang(), the same formula
  // the "project" rows above use, so what differs between the two rows
  // is purely "which decoder produced (u, v)", not "whose rotation
  // convention is right".
  private static void netcdfJavaExtract (App app) throws IOException {
    GridDataset ugrdDs = GridDataset.open(realSamplePath("HRDPS-wind-verify-UGRD").toString());
    GridDataset vgrdDs = GridDataset.open(realSamplePath("HRDPS-wind-verify-VGRD").toString());
    try {
      assertFalse(ugrdDs.getGrids().isEmpty(), "netCDF-Java found no grids in HRDPS-wind-verify-UGRD.grib2");
      assertFalse(vgrdDs.getGrids().isEmpty(), "netCDF-Java found no grids in HRDPS-wind-verify-VGRD.grib2");
      GridDatatype uVar = ugrdDs.getGrids().get(0);
      GridDatatype vVar = vgrdDs.getGrids().get(0);

      for (int i = 0; i < STATION_NAMES.length; i++) {
        int ix0 = STATION_IX0[i];
        int iy0 = STATION_IY0[i];
        float u = rawValueAt(uVar, ix0, iy0);
        float v = rawValueAt(vVar, ix0, iy0);

        float[] earth = app.gridRelativeToEarthRelativeWind(ix0, iy0, u, v);
        float speed = (float) Math.sqrt(earth[0] * earth[0] + earth[1] * earth[1]);
        float direction = (app.atan2_ang(-earth[0], -earth[1]) + 360) % 360;

        recordRow("netcdfjava", STATION_NAMES[i], "u", u);
        recordRow("netcdfjava", STATION_NAMES[i], "v", v);
        recordRow("netcdfjava", STATION_NAMES[i], "speed", speed);
        recordRow("netcdfjava", STATION_NAMES[i], "direction", direction);
      }
    } finally {
      ugrdDs.close();
      vgrdDs.close();
    }
  }
}
