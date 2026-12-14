package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import ucar.ma2.Array;
import ucar.nc2.dt.GridCoordSystem;
import ucar.nc2.dt.GridDatatype;
import ucar.nc2.dt.grid.GridDataset;
import ucar.unidata.geoloc.LatLonPoint;

// A fifth source in this project's cross-decoder-agreement testing
// system (alongside eccodes/GDAL/wgrib2 in
// .github/scripts/cross_decoder_agreement.py, and grib2class in this
// package's own Grib2CrossDecoderAgreementTest.java): Unidata's
// netCDF-Java (https://github.com/Unidata/netcdf-java), a fourth
// genuinely INDEPENDENT codebase - separate from eccodes' C, GDAL's
// C++, and wgrib2's C, and (unlike grib2class) not a sibling port of
// this project's own code either. See
// test/grib2_cross_decoder_agreement.md for why grib2class alone was
// never treated as independent ground truth.
//
// Lives in its own "netcdfTest" Gradle source set (see app/build.gradle)
// rather than the default "test" one, and deliberately does NOT use
// this project's own App/Grib2Projection classes: Unidata's own
// edu.ucar:grib module (this test's own dependency) and the project's
// existing libs/grib-4.3.jar (needed by App's own JPEG 2000 decode
// path) both ship a ucar.nc2.grib.grib2.* package, and Gradle can't
// let two jars each supply a different version of the same class name
// on one classpath - whichever the classloader resolves first "wins"
// for every reference, and the two don't agree on method signatures. A
// first draft of this file sharing the main "test" classpath hit this
// directly, as a real CI failure:
//   NoSuchMethodError: 'boolean ucar.nc2.grib.grib2.Grib2RecordScanner
//   .isValidFile(ucar.unidata.io.RandomAccessFile)'
// Keeping this test's classpath free of libs/grib-4.3.jar - and so,
// transitively, free of App (whose own JPEG 2000 decode needs that jar)
// - avoids the collision entirely. The trade-off: ix0/iy0 below are
// copied as plain literals from Grib2CrossDecoderAgreementTest's own
// already-passing assertions (same 4 ring1 corners, same two real
// fixtures, same Toronto Pearson station) rather than recomputed here
// via Grib2Projection.getIxIy(), and this test checks only the 4 ring1
// corners - not the ring0 bilinear blend, which would need that same
// recomputation's fracX/fracY. ring1 is the unambiguous, exactly
// matchable check (no interpolation involved); it's also the one
// eccodes/GDAL/wgrib2's own cross_decoder_agreement.py checks most
// directly, so it's the meaningful piece of agreement to re-derive via
// a fourth, truly independent toolchain.
//
// UNVERIFIED AGAINST A REAL BUILD: edu.ucar:cdm-core/grib could not be
// resolved in the sandbox that wrote this file (both Maven Central and
// the Unidata repository were unreachable there), so the Grid Feature
// Type API calls below (GridDataset.open, getGrids(),
// getCoordinateSystem(), getLatLon(x,y), readDataSlice(t,z,y,x)) are
// taken from Unidata's own current documentation and mailing-list
// examples, not confirmed by actually compiling or running them. Treat
// this file as unverified until the first real `./gradlew netcdfTest`
// run - the same position test/grib2_cross_decoder_agreement.md already
// documents taking for wgrib2, which also could not be installed in
// that investigation's own sandbox and was "confirmed only by CI's
// first real run."
class Grib2NetcdfJavaCrossCheckTest {

  private static Path realSamplePath (String domainName) throws IOException {
    String relativeName = "grib2_samples/" + domainName + ".grib2";
    String[] candidates = {
      "test/" + relativeName,
      "../test/" + relativeName,
      "../../test/" + relativeName,
    };
    for (String candidate : candidates) {
      Path path = Paths.get(candidate);
      if (Files.isRegularFile(path)) {
        return path;
      }
    }
    throw new IOException(
      "Could not find test/grib2_samples/" + domainName + ".grib2 from cwd=" +
      Paths.get("").toAbsolutePath() + " (tried: " + String.join(", ", candidates) + "). " +
      "Run test/download_grib2_samples.sh to (re)fetch the real sample files."
    );
  }

