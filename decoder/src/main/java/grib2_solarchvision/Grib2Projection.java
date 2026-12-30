package grib2_solarchvision;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters). Pulled out
// of App.java's getLonLat(ix,iy) / getIxIy(lon,lat), the forward/inverse
// coordinate transforms for all 5 map projections this decoder supports
// (plain lat/lon, rotated lat/lon, Mercator, polar stereographic, Lambert
// conformal - GRIB2 Template 3.0/3.1/3.10/3.20/3.30's own projection
// codes 0/1/10/20/30). These run for every rendered pixel and every XML
// point-sample lookup.
//
// GridConfig bundles the ~18 grid-definition instance fields both
// directions read - same field names as App.java's own, deliberately, so
// there's no ambiguity translating between them (see App's own
// getLonLat/getIxIy delegating wrappers).
//
// Each branch below is a mechanical, order-preserving translation of the
// original App.java code: this.gridXxx -> config.gridXxx, the trig/math
// helpers -> their Grib2Geodesy/Math equivalents, nothing reordered or
// simplified - floating point arithmetic isn't associative, so even an
// algebraically-equivalent rewrite could produce a different result in
// the last bit.
//
// 2026-12: converted from float to double, along with Grib2Geodesy -
// both are pure App-facing rendering/sample-lookup math with zero
// GRIB2CLASS callers (same category as Grib2MathUtil/Grib2RingSelection,
// left at float until this point only because nothing had yet asked for
// more precision here). App.java itself stays on float throughout
// (Processing/PApplet still needs float for rendering), narrowing
// explicitly at each call site - see App.java's getLonLat/getIxIy/
// currentGridConfig wrappers.
final class Grib2Projection {

  private Grib2Projection () {}

  static final int LATITUDE_LONGITUDE = 0;
  static final int ROTATED_LATITUDE_LONGITUDE = 1;
  static final int MERCATOR = 10;
  static final int POLAR_STEREOGRAPHIC = 20;
  static final int LAMBERT_CONFORMAL = 30;

  static final class GridConfig {
    final int gridTypeOfProjection;
    final double gridLa1, gridLo1, gridLa2, gridLo2;
    final int gridNx, gridNy;
    final double gridSouthLon, gridSouthLat, gridRotation;
    final double gridLaD, gridLoV, gridDx, gridDy;
    final int gridScanX, gridScanY, gridPCF;
    final double gridFirstLatIn, gridSecondLatIn;

