package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Regression guard for Grib2Projection's forward (getLonLat) and inverse
// (getIxIy) map-projection transforms, covering all 4 projection types
// this decoder supports (plain lat/lon, rotated lat/lon, polar
// stereographic, Lambert conformal). These run for literally every
// rendered pixel and every XML point-sample lookup, but had zero direct
// test coverage before this extraction - only ever exercised indirectly,
// and only for whichever one projection type happened to be loaded in a
// given manual run or CI smoke-test domain.
//
// Strategy: projection 0 (plain lat/lon) is simple enough to verify with
// independently-computed exact values (straight linear interpolation).
// The other 3 are nontrivial spherical/conic math with no independent
// reference implementation handy in this sandbox, so they're tested for
// *round-trip consistency* instead - getIxIy(getLonLat(ix, iy)) should
// recover (ix, iy) - the same strategy already used successfully for
// Grib2Geodesy's destinationPoint/bearingBetween pair. This doesn't prove
// the forward formula is geographically correct in isolation, but it does
// catch a real class of bug: a sign error, a dropped rotation step, or a
// mismatched convention between the forward and inverse directions. For
// projection 30 (Lambert conformal) it caught something more subtle: not
// a bug in the transform itself, but that it has a real precondition -
// La1/Lo1/LoV must be GRIB2's own native 0-360 convention, not -180..180
// - that an earlier version of this test violated, producing a false
// "latent bug" finding later corrected (see
// lambert_roundTrip_requiresGrib2NativeZeroTo360Convention's own comment,
// and lambert_roundTrip_realHrrrGridParameters below it for the same
// property confirmed against real decoded GRIB2 values).
class Grib2ProjectionTest {

  private static final float EPS = 1e-3f;

  // A 1-degree global grid: La1=-90 (south), Lo1=-180, La2=90 (north),
  // Lo2=180, Nx=360, Ny=180 - chosen so every value below is exact,
  // hand-checkable linear interpolation.
  private static Grib2Projection.GridConfig plainLatLonGrid () {
    return new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      -90, -180, 90, 180, 360, 180,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
  }

  @Test
  void proj0_getLonLat_topRightCorner_isNorthPoleMeridian () {
    float[] ll = Grib2Projection.getLonLat(360, 180, plainLatLonGrid());
    assertEquals(180.0f, ll[0], EPS);
    assertEquals(90.0f, ll[1], EPS);
  }

  @Test
  void proj0_getLonLat_center_isPrimeMeridianEquator () {
    float[] ll = Grib2Projection.getLonLat(180, 90, plainLatLonGrid());
    assertEquals(0.0f, ll[0], EPS);
    assertEquals(0.0f, ll[1], EPS);
  }

  @Test
  void proj0_getLonLat_bottomLeftCorner_isSouthPoleAntimeridian () {
    float[] ll = Grib2Projection.getLonLat(0, 0, plainLatLonGrid());
    assertEquals(-180.0f, ll[0], EPS);
    assertEquals(-90.0f, ll[1], EPS);
  }

  @Test
  void proj0_getIxIy_isInverseOf_getLonLat () {
    float[] ix_iy = Grib2Projection.getIxIy(0, 0, plainLatLonGrid());
    assertEquals(180.0f, ix_iy[0], EPS);
    assertEquals(90.0f, ix_iy[1], EPS);
  }

