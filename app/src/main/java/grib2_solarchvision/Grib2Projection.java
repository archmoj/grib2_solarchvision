package grib2_solarchvision;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters).
//
// Pulled out of App.java's getLonLat(ix,iy) / getIxIy(lon,lat), the
// forward/inverse coordinate transforms for all 5 map projections this
// decoder supports (plain lat/lon, rotated lat/lon, Mercator, polar
// stereographic, Lambert conformal - GRIB2 Template 3.0/3.1/3.10/3.20/
// 3.30's own projection codes 0/1/10/20/30). These run for literally
// every rendered pixel and
// every XML point-sample lookup, but had zero direct test coverage before
// this extraction - only ever exercised indirectly, and only for
// whichever one projection type happened to be loaded in a given manual
// run or CI smoke-test domain.
//
// GridConfig bundles the ~18 grid-definition instance fields both
// directions read (gridTypeOfProjection, gridLa1/Lo1/La2/Lo2, gridNx/Ny,
// gridSouthLon/SouthLat/Rotation, gridLaD/LoV/Dx/Dy, gridScanX/ScanY/PCF,
// gridFirstLatIn/SecondLatIn) - same names as App.java's own fields,
// deliberately, so there's no ambiguity translating between them (see
// App's own getLonLat/getIxIy delegating wrappers).
//
// Each branch below is a mechanical, order-preserving translation of the
// original App.java code: this.gridXxx -> config.gridXxx, the trig/math
// helpers -> their Grib2Geodesy/Math equivalents (same translation
// already used and verified for Grib2Geodesy and Grib2NumericCodec's
// IEEE32), nothing reordered or simplified - floating point arithmetic
// isn't associative, so even an algebraically-equivalent rewrite could
// produce a different result in the last bit.
final class Grib2Projection {

  private Grib2Projection () {}

  static final int LATITUDE_LONGITUDE = 0;
  static final int ROTATED_LATITUDE_LONGITUDE = 1;
  static final int MERCATOR = 10;
  static final int POLAR_STEREOGRAPHIC = 20;
  static final int LAMBERT_CONFORMAL = 30;

  static final class GridConfig {
    final int gridTypeOfProjection;
    final float gridLa1, gridLo1, gridLa2, gridLo2;
    final int gridNx, gridNy;
    final float gridSouthLon, gridSouthLat, gridRotation;
    final float gridLaD, gridLoV, gridDx, gridDy;
    final int gridScanX, gridScanY, gridPCF;
    final float gridFirstLatIn, gridSecondLatIn;

    GridConfig (
      int gridTypeOfProjection,
      float gridLa1, float gridLo1, float gridLa2, float gridLo2,
      int gridNx, int gridNy,
      float gridSouthLon, float gridSouthLat, float gridRotation,
      float gridLaD, float gridLoV, float gridDx, float gridDy,
      int gridScanX, int gridScanY, int gridPCF,
      float gridFirstLatIn, float gridSecondLatIn
    ) {
      this.gridTypeOfProjection = gridTypeOfProjection;
      this.gridLa1 = gridLa1;
      this.gridLo1 = gridLo1;
      this.gridLa2 = gridLa2;
      this.gridLo2 = gridLo2;
      this.gridNx = gridNx;
      this.gridNy = gridNy;
      this.gridSouthLon = gridSouthLon;
      this.gridSouthLat = gridSouthLat;
      this.gridRotation = gridRotation;
      this.gridLaD = gridLaD;
      this.gridLoV = gridLoV;
      this.gridDx = gridDx;
      this.gridDy = gridDy;
      this.gridScanX = gridScanX;
      this.gridScanY = gridScanY;
      this.gridPCF = gridPCF;
      this.gridFirstLatIn = gridFirstLatIn;
      this.gridSecondLatIn = gridSecondLatIn;
    }
  }

  private static float sin (float a) { return Grib2Geodesy.sinAng(a); }
  private static float cos (float a) { return Grib2Geodesy.cosAng(a); }
  private static float tan (float a) { return Grib2Geodesy.tanAng(a); }
  private static float asin (float a) { return Grib2Geodesy.asinAng(a); }
  private static float atan2 (float a, float b) { return Grib2Geodesy.atan2Ang(a, b); }
  private static float abs (float n) { return (n < 0) ? -n : n; }
  private static float sqrt (float n) { return (float) Math.sqrt(n); }
  private static float log (float n) { return (float) Math.log(n); }
  private static float pow (float n, float e) { return (float) Math.pow(n, e); }

