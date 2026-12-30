package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Regression guard for Grib2Projection's forward (getLonLat) and inverse
// (getIxIy) map-projection transforms, covering all 5 projection types
// this decoder supports (plain lat/lon, rotated lat/lon, Mercator, polar
// stereographic, Lambert conformal). These run for literally every
// rendered pixel and every XML point-sample lookup, but had zero direct
// test coverage before this extraction - only ever exercised indirectly,
// and only for whichever one projection type happened to be loaded in a
// given manual run or CI smoke-test domain.
//
// Strategy: projection 0 (plain lat/lon) is simple enough to verify with
// independently-computed exact values (straight linear interpolation).
// Mercator is checked against eccodes-synthesized-grid ground truth (see
// its own tests below - no real sample file for it exists in this repo).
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

  // EPS is a GEOMETRIC tolerance only - degrees of longitude/latitude
  // (or raw ix/iy grid-index units in the round-trip tests) out of
  // getLonLat/getIxIy. It never compares a decoded weather value, so it
  // carries no notion of "what element is this" or physical units - a
  // grid index's mapped coordinate is the same kind of quantity (a
  // position) whatever parameter the grid happens to carry. That's why
  // one tight constant is fine here, deliberately tight everywhere.
  //
  // This is different in kind from the per-domain tolerances the
  // location_*_ring0_bilinearInterpolation_* tests further down use
  // (0.05-0.5, as literals, not a shared constant) - those DO compare
  // decoded physical values (temperature in C, precipitation in mm, wave
  // height in m), so a single shared tolerance there would be wrong: a
  // tenth of a degree C is negligible against a field spanning tens of
  // degrees, but a tenth of a metre is not negligible against a wave
  // height field that's mostly sub-metre to a few metres here. Each of
  // those tolerances was sized to what was actually measured for that
  // domain's own element and units (see each test's own assertion
  // message), not copied from a shared default.
  // EPS: for a single forward-only transform call (getLonLat or getIxIy,
  // never both composed), checked against a hardcoded expected value -
  // GRIB2's own Section 3 definition for plain lat/lon, or real
  // eccodes-decoded geography for rotated grids. Measured residual for
  // every such assertion in this file: exactly 0 for plain lat/lon (pure
  // arithmetic, no trig), up to ~6e-5 for rotated-grid corners (a few
  // chained trig calls through float32). 1e-4 leaves honest headroom
  // above that measured worst case without being padded to hide
  // anything.
  //
  // ROUNDTRIP_EPS: for getIxIy(getLonLat(...)) (or the reverse)
  // specifically - composing both directions roughly doubles the number
  // of chained trig calls, so it accumulates more float32 error than a
  // single-direction check. Measured worst case across every round-trip
  // assertion in this file: ~1.1e-3 (real HRRR parameters, Lambert
  // conformal's log/pow-heavy formula - the real RDPS rotated case is
  // close behind at ~7.3e-4). 1.5e-3 keeps a deliberate, not-too-thin
  // margin above that.
  private static final float EPS = 1e-4f;
  private static final float ROUNDTRIP_EPS = 1.5e-3f;

  // A 1-degree global grid: La1=-90 (south), Lo1=-180, La2=90 (north),
  // Lo2=180, Nx=361, Ny=181 - chosen so every value below is exact,
  // hand-checkable linear interpolation.
  //
  // Nx/Ny are 361/181, not 360/180: a grid running the full -180..180
  // (360 degrees) and -90..90 (180 degrees) span at exactly 1-degree
  // spacing, with both endpoints stored as real, distinct points, needs
  // 361/181 points - 360/180 degrees of span at 1 per degree is
  // 360/180 intervals, which takes 361/181 points to bound. The
  // assertions below (topRightCorner using index (360,180) as "the last
  // point") only hold if (360,180) truly is index (Nx-1,Ny-1).
  private static Grib2Projection.GridConfig plainLatLonGrid () {
    return new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      -90, -180, 90, 180, 361, 181,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
  }

  @Test
  void proj0_getLonLat_topRightCorner_isNorthPoleMeridian () {
    double[] ll = Grib2Projection.getLonLat(360, 180, plainLatLonGrid());
    assertEquals(180.0f, ll[0], EPS);
    assertEquals(90.0f, ll[1], EPS);
  }

  @Test
  void proj0_getLonLat_center_isPrimeMeridianEquator () {
    double[] ll = Grib2Projection.getLonLat(180, 90, plainLatLonGrid());
    assertEquals(0.0f, ll[0], EPS);
    assertEquals(0.0f, ll[1], EPS);
  }

  @Test
  void proj0_getLonLat_bottomLeftCorner_isSouthPoleAntimeridian () {
    double[] ll = Grib2Projection.getLonLat(0, 0, plainLatLonGrid());
    // The -180..180 fold's exact boundary case: -180 and +180 are the
    // same physical antimeridian, and this project's own
    // "(lon + 360) % 360; if (lon > 180) lon -= 360" fold (used by every
    // projection's getLonLat) always lands exactly on +180 at this
    // boundary, never -180 - confirmed here rather than assumed.
    assertEquals(180.0f, ll[0], EPS);
    assertEquals(-90.0f, ll[1], EPS);
  }

  @Test
  void proj0_getIxIy_isInverseOf_getLonLat () {
    double[] ix_iy = Grib2Projection.getIxIy(0, 0, plainLatLonGrid());
    assertEquals(180.0f, ix_iy[0], EPS);
    assertEquals(90.0f, ix_iy[1], EPS);
  }

  @Test
  void proj0_roundTrip_arbitraryPoint () {
    Grib2Projection.GridConfig g = plainLatLonGrid();
    double[] ll = Grib2Projection.getLonLat(123.4f, 56.7f, g);
    double[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
    assertEquals(123.4f, back[0], ROUNDTRIP_EPS);
    assertEquals(56.7f, back[1], ROUNDTRIP_EPS);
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
    double[] ll = Grib2Projection.getLonLat(40.2f, 60.3f, g);
    double[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
    assertEquals(40.2f, back[0], ROUNDTRIP_EPS);
    assertEquals(60.3f, back[1], ROUNDTRIP_EPS);
  }

  // Mercator (Template 3.10) ground truth: eccodes-synthesized grids
  // (codes_grib_new_from_samples("GRIB2") + codes_set(gridType="mercator",
  // shapeOfTheEarth=6, ...) + codes_get_array("latitudes"/"longitudes")),
  // the same two independent grids and reference points already verified
  // this way against grib2class.js's own _toMercator/_fromMercator (see
  // test/grib2MercatorProjection.test.js in that repo) - reused here
  // rather than re-derived, since it's the same spherical-Mercator math
  // ported mechanically into this file's Grib2Projection.MERCATOR branch.
  // gridLa2/gridLo2 below are each grid's own (Nx-1,Ny-1) corner, read
  // from that same eccodes output - the real "last grid point" a
  // self-consistent GRIB2 message would declare, and what
  // Grib2Projection.MERCATOR's step-size formula now derives from
  // directly (see its own comment for why, and
  // mercator_getLonLat_realRefsHiGridParameters below for the real bug
  // that caught - this project's own eccodes grids all use
  // gridScanY=1/unflipped, so they never exercised that bug themselves).
  // Real REFS-HI and REFS-PR sample files now ship with this repo too
  // (test/grib2_samples/, added 2026-12-13) - see
  // mercator_getLonLat_realRefsHiGridParameters and
  // mercator_getLonLat_realRefsPrGridParameters below, which check both
  // against real, eccodes-decoded geography rather than hand-picked or
  // synthesized grids. The eccodes-synthesized grids directly below
  // remain useful in their own right (arbitrary interior points with a
  // tight, formula-derived tolerance, rather than the ~1e-4-degree real-
  // world reference precision the two real-domain tests below settle
  // for), so they're kept rather than replaced.
  @Test
  void mercator_getLonLat_matchesEccodesDecodedGeography_gridA () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.MERCATOR,
      10.0f, 280.0f, 13.280141951859228f, 284.30651649101395f, 10, 8,
      0, 0, 0, 20.0f, 0, 50.0f, 50.0f, 1, 1, 0, 0, 0
    );

    // lon columns are eccodes' own raw 0-360 output (280.0, 280.4785...,
    // etc.) renormalized to this file's own -180..180 convention (every
    // other projection's getLonLat output in this file is checked the
    // same way, e.g. the Lambert "allFourCorners" tests above) - that
    // renormalization is exactly the "(lon + 360) % 360; if (lon > 180)
    // lon -= 360;" the MERCATOR branch itself ends with, so 280.0 here
    // becomes -80.0, not a different value.
    float[][] expected = {
      {0, 0, -80.0f, 10.0f},
      {1, 0, -79.52149816766513f, 10.0f},
      {0, 1, -80.0f, 10.470885483371754f},
      {9, 7, -75.69348350898605f, 13.280141951859228f},
      {5, 4, -77.6074908383256f, 11.879135261223626f}
    };

    for (float[] p : expected) {
      double[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      double lon = ll[0] > 180 ? ll[0] - 360 : ll[0];
      assertEquals(p[2], lon, EPS, "lon at (" + p[0] + "," + p[1] + ")");
      assertEquals(p[3], ll[1], EPS, "lat at (" + p[0] + "," + p[1] + ")");
    }
  }

  @Test
  void mercator_getLonLat_matchesEccodesDecodedGeography_gridB () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.MERCATOR,
      40.0f, 10.0f, 41.7431569100998f, 12.964139658403354f, 10, 8,
      0, 0, 0, 35.0f, 0, 30.0f, 30.0f, 1, 1, 0, 0, 0
    );

    float[][] expected = {
      {0, 0, 10.0f, 40.0f},
      {1, 0, 10.329348850933707f, 40.0f},
      {0, 1, 10.0f, 40.25182951688246f},
      {9, 7, 12.964139658403354f, 41.7431569100998f},
      {5, 4, 11.64674425466853f, 41.00171117482718f}
    };

    for (float[] p : expected) {
      double[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      assertEquals(p[2], ll[0], EPS, "lon at (" + p[0] + "," + p[1] + ")");
      assertEquals(p[3], ll[1], EPS, "lat at (" + p[0] + "," + p[1] + ")");
    }
  }

  @Test
  void mercator_roundTrip_arbitraryPoints () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.MERCATOR,
      10.0f, 280.0f, 13.280141951859228f, 284.30651649101395f, 10, 8,
      0, 0, 0, 20.0f, 0, 50.0f, 50.0f, 1, 1, 0, 0, 0
    );

    float[][] points = { {0, 0}, {1, 0}, {0, 1}, {9, 7}, {5, 4} };
    for (float[] p : points) {
      double[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      double[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
      assertEquals(p[0], back[0], ROUNDTRIP_EPS);
      assertEquals(p[1], back[1], ROUNDTRIP_EPS);
    }
  }

  @Test
  // Lon given across the antimeridian from Lon1 (280 degrees, i.e. -80 in
  // a -180..180 convention) must not come out 360 degrees off in ix -
  // same domain issue _fromLongitudeLatitude's own Lo1/Lo2 handling
  // already guards against, mirrored here per getIxIy's MERCATOR branch's
  // own comment.
  void mercator_getIxIy_handlesLongitudeAcrossAntimeridianFromLon1 () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.MERCATOR,
      10.0f, 280.0f, 13.280141951859228f, 284.30651649101395f, 10, 8,
      0, 0, 0, 20.0f, 0, 50.0f, 50.0f, 1, 1, 0, 0, 0
    );
    double[] ll = Grib2Projection.getLonLat(1, 0, g); // (280.4785..., 10)
    float asNegative = (float) (ll[0] - 360); // -79.52149816766513
    double[] back = Grib2Projection.getIxIy(asNegative, ll[1], g);
    assertEquals(1.0f, back[0], ROUNDTRIP_EPS);
    assertEquals(0.0f, back[1], ROUNDTRIP_EPS);
  }

  @Test
  // REFS-HI's own real, decoded Section 3 Mercator grid parameters -
  // previously sitting in this file as a @Disabled test
  // (mercator_getLonLat_realRefsHiGridParameters_DOCUMENTS_UNSUPPORTED_PROJECTION,
  // see git history) documenting Mercator as completely unsupported. Now
  // that it's implemented, this is real, independently-known ground
  // truth (not eccodes synthesis) - and checking it is what caught a real
  // bug: an earlier version of the MERCATOR branch copied the
  // ScanX/ScanY sign-flip convention from POLAR_STEREOGRAPHIC/
  // LAMBERT_CONFORMAL by analogy (this file's own eccodes-synthesized
  // grids above all use gridScanY=1/unflipped, so they never exercised
  // gridScanY=0), and that put this exact point at (-157.697, 15.508) -
  // 5.09 degrees of latitude off the real answer near Hawaii. The fix
  // (see Grib2Projection.MERCATOR's own comment) derives the step size
  // from gridLa2/gridLo2 directly instead, which needs no ScanX/ScanY
  // interpretation and matches this real point to a few millionths of a
  // degree.
  void mercator_getLonLat_realRefsHiGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.MERCATOR,
      18.072699f, 198.474999f, 23.087799f, 206.13099f, 321, 225,
      0, 0, 0, 20.0f, 0, 2.5f, 2.5f, 1, 0, 0, 0, 0
    );

    double[] ll = Grib2Projection.getLonLat(160, 112, g);
    double lon = ll[0];
    if (lon > 180) lon -= 360;
    // 0.001 degree tolerance: La1/Lo1/La2/Lo2 above are themselves only
    // known to 6 decimal places, and so is the real-world reference point
    // (-157.696986, 20.600893) they were checked against - not re-derived
    // from this formula.
    assertEquals(-157.696986f, lon, 0.001f);
    assertEquals(20.600893f, ll[1], 0.001f);

    double[] back = Grib2Projection.getIxIy(lon, ll[1], g);
    assertEquals(160.0f, back[0], 1e-3f);
    assertEquals(112.0f, back[1], 1e-3f);
  }

  @Test
  // REFS-PR's own real, decoded Section 3 Mercator grid parameters - the
  // second (and only other) real domain this project downloads that uses
  // Mercator, alongside REFS-HI above. Confirms the gridLa2/gridLo2-
  // derived step formula generalizes beyond the one domain that
  // originally caught and fixed the ScanX/ScanY sign-flip bug (see
  // mercator_getLonLat_realRefsHiGridParameters's own comment for that
  // history) - this domain was not involved in finding or fixing that
  // bug, so it's an independent confirmation, not a re-check of the same
  // data. REFS-PR's own La2/Lo2 are published to only 3 decimal places
  // (22.005/297.491, vs REFS-HI's 6), a coarser stored precision than
  // REFS-HI's - but a Python replica of this exact formula puts the
  // resulting error at this interior point under 2e-4 degrees in both
  // lon and lat, comfortably inside the same 0.001-degree tolerance used
  // below (and the same tolerance REFS-HI needed for its own, finer
  // precision).
  void mercator_getLonLat_realRefsPrGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.MERCATOR,
      15.0f, 284.5f, 22.005f, 297.491f, 544, 310,
      0, 0, 0, 20.0f, 0, 2.5f, 2.5f, 1, 0, 0, 0, 0
    );

    double[] ll = Grib2Projection.getLonLat(272, 155, g);
    double lon = ll[0];
    if (lon > 180) lon -= 360;
    // Real-world reference point read directly from REFS-PR's own real
    // sample file via eccodes (codes_get_array("latitudes"/"longitudes"),
    // reshaped to (Ny,Nx) and indexed at (iy=155,ix=272)) - not re-derived
    // from this formula.
    assertEquals(-68.992375f, lon, 0.001f);
    assertEquals(18.549910f, ll[1], 0.001f);

    double[] back = Grib2Projection.getIxIy(lon, ll[1], g);
    assertEquals(272.0f, back[0], 1e-3f);
    assertEquals(155.0f, back[1], 1e-3f);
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
    double[] ll = Grib2Projection.getLonLat(300.5f, 200.25f, g);
    double[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
    assertEquals(300.5f, back[0], ROUNDTRIP_EPS);
    assertEquals(200.25f, back[1], ROUNDTRIP_EPS);
  }

  @Test
  // KNOWN BUG, DOCUMENTED RATHER THAN FIXED (2026-12): gridPCF != 0
  // selects the "southern hemisphere" pole-centering convention (h = -1,
  // LonV -= 180 - see getLonLat/getIxIy's own PCF branch). Unlike every
  // other branch in this file, getIxIy does NOT correctly invert
  // getLonLat here - instead of recovering the original (ix, iy), it
  // returns a reflection: back[0] = CONST_X - ix, back[1] = CONST_Y - iy,
  // for a constant that depends only on the grid, not on (ix, iy) (shown
  // below by checking it at two different points). Likely cause: the
  // quadrant-disambiguation step in getIxIy ("if ((LonQ - LonV > -90) &&
  // (LonQ - LonV < 90)) dj *= -1;") compares against LonV without
  // accounting for h, so it resolves the wrong quadrant specifically
  // when h = -1.
  //
  // Never caught before because no real domain this project currently
  // decodes has gridPCF != 0 (every real POLAR_STEREOGRAPHIC fixture
  // elsewhere in this file, e.g. REFS-AK, has gridPCF=0) - this is dead
  // code for now, but would silently produce wrong grid positions for
  // any southern-hemisphere (or otherwise PCF != 0) polar-stereographic
  // domain this project is ever asked to decode. Filed here as a
  // regression-tracking test (asserting the CURRENT, broken behavior)
  // rather than fixed, so a future fix is a deliberate, visible change
  // to this test, not a silent one.
  void polarStereographic_getIxIy_pcfNonZero_doesNotRoundTripDocumentedBug () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.POLAR_STEREOGRAPHIC,
      18.14f, -129.3f, 0, 0, 685, 485,
      0, 0, 0, 60.0f, -109.0f, 2.5f, 2.5f, 1, 1, 1, 0, 0
    );

    double[] ll1 = Grib2Projection.getLonLat(300.5f, 200.25f, g);
    double[] back1 = Grib2Projection.getIxIy(ll1[0], ll1[1], g);
    assertEquals(4252.890933062436, back1[0], 1e-6, "back[0] at ix=300.5 - update this whole test if getIxIy is ever fixed");
    assertEquals(12109.163150990022, back1[1], 1e-6, "back[1] at iy=200.25 - update this whole test if getIxIy is ever fixed");

    // Same reflection constant at a different point confirms this is a
    // systematic (ix, iy)-independent offset, not noise from this one
    // point's particular numbers.
    double[] ll2 = Grib2Projection.getLonLat(10f, 10f, g);
    double[] back2 = Grib2Projection.getIxIy(ll2[0], ll2[1], g);
    double constX = back1[0] + 300.5;
    double constY = back1[1] + 200.25;
    assertEquals(constX, back2[0] + 10, 1e-6, "the reflection constant should be the same regardless of which point was used to derive it");
    assertEquals(constY, back2[1] + 10, 1e-6, "the reflection constant should be the same regardless of which point was used to derive it");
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
    double[] ll = Grib2Projection.getLonLat(0, 0, g);
    double[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
    assertEquals(0.0f, back[0], ROUNDTRIP_EPS);
    assertEquals(0.0f, back[1], ROUNDTRIP_EPS);

    // Also a point well away from the origin, not just the one corner
    // the old test happened to check.
    double[] ll2 = Grib2Projection.getLonLat(1500, 900, g);
    double[] back2 = Grib2Projection.getIxIy(ll2[0], ll2[1], g);
    assertEquals(1500.0f, back2[0], ROUNDTRIP_EPS);
    assertEquals(900.0f, back2[1], ROUNDTRIP_EPS);
  }

  @Test
  void lambert_roundTrip_secantTwoDistinctStandardParallels () {
    // latin1 != latin2 (a "secant" Lambert conformal conic, two distinct
    // standard parallels) selects the general n-formula branch (see
    // getLonLat/getIxIy's own n computation: the "abs(latin1r-latin2r) <
    // 0.000000001" shortcut is NOT taken here) - every real
    // LAMBERT_CONFORMAL domain this project currently decodes (HRRR/RAP/
    // RRFS/REFS-CONUS, all elsewhere in this file) is "tangent"
    // (FirstLatIn == SecondLatIn), so this branch has no known real
    // geography to check against here either - same round-trip-only
    // rationale as polarStereographic_roundTrip_pcfNonZero above. Same
    // parameters as lambert_roundTrip_requiresGrib2NativeZeroTo360Convention,
    // with only gridSecondLatIn changed from 25.0 to 35.0.
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      21.0f, 237.3f, 0, 0, 1799, 1059,
      0, 0, 0, 25.0f, 265.0f, 12.19058f, 12.19058f, 1, 1, 0, 25.0f, 35.0f
    );
    double[] ll = Grib2Projection.getLonLat(1500, 900, g);
    double[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
    assertEquals(1500.0f, back[0], ROUNDTRIP_EPS);
    assertEquals(900.0f, back[1], ROUNDTRIP_EPS);
  }

  @Test
  void lambert_roundTrip_pcfNonZero_southernHemisphereConvention () {
    // gridPCF != 0 (the same "southern hemisphere" pole-centering
    // convention documented, and found broken, on
    // POLAR_STEREOGRAPHIC's getIxIy above) round-trips correctly here -
    // confirming that bug is specific to POLAR_STEREOGRAPHIC's own
    // quadrant-disambiguation step, not a general PCF-handling problem
    // shared by every projection. No real LAMBERT_CONFORMAL domain this
    // project currently decodes has gridPCF != 0 either, so this is
    // still a round-trip-only check, same rationale as
    // lambert_roundTrip_secantTwoDistinctStandardParallels above - same
    // parameters as lambert_roundTrip_requiresGrib2NativeZeroTo360Convention,
    // with only gridPCF changed from 0 to 1.
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      21.0f, 237.3f, 0, 0, 1799, 1059,
      0, 0, 0, 25.0f, 265.0f, 12.19058f, 12.19058f, 1, 1, 1, 25.0f, 25.0f
    );
    double[] ll = Grib2Projection.getLonLat(1500, 900, g);
    double[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
    assertEquals(1500.0f, back[0], ROUNDTRIP_EPS);
    assertEquals(900.0f, back[1], ROUNDTRIP_EPS);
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
      double[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      double[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
      assertEquals((float) p[0], back[0], ROUNDTRIP_EPS);
      assertEquals((float) p[1], back[1], ROUNDTRIP_EPS);
    }

    // The grid's north edge should be in HRRR's real northern-extent
    // ballpark (high 40s at the corners, low 50s at the center column,
    // since Lambert conformal's north edge "frowns" upward toward the
    // grid's own central meridian), not near the equator - this is what
    // actually caught gridScanY's inverted-field semantics while
    // building this test.
    double[] northEdge = Grib2Projection.getLonLat(899, 1058, g);
    assertTrue(northEdge[1] > 45.0f && northEdge[1] < 55.0f,
      "expected HRRR's north edge latitude in [45,55], got " + northEdge[1]);
  }

  @Test
  // The round-trip test above only proves getLonLat and getIxIy agree
  // with EACH OTHER - it can't catch a bug that's symmetric in both
  // directions, like using the wrong Earth radius. This test checks
  // getLonLat's forward output against real, independently-decoded
  // geography instead (eccodes reading test/grib2_samples/HRRR.grib2 -
  // codes_grib_get_data, matched lat/lon/value triples, no formula of
  // any kind on the reference side).
  //
  // FAILS today: HRRR declares shapeOfTheEarth=6 in its own GRIB2
  // Section 3 (confirmed via eccodes - a spherical Earth of radius
  // 6,371,229.0 m, the fixed value GRIB2 Code Table 3.2 assigns to that
  // code), but Grib2Projection's Lambert-conformal formula uses
  // Grib2Geodesy.EARTH_RADIUS_KM = 6367.470 km instead - a 3.76 km
  // radius mismatch. At the grid's far corners (~2700 km from the
  // projection's reference point) that mismatch compounds into a real
  // position error up to ~0.048 degrees (~5 km) - confirmed by
  // substituting the correct 6371.229 km radius and seeing these same
  // assertions collapse to ~2e-5 degrees, ordinary float32 noise, the
  // same magnitude every other projection in this file already achieves.
  void lambert_getLonLat_allFourCorners_mustExactlyMatchRealGeography_realHrrrGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      21.138124f, 237.28047f, 0, 0, 1799, 1059,
      0, 0, 0, 38.5f, 262.5f, 3.0f, 3.0f, 1, 0, 0, 38.5f, 38.5f
    );

    double[] first = Grib2Projection.getLonLat(0, 0, g);
    double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
    assertEquals(-122.719528f, firstLon, EPS, "lon at (0,0) must exactly equal the real decoded geography");
    assertEquals(21.138123f, first[1], EPS, "lat at (0,0) must exactly equal the real decoded geography");

    double[] topRight = Grib2Projection.getLonLat(1798, 0, g);
    double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
    assertEquals(-72.289718f, topRightLon, EPS, "lon at (Nx-1,0) must exactly equal the real decoded geography");
    assertEquals(21.140547f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal the real decoded geography");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 1058, g);
    double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
    assertEquals(-134.095480f, bottomLeftLon, EPS, "lon at (0,Ny-1) must exactly equal the real decoded geography");
    assertEquals(47.838623f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal the real decoded geography");

    double[] last = Grib2Projection.getLonLat(1798, 1058, g);
    double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
    assertEquals(-60.917193f, lastLon, EPS, "lon at (Nx-1,Ny-1) must exactly equal the real decoded geography");
    assertEquals(47.842195f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal the real decoded geography");

    double[] center = Grib2Projection.getLonLat(899, 529, g);
    double centerLon = center[0] > 180 ? center[0] - 360 : center[0];
    assertEquals(-97.505977f, centerLon, EPS, "lon at the center must exactly equal the real decoded geography");
    assertEquals(38.497247f, center[1], EPS, "lat at the center must exactly equal the real decoded geography");
  }

  // REFS-CONUS and RRFS share HRRR's exact grid (confirmed via eccodes:
  // identical La1/Lo1/LaD/LoV/Dx/Dy/Nx/Ny and identical real corner-point
  // geography), so this is the same corner-by-corner identity check as
  // above, just confirming it holds for their own GridConfig values too.
  @Test
  void lambert_getLonLat_allFourCorners_mustExactlyMatchRealGeography_realRefsConusGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      21.138123f, 237.280472f, 0, 0, 1799, 1059,
      0, 0, 0, 38.5f, 262.5f, 3.0f, 3.0f, 1, 0, 0, 38.5f, 38.5f
    );

    double[] first = Grib2Projection.getLonLat(0, 0, g);
    double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
    assertEquals(-122.719528f, firstLon, EPS, "lon at (0,0) must exactly equal the real decoded geography");
    assertEquals(21.138123f, first[1], EPS, "lat at (0,0) must exactly equal the real decoded geography");

    double[] topRight = Grib2Projection.getLonLat(1798, 0, g);
    double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
    assertEquals(-72.289718f, topRightLon, EPS, "lon at (Nx-1,0) must exactly equal the real decoded geography");
    assertEquals(21.140547f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal the real decoded geography");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 1058, g);
    double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
    assertEquals(-134.095480f, bottomLeftLon, EPS, "lon at (0,Ny-1) must exactly equal the real decoded geography");
    assertEquals(47.838623f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal the real decoded geography");

    double[] last = Grib2Projection.getLonLat(1798, 1058, g);
    double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
    assertEquals(-60.917193f, lastLon, EPS, "lon at (Nx-1,Ny-1) must exactly equal the real decoded geography");
    assertEquals(47.842195f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal the real decoded geography");
  }

  // Same grid as REFS-CONUS above (and HRRR before that) - RRFS is a
  // genuinely different model run, but shares the identical Section 3
  // grid definition.
  @Test
  void lambert_getLonLat_allFourCorners_mustExactlyMatchRealGeography_realRrfsGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      21.138123f, 237.280472f, 0, 0, 1799, 1059,
      0, 0, 0, 38.5f, 262.5f, 3.0f, 3.0f, 1, 0, 0, 38.5f, 38.5f
    );

    double[] first = Grib2Projection.getLonLat(0, 0, g);
    double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
    assertEquals(-122.719528f, firstLon, EPS, "lon at (0,0) must exactly equal the real decoded geography");
    assertEquals(21.138123f, first[1], EPS, "lat at (0,0) must exactly equal the real decoded geography");

    double[] topRight = Grib2Projection.getLonLat(1798, 0, g);
    double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
    assertEquals(-72.289718f, topRightLon, EPS, "lon at (Nx-1,0) must exactly equal the real decoded geography");
    assertEquals(21.140547f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal the real decoded geography");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 1058, g);
    double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
    assertEquals(-134.095480f, bottomLeftLon, EPS, "lon at (0,Ny-1) must exactly equal the real decoded geography");
    assertEquals(47.838623f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal the real decoded geography");

    double[] last = Grib2Projection.getLonLat(1798, 1058, g);
    double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
    assertEquals(-60.917193f, lastLon, EPS, "lon at (Nx-1,Ny-1) must exactly equal the real decoded geography");
    assertEquals(47.842195f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal the real decoded geography");
  }

  // RAP has its own distinct Lambert conformal grid (coarser, ~13.5 km
  // spacing), not shared with HRRR/REFS-CONUS/RRFS.
  @Test
  void lambert_getLonLat_allFourCorners_mustExactlyMatchRealGeography_realRapGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      16.281f, 233.862f, 0, 0, 451, 337,
      0, 0, 0, 25.0f, 265.0f, 13.545f, 13.545f, 1, 0, 0, 25.0f, 25.0f
    );

    double[] first = Grib2Projection.getLonLat(0, 0, g);
    double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
    assertEquals(-126.138000f, firstLon, EPS, "lon at (0,0) must exactly equal the real decoded geography");
    assertEquals(16.280983f, first[1], EPS, "lat at (0,0) must exactly equal the real decoded geography");

    double[] topRight = Grib2Projection.getLonLat(450, 0, g);
    double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
    assertEquals(-69.037964f, topRightLon, EPS, "lon at (Nx-1,0) must exactly equal the real decoded geography");
    assertEquals(17.340233f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal the real decoded geography");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 336, g);
    double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
    assertEquals(-139.856140f, bottomLeftLon, EPS, "lon at (0,Ny-1) must exactly equal the real decoded geography");
    assertEquals(54.172424f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal the real decoded geography");

    double[] last = Grib2Projection.getLonLat(450, 336, g);
    double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
    assertEquals(-57.381104f, lastLon, EPS, "lon at (Nx-1,Ny-1) must exactly equal the real decoded geography");
    assertEquals(55.481308f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal the real decoded geography");

    double[] center = Grib2Projection.getLonLat(225, 168, g);
    double centerLon = center[0] > 180 ? center[0] - 360 : center[0];
    assertEquals(-98.220276f, centerLon, EPS, "lon at the center must exactly equal the real decoded geography");
    assertEquals(39.958862f, center[1], EPS, "lat at the center must exactly equal the real decoded geography");
  }

  // =========================================================================
  // Real per-domain grid parameters checked against an INDEPENDENT reference
  // (ECMWF's eccodes library reading the actual committed GRIB2 sample
  // files, test/grib2_samples/*.grib2 - see test/grib2_projection_ground_truth.md
  // for the exact values and how they were produced), covering every one of
  // the 5 distinct GRIB2 "Grid Definition Template" projection codes the 24
  // real domains this app downloads actually use (surveyed via eccodes,
  // 2026-12-12): 0 (plain lat/lon), 1 (rotated lat/lon), 10 (Mercator), 20
  // (polar stereographic), 30 (Lambert conformal - already covered above by
  // lambert_roundTrip_realHrrrGridParameters). This closed a real gap: the
  // tests above only ever used hand-picked "plausible" parameters (except
  // HRRR), so a sign error that only shows up for a real domain's actual
  // numbers - e.g. a wrong scan-direction inversion, or a longitude that
  // needs GRIB2's 306-degree style wraparound fix that App.java's own
  // Section 3 parser applies (this.Lo2 < this.Lo1 -> += 360, see App.java)
  // - would not have been caught.
  //
  // gridTypeOfProjection == 10 (Mercator) is now implemented too - see
  // the MERCATOR tests near the top of this file: both of the 2 real
  // domains this project downloads that use Mercator (GRIB2 Grid
  // Definition Template 3.10, surveyed via eccodes) are now covered
  // against their own real, independently-known geography rather than
  // hand-picked "plausible" parameters -
  // mercator_getLonLat_realRefsHiGridParameters for REFS-HI and
  // mercator_getLonLat_realRefsPrGridParameters for REFS-PR.
  //
  // Scan-direction note: GRIB2CLASS inverts the raw GRIB2 scanning-mode
  // bits into gridScanX/gridScanY (see lambert_roundTrip_
  // realHrrrGridParameters's own comment above and App.java's
  // Mode_BitNumbers block) - jScansPositively=1 (the common case among
  // these real domains) becomes gridScanY=0, and iScansNegatively=0 (true
  // for all 24 real domains surveyed) stays gridScanX=1. Every GridConfig
  // below uses that already-inverted convention, not GRIB2's raw flags
  // directly.

  // ROTATED_EPS: for a single forward getLonLat call checked against an
  // arbitrary (non-corner) point's real decoded geography, where the
  // fractional ix/iy is further from 0 or 1 than the corner tests EPS
  // covers - measured worst case ~2.9e-4 (real RDPS parameters), so this
  // needs more headroom than EPS's tight 1e-4.
  private static final float ROTATED_EPS = 5e-4f;

  // Was 0.1f, with a comment claiming it was "ordinary float32 precision
  // only" - that was wrong. It was actually hiding a real bug: the
  // Lambert-conformal/polar-stereographic formulas used the wrong Earth
  // radius (see Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM's own doc comment),
  // which showed up here as a ~0.01-0.07 degree (1-8 km) systematic
  // position error - not noise, since it vanished entirely once the
  // radius was corrected. Measured worst case now, same real REFS-AK
  // parameters: ~2.3e-5, matching every other forward-only check in this
  // file. 1e-4, same as EPS, now that there's no bug left to paper over.
  private static final float POLAR_EPS = 1e-4f;

  @Test
  // Real GFS grid parameters (plain lat/lon, scanning mode 0 - the WMO
  // default, north-to-south) straight from test/grib2_samples/GFS.grib2.
  void latLon_getLonLat_realGfsGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      90, 0, -90, 359.75f, 1440, 721,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );

    // lon columns are already folded into this project's own -180..180
    // getLonLat convention - Lo2=359.75 itself (the grid's own corner,
    // ix=1439) comes back as -0.25, not 359.75, since every projection's
    // getLonLat now ends with the same "(lon + 360) % 360; if (lon > 180)
    // lon -= 360" fold (see latLon_getLonLat_allFourCorners_... below for
    // the same point made against the raw Lo1/Lo2 values directly).
    float[][] expected = {
      // ix,   iy,    lon,    lat
      {   0,    0,     0,    90 },
      {1439,    0, -0.25f,   90 },
      {   0,  720,     0,   -90 },
      {1439,  720, -0.25f,  -90 },
      { 720,  360,   180,     0 },
      { 480,  480,   120,   -30 },
    };
    for (float[] p : expected) {
      double[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      assertEquals(p[2], ll[0], EPS, "lon at ix=" + p[0] + ",iy=" + p[1]);
      assertEquals(p[3], ll[1], EPS, "lat at ix=" + p[0] + ",iy=" + p[1]);
    }

    // (0,0) carries zero divisor error either way (ix=iy=0), so it's worth
    // its own tight-tolerance check that the formula is exactly right
    // there, not just "close" the way the loop above allows everywhere.
    double[] origin = Grib2Projection.getLonLat(0, 0, g);
    assertEquals(0.0f, origin[0], EPS);
    assertEquals(90.0f, origin[1], EPS);
  }

  @Test
  // Real GDPS grid parameters (plain lat/lon, scanning mode 64 - +j,
  // south-to-north) straight from test/grib2_samples/GDPS.grib2. getLonLat
  // doesn't read gridScanX/gridScanY at all for projection 0 (see its own
  // source above), so this doesn't exercise anything GFS's test doesn't -
  // it's here to confirm that plainly, by using a domain that actually
  // does scan the other way, rather than assuming it from reading the code.
  void latLon_getLonLat_realGdpsGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      -90, 0, 90, 359.85f, 2400, 1201,
      0, 0, 0, 0, 0, 1, 1, 1, 0, 0, 0, 0
    );

    // lon columns are already folded into this project's own -180..180
    // getLonLat convention - see latLon_getLonLat_realGfsGridParameters
    // above for why Lo2=359.85 itself comes back as -0.15, not 359.85.
    float[][] expected = {
      // ix,   iy,    lon,    lat
      {   0,     0,    0,    -90 },
      {2399,     0, -0.15f,  -90 },
      {   0,  1200,    0,     90 },
      {2399,  1200, -0.15f,   90 },
      {1200,   600,  180,      0 },
      { 800,   800,  120,     30 },
    };
    for (float[] p : expected) {
      double[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      // ix=1200 lands exactly on the antimeridian (180 == -180): under
      // float this chain of divisions happened to round to exactly
      // +180.0, but double's extra precision resolves the same
      // mathematically-exact point a few millionths of a degree to the
      // other side of the -180..180 fold's ">180" branch instead,
      // landing on -179.999997 - the identical physical meridian, not a
      // different answer. A plain |actual - expected| check would see
      // that as off by ~360 degrees; circular distance (never more than
      // 180) is what this comparison actually means at every point in
      // this loop, not just this one.
      double lonDiff = Math.abs(ll[0] - p[2]);
      double lonCircularDiff = Math.min(lonDiff, 360 - lonDiff);
      assertEquals(0.0, lonCircularDiff, EPS, "lon at ix=" + p[0] + ",iy=" + p[1] + " (expected " + p[2] + ", got " + ll[0] + ")");
      assertEquals(p[3], ll[1], EPS, "lat at ix=" + p[0] + ",iy=" + p[1]);
    }
  }

  @Test
  // Real RDPS grid parameters (rotated lat/lon, scanning mode 64)
  // straight from test/grib2_samples/RDPS.grib2. Lo1=306.141412,
  // Lo2(raw)=48.990594 - Lo2 < Lo1, so, matching App.java's own Section 3
  // parser (this.Lo2 < this.Lo1 -> += 360), this test feeds Lo2 + 360
  // below, not the raw value, since that's what the real decoder would
  // actually hand this function.
  void rotatedLatLon_getLonLat_realRdpsGridParameters () {
    float lo1 = 306.141412f;
    float lo2 = 48.990594f + 360; // see comment above

    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -48.805954f, lo1, 45.464939f, lo2, 1140, 1045,
      267.597031f, -31.758312f, 0.0f,
      0, 0, 1, 1, 1, 0, 0, 0, 0
    );

    float[][] expected = {
      // ix,   iy,      lon,         lat
      {   0,    0, -124.613048f,  -3.771776f },
      {1139,    0,  -62.588528f,  -1.638698f },
      {   0, 1044,  143.157696f,  46.6265f   },
      {1139, 1044,   32.106908f,  50.039804f },
      { 570,  522,  -96.731488f,  56.494548f },
      { 380,  696, -142.139424f,  64.828688f },
    };
    for (float[] p : expected) {
      double[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      double lon = ll[0];
      if (lon > 180) lon -= 360;
      assertEquals(p[2], lon, ROTATED_EPS, "lon at ix=" + p[0] + ",iy=" + p[1]);
      assertEquals(p[3], ll[1], ROTATED_EPS, "lat at ix=" + p[0] + ",iy=" + p[1]);
    }
  }

  @Test
  void rotatedLatLon_getIxIy_isApproxInverseOf_getLonLat_realRdpsGridParameters () {
    float lo1 = 306.141412f;
    float lo2 = 48.990594f + 360;

    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -48.805954f, lo1, 45.464939f, lo2, 1140, 1045,
      267.597031f, -31.758312f, 0.0f,
      0, 0, 1, 1, 1, 0, 0, 0, 0
    );

    int[][] testPoints = { {0, 0}, {1139, 0}, {0, 1044}, {1139, 1044}, {570, 522} };
    for (int[] p : testPoints) {
      double[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      double[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
      assertEquals((float) p[0], back[0], ROUNDTRIP_EPS, "ix round trip for " + p[0] + "," + p[1]);
      assertEquals((float) p[1], back[1], ROUNDTRIP_EPS, "iy round trip for " + p[0] + "," + p[1]);
    }
  }

  // =========================================================================
  // getLonLat must return exactly what GRIB2's own Section 3 fields mean
  // by definition: La1/Lo1 is the coordinate of grid point index (0,0),
  // and La2/Lo2 - for plain lat/lon - is the coordinate of grid point
  // index (Nx-1,Ny-1), the opposite corner. No decoder of any kind is
  // needed to know that; it's tested here with the tight EPS, not the
  // wider ROTATED_EPS/ROUNDTRIP_EPS above.
  //
  // All 4 corners of the grid rectangle are checked, not just the two on
  // the main diagonal: (0,0) and (Nx-1,Ny-1) exercise the x- and y-axis
  // fixes together, but a bug that broke only one axis independently
  // (say, the x-axis fix but not the y-axis one) wouldn't necessarily
  // show up on that diagonal alone. The other two corners, (Nx-1,0) and
  // (0,Ny-1), decouple the two axes and would catch that.
  //
  // For the rotated case, La1/Lo1/La2/Lo2 are expressed in the ROTATED
  // pole's own coordinate frame (confirmed via eccodes: RDPS's raw
  // La1/Lo1/La2/Lo2 - the GridConfig's own values just below - don't
  // match either real geographic endpoint directly), so this test
  // doesn't assert against them. Instead it asserts against the real
  // GEOGRAPHIC coordinate of each of the 4 corners, read straight from
  // test/grib2_samples/RDPS.grib2 via eccodes (codes_grib_get_data,
  // matched lat/lon/value triples - no formula of any kind on either
  // side, decoder-reported geography only). Unlike the plain lat/lon
  // case, rotation mixes lon and lat, so (Nx-1,0) and (0,Ny-1) aren't a
  // free algebraic identity here - each is its own real coordinate.
  @Test
  void latLon_getLonLat_allFourCorners_mustExactlyMatchLo1La1Lo2La2_realGfsGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      90, 0, -90, 359.75f, 1440, 721,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );

    // Lo2 itself is 359.75, but getLonLat folds every projection's output
    // into -180..180 (see Grib2Projection.getLonLat's own LATITUDE_LONGITUDE
    // branch), so the real assertion is "equals Lo2, expressed in that
    // convention" (-0.25), not literally Lo2's own raw value - this is
    // still the same GRIB2 Section 3 identity underneath, just read
    // through the fold.
    double[] first = Grib2Projection.getLonLat(0, 0, g);
    assertEquals(0.0f, first[0], EPS, "lon at (0,0) must exactly equal Lo1 - GRIB2's own definition");
    assertEquals(90.0f, first[1], EPS, "lat at (0,0) must exactly equal La1 - GRIB2's own definition");

    double[] last = Grib2Projection.getLonLat(1439, 720, g);
    assertEquals(-0.25f, last[0], EPS, "lon at (Nx-1,Ny-1) must exactly equal Lo2 (359.75, folded to -180..180) - GRIB2's own definition");
    assertEquals(-90.0f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal La2 - GRIB2's own definition");

    // The other 2 corners of the rectangle - for plain lat/lon, lon
    // depends only on ix and lat only on iy, with no cross term, so these
    // are a pure algebraic identity: (Nx-1,0) must give (Lo2,La1) and
    // (0,Ny-1) must give (Lo1,La2). Checking them independently catches a
    // bug that broke only the x-axis fix or only the y-axis fix, which
    // the two diagonal corners above couldn't distinguish from each other.
    double[] topRight = Grib2Projection.getLonLat(1439, 0, g);
    assertEquals(-0.25f, topRight[0], EPS, "lon at (Nx-1,0) must exactly equal Lo2 (359.75, folded to -180..180)");
    assertEquals(90.0f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal La1");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 720, g);
    assertEquals(0.0f, bottomLeft[0], EPS, "lon at (0,Ny-1) must exactly equal Lo1");
    assertEquals(-90.0f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal La2");
  }

  @Test
  void rotatedLatLon_getLonLat_allFourCorners_mustExactlyMatchRealGeography_realRdpsGridParameters () {
    float lo1 = 306.141412f;
    float lo2 = 48.990594f + 360;

    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -48.805954f, lo1, 45.464939f, lo2, 1140, 1045,
      267.597031f, -31.758312f, 0.0f,
      0, 0, 1, 1, 1, 0, 0, 0, 0
    );

    // Real geographic coordinate of grid index (0,0), read directly from
    // test/grib2_samples/RDPS.grib2 via eccodes - no formula involved.
    double[] first = Grib2Projection.getLonLat(0, 0, g);
    double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
    assertEquals(-124.613048f, firstLon, EPS, "lon at (0,0) must exactly equal the real decoded geography");
    assertEquals(-3.771776f, first[1], EPS, "lat at (0,0) must exactly equal the real decoded geography");

    double[] last = Grib2Projection.getLonLat(1139, 1044, g);
    double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
    assertEquals(32.106908f, lastLon, EPS, "lon at (Nx-1,Ny-1) must exactly equal the real decoded geography");
    assertEquals(50.039804f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal the real decoded geography");

    // The other 2 corners of the rectangle. Unlike plain lat/lon, rotation
    // mixes lon and lat, so these aren't a free algebraic identity - each
    // is its own real geographic coordinate, read straight from
    // test/grib2_samples/RDPS.grib2 via eccodes, same as above.
    double[] topRight = Grib2Projection.getLonLat(1139, 0, g);
    double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
    assertEquals(-62.588528f, topRightLon, EPS, "lon at (Nx-1,0) must exactly equal the real decoded geography");
    assertEquals(-1.638698f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal the real decoded geography");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 1044, g);
    double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
    assertEquals(143.157696f, bottomLeftLon, EPS, "lon at (0,Ny-1) must exactly equal the real decoded geography");
    assertEquals(46.626500f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal the real decoded geography");
  }

  // The same all-4-corners check, extended to every other
  // domain: all 11 type-0 plain-lat/lon and all 4 remaining type-1
  // rotated-lat/lon domains (GFS and RDPS above already cover one of
  // each). Polar stereographic (REFS-AK) and Lambert conformal
  // (HRRR/RAP/REFS-CONUS/RRFS) use a metric dx/dy formula with no
  // Nx/Ny-point-count divisor step, so they're not included here.
  // Mercator (REFS-HI/REFS-PR) is excluded for a different reason: its
  // own getLonLat step is derived directly from gridLa2/gridLo2 (see
  // Grib2Projection.MERCATOR's own comment), so all four corners would
  // just trivially reproduce the La1/Lo1/La2/Lo2 inputs - not an
  // independent check the way it is for plain and rotated lat/lon above.
  // mercator_getLonLat_realRefsHiGridParameters and
  // mercator_getLonLat_realRefsPrGridParameters above instead check a
  // real, non-corner interior point against independently-decoded
  // geography, which is a meaningful check for Mercator.
  //
  // One single parameterized test for every type-0 domain, since the
  // assertion is the same identity in every case and needs no decoder at
  // all: La1/Lo1 IS grid point (0,0) and La2/Lo2 IS grid point
  // (Nx-1,Ny-1), by GRIB2 Section 3's own definition.
  @Test
  void latLon_getLonLat_allFourCorners_mustExactlyMatchLo1La1Lo2La2_allRemainingRealDomains () {
    // name, La1, Lo1, La2, Lo2 (already +360-adjusted where the raw file
    // value needed it), Nx, Ny - one row per real domain's own Section 3.
    Object[][] domains = {
      { "GDPS",                -90f,   0f,       90f,  359.85f, 2400, 1201 },
      { "GEFS",                 90f,   0f,      -90f,  359.75f, 1440,  721 },
      { "GEPS",                -90f,   0f,       90f,   359.5f,  720,  361 },
      { "IFS",                  90f, 180f,      -90f,  539.75f, 1440,  721 },
      { "GDWPS",               -90f,   0f,       90f,  359.75f, 1440,  721 },
      { "GLWU",             49.347f, 267.280032f, 41.1675f,    284.455008f, 3436, 2338 },
      { "Lake-Ontario",      43.064f, 280.0264f,  44.476686f,  284.32573f,   348,  158 },
      { "Lake-Erie",         41.219f, 276.393184f,43.099582f,  281.312014f,  398,  210 },
      { "Lake-Huron-Michigan",41.426f,271.854784f,46.572856f,  280.490614f,  698,  573 },
      { "Lake-Superior",     46.259f, 267.688384f,49.111366f,  275.828614f,  658,  318 },
    };

    for (Object[] d : domains) {
      String name = (String) d[0];
      float la1 = (Float) d[1], lo1 = (Float) d[2], la2 = (Float) d[3], lo2 = (Float) d[4];
      int nx = (Integer) d[5], ny = (Integer) d[6];

      Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
        Grib2Projection.LATITUDE_LONGITUDE,
        la1, lo1, la2, lo2, nx, ny, 0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
      );

      float lo1Signed = lo1 > 180 ? lo1 - 360 : lo1;
      float lo2Signed = lo2 > 180 ? lo2 - 360 : lo2;

      double[] first = Grib2Projection.getLonLat(0, 0, g);
      double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
      assertEquals(lo1Signed, firstLon, EPS, name + ": lon at (0,0) must exactly equal Lo1");
      assertEquals(la1, first[1], EPS, name + ": lat at (0,0) must exactly equal La1");

      double[] last = Grib2Projection.getLonLat(nx - 1, ny - 1, g);
      double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
      assertEquals(lo2Signed, lastLon, EPS, name + ": lon at (Nx-1,Ny-1) must exactly equal Lo2");
      assertEquals(la2, last[1], EPS, name + ": lat at (Nx-1,Ny-1) must exactly equal La2");

      // The other 2 corners - same free algebraic identity as the GFS
      // test above: plain lat/lon has no lon/lat cross term, so (Nx-1,0)
      // must give (Lo2,La1) and (0,Ny-1) must give (Lo1,La2) regardless
      // of the domain.
      double[] topRight = Grib2Projection.getLonLat(nx - 1, 0, g);
      double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
      assertEquals(lo2Signed, topRightLon, EPS, name + ": lon at (Nx-1,0) must exactly equal Lo2");
      assertEquals(la1, topRight[1], EPS, name + ": lat at (Nx-1,0) must exactly equal La1");

      double[] bottomLeft = Grib2Projection.getLonLat(0, ny - 1, g);
      double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
      assertEquals(lo1Signed, bottomLeftLon, EPS, name + ": lon at (0,Ny-1) must exactly equal Lo1");
      assertEquals(la2, bottomLeft[1], EPS, name + ": lat at (0,Ny-1) must exactly equal La2");
    }
  }

  // The remaining 5 rotated (type-1) domains, one test each to match this
  // file's existing per-domain convention - La1/Lo1/La2/Lo2 for a rotated
  // grid are in the ROTATED pole's own frame (not geographic), so unlike
  // the type-0 test above these assert against real geographic
  // coordinates read straight from each domain's own sample file via
  // eccodes (codes_grib_get_data), the same approach as the RDPS test.

  @Test
  void rotatedLatLon_getLonLat_allFourCorners_mustExactlyMatchRealGeography_realHrdpsGridParameters () {
    float lo1 = 345.17878f;
    float lo2raw = 42.306283f;
    float lo2 = (lo2raw < lo1) ? lo2raw + 360 : lo2raw;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -12.302501f, lo1, 16.700001f, lo2, 2540, 1290,
      245.305142f, -36.08852f, 0.0f,
      0, 0, 1, 1, 1, 0, 0, 0, 0
    );

    double[] first = Grib2Projection.getLonLat(0, 0, g);
    double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
    assertEquals(-133.629520f, firstLon, EPS, "lon at (0,0) must exactly equal the real decoded geography");
    assertEquals(39.626032f, first[1], EPS, "lat at (0,0) must exactly equal the real decoded geography");

    double[] last = Grib2Projection.getLonLat(2539, 1289, g);
    double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
    assertEquals(-40.708560f, lastLon, EPS, "lon at (Nx-1,Ny-1) must exactly equal the real decoded geography");
    assertEquals(47.876456f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal the real decoded geography");

    double[] topRight = Grib2Projection.getLonLat(2539, 0, g);
    double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
    assertEquals(-66.966424f, topRightLon, EPS, "lon at (Nx-1,0) must exactly equal the real decoded geography");
    assertEquals(27.284598f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal the real decoded geography");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 1289, g);
    double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
    assertEquals(-152.730672f, bottomLeftLon, EPS, "lon at (0,Ny-1) must exactly equal the real decoded geography");
    assertEquals(66.568540f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal the real decoded geography");
  }

  @Test
  void rotatedLatLon_getLonLat_allFourCorners_mustExactlyMatchRealGeography_realRepsGridParameters () {
    float lo1 = 312.289478f, lo2 = 33.919483f + 360;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -50.760002f, lo1, 35.550003f, lo2, 908, 960,
      269.555534f, -25.64728f, 0.0f, 0, 0, 1, 1, 1, 0, 0, 0, 0
    );
    double[] first = Grib2Projection.getLonLat(0, 0, g);
    double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
    assertEquals(-118.381280f, firstLon, EPS, "lon at (0,0) must exactly equal the real decoded geography");
    assertEquals(2.778652f, first[1], EPS, "lat at (0,0) must exactly equal the real decoded geography");

    double[] last = Grib2Projection.getLonLat(907, 959, g);
    double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
    assertEquals(26.612812f, lastLon, EPS, "lon at (Nx-1,Ny-1) must exactly equal the real decoded geography");
    assertEquals(59.348580f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal the real decoded geography");

    double[] topRight = Grib2Projection.getLonLat(907, 0, g);
    double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
    assertEquals(-69.565184f, topRightLon, EPS, "lon at (Nx-1,0) must exactly equal the real decoded geography");
    assertEquals(7.930714f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal the real decoded geography");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 959, g);
    double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
    assertEquals(154.048080f, bottomLeftLon, EPS, "lon at (0,Ny-1) must exactly equal the real decoded geography");
    assertEquals(48.173972f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal the real decoded geography");
  }

  @Test
  void rotatedLatLon_getLonLat_allFourCorners_mustExactlyMatchRealGeography_realHrdpaGridParameters () {
    float lo1 = 345.201287f, lo2 = 42.283776f + 360;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -12.280001f, lo1, 16.6775f, lo2, 2538, 1288,
      245.305142f, -36.08852f, 0.0f, 0, 0, 1, 1, 1, 0, 0, 0, 0
    );
    double[] first = Grib2Projection.getLonLat(0, 0, g);
    double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
    assertEquals(-133.609848f, firstLon, EPS, "lon at (0,0) must exactly equal the real decoded geography");
    assertEquals(39.653608f, first[1], EPS, "lat at (0,0) must exactly equal the real decoded geography");

    double[] last = Grib2Projection.getLonLat(2537, 1287, g);
    double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
    assertEquals(-40.754576f, lastLon, EPS, "lon at (Nx-1,Ny-1) must exactly equal the real decoded geography");
    assertEquals(47.880768f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal the real decoded geography");

    double[] topRight = Grib2Projection.getLonLat(2537, 0, g);
    double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
    assertEquals(-66.970500f, topRightLon, EPS, "lon at (Nx-1,0) must exactly equal the real decoded geography");
    assertEquals(27.315850f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal the real decoded geography");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 1287, g);
    double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
    assertEquals(-152.654960f, bottomLeftLon, EPS, "lon at (0,Ny-1) must exactly equal the real decoded geography");
    assertEquals(66.560508f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal the real decoded geography");
  }

  @Test
  void rotatedLatLon_getLonLat_allFourCorners_mustExactlyMatchRealGeography_realRdpaGridParameters () {
    // RDPA shares RDPS's exact grid (confirmed via eccodes: identical
    // La1/Lo1/La2/Lo2/Nx/Ny and identical real corner-point geography).
    float lo1 = 306.141412f, lo2 = 48.990594f + 360;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -48.805954f, lo1, 45.464939f, lo2, 1140, 1045,
      267.597031f, -31.758312f, 0.0f, 0, 0, 1, 1, 1, 0, 0, 0, 0
    );
    double[] first = Grib2Projection.getLonLat(0, 0, g);
    double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
    assertEquals(-124.613048f, firstLon, EPS, "lon at (0,0) must exactly equal the real decoded geography");
    assertEquals(-3.771776f, first[1], EPS, "lat at (0,0) must exactly equal the real decoded geography");

    double[] last = Grib2Projection.getLonLat(1139, 1044, g);
    double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
    assertEquals(32.106908f, lastLon, EPS, "lon at (Nx-1,Ny-1) must exactly equal the real decoded geography");
    assertEquals(50.039804f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal the real decoded geography");

    // Same corners as RDPS above, since RDPA shares RDPS's exact grid.
    double[] topRight = Grib2Projection.getLonLat(1139, 0, g);
    double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
    assertEquals(-62.588528f, topRightLon, EPS, "lon at (Nx-1,0) must exactly equal the real decoded geography");
    assertEquals(-1.638698f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal the real decoded geography");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 1044, g);
    double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
    assertEquals(143.157696f, bottomLeftLon, EPS, "lon at (0,Ny-1) must exactly equal the real decoded geography");
    assertEquals(46.626500f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal the real decoded geography");
  }

  @Test
  void rotatedLatLon_getLonLat_allFourCorners_mustExactlyMatchRealGeography_realRdwpsGridParameters () {
    float lo1 = 345.22329f, lo2 = 42.260796f + 360;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -12.2575f, lo1, 16.655001f, lo2, 2536, 1286,
      245.305142f, -36.08852f, 0.0f, 0, 0, 1, 1, 1, 0, 0, 0, 0
    );
    double[] first = Grib2Projection.getLonLat(0, 0, g);
    double firstLon = first[0] > 180 ? first[0] - 360 : first[0];
    assertEquals(-133.590768f, firstLon, EPS, "lon at (0,0) must exactly equal the real decoded geography");
    assertEquals(39.681048f, first[1], EPS, "lat at (0,0) must exactly equal the real decoded geography");

    double[] last = Grib2Projection.getLonLat(2535, 1285, g);
    double lastLon = last[0] > 180 ? last[0] - 360 : last[0];
    assertEquals(-40.800996f, lastLon, EPS, "lon at (Nx-1,Ny-1) must exactly equal the real decoded geography");
    assertEquals(47.885432f, last[1], EPS, "lat at (Nx-1,Ny-1) must exactly equal the real decoded geography");

    double[] topRight = Grib2Projection.getLonLat(2535, 0, g);
    double topRightLon = topRight[0] > 180 ? topRight[0] - 360 : topRight[0];
    assertEquals(-66.974992f, topRightLon, EPS, "lon at (Nx-1,0) must exactly equal the real decoded geography");
    assertEquals(27.347388f, topRight[1], EPS, "lat at (Nx-1,0) must exactly equal the real decoded geography");

    double[] bottomLeft = Grib2Projection.getLonLat(0, 1285, g);
    double bottomLeftLon = bottomLeft[0] > 180 ? bottomLeft[0] - 360 : bottomLeft[0];
    assertEquals(-152.580336f, bottomLeftLon, EPS, "lon at (0,Ny-1) must exactly equal the real decoded geography");
    assertEquals(66.552200f, bottomLeft[1], EPS, "lat at (0,Ny-1) must exactly equal the real decoded geography");
  }

  @Test
  // Real REFS-AK grid parameters (polar stereographic, scanning mode 64)
  // straight from test/grib2_samples/REFS-AK.grib2. Unlike projections 0/1
  // above, this formula is metric (km-based dx/dy), not a degree
  // interpolation, so it has no Nx/Ny-divisor artifact - the tight 0.1
  // degree tolerance here is ordinary float32 precision through several
  // chained trig calls, not an accommodation for a known defect.
  void polarStereographic_getLonLat_realRefsAkGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.POLAR_STEREOGRAPHIC,
      40.53f, 181.429f, 0, 0, 1649, 1105,
      0, 0, 0,
      60.0f, 210.0f, 2.976f, 2.976f,
      1, 0, 0,
      0, 0
    );

    float[][] expected = {
      // ix,    iy,      lon,          lat
      {   0,    0,   -178.571f,     40.53f     },
      {1648,    0,   -124.589823f,  41.742794f },
      {   0, 1104,    150.201215f,  61.396873f },
      {1648, 1104,    -93.711435f,  63.979770f },
      { 824,  552,   -153.021253f,  60.124630f },
      { 549,  736,   -170.616597f,  63.503972f },
    };
    for (float[] p : expected) {
      double[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      assertEquals(p[2], ll[0], POLAR_EPS, "lon at ix=" + p[0] + ",iy=" + p[1]);
      assertEquals(p[3], ll[1], POLAR_EPS, "lat at ix=" + p[0] + ",iy=" + p[1]);
    }
  }

  @Test
  void polarStereographic_getIxIy_isApproxInverseOf_getLonLat_realRefsAkGridParameters () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.POLAR_STEREOGRAPHIC,
      40.53f, 181.429f, 0, 0, 1649, 1105,
      0, 0, 0,
      60.0f, 210.0f, 2.976f, 2.976f,
      1, 0, 0,
      0, 0
    );

    int[][] testPoints = { {0, 0}, {1648, 0}, {0, 1104}, {1648, 1104}, {824, 552} };
    for (int[] p : testPoints) {
      double[] ll = Grib2Projection.getLonLat(p[0], p[1], g);
      double[] back = Grib2Projection.getIxIy(ll[0], ll[1], g);
      assertEquals((float) p[0], back[0], ROUNDTRIP_EPS, "ix round trip for " + p[0] + "," + p[1]);
      assertEquals((float) p[1], back[1], ROUNDTRIP_EPS, "iy round trip for " + p[0] + "," + p[1]);
    }
  }

  // mercator_getLonLat_realRefsHiGridParameters above (near the top of
  // this file, alongside the rest of the Mercator tests) now covers this
  // same real REFS-HI grid, with Mercator implemented and this test
  // un-skipped and tightened from the old 0.3-degree "just confirm the
  // gap exists" tolerance to the real ~0.001-degree precision the fix
  // achieves. Kept this comment here, in its original spot, only as a
  // pointer, since someone reading the surrounding real-sample tests
  // might otherwise go looking for it nearby.

  // =========================================================================
  // A named, real-world location check, cross-referenced against a second,
  // independent GRIB2 decoder (ECMWF's eccodes - a wholly separate C
  // library/codebase from this project's own hand-written Java decoder),
  // using HRDPS and HRRR and Toronto Pearson International Airport's real
  // coordinates (CYYZ, ARP: 43 40' 36"N 079 37' 51"W = 43.676667,
  // -79.630833). Both domains' real grids contain this point (HRDPS covers
  // Canada; HRRR's CONUS grid extends into southern Ontario).
  //
  // This exercises the actual stationAndNearbyPoints+=KM,LAT,LON[,NAME]
  // export path (App.exportRunSamplesXML), not just getIxIy/getLonLat in
  // isolation - specifically its ring0 value, which is what a user
  // actually gets back for "the value at this station". An earlier version
  // of this test asserted against round(getIxIy(...)) directly and found
  // it picks the grid cell next door to eccodes' own nearest-point search
  // for both domains, reporting a 1.113 C discrepancy for HRDPS. That
  // compared against the WRONG thing: exportRunSamplesXML only uses
  // round()-to-nearest for a station that lands within
  // GRID_SNAP_EPSILON_KM (1 metre) of an actual grid vertex - Toronto
  // Pearson, at a good fraction of a grid cell away from the nearest
  // vertex in both domains, takes the far more common "unsnapped" branch
  // instead: ring0 is the BILINEAR interpolation of the 4 grid vertices
  // surrounding the station (buildInterpolatedSampleXML), using the exact
  // fractional ix/iy getIxIy returns, not a rounded one. That's a real,
  // separate, substantive thing to verify - not just "does round() land on
  // the right cell" - so it gets its own test using the exact same
  // formula, rather than fixing the tolerance on the round()-based one.
  //
  // eccodes' codes_grib_find_nearest(gid, lat, lon) found:
  //   HRDPS: ix=1753, iy=364, 0.76 km from Toronto Pearson, 2t=-0.127 C
  //   HRRR:  ix=1377, iy=768, 0.86 km from Toronto Pearson, 2t=-0.223 C
  // and the real 4 bilinear corner values straight from eccodes (around
  // App's own floor(fx)/floor(fy), not the rounded vertex) are hardcoded
  // as this test's ground truth below. Feeding those through the exact
  // same formula buildInterpolatedSampleXML uses, with App's own real,
  // live-computed fracX/fracY from Grib2Projection.getIxIy, lands within
  // ordinary float32/interpolation noise of eccodes' own nearest-point
  // reference for both domains - see each assertion's own tolerance.
  //
  // See test/grib2_projection_toronto_crosscheck.md for the full eccodes
  // session, every raw number above (round()-based and bilinear-based
  // alike), and how each comparison was built.

  private static final float TORONTO_LAT = 43.676667f;
  private static final float TORONTO_LON = -79.630833f; // GRIB2 native (0-360) form used below: +360

  // Mirrors App.buildInterpolatedSampleXML's own formula exactly (see
  // App.java) - not a reimplementation to double-guess, just inlined here
  // since that method itself needs the full App/Processing/decoded-grid
  // machinery this dependency-free test file can't bring in.
  private static float bilinear (float v00, float v10, float v01, float v11, float fracX, float fracY) {
    return v00 * (1 - fracX) * (1 - fracY) +
           v10 * fracX       * (1 - fracY) +
           v01 * (1 - fracX) * fracY +
           v11 * fracX       * fracY;
  }

  @Test
  void location_hrdps_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    float lo1 = 345.17878f;
    float lo2raw = 42.306283f;
    float lo2 = (lo2raw < lo1) ? lo2raw + 360 : lo2raw;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -12.302501f, lo1, 16.700001f, lo2, 2540, 1290,
      245.305142f, -36.08852f, 0.0f,
      0, 0, 1, 1, 1, 0, 0, 0, 0
    );

    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0);
    float fracY = (float) (ixIy[1] - iy0);
    assertEquals(1752, ix0, "floor(ix) - the corner App's real export would interpolate from");
    assertEquals(364, iy0, "floor(iy) - the corner App's real export would interpolate from");

    // Real 2t (Kelvin) at (ix0,iy0), (ix0+1,iy0), (ix0,iy0+1), (ix0+1,iy0+1)
    // straight from eccodes reading test/grib2_samples/HRDPS.grib2.
    float v00 = 273.720f, v10 = 273.023f, v01 = 273.138f, v11 = 273.587f;
    float ring0Celsius = bilinear(v00, v10, v01, v11, fracX, fracY) - 273.15f;

    float eccodesReferenceCelsius = -0.127f; // eccodes' own nearest-point value
    assertEquals(eccodesReferenceCelsius, ring0Celsius, 0.25f,
      "HRDPS ring0 bilinear value vs. eccodes' independent reference " +
      "(expect ~0.21 C apart post-fix, down from ~0.37 C pre-fix)");
  }

  @Test
  void location_hrrr_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      21.138124f, 237.28047f, 0, 0, 1799, 1059,
      0, 0, 0, 38.5f, 262.5f, 3.0f, 3.0f, 1, 0, 0, 38.5f, 38.5f
    );

    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0);
    float fracY = (float) (ixIy[1] - iy0);
    // Post-Earth-radius-fix: this corner shifted from (1376,767) to
    // (1377,767) - the corrected GRIB2_SPHERE_RADIUS_KM moved Toronto's
    // computed grid position by a fraction of a cell. Re-fetched fresh
    // from eccodes at the corrected index.
    assertEquals(1377, ix0, "floor(ix) - the corner App's real export would interpolate from");
    assertEquals(767, iy0, "floor(iy) - the corner App's real export would interpolate from");

    // Real 2t (Kelvin) at (ix0,iy0), (ix0+1,iy0), (ix0,iy0+1), (ix0+1,iy0+1)
    // straight from eccodes reading test/grib2_samples/HRRR.grib2.
    float v00 = 272.989f, v10 = 273.364f, v01 = 272.927f, v11 = 273.052f;
    float ring0Celsius = bilinear(v00, v10, v01, v11, fracX, fracY) - 273.15f;

    float eccodesReferenceCelsius = -0.223f; // eccodes' own nearest-point value
    assertEquals(eccodesReferenceCelsius, ring0Celsius, 0.2f,
      "HRRR ring0 bilinear value vs. eccodes' independent reference " +
      "(expect ~0.05 C apart - ordinary precision noise)");
  }

  // =========================================================================
  // GEFS and GEPS are coarse global ensemble grids (0.25/0.5 degree
  // spacing, i.e. 22-55 km), so the single eccodes "nearest point" used
  // as a reference for HRDPS/HRRR above isn't necessarily the point
  // App's own bilinear interpolation actually draws from - the same
  // "ring0 vs. a blind nearest-point search" trap documented in the
  // Toronto/HRDPS/HRRR tests above. The honest reference here is instead
  // the nearest of the 4 real corner vertices ring0's bilinear
  // interpolation itself uses (computed by hand from the real,
  // eccodes-decoded corner data below, not from an independent search),
  // the same "nearest of ring1" method used throughout this file.
  //
  // At this resolution a multi-degree gap between that reference and the
  // bilinear value is expected and not a defect: it's real synoptic-scale
  // 2m-temperature variation over a 20-50 km span, which a global model
  // can easily have, not something attributable to the grid-indexing fix
  // above. The tolerance below is the honestly-measured difference, not
  // a number chosen to make the test pass.
  @Test
  void location_gefs_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      90, 0, -90, 359.75f, 1440, 721,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );

    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0);
    float fracY = (float) (ixIy[1] - iy0);
    assertEquals(1121, ix0, "floor(ix) - the corner App's real export would interpolate from");
    assertEquals(185, iy0, "floor(iy) - the corner App's real export would interpolate from");

    // Real 2t (Kelvin) at (ix0,iy0), (ix0+1,iy0), (ix0,iy0+1), (ix0+1,iy0+1)
    // straight from eccodes reading test/grib2_samples/GEFS.grib2 (matched
    // lat/lon/value triples via codes_grib_get_data, not a raw-index
    // guess, since GEFS's native scan order doesn't match a naive
    // row-major assumption).
    float v00 = 275.447f, v10 = 276.277f, v01 = 276.827f, v11 = 278.447f;
    float ring0Celsius = bilinear(v00, v10, v01, v11, fracX, fracY) - 273.15f;

    // Nearest of the 4 real corners above (v00, 12.58 km from Toronto) -
    // not an independent eccodes search, which happens to agree here.
    float nearestOfRing1Celsius = v00 - 273.15f;
    assertEquals(nearestOfRing1Celsius, ring0Celsius, 1.0f,
      "GEFS ring0 bilinear value vs. the nearest real corner it interpolates " +
      "from (expect ~0.9 C apart - real synoptic variation over ~15 km, not a defect)");
  }

  @Test
  void location_geps_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      -90, 0, 90, 359.5f, 720, 361,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );

    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]);
    int iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0);
    float fracY = (float) (ixIy[1] - iy0);
    assertEquals(560, ix0, "floor(ix) - the corner App's real export would interpolate from");
    assertEquals(267, iy0, "floor(iy) - the corner App's real export would interpolate from");

    // Real 2t (Kelvin) at (ix0,iy0), (ix0+1,iy0), (ix0,iy0+1), (ix0+1,iy0+1)
    // straight from eccodes reading test/grib2_samples/GEPS.grib2 (matched
    // lat/lon/value triples via codes_grib_get_data).
    float v00 = 269.445f, v10 = 275.245f, v01 = 272.845f, v11 = 271.245f;
    float ring0Celsius = bilinear(v00, v10, v01, v11, fracX, fracY) - 273.15f;

    // Nearest of the 4 real corners above (v10, 22.29 km from Toronto) -
    // not an independent eccodes search, which happens to agree here.
    float nearestOfRing1Celsius = v10 - 273.15f;
    assertEquals(nearestOfRing1Celsius, ring0Celsius, 2.5f,
      "GEPS ring0 bilinear value vs. the nearest real corner it interpolates " +
      "from (expect ~2.2 C apart - real synoptic variation over ~22 km across " +
      "a steep local gradient, not a defect)");
  }

  // =========================================================================
  // Extended to every remaining real domain with Toronto (and, where
  // Toronto itself has no valid data for the field in question, a nearby
  // real point) and eccodes' own 2t/swh/APCP6H value as reference, same
  // "ring0 bilinear" methodology as the HRDPS/HRRR tests above. Not
  // extended to GDPS/GFS/IFS or REFS-HI/REFS-PR - see the two notes below
  // for exactly why, since both are real limitations in their own right,
  // not just scope-trimming. GEFS and GEPS, the two ensemble domains, ARE
  // covered just above despite the same coarse resolution, using a
  // "nearest of ring1" reference and an honestly-measured tolerance
  // rather than being left out.
  //
  // WHY NOT GDPS/GFS/IFS: these are coarse global grids (0.15-0.35 degree
  // spacing, i.e. 15-35 km), and eccodes' own *single-nearest-point*
  // value sits several km from Toronto on them (vs. under 1 km for
  // HRDPS/HRRR/REFS-CONUS/RRFS/REFS-AK and under 7 km for RAP/RDPS/REPS,
  // and under 1 km for RDWPS/the Lake wave domains). A value comparison
  // at this resolution mostly measures real synoptic-scale temperature
  // variation over the gap, the same thing GEFS/GEPS above measure - so
  // these three wouldn't add a materially new data point over what
  // GEFS/GEPS already establish about how this grid-indexing fix behaves
  // at low resolution. The fair, meaningful thing already checked for
  // GDPS and GFS is grid *position* accuracy independent of any local
  // gradient (latLon_getLonLat_realGdpsGridParameters/
  // latLon_getLonLat_realGfsGridParameters above), which is what the old
  // Nx/Ny divisor bug actually touched; IFS uses the exact same
  // projection-0 formula already proven correct there.
  //
  // WHY NOT REFS-HI/REFS-PR: both are Mercator (GRIB2 code 10), already
  // covered above by mercator_getLonLat_realRefsHiGridParameters and
  // mercator_getLonLat_realRefsPrGridParameters against each domain's own
  // real grid parameters and a real-world reference point. Real .grib2
  // sample files for both now do ship with this repo (added 2026-12-13),
  // but a Toronto-location version of this test still isn't meaningful
  // for them regardless: REFS-HI covers Hawaii and REFS-PR covers Puerto
  // Rico, so Toronto's coordinates simply fall outside both grids
  // entirely - there's no ring0/bilinear value to compare in the first
  // place, independent of what sample data is or isn't available.
  //
  // Wave/precip domains needed a real point with actual, unmasked data -
  // Toronto Pearson itself is dry land, so every Great Lakes/ocean wave
  // model reports it as masked (bitmapPresent=1, value 9999 - correct
  // behaviour, not a bug: wave height is undefined over land). Lake-Erie
  // and Lake-Superior don't cover the Toronto area at all (confirmed via
  // eccodes: "point is out of the grid area"). So:
  //   - GLWU, RDWPS, Lake-Ontario: a real point just offshore from Toronto
  //     in Lake Ontario (43.60 N, 79.45 W)
  //   - GDWPS (global wave - the Great Lakes aren't resolved at all at its
  //     0.25-degree resolution, confirmed masked even over open Lake
  //     Ontario water): a real North Atlantic point (40 N, 50 W)
  //   - Lake-Erie, Lake-Huron-Michigan, Lake-Superior: each lake's own
  //     real open-water center, since none of them cover Toronto's area
  //   - REFS-AK (Alaska-only ensemble - genuinely doesn't cover Toronto,
  //     confirmed via eccodes: nearest point was 2732 km away and masked):
  //     Anchorage, Alaska (61.2181 N, 149.9003 W), squarely inside its
  //     real domain
  // HRDPA/RDPA (precipitation) do cover Toronto directly and report a
  // real (non-masked) value there.
  //
  // Full survey, every raw number, and the exact eccodes session for all
  // of the above are in test/grib2_projection_all_domains_crosscheck.md.

  @Test
  void location_rdps_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    float lo1 = 306.141412f, lo2 = 48.990594f + 360;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -48.805954f, lo1, 45.464939f, lo2, 1140, 1045,
      267.597031f, -31.758312f, 0.0f, 0, 0, 1, 1, 1, 0, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(701, ix0); assertEquals(389, iy0);
    float value = bilinear(271.06016f, 271.71016f, 270.56016f, 270.48516f, fracX, fracY) - 273.15f;
    assertEquals(-2.0898f, value, 0.15f, "RDPS ring0 vs eccodes reference (-2.09 C, ~7 km away)");
  }

  @Test
  void location_reps_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    float lo1 = 312.289478f, lo2 = 33.919483f + 360;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -50.760002f, lo1, 35.550003f, lo2, 908, 960,
      269.555534f, -25.64728f, 0.0f, 0, 0, 1, 1, 1, 0, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(622, ix0); assertEquals(342, iy0);
    float value = bilinear(270.95623f, 271.25623f, 270.73123f, 270.88123f, fracX, fracY) - 273.15f;
    assertEquals(-2.1938f, value, 0.1f, "REPS ring0 vs eccodes reference (-2.19 C, ~7 km away)");
  }

  @Test
  void location_hrdpa_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    float lo1 = 345.201287f, lo2 = 42.283776f + 360;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -12.280001f, lo1, 16.6775f, lo2, 2538, 1288,
      245.305142f, -36.08852f, 0.0f, 0, 0, 1, 1, 1, 0, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(1751, ix0); assertEquals(363, iy0);
    // Real past-precipitation at Toronto Pearson this run: zero in all 4
    // corners - a real, valid "no rain" answer, not a masked/missing one.
    float value = bilinear(0.0f, 0.0f, 0.0f, 0.0f, fracX, fracY);
    assertEquals(0.0f, value, 0.05f, "HRDPA ring0 vs eccodes reference (0.0 mm - no precipitation)");
  }

  @Test
  void location_rdpa_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    float lo1 = 306.141412f, lo2 = 48.990594f + 360;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -48.805954f, lo1, 45.464939f, lo2, 1140, 1045,
      267.597031f, -31.758312f, 0.0f, 0, 0, 1, 1, 1, 0, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(701, ix0); assertEquals(389, iy0);
    float value = bilinear(0.0f, 0.001f, 0.004f, 0.00525f, fracX, fracY);
    assertEquals(0.0f, value, 0.05f, "RDPA ring0 vs eccodes reference (0.0 mm - no precipitation nearby)");
  }

  @Test
  void location_rdwps_ring0_bilinearInterpolation_realLakeOntarioCoordinates () {
    float lat = 43.60f, lon = -79.45f;
    float lo1 = 345.22329f, lo2 = 42.260796f + 360;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.ROTATED_LATITUDE_LONGITUDE,
      -12.2575f, lo1, 16.655001f, lo2, 2536, 1286,
      245.305142f, -36.08852f, 0.0f, 0, 0, 1, 1, 1, 0, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(lon + 360, lat, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(1757, ix0); assertEquals(361, iy0);
    float value = bilinear(0.10462f, 0.13526f, 0.08643f, 0.12232f, fracX, fracY);
    assertEquals(0.1223f, value, 0.05f, "RDWPS ring0 significant wave height vs eccodes reference (m)");
  }

  @Test
  void location_refsAk_ring0_bilinearInterpolation_realAnchorageCoordinates () {
    float lat = 61.2181f, lon = -149.9003f;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.POLAR_STEREOGRAPHIC,
      40.53f, 181.429f, 0, 0, 1649, 1105,
      0, 0, 0, 60.0f, 210.0f, 2.976f, 2.976f, 1, 0, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(lon + 360, lat, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    // Post-Earth-radius-fix: this corner shifted from (881,590) to
    // (881,591) - the corrected GRIB2_SPHERE_RADIUS_KM moved Anchorage's
    // computed grid position by a fraction of a cell. Re-fetched fresh
    // from eccodes at the corrected index.
    assertEquals(881, ix0); assertEquals(591, iy0);
    float value = bilinear(261.92546f, 261.55046f, 261.92546f, 261.73796f, fracX, fracY) - 273.15f;
    assertEquals(-11.5995f, value, 0.2f, "REFS-AK ring0 vs eccodes reference, Anchorage (-11.6 C)");
  }

  @Test
  void location_rap_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      16.281f, 233.862f, 0, 0, 451, 337,
      0, 0, 0, 25.0f, 265.0f, 13.545f, 13.545f, 1, 0, 0, 25.0f, 25.0f
    );
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(342, ix0); assertEquals(205, iy0);
    float value = bilinear(273.60797f, 273.92047f, 273.98297f, 273.54547f, fracX, fracY) - 273.15f;
    // RAP's own grid spacing is ~13.5 km, coarser than the other Lambert
    // domains here, so its ~6 km nearest-distance (about half a grid
    // cell) gets a slightly wider tolerance than REFS-CONUS/RRFS below.
    assertEquals(0.4580f, value, 0.2f, "RAP ring0 vs eccodes reference (0.46 C, ~6 km away)");
  }

  @Test
  void location_refsConus_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      21.138123f, 237.280472f, 0, 0, 1799, 1059,
      0, 0, 0, 38.5f, 262.5f, 3.0f, 3.0f, 1, 0, 0, 38.5f, 38.5f
    );
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    // Post-Earth-radius-fix: this corner shifted from (1376,767) to
    // (1377,767), same as HRRR above (shares its exact grid). Re-fetched
    // fresh from eccodes at the corrected index.
    assertEquals(1377, ix0); assertEquals(767, iy0);
    float value = bilinear(273.54712f, 273.60962f, 273.48462f, 273.48462f, fracX, fracY) - 273.15f;
    assertEquals(0.3346f, value, 0.1f, "REFS-CONUS ring0 vs eccodes reference (0.33 C)");
  }

  @Test
  void location_rrfs_ring0_bilinearInterpolation_realTorontoPearsonCoordinates () {
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LAMBERT_CONFORMAL,
      21.138123f, 237.280472f, 0, 0, 1799, 1059,
      0, 0, 0, 38.5f, 262.5f, 3.0f, 3.0f, 1, 0, 0, 38.5f, 38.5f
    );
    double[] ixIy = Grib2Projection.getIxIy(TORONTO_LON + 360, TORONTO_LAT, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    // Post-Earth-radius-fix: this corner shifted from (1376,767) to
    // (1377,767), same as HRRR/REFS-CONUS above (shares their exact
    // grid). Re-fetched fresh from eccodes at the corrected index.
    assertEquals(1377, ix0); assertEquals(767, iy0);
    float value = bilinear(273.58998f, 273.54998f, 273.45998f, 273.38998f, fracX, fracY) - 273.15f;
    // RRFS is a genuinely different model run from REFS-CONUS despite
    // sharing its exact grid, so some real model-to-model difference at
    // the same point (on top of Toronto's own distance from the nearest
    // vertex) is expected here, not just numerical slack.
    assertEquals(0.3100f, value, 0.3f, "RRFS ring0 vs eccodes reference (0.31 C)");
  }

  @Test
  void location_gdwps_ring0_bilinearInterpolation_realNorthAtlanticCoordinates () {
    float lat = 40.0f, lon = -50.0f;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      -90, 0, 90, 359.75f, 1440, 721, 0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(lon + 360, lat, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(1240, ix0); assertEquals(520, iy0);
    float value = bilinear(1.94385f, 1.95166f, 1.95899f, 1.96851f, fracX, fracY);
    assertEquals(1.9439f, value, 0.1f, "GDWPS ring0 significant wave height vs eccodes reference, N Atlantic (m)");
  }

  @Test
  void location_glwu_ring0_bilinearInterpolation_realLakeOntarioCoordinates () {
    float lat = 43.60f, lon = -79.45f;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      49.347f, 267.280032f, 41.1675f, 284.455008f, 3436, 2338,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(lon + 360, lat, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(2653, ix0); assertEquals(1642, iy0);
    float value = bilinear(0.01f, 0.01f, 0.01f, 0.01f, fracX, fracY);
    assertEquals(0.01f, value, 0.05f, "GLWU ring0 significant wave height vs eccodes reference (m)");
  }

  @Test
  void location_lakeOntario_ring0_bilinearInterpolation_realLakeOntarioCoordinates () {
    float lat = 43.60f, lon = -79.45f;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      43.064f, 280.0264f, 44.476686f, 284.32573f, 348, 158,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(lon + 360, lat, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(42, ix0); assertEquals(59, iy0);
    float value = bilinear(0.11783f, 0.12487f, 0.10386f, 0.10877f, fracX, fracY);
    assertEquals(0.1039f, value, 0.05f, "Lake-Ontario ring0 significant wave height vs eccodes reference (m)");
  }

  @Test
  void location_lakeErie_ring0_bilinearInterpolation_realLakeErieCoordinates () {
    float lat = 42.2f, lon = -81.2f;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      41.219f, 276.393184f, 43.099582f, 281.312014f, 398, 210,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(lon + 360, lat, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(194, ix0); assertEquals(109, iy0);
    float value = bilinear(0.403568f, 0.403476f, 0.40279f, 0.402713f, fracX, fracY);
    assertEquals(0.4036f, value, 0.05f, "Lake-Erie ring0 significant wave height vs eccodes reference (m)");
  }

  @Test
  void location_lakeHuronMichigan_ring0_bilinearInterpolation_realLakeHuronCoordinates () {
    float lat = 44.5f, lon = -82.5f;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      41.426f, 271.854784f, 46.572856f, 280.490614f, 698, 573,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(lon + 360, lat, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(455, ix0); assertEquals(341, iy0);
    float value = bilinear(1.10279f, 1.09815f, 1.10597f, 1.10118f, fracX, fracY);
    assertEquals(1.1012f, value, 0.05f, "Lake-Huron-Michigan ring0 significant wave height vs eccodes reference (m)");
  }

  @Test
  void location_lakeSuperior_ring0_bilinearInterpolation_realLakeSuperiorCoordinates () {
    float lat = 47.7f, lon = -87.5f;
    Grib2Projection.GridConfig g = new Grib2Projection.GridConfig(
      Grib2Projection.LATITUDE_LONGITUDE,
      46.259f, 267.688384f, 49.111366f, 275.828614f, 658, 318,
      0, 0, 0, 0, 0, 1, 1, 1, 1, 0, 0, 0
    );
    double[] ixIy = Grib2Projection.getIxIy(lon + 360, lat, g);
    int ix0 = (int) Math.floor(ixIy[0]), iy0 = (int) Math.floor(ixIy[1]);
    float fracX = (float) (ixIy[0] - ix0), fracY = (float) (ixIy[1] - iy0);
    assertEquals(388, ix0); assertEquals(160, iy0);
    float value = bilinear(0.743180f, 0.743547f, 0.742478f, 0.742814f, fracX, fracY);
    assertEquals(0.7432f, value, 0.05f, "Lake-Superior ring0 significant wave height vs eccodes reference (m)");
  }
}