  // readDataSlice's own index order is (t, z, y, x) - see
  // GridDatatype's own javadoc - and a negative index there means "all
  // of this dimension," so x/y must both be >= 0 to pin a single point.
  private static float celsiusAt (GridDatatype grid, int x, int y) throws IOException {
    Array data = grid.readDataSlice(0, 0, y, x);
    return (float) (data.getDouble(0) - 273.15);
  }

  private void checkRing1Corners (
    String domainName, int ix0, int iy0,
    float[] expectedLon, float[] expectedLat, float[] expectedCelsius, float tolerance
  ) throws IOException {
    GridDataset gds = GridDataset.open(realSamplePath(domainName).toString());
    try {
      assertFalse(gds.getGrids().isEmpty(), "netCDF-Java found no grids in " + domainName + ".grib2");
      GridDatatype gridVar = gds.getGrids().get(0);
      GridCoordSystem gcs = gridVar.getCoordinateSystem();

      int[] cornerIx = { ix0, ix0 + 1, ix0, ix0 + 1 };
      int[] cornerIy = { iy0, iy0, iy0 + 1, iy0 + 1 };

      for (int i = 0; i < 4; i++) {
        LatLonPoint ll = gcs.getLatLon(cornerIx[i], cornerIy[i]);
        float lon = (float) (ll.getLongitude() > 180 ? ll.getLongitude() - 360 : ll.getLongitude());
        assertEquals(expectedLon[i], lon, 1e-3f, domainName + " ring1 corner " + i + " lon (netCDF-Java)");
        assertEquals(expectedLat[i], (float) ll.getLatitude(), 1e-3f, domainName + " ring1 corner " + i + " lat (netCDF-Java)");

        float decodedCelsius = celsiusAt(gridVar, cornerIx[i], cornerIy[i]);
        assertEquals(expectedCelsius[i], decodedCelsius, tolerance, domainName + " ring1 corner " + i + " value (C) (netCDF-Java)");
      }
    } finally {
      gds.close();
    }
  }

  // ---- HRDPS (rotated lat/lon, Template 5.40 JPEG 2000) ----

  @Test
  void hrdps_ring1Corners_agreeWithNetcdfJava () throws IOException {
    // ix0/iy0 and the 4 expected corners are the same ones
    // Grib2CrossDecoderAgreementTest.hrdps_...() already asserts
    // against this project's own decode, and
    // test/grib2_cross_decoder_agreement.md documents cross-checked
    // against eccodes/GDAL/wgrib2/grib2class.
    checkRing1Corners(
      "HRDPS", 1752, 364,
      new float[] { -79.658448f, -79.630984f, -79.643976f, -79.616504f },
      new float[] { 43.680276f, 43.669836f, 43.700192f, 43.689748f },
      new float[] { 2.329f, 2.863f, 3.507f, 4.182f },
      0.01f
    );
  }

  // ---- HRRR (Lambert conformal, Template 5.3 complex packing) ----

  @Test
  void hrrr_ring1Corners_agreeWithNetcdfJava () throws IOException {
    checkRing1Corners(
      "HRRR", 1377, 767,
      new float[] { -79.644145f, -79.607710f, -79.636983f, -79.600534f },
      new float[] { 43.656672f, 43.651487f, 43.683034f, 43.677848f },
      new float[] { 2.727f, 3.540f, 2.790f, 3.227f },
      // 0.02 C, not the 0.01 C used for HRDPS above:
      // cross_decoder_agreement.py's own HRRR table already documents a
      // 0.001-0.0005 C spread between eccodes, GDAL and grib2class on
      // this exact domain (ordinary float32 vs. float64 rounding noise
      // between toolchains), so a fourth independent toolchain is given
      // the same breathing room rather than a tolerance tuned to only
      // the three already measured.
      0.02f
    );
  }
}