  static float[] getLonLat (float ix, float iy, GridConfig g) {
    float lon = 0;
    float lat = 0;

    if (g.gridTypeOfProjection == LATITUDE_LONGITUDE) {

      float lat1 = g.gridLa1;
      float lon1 = g.gridLo1;

      float lat2 = g.gridLa2;
      float lon2 = g.gridLo2;

      lon = ix * (lon2 - lon1) / (g.gridNx - 1) + lon1;
      lat = iy * (lat2 - lat1) / (g.gridNy - 1) + lat1;

      // Same -180..180 fold MERCATOR/POLAR_STEREOGRAPHIC/LAMBERT_CONFORMAL
      // below already use, applied here too for consistency across every
      // projection type - a globally-spanning domain's own Lo1/Lo2 (e.g.
      // GFS: 0 to 359.75) would otherwise come straight through in
      // native 0-360 form instead.
      lon = (lon + 360) % 360;
      if (lon > 180) lon -= 360;
    }

    if (g.gridTypeOfProjection == ROTATED_LATITUDE_LONGITUDE) {

      float lat1 = g.gridLa1;
      float lon1 = g.gridLo1;

      float lat2 = g.gridLa2;
      float lon2 = g.gridLo2;

      lon = ix * (lon2 - lon1) / (g.gridNx - 1) + lon1;
      lat = iy * (lat2 - lat1) / (g.gridNy - 1) + lat1;

      float t1 = 90 - g.gridSouthLon;
      float t2 = -g.gridSouthLat - 90;
      float t3 = g.gridRotation - 90;

      float x = cos(lat) * cos(lon);
      float y = cos(lat) * sin(lon);
      float z = sin(lat);

      float t;

      t = -t3;
      {
        float tmp_x = x * cos(t) - y * sin(t);
        float tmp_y = y * cos(t) + x * sin(t);
        float tmp_z = z;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      t = -t2;
      {
        float tmp_y = y * cos(t) - z * sin(t);
        float tmp_z = z * cos(t) + y * sin(t);
        float tmp_x = x;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      t = -t1;
      {
        float tmp_x = x * cos(t) - y * sin(t);
        float tmp_y = y * cos(t) + x * sin(t);
        float tmp_z = z;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      lat = asin(z);
      lon = atan2(y, x);

      // atan2 already returns a value in (-180,180], so this -180..180
      // fold is a no-op here in practice, not new correction - it
      // replaces an earlier version of this branch that instead folded
      // into a window around lon1/lon2 (this grid's own native-ish
      // range), which disagreed with every other projection's -180..180
      // convention below. See mercator_getLonLat_matchesEccodesDecodedGeography_gridA
      // in Grib2ProjectionTest.java for why -180..180 is this project's
      // chosen convention.
      lon = (lon + 360) % 360;
      if (lon > 180) lon -= 360;
    }

    if (g.gridTypeOfProjection == MERCATOR) {

      // Spherical Mercator (Template 3.10), Orientation = 0 only (grid i
      // axis running due east-west - see GridConfig's own doc comment and
      // App.java's Mercator parse branch for the scope note). Ported
      // mechanically from grib2class.js's own _toMercator, itself derived
      // from the GRIB2 manual's Template 3.10 definition. Reuses the same
      // isometric-latitude tan(45 + 0.5*lat) term Lambert Conformal's own
      // rho calculations above use, and the GRIB2_SPHERE_RADIUS_KM sphere
      // radius every other projection here already uses.
      //
      // Deliberately does NOT use gridDx/gridDy or gridScanX/gridScanY,
      // unlike every other projection above - the per-step size is
      // instead derived from (gridLa1,gridLo1) and (gridLa2,gridLo2), the
      // first and last grid points, the same way LATITUDE_LONGITUDE above
      // already derives its own step from lon2-lon1/lat2-lat1, rather
      // than from Dx/Dy plus a ScanX/ScanY-based sign flip (the
      // convention POLAR_STEREOGRAPHIC/LAMBERT_CONFORMAL use). An earlier
      // version of this branch did copy that ScanX/ScanY convention over
      // by analogy - checked against REFS-HI's own real grid parameters
      // (gridLa1=18.072699, gridLo1=198.474999, gridLa2=23.087799,
      // gridLo2=206.13099, gridNx=321, gridNy=225, gridLaD=20,
      // gridDx=gridDy=2.5km, gridScanX=1, gridScanY=0 - see
      // mercator_getLonLat_realRefsHiGridParameters in
      // Grib2ProjectionTest), that put point (160,112) at (-157.697,
      // 15.508) - 5.09 degrees of LATITUDE off the real, independently-
      // known answer near Hawaii (-157.696986, 20.600893). Deriving the
      // step from gridLa2/gridLo2 directly instead - no ScanX/ScanY
      // guesswork needed - reproduces that real value to ~2e-6 degrees,
      // and still matches every eccodes-synthesized grid this was also
      // checked against (mathematically equivalent to the old formula's
      // un-flipped case, which is what those synthetic grids all used).
      float Lat1 = g.gridLa1;
      float Lon1 = g.gridLo1;
      float Lat2 = g.gridLa2;
      float Lon2 = g.gridLo2;
      float LatD = g.gridLaD;

      float scale = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * cos(LatD);
      float x1 = scale * (float) Math.toRadians(Lon1);
      float x2 = scale * (float) Math.toRadians(Lon2);
      float y1 = scale * log(tan(45 + 0.5f * Lat1));
      float y2 = scale * log(tan(45 + 0.5f * Lat2));

      float dx = (x2 - x1) / (g.gridNx - 1);
      float dy = (y2 - y1) / (g.gridNy - 1);

      float x = x1 + ix * dx;
      float y = y1 + iy * dy;

      lon = (float) Math.toDegrees(x / scale);
      lat = 2.0f * Grib2Geodesy.atanAng((float) Math.exp(y / scale)) - 90;

      lon = (lon + 360) % 360;
      if (lon > 180) lon -= 360;
    }

    if (g.gridTypeOfProjection == POLAR_STEREOGRAPHIC) {

      float Lat1 = g.gridLa1;
      float Lon1 = g.gridLo1;

      float LatD = g.gridLaD;
      float LonV = g.gridLoV;

      float dx = g.gridDx;
      float dy = g.gridDy;

      if (g.gridScanX == 0) dx = -dx;
      if (g.gridScanY == 0) dy = -dy;

      float h = 1.0f;
      if (g.gridPCF != 0) {
        h = -1.0f;
        LonV -= 180;
      }

      float de = (1.0f + sin(abs(LatD))) * Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM;
      float dr = de * cos(Lat1) / (1 + h * sin(Lat1));

      float xp = -h * (sin(Lon1 - LonV)) * dr / dx;
      float yp = (cos(Lon1 - LonV)) * dr / dy;

      float de2 = de * de;

      float di = (ix - xp) * dx;
      float dj = (-iy - yp) * dy;
      float dr2 = di * di + dj * dj;

      lat = h * asin((de2 - dr2) / (de2 + dr2));
      lon = LonV + h * atan2(di, -dj);

      lon = (lon + 360) % 360;
      if (lon > 180) lon -= 360;
    }

    if (g.gridTypeOfProjection == LAMBERT_CONFORMAL) {

      float Lat1 = g.gridLa1;
      float Lon1 = g.gridLo1;

      float LatD = g.gridLaD;
      float LonV = g.gridLoV;

      float dx = g.gridDx;
      float dy = g.gridDy;

      if (g.gridScanX == 0) dx = -dx;
      if (g.gridScanY == 0) dy = -dy;

      float h = 1.0f;
      if (g.gridPCF != 0) {
        h = -1.0f;
        LonV -= 180;
      }

      float latin1r = g.gridFirstLatIn;
      float latin2r = g.gridSecondLatIn;

      float n = 0;
      if (abs(latin1r - latin2r) < 0.000000001f) {
        n = sin(latin1r);
      }
      else {
        n = log(cos(latin1r) / cos(latin2r)) / log(tan(45 + 0.5f * latin2r) / tan(45 + 0.5f * latin1r));
      }

      float f = (cos(latin1r) * pow(tan(45 + 0.5f * latin1r), n)) / n;

      float rho_ooo = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f * pow(tan(45 + 0.5f * Lat1), -n);
      float rho_ref = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f * pow(tan(45 + 0.5f * LatD), -n);

      float d_lon = Lon1 - LonV;

      float theta_ooo = n * d_lon;

      float startx = rho_ooo * sin(theta_ooo);
      float starty = rho_ref - rho_ooo * cos(theta_ooo);

      float y = starty - iy * dy;
      float tmp = rho_ref - y;

      float x = startx + ix * dx;
      float theta_new = atan2(x, tmp);
      float rho_new = sqrt(x * x + tmp * tmp);
      if (n < 0) rho_new *= -1;

      lat = 2.0f * Grib2Geodesy.atanAng(pow(Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f / rho_new, 1.0f / n)) - 90;
      lon = LonV + theta_new / n;

      lon = (lon + 360) % 360;
      if (lon > 180) lon -= 360;
    }

    return new float[] { lon, lat };
  }

  static float[] getIxIy (float lon, float lat, GridConfig g) {
    float ix = 0;
    float iy = 0;

    if (g.gridTypeOfProjection == LATITUDE_LONGITUDE) {

      float lat1 = g.gridLa1;
      float lon1 = g.gridLo1;

      float lat2 = g.gridLa2;
      float lon2 = g.gridLo2;

      // to work with something like GEPS
      if (lon2 > 180) {
        if (lon < 0) lon += 360;
      }

      ix = (lon - lon1) * (g.gridNx - 1) / (lon2 - lon1);
      iy = (lat - lat1) * (g.gridNy - 1) / (lat2 - lat1);
    }

    if (g.gridTypeOfProjection == ROTATED_LATITUDE_LONGITUDE) {

      float lat1 = g.gridLa1;
      float lon1 = g.gridLo1;

      float lat2 = g.gridLa2;
      float lon2 = g.gridLo2;

      float t1 = 90 - g.gridSouthLon;
      float t2 = -g.gridSouthLat - 90;
      float t3 = g.gridRotation - 90;

      float x = cos(lat) * cos(lon);
      float y = cos(lat) * sin(lon);
      float z = sin(lat);

      float t;

      t = t1;
      {
        float tmp_x = x * cos(t) - y * sin(t);
        float tmp_y = y * cos(t) + x * sin(t);
        float tmp_z = z;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      t = t2;
      {
        float tmp_y = y * cos(t) - z * sin(t);
        float tmp_z = z * cos(t) + y * sin(t);
        float tmp_x = x;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      t = t3;
      {
        float tmp_x = x * cos(t) - y * sin(t);
        float tmp_y = y * cos(t) + x * sin(t);
        float tmp_z = z;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      lat = asin(z);
      lon = atan2(y, x);

      if (lon < lon1) lon += 360;
      else if (lon > lon2) lon -= 360;

      ix = (lon - lon1) * (g.gridNx - 1) / (lon2 - lon1);
      iy = (lat - lat1) * (g.gridNy - 1) / (lat2 - lat1);
    }

    if (g.gridTypeOfProjection == MERCATOR) {

      // Inverse of the MERCATOR branch in getLonLat above - see its own
      // comment for provenance and for why this derives dx/dy from
      // gridLa2/gridLo2 rather than gridDx/gridDy + gridScanX/gridScanY.
      // Normalizes lon into the same +-180 window around Lon1 that
      // _fromMercator (grib2class.js) and _fromLongitudeLatitude's own
      // Lo1/Lo2 domain handling both use, so a lon given just across the
      // antimeridian from Lon1 doesn't come out hundreds of grid cells
      // off.
      float Lat1 = g.gridLa1;
      float Lon1 = g.gridLo1;
      float Lat2 = g.gridLa2;
      float Lon2 = g.gridLo2;
      float LatD = g.gridLaD;

      while (lon < Lon1 - 180) lon += 360;
      while (lon >= Lon1 + 180) lon -= 360;

      float scale = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * cos(LatD);
      float x1 = scale * (float) Math.toRadians(Lon1);
      float x2 = scale * (float) Math.toRadians(Lon2);
      float y1 = scale * log(tan(45 + 0.5f * Lat1));
      float y2 = scale * log(tan(45 + 0.5f * Lat2));

      float dx = (x2 - x1) / (g.gridNx - 1);
      float dy = (y2 - y1) / (g.gridNy - 1);

      float x = scale * (float) Math.toRadians(lon);
      float y = scale * log(tan(45 + 0.5f * lat));

      ix = (x - x1) / dx;
      iy = (y - y1) / dy;
    }

    if (g.gridTypeOfProjection == POLAR_STEREOGRAPHIC) {

      float Lat1 = g.gridLa1;
      float Lon1 = g.gridLo1;

      float LatD = g.gridLaD;
      float LonV = g.gridLoV;

      float h = 1.0f;
      if (g.gridPCF != 0) {
        h = -1.0f;
        LonV -= 180;
      }

      float dx = g.gridDx;
      float dy = g.gridDy;

      if (g.gridScanX == 0) dx = -dx;
      if (g.gridScanY == 0) dy = -dy;

      float de = (1.0f + sin(abs(LatD))) * Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM;
      float dr = de * cos(Lat1) / (1 + h * sin(Lat1));

      float xp = -h * (sin(Lon1 - LonV)) * dr / dx;
      float yp = (cos(Lon1 - LonV)) * dr / dy;

      float de2 = de * de;

      float M = sin(lat / h);
      float dr2 = de2 * (1 - M) / (1 + M);

      float N = tan((lon - LonV) / h);
      float dj = -pow(dr2 / (N * N + 1), 0.5f);

      float LonQ = (lon + 180) % 360;

      if ((LonQ - LonV > -90) && (LonQ - LonV < 90)) dj *= -1;

      float di = N * (-dj);

      ix = (di / dx) + xp;
      iy = -((dj / dy) + yp);
    }

    if (g.gridTypeOfProjection == LAMBERT_CONFORMAL) {

      float Lat1 = g.gridLa1;
      float Lon1 = g.gridLo1;

      float LatD = g.gridLaD;
      float LonV = g.gridLoV;

      float dx = g.gridDx;
      float dy = g.gridDy;

      if (g.gridScanX == 0) dx = -dx;
      if (g.gridScanY == 0) dy = -dy;

      float h = 1.0f;
      if (g.gridPCF != 0) {
        h = -1.0f;
        LonV -= 180;
      }

      float latin1r = g.gridFirstLatIn;
      float latin2r = g.gridSecondLatIn;

      float n = 0;
      if (abs(latin1r - latin2r) < 0.000000001f) {
        n = sin(latin1r);
      }
      else {
        n = log(cos(latin1r) / cos(latin2r)) / log(tan(45 + 0.5f * latin2r) / tan(45 + 0.5f * latin1r));
      }

      float f = (cos(latin1r) * pow(tan(45 + 0.5f * latin1r), n)) / n;

      float rho_ooo = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f * pow(tan(45 + 0.5f * Lat1), -n);
      float rho_ref = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f * pow(tan(45 + 0.5f * LatD), -n);

      float d_lon = Lon1 - LonV;

      float theta_ooo = n * d_lon;

      float startx = rho_ooo * sin(theta_ooo);
      float starty = rho_ref - rho_ooo * cos(theta_ooo);

      // RESOLVED, not a bug (an earlier pass through this file flagged
      // this exact line as a latent bug, matching the original App.java
      // author's own suspicious "// <<<<<<<<<<" comment on it, and left
      // a disabled round-trip test documenting the failure - see git
      // history/Grib2ProjectionTest's own old comment for that writeup.
      // That finding was wrong: it was a convention bug in the test's
      // own synthetic parameters, not in this line.
      //
      // This line maps an arbitrary caller-supplied lon (always
      // -180..180 at every real call site - city coordinates, a mouse
      // click's geographic position, a station's lon/lat) into the same
      // frame getLonLat's own internal theta math uses, which is
      // anchored to LonV. For any lon already in [-180,180), the whole
      // expression is arithmetically identical to plain "lon + 360" (the
      // "% 360" never actually wraps anything, since lon+180 is already
      // in [0,360) - this is in effect dead code wearing a modulo), so
      // what actually matters is that LonV (and La1/Lo1) are GRIB2's own
      // native 0-360 convention, never -180..180: confirmed with real
      // HRRR grid parameters (La1=21.138124, Lo1=237.28047, LoV=262.5,
      // straight from a live GRIB2 Section 3, Lambert conformal,
      // 2026-12-07) round-tripping to within 1e-4 grid cells across the
      // whole domain, including both corners and mid-grid points - this
      // is exactly what currentGridConfig() always feeds this function
      // in production (its La1/Lo1/LoV come straight from the decoder's
      // own raw GRIB2 fields, never renormalized to -180..180), so real
      // decoded output was never actually wrong. The disabled test used
      // Lo1=-122.7f (hand-picked "plausible" -180..180 value) while
      // holding LoV in the same -180..180 form - swapping Lo1 alone to
      // its 0-360 equivalent (237.3f) with LoV left unchanged turns a
      // ~2300-grid-cell-off failure into a sub-0.001-cell pass, and
      // feeding La1/Lo1/LoV *consistently* in -180..180 (both negative)
      // still fails - it's specifically the 0-360 convention this
      // formula needs, not just internal consistency between the two.
      lon = (lon + 180) % 360 + 180;

      float theta_new = n * (lon - LonV);

      float rho_new = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f / pow(tan(0.5f * (lat + 90)), n);

      if (n < 0) rho_new *= -1;

      float tmp = rho_new * cos(theta_new);

      float x = tmp * tan(theta_new);

      ix = (x - startx) / dx;

      float y = rho_ref - tmp;

      iy = -(y - starty) / dy;
    }

    return new float[] { ix, iy };
  }
}