  @Test
  void proj0_roundTrip_arbitraryPoint () {
    Grib2Projection.GridConfig g = plainLatLonGrid();
    float[] ll = Grib2Projection.getLonLat(123.4f, 56.7f, g);
    float[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
    assertEquals(123.4f, back[0], EPS);
    assertEquals(56.7f, back[1], EPS);
  }

  @Test
  void proj1_roundTrip_rotatedLatLon () {
    // Arbitrary but plausible rotated-pole parameters (similar in shape to
    // a regional rotated-pole NWP grid, not drawn from a specific real
    // domain).
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -10, -5, 10, 5, 100, 100,
      -170, -37, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
    float[] ll = Grib2Projection.getLonLat(40.2f, 60.3f, g);
    float[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
    assertEquals(40.2f, back[0], EPS);
    assertEquals(60.3f, back[1], EPS);
  }

  @Test
  void proj20_roundTrip_polarStereographic () {
    // Arbitrary but plausible polar-stereographic parameters (similar in
    // shape to a regional high-latitude NWP grid, not drawn from a
    // specific real domain).
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.POLAR_STEREOGRAPHIC,
      18.14f, -129.3f, 0, 0, 685, 485,
      0, 0, 0, 60.0f, -109.0f, 2.5f, 2.5f, 1, 1, 0, 0, 0
    );
    float[] ll = Grib2Projection.getLonLat(300.5f, 200.25f, g);
    float[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
    assertEquals(300.5f, back[0], EPS);
    assertEquals(200.25f, back[1], EPS);
  }

  @Test
  // An earlier pass through this file disabled this test, believing it
  // documented a latent bug in getIxIy's Lambert-conformal branch (see
  // this test's old name in git history: lambert_roundTrip_
  // DOCUMENTS_A_LATENT_BUG). That was wrong: the failure was a
  // convention bug in this test's own synthetic parameters, not in
  // production code. Lo1 was hand-picked as -122.7f (-180..180
  // convention) while LoV stayed in the same convention (-95.0f) -
  // every real call site (App.java's currentGridConfig(), fed straight
  // from the GRIB2 decoder's own raw La1/Lo1/LoV fields) supplies all
  // three in GRIB2's native 0-360 convention instead, which this
  // formula actually requires: swapping only Lo1 to its 0-360
  // equivalent (237.3f) below, with nothing else changed, turns a
  // ~2300-grid-cell-off failure into a sub-0.001-cell pass. Confirmed
  // separately against real HRRR grid parameters (La1=21.138124,
  // Lo1=237.28047, LoV=262.5, from a live GRIB2 Section 3, 2026-12-07)
  // round-tripping correctly across the whole domain. See
  // Grib2Projection.java's own comment on the "lon = (lon + 180) % 360
  // + 180;" line for the full writeup.
  void lambert_roundTrip_requiresGrib2NativeZeroTo360Convention () {
    // RDPS/NAM-like Lambert conformal parameters (approximate - not an
    // exact real domain, just plausible CONUS-scale values), with
    // Lo1/LoV both in GRIB2's native 0-360 convention - the only
    // difference from the old (wrongly) disabled version is Lo1:
    // -122.7f -> 237.3f.
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      21.0f, 237.3f, 0, 0, 1799, 1059,
      0, 0, 0, 25.0f, 265.0f, 12.19058f, 12.19058f, 1, 1, 0, 25.0f, 25.0f
    );
    float[] ll = Grib2Projection.getLonLat(0, 0, g);
    float[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
    assertEquals(0.0f, back[0], EPS);
    assertEquals(0.0f, back[1], EPS);

    // Also a point well away from the origin, not just the one corner
    // the old test happened to check.
    float[] ll2 = Grib2Projection.getLonLat(1500, 900, g);
    float[] back2 = Grib2Projection.getIxIy(ll2[0], ll2[1], g);
    assertEquals(1500.0f, back2[0], EPS);
    assertEquals(900.0f, back2[1], EPS);
  }

  @Test
  // Real HRRR grid parameters, straight from a live GRIB2 Section 3
  // debug dump (2026-12-07 00Z run) - not approximate/plausible values
  // like the test above, the actual numbers production code sees.
  // gridScanY=0 here (not 1) because GRIB2CLASS's own ScanY field is
  // inverted from the raw scanning-mode bit: it defaults to 1 and
  // flips to 0 specifically when the real direction is "+j" - see
  // App.java's own GRIB2CLASS.readGrib2Members, the "Mode_BitNumbers"
  // block, for where that inversion happens.
  void lambert_roundTrip_realHrrrGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      21.138124f, 237.28047f, 0, 0, 1799, 1059,
      0, 0, 0, 38.5f, 262.5f, 3.0f, 3.0f, 1, 0, 0, 38.5f, 38.5f
    );

    int[][] testPoints = { {0, 0}, {1798, 0}, {0, 1058}, {1798, 1058}, {899, 529} };
    for (int[] p : testPoints) {
      float[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      float[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
      assertEquals((float) p[0], back[0], EPS);
      assertEquals((float) p[1], back[1], EPS);
    }

    // The grid's north edge should be in HRRR's real northern-extent
    // ballpark (high 40s at the corners, low 50s at the center column,
    // since Lambert conformal's north edge "frowns" upward toward the
    // grid's own central meridian), not near the equator - this is what
    // actually caught gridScanY's inverted-field semantics while
    // building this test.
    float[] northEdge = Grib2Projection.getLonLat(899, 1058, g);
    assertTrue(northEdge[1] > 45.0f && northEdge[1] < 55.0f,
      "expected HRRR's north edge latitude in [45,55], got " + northEdge[1]);
  }
}