    GridConfig (
      int gridTypeOfProjection,
      double gridLa1, double gridLo1, double gridLa2, double gridLo2,
      int gridNx, int gridNy,
      double gridSouthLon, double gridSouthLat, double gridRotation,
      double gridLaD, double gridLoV, double gridDx, double gridDy,
      int gridScanX, int gridScanY, int gridPCF,
      double gridFirstLatIn, double gridSecondLatIn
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

  private static double sin (double a) { return Grib2Geodesy.sinAng(a); }
  private static double cos (double a) { return Grib2Geodesy.cosAng(a); }
  private static double tan (double a) { return Grib2Geodesy.tanAng(a); }
  private static double asin (double a) { return Grib2Geodesy.asinAng(a); }
  private static double atan2 (double a, double b) { return Grib2Geodesy.atan2Ang(a, b); }
  private static double abs (double n) { return (n < 0) ? -n : n; }
  private static double sqrt (double n) { return Math.sqrt(n); }
  private static double log (double n) { return Math.log(n); }
  private static double pow (double n, double e) { return Math.pow(n, e); }

  static double[] getLonLat (double ix, double iy, GridConfig g) {
    double lon = 0;
    double lat = 0;

    if (g.gridTypeOfProjection == LATITUDE_LONGITUDE) {

      double lat1 = g.gridLa1;
      double lon1 = g.gridLo1;

      double lat2 = g.gridLa2;
      double lon2 = g.gridLo2;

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

      double lat1 = g.gridLa1;
      double lon1 = g.gridLo1;

      double lat2 = g.gridLa2;
      double lon2 = g.gridLo2;

      lon = ix * (lon2 - lon1) / (g.gridNx - 1) + lon1;
      lat = iy * (lat2 - lat1) / (g.gridNy - 1) + lat1;

      double t1 = 90 - g.gridSouthLon;
      double t2 = -g.gridSouthLat - 90;
      double t3 = g.gridRotation - 90;

      double x = cos(lat) * cos(lon);
      double y = cos(lat) * sin(lon);
      double z = sin(lat);

      double t;

      t = -t3;
      {
        double tmp_x = x * cos(t) - y * sin(t);
        double tmp_y = y * cos(t) + x * sin(t);
        double tmp_z = z;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      t = -t2;
      {
        double tmp_y = y * cos(t) - z * sin(t);
        double tmp_z = z * cos(t) + y * sin(t);
        double tmp_x = x;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      t = -t1;
      {
        double tmp_x = x * cos(t) - y * sin(t);
        double tmp_y = y * cos(t) + x * sin(t);
        double tmp_z = z;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      lat = asin(z);
      lon = atan2(y, x);

      // atan2 already returns a value in (-180,180], so this fold is a
      // no-op in practice - kept for the -180..180 convention every other
      // projection here uses.
      lon = (lon + 360) % 360;
      if (lon > 180) lon -= 360;
    }

    if (g.gridTypeOfProjection == MERCATOR) {

      // Spherical Mercator (Template 3.10), Orientation = 0 only (grid i
      // axis running due east-west - see GridConfig's own doc comment and
      // App.java's Mercator parse branch for the scope note). Ported
      // mechanically from grib2class.js's own _toMercator.
      //
      // Deliberately does NOT use gridDx/gridDy or gridScanX/gridScanY,
      // unlike every other projection above - the per-step size is
      // instead derived from (gridLa1,gridLo1) and (gridLa2,gridLo2), the
      // first and last grid points, the way LATITUDE_LONGITUDE above
      // derives its own step from lon2-lon1/lat2-lat1, rather than from
      // Dx/Dy plus a ScanX/ScanY-based sign flip (the convention
      // POLAR_STEREOGRAPHIC/LAMBERT_CONFORMAL use). That ScanX/ScanY
      // convention was tried here too and found WRONG: checked against
      // real REFS-HI grid parameters (gridLa1=18.072699,
      // gridLo1=198.474999, gridLa2=23.087799, gridLo2=206.13099,
      // gridNx=321, gridNy=225, gridLaD=20, gridDx=gridDy=2.5km,
      // gridScanX=1, gridScanY=0), that version put point (160,112) at
      // (-157.697, 15.508) - 5.09 degrees of LATITUDE off from the real,
      // independently-known answer near Hawaii (-157.696986, 20.600893).
      // Deriving the step from gridLa2/gridLo2 directly instead - no
      // ScanX/ScanY guesswork needed - reproduces that real value to
      // ~2e-6 degrees, and still matches every eccodes-synthesized grid
      // this was also checked against.
      double Lat1 = g.gridLa1;
      double Lon1 = g.gridLo1;
      double Lat2 = g.gridLa2;
      double Lon2 = g.gridLo2;
      double LatD = g.gridLaD;

      double scale = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * cos(LatD);
      double x1 = scale * Math.toRadians(Lon1);
      double x2 = scale * Math.toRadians(Lon2);
      double y1 = scale * log(tan(45 + 0.5 * Lat1));
      double y2 = scale * log(tan(45 + 0.5 * Lat2));

      double dx = (x2 - x1) / (g.gridNx - 1);
      double dy = (y2 - y1) / (g.gridNy - 1);

      double x = x1 + ix * dx;
      double y = y1 + iy * dy;

      lon = Math.toDegrees(x / scale);
      lat = 2.0 * Grib2Geodesy.atanAng(Math.exp(y / scale)) - 90;

      lon = (lon + 360) % 360;
      if (lon > 180) lon -= 360;
    }

    if (g.gridTypeOfProjection == POLAR_STEREOGRAPHIC) {

      double Lat1 = g.gridLa1;
      double Lon1 = g.gridLo1;

      double LatD = g.gridLaD;
      double LonV = g.gridLoV;

      double dx = g.gridDx;
      double dy = g.gridDy;

      if (g.gridScanX == 0) dx = -dx;
      if (g.gridScanY == 0) dy = -dy;

      double h = 1.0;
      if (g.gridPCF != 0) {
        h = -1.0;
        LonV -= 180;
      }

      double de = (1.0 + sin(abs(LatD))) * Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM;
      double dr = de * cos(Lat1) / (1 + h * sin(Lat1));

      double xp = -h * (sin(Lon1 - LonV)) * dr / dx;
      double yp = (cos(Lon1 - LonV)) * dr / dy;

      double de2 = de * de;

      double di = (ix - xp) * dx;
      double dj = (-iy - yp) * dy;
      double dr2 = di * di + dj * dj;

      lat = h * asin((de2 - dr2) / (de2 + dr2));
      lon = LonV + h * atan2(di, -dj);

      lon = (lon + 360) % 360;
      if (lon > 180) lon -= 360;
    }

    if (g.gridTypeOfProjection == LAMBERT_CONFORMAL) {

      double Lat1 = g.gridLa1;
      double Lon1 = g.gridLo1;

      double LatD = g.gridLaD;
      double LonV = g.gridLoV;

      double dx = g.gridDx;
      double dy = g.gridDy;

      if (g.gridScanX == 0) dx = -dx;
      if (g.gridScanY == 0) dy = -dy;

      double h = 1.0;
      if (g.gridPCF != 0) {
        h = -1.0;
        LonV -= 180;
      }

      double latin1r = g.gridFirstLatIn;
      double latin2r = g.gridSecondLatIn;

      double n = 0;
      if (abs(latin1r - latin2r) < 0.000000001) {
        n = sin(latin1r);
      }
      else {
        n = log(cos(latin1r) / cos(latin2r)) / log(tan(45 + 0.5 * latin2r) / tan(45 + 0.5 * latin1r));
      }

      double f = (cos(latin1r) * pow(tan(45 + 0.5 * latin1r), n)) / n;

      double rho_ooo = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f * pow(tan(45 + 0.5 * Lat1), -n);
      double rho_ref = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f * pow(tan(45 + 0.5 * LatD), -n);

      double d_lon = Lon1 - LonV;

      double theta_ooo = n * d_lon;

      double startx = rho_ooo * sin(theta_ooo);
      double starty = rho_ref - rho_ooo * cos(theta_ooo);

      double y = starty - iy * dy;
      double tmp = rho_ref - y;

      double x = startx + ix * dx;
      double theta_new = atan2(x, tmp);
      double rho_new = sqrt(x * x + tmp * tmp);
      if (n < 0) rho_new *= -1;

      lat = 2.0 * Grib2Geodesy.atanAng(pow(Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f / rho_new, 1.0 / n)) - 90;
      lon = LonV + theta_new / n;

      lon = (lon + 360) % 360;
      if (lon > 180) lon -= 360;
    }

    return new double[] { lon, lat };
  }

  static double[] getIxIy (double lon, double lat, GridConfig g) {
    double ix = 0;
    double iy = 0;

    if (g.gridTypeOfProjection == LATITUDE_LONGITUDE) {

      double lat1 = g.gridLa1;
      double lon1 = g.gridLo1;

      double lat2 = g.gridLa2;
      double lon2 = g.gridLo2;

      // to work with something like GEPS
      if (lon2 > 180) {
        if (lon < 0) lon += 360;
      }

      ix = (lon - lon1) * (g.gridNx - 1) / (lon2 - lon1);
      iy = (lat - lat1) * (g.gridNy - 1) / (lat2 - lat1);
    }

    if (g.gridTypeOfProjection == ROTATED_LATITUDE_LONGITUDE) {

      double lat1 = g.gridLa1;
      double lon1 = g.gridLo1;

      double lat2 = g.gridLa2;
      double lon2 = g.gridLo2;

      double t1 = 90 - g.gridSouthLon;
      double t2 = -g.gridSouthLat - 90;
      double t3 = g.gridRotation - 90;

      double x = cos(lat) * cos(lon);
      double y = cos(lat) * sin(lon);
      double z = sin(lat);

      double t;

      t = t1;
      {
        double tmp_x = x * cos(t) - y * sin(t);
        double tmp_y = y * cos(t) + x * sin(t);
        double tmp_z = z;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      t = t2;
      {
        double tmp_y = y * cos(t) - z * sin(t);
        double tmp_z = z * cos(t) + y * sin(t);
        double tmp_x = x;
        x = tmp_x;
        y = tmp_y;
        z = tmp_z;
      }

      t = t3;
      {
        double tmp_x = x * cos(t) - y * sin(t);
        double tmp_y = y * cos(t) + x * sin(t);
        double tmp_z = z;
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
      double Lat1 = g.gridLa1;
      double Lon1 = g.gridLo1;
      double Lat2 = g.gridLa2;
      double Lon2 = g.gridLo2;
      double LatD = g.gridLaD;

      while (lon < Lon1 - 180) lon += 360;
      while (lon >= Lon1 + 180) lon -= 360;

      double scale = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * cos(LatD);
      double x1 = scale * Math.toRadians(Lon1);
      double x2 = scale * Math.toRadians(Lon2);
      double y1 = scale * log(tan(45 + 0.5 * Lat1));
      double y2 = scale * log(tan(45 + 0.5 * Lat2));

      double dx = (x2 - x1) / (g.gridNx - 1);
      double dy = (y2 - y1) / (g.gridNy - 1);

      double x = scale * Math.toRadians(lon);
      double y = scale * log(tan(45 + 0.5 * lat));

      ix = (x - x1) / dx;
      iy = (y - y1) / dy;
    }

    if (g.gridTypeOfProjection == POLAR_STEREOGRAPHIC) {

      double Lat1 = g.gridLa1;
      double Lon1 = g.gridLo1;

      double LatD = g.gridLaD;
      double LonV = g.gridLoV;

      double h = 1.0;
      if (g.gridPCF != 0) {
        h = -1.0;
        LonV -= 180;
      }

      double dx = g.gridDx;
      double dy = g.gridDy;

      if (g.gridScanX == 0) dx = -dx;
      if (g.gridScanY == 0) dy = -dy;

      double de = (1.0 + sin(abs(LatD))) * Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM;
      double dr = de * cos(Lat1) / (1 + h * sin(Lat1));

      double xp = -h * (sin(Lon1 - LonV)) * dr / dx;
      double yp = (cos(Lon1 - LonV)) * dr / dy;

      double de2 = de * de;

      double M = sin(lat / h);
      double dr2 = de2 * (1 - M) / (1 + M);

      double N = tan((lon - LonV) / h);
      double dj = -pow(dr2 / (N * N + 1), 0.5);

      // Quadrant disambiguation (FIXED 2026-12 - see
      // Grib2ProjectionTest#polarStereographic_getIxIy_pcfNonZero_...
      // for the bug this replaces): atan2(di, -dj) must equal
      // (lon - LonV) / h, but dj above was derived from N = tan(...),
      // which only fixes dj up to sign (tan has period 180, not 360).
      // The sign to use is exactly the sign of cos((lon - LonV) / h):
      // positive (no flip, dj stays negative) when that angle's
      // magnitude is under 90, negative (flip dj positive) otherwise.
      // Importantly |x / h| == |x| whenever h is +-1, so this
      // comparison does not actually depend on h at all once lon and
      // LonV are properly differenced and wrapped to (-180, 180] - the
      // previous code instead compared the raw, un-wrapped
      // (lon + 180) % 360 against LonV, which happened to coincide
      // with the correct test when h = 1 (gridPCF == 0, the only case
      // ever exercised by this project's real grids) but diverged from
      // it whenever LonV had already been shifted by -180 for h = -1
      // (gridPCF != 0), silently returning a reflected point instead
      // of the original (ix, iy).
      double lonMinusLonV = (((lon - LonV + 180) % 360 + 360) % 360) - 180;

      if (Math.abs(lonMinusLonV) > 90) dj *= -1;

      double di = N * (-dj);

      ix = (di / dx) + xp;
      iy = -((dj / dy) + yp);
    }

    if (g.gridTypeOfProjection == LAMBERT_CONFORMAL) {

      double Lat1 = g.gridLa1;
      double Lon1 = g.gridLo1;

      double LatD = g.gridLaD;
      double LonV = g.gridLoV;

      double dx = g.gridDx;
      double dy = g.gridDy;

      if (g.gridScanX == 0) dx = -dx;
      if (g.gridScanY == 0) dy = -dy;

      double h = 1.0;
      if (g.gridPCF != 0) {
        h = -1.0;
        LonV -= 180;
      }

      double latin1r = g.gridFirstLatIn;
      double latin2r = g.gridSecondLatIn;

      double n = 0;
      if (abs(latin1r - latin2r) < 0.000000001) {
        n = sin(latin1r);
      }
      else {
        n = log(cos(latin1r) / cos(latin2r)) / log(tan(45 + 0.5 * latin2r) / tan(45 + 0.5 * latin1r));
      }

      double f = (cos(latin1r) * pow(tan(45 + 0.5 * latin1r), n)) / n;

      double rho_ooo = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f * pow(tan(45 + 0.5 * Lat1), -n);
      double rho_ref = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f * pow(tan(45 + 0.5 * LatD), -n);

      double d_lon = Lon1 - LonV;

      double theta_ooo = n * d_lon;

      double startx = rho_ooo * sin(theta_ooo);
      double starty = rho_ref - rho_ooo * cos(theta_ooo);

      // Maps an arbitrary caller-supplied lon (always -180..180 at every
      // real call site) into the same frame getLonLat's own internal
      // theta math uses, anchored to LonV. For any lon already in
      // [-180,180), the whole expression is arithmetically identical to
      // plain "lon + 360" - what actually matters is that LonV (and
      // La1/Lo1) are GRIB2's own native 0-360 convention, never
      // -180..180: this is exactly what currentGridConfig() always feeds
      // this function in production, confirmed round-tripping to within
      // 1e-4 grid cells against real HRRR grid parameters
      // (La1=21.138124, Lo1=237.28047, LoV=262.5). Feeding La1/Lo1/LoV
      // consistently in -180..180 form instead does NOT work - it's
      // specifically the 0-360 convention this formula needs.
      lon = (lon + 180) % 360 + 180;

      double theta_new = n * (lon - LonV);

      double rho_new = Grib2Geodesy.GRIB2_SPHERE_RADIUS_KM * f / pow(tan(0.5 * (lat + 90)), n);

      if (n < 0) rho_new *= -1;

      double tmp = rho_new * cos(theta_new);

      double x = tmp * tan(theta_new);

      ix = (x - startx) / dx;

      double y = rho_ref - tmp;

      iy = -(y - starty) / dy;
    }

    return new double[] { ix, iy };
  }

  // --- float (f32) entry points -----------------------------------------
  //
  // Convenience methods for callers that are float-native end to end -
  // see Grib2Geodesy's own "float (f32) entry points" section for the
  // full rationale, including why these are named distinctly (F32
  // suffix) rather than overloading getLonLat/getIxIy's own names: this
  // file's own getLonLat/getIxIy call sites throughout the test suite
  // pass int/float literals that would otherwise be silently redirected
  // to a same-named float overload instead of the double method already
  // being called. GridConfig itself needs no float-taking twin: its
  // fields are double, but a float argument widens to double
  // automatically at the constructor call, so a float-typed caller can
  // already build one with no cast.
  //
  // Internal decoder code (this class's own double branches above, and
  // Grib2WindDerive, which calls getLonLat) must keep calling the double
  // methods above directly, never these.

  static float[] getLonLatF32 (float ix, float iy, GridConfig g) {
    double[] r = getLonLat((double) ix, (double) iy, g);
    return new float[] { (float) r[0], (float) r[1] };
  }

  static float[] getIxIyF32 (float lon, float lat, GridConfig g) {
    double[] r = getIxIy((double) lon, (double) lat, g);
    return new float[] { (float) r[0], (float) r[1] };
  }
}
