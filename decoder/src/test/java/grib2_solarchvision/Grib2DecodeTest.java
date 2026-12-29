package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Regression test for GRIB2CLASS.readGrib2Members()'s byte/bit-level decode
 * path - in particular the Section 7 (Data Section) offset arithmetic
 * ("Bitmap_beginPointer = nPointer + 6") that this decoder relies on to find
 * the first packed-data octet.
 *
 * Why this test exists: that "+6" was independently questioned (someone
 * suggested it should be "+5", reasoning from the fact that Section 7's own
 * header is 5 octets - 4 for length, 1 for the section number). "+5" is
 * wrong for *this* code specifically, because its `nPointer` convention
 * tracks one byte *before* each section's first octet rather than sitting on
 * it (confirmed by "nPointer = -1" at the very start of the file, one byte
 * before Section 0's own first octet at absolute index 0). "+6" is what
 * correctly lands on Section 7's real first data octet given that
 * convention. This test locks that behavior in with a real, independently-
 * built GRIB2 message rather than relying on code-reading alone.
 *
 * The fixture (simple-packing-ramp-496pts.grib2) was NOT built by hand: it
 * was generated with ecCodes (grib_set/codes_set_values against the stock
 * "regular_ll_sfc_grib2" sample, Grid Definition Template 3.0 / Lat-Lon,
 * Product Definition Template 4.0 / deterministic, Data Representation
 * Template 5.0 / simple packing, no bitmap, 16x31 = 496 points), with every
 * grid point set to the known ramp "index % 50" (0,1,2,...,49,0,1,...). The
 * decoded bytes were independently verified bit-for-bit against that same
 * known ramp with a standalone Python unpacker (manually walking the same
 * reference/binary-scale/decimal-scale formula this decoder uses) before
 * being committed here, so this fixture's *correct* decode is known
 * precisely, by a path with no dependency on this project's own code.
 *
 * This test was first run for real via run_test.sh and confirmed passing
 * against both the real Gradle/JUnit toolchain and this project's own CI
 * (ci-cd.yml's "./gradlew build" already runs every test on every push).
 */
class Grib2DecodeTest {

    private static byte[] loadFixture(String resourceName) throws IOException {
        try (InputStream in = Grib2DecodeTest.class.getResourceAsStream(resourceName)) {
            assertNotNull(in, "Test fixture not found on classpath: " + resourceName);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    @Test
    void decodesSimplePackingGridAgainstKnownRamp() throws IOException {
        byte[] fileBytes = loadFixture("simple-packing-ramp-496pts.grib2");
        assertEquals(1667, fileBytes.length, "Fixture file size changed - regenerate expected values if this is intentional");

        // readGrib2Members(n) now takes the member count as a plain
        // argument - GRIB2CLASS no longer reads it off a static App
        // field, since it isn't nested inside App anymore. This fixture
        // is a single deterministic (non-ensemble) message.
        GRIB2CLASS grid = new GRIB2CLASS();
        grid.fileBytes = fileBytes;

        grid.readGrib2Members(1);

        assertEquals(496, grid.Nx * grid.Ny, "Grid point count (Nx * Ny) should match the fixture's 16x31 Lat-Lon grid");
        assertNotNull(grid.DataValues);
        assertEquals(1, grid.DataValues.length, "One member was requested");
        assertEquals(496, grid.DataValues[0].length);

        // Full-grid check, not just the first few points: a wrong Section 7
        // offset (e.g. "+5" instead of "+6") would shift every subsequent
        // 24-bit value by one byte, which would not merely be "slightly
        // wrong" - it desyncs the whole bitstream, so checking only point 0
        // could in principle still pass by coincidence. Checking all 496
        // guards against that.
        double[] decoded = grid.DataValues[0];
        for (int i = 0; i < decoded.length; i++) {
            double expected = i % 50;
            assertEquals(expected, decoded[i], 0.001, "Mismatch at grid point " + i);
        }
    }

    @Test
    void decodedValuesCrossGroupBoundariesCleanly() throws IOException {
        // A narrower, more human-readable companion to the full-grid check
        // above: specifically the points right around where the ramp wraps
        // (index 49 -> 50, value 49 -> 0), which is exactly the kind of
        // boundary a one-byte bitstream desync would visibly scramble.
        byte[] fileBytes = loadFixture("simple-packing-ramp-496pts.grib2");

        GRIB2CLASS grid = new GRIB2CLASS();
        grid.fileBytes = fileBytes;
        grid.readGrib2Members(1);

        double[] decoded = grid.DataValues[0];
        assertEquals(48, decoded[48], 0.001);
        assertEquals(49, decoded[49], 0.001);
        assertEquals(0, decoded[50], 0.001);
        assertEquals(1, decoded[51], 0.001);
    }

    // Mercator (Grid Definition Template 3.10) end-to-end byte-parsing
    // check. Every Mercator test elsewhere in this project
    // (Grib2ProjectionTest's own, and grib2class.js's) sets
    // gridLa1/gridLo1/gridLa2/gridLo2/gridLaD/gridNx/gridNy directly on a
    // hand-built GridConfig and exercises only the projection math in
    // isolation - never the real Section 3 octet offsets this project
    // derived from the GRIB2 manual (GridDEF_Mercator_* in App.java) and
    // never actually decoded a byte. synthetic_mercator.grib2 closes that
    // gap: no real REFS-HI/REFS-PR sample exists to parse (see this
    // project's own README and grib2class.js's), so this one was
    // synthesized with eccodes (codes_grib_new_from_samples("GRIB2") +
    // codes_set(gridType="mercator", shapeOfTheEarth=6, Ni=10, Nj=8,
    // latitudeOfFirstGridPointInDegrees=18.072699,
    // longitudeOfFirstGridPointInDegrees=198.474999, LaDInDegrees=20,
    // DiInMetres=DjInMetres=2500, latitudeOfLastGridPointInDegrees/
    // longitudeOfLastGridPointInDegrees set to that grid's own eccodes-
    // computed corner, orientationOfTheGridInDegrees=0,
    // jScansPositively=1) - the exact same fixture grib2class.js's own
    // "synthetic Mercator file" test in grib2Projection.test.js uses, at
    // the same REFS-HI-like scanning mode (jScansPositively=1, i.e. this
    // project's own gridScanY=0 - the combination that caught the real
    // ScanX/ScanY sign-flip bug Grib2Projection's MERCATOR branch used to
    // have, see its own doc comment). codes_get(gid, "scanningMode") on
    // the written file reads back 64 (binary 01000000, bit 1 set - "j
    // scans positively"), confirming the byte was actually written this
    // way, not merely requested of the API.
    @Test
    void decodesMercatorGridSection3FieldsAgainstEccodes() throws IOException {
        byte[] fileBytes = loadFixture("synthetic_mercator.grib2");

        GRIB2CLASS grid = new GRIB2CLASS();
        grid.fileBytes = fileBytes;
        grid.readGrib2Members(1);

        assertEquals(10, grid.TypeOfProjection, "TypeOfProjection byte (octet 15) decoded as Mercator");
        assertEquals(10, grid.Nx, "Nx parsed from the real file");
        assertEquals(8, grid.Ny, "Ny parsed from the real file");

        // Values below are eccodes' own decode of the same written file
        // (codes_get on latitudeOfFirstGridPointInDegrees etc, not
        // re-derived from this project's own offset constants) - ground
        // truth for whether GridDEF_Mercator_LatitudeOfFirstGridPoint
        // etc. point at the right octets.
        assertEquals(18.072699f, grid.La1, 1e-4f, "La1 (octets 39-42)");
        assertEquals(198.474999f, grid.Lo1, 1e-4f, "Lo1 (octets 43-46)");
        assertEquals(20.0f, grid.LaD, 1e-4f, "LaD (octets 48-51)");
        assertEquals(18.23184f, grid.La2, 1e-4f, "La2 (octets 52-55)");
        assertEquals(198.690325f, grid.Lo2, 1e-4f, "Lo2 (octets 56-59)");
        assertEquals(0.0f, grid.Orientation, 1e-4f, "Orientation (octets 61-64)");
        assertEquals(2.5f, grid.Dx, 1e-4f, "Dx (octets 65-68)");
        assertEquals(2.5f, grid.Dy, 1e-4f, "Dy (octets 69-72)");
        assertEquals(0, grid.ScanY, "jScansPositively=1 decoded as this project's own ScanY=0 convention");

        // And that the real parsed fields feed correctly into
        // Grib2Projection's getLonLat/getIxIy end to end - not just that
        // the raw fields are right.
        // Grib2Projection stays float (it's App-facing, not part of the
        // decode path GRIB2CLASS itself calls - see GRIB2CLASS/
        // Grib2NumericCodec's own comments on why only the decode path
        // moved to double), so GRIB2CLASS's now-double fields need an
        // explicit narrowing cast here, same as App.java's own glue code.
        Grib2Projection.GridConfig config = new Grib2Projection.GridConfig(
          grid.TypeOfProjection,
          (float) grid.La1, (float) grid.Lo1, (float) grid.La2, (float) grid.Lo2,
          grid.Nx, grid.Ny,
          (float) grid.SouthLon, (float) grid.SouthLat, (float) grid.Rotation,
          (float) grid.LaD, (float) grid.LoV, (float) grid.Dx, (float) grid.Dy,
          grid.ScanX, grid.ScanY, grid.PCF,
          (float) grid.FirstLatIn, (float) grid.SecondLatIn
        );

        // Correction (this was wrong in an earlier revision of this test,
        // which compared getLonLat's output directly against the native
        // 0-360 Lo1/Lo2 values asserted above): unlike Lo1/Lo2 themselves
        // (raw Section 3 fields, kept in whatever convention the message
        // was written in), Grib2Projection's MERCATOR branch of
        // getLonLat() always ends with "lon = (lon + 360) % 360; if (lon
        // > 180) lon -= 360;" - it unconditionally folds its output into
        // -180..180, the same convention every other getLonLat check in
        // Grib2ProjectionTest.java compares against (see e.g.
        // mercator_getLonLat_matchesEccodesDecodedGeography_gridA's own
        // comment: "renormalized to this file's own -180..180
        // convention... that renormalization is exactly the '(lon + 360)
        // % 360; if (lon > 180) lon -= 360;' the MERCATOR branch itself
        // ends with"). This grid's Lo1/Lo2 (198.474999/198.690325) are
        // both > 180, so the folded, -180..180-convention expected
        // values below are 360 less than the native Lo1/Lo2 asserted
        // above, not equal to them.
        float[] tl = Grib2Projection.getLonLat(0, 0, config);
        assertEquals(198.474999f - 360, tl[0], 1e-4f, "TL(0,0) lon");
        assertEquals(18.072699f, tl[1], 1e-4f, "TL(0,0) lat");

        float[] br = Grib2Projection.getLonLat(grid.Nx - 1, grid.Ny - 1, config);
        assertEquals(198.690325f - 360, br[0], 1e-4f, "BR(Nx-1,Ny-1) lon");
        assertEquals(18.23184f, br[1], 1e-4f, "BR(Nx-1,Ny-1) lat");

        float[] back = Grib2Projection.getIxIy(br[0], br[1], config);
        assertEquals((float) (grid.Nx - 1), back[0], 1e-2f, "BR round trip ix");
        assertEquals((float) (grid.Ny - 1), back[1], 1e-2f, "BR round trip iy");
    }
}
