package grib2_solarchvision;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters). Pulled out
// of App.java's degree-based trig helpers (sin_ang/cos_ang/tan_ang/
// asin_ang/acos_ang/atan_ang/atan2_ang) and its great-circle geodesy
// (dist_lon_lat, destinationPoint, bearingBetween) - see Grib2GeodesyTest
// for verification against independently-known results.
//
// 2026-12: converted from float to double (see Grib2Projection's own
// header comment for the full rationale - this file shares it, since
// Grib2Projection's getLonLat/getIxIy call straight into this file's
// trig and bearingBetween/destinationPoint). App.java itself stays on
// float (Processing/PApplet still needs float throughout the
// rendering/GUI side), narrowing explicitly at each call site - see
// App.java's asin_ang/atan2_ang/... delegating wrappers and its
// bearingBetween/getLonLat/getIxIy wrappers.
final class Grib2Geodesy {

  private Grib2Geodesy () {}

  private static final double PI_D = Math.PI;

  // Mean Earth radius in km, matching App.java's own FLOAT_r_Earth_km
  // field. Used only by distLonLat and the angular-distance helper below
  // (general-purpose great-circle distance, e.g. station-to-grid-point
  // distance for ring selection) - NOT by the map-projection formulas in
  // Grib2Projection, which need GRIB2_SPHERE_RADIUS_KM below instead.
  static final double EARTH_RADIUS_KM = 6367.470;

  // The Earth radius GRIB2 itself specifies for "shapeOfTheEarth" code 6
  // (GRIB2 Code Table 3.2: "Earth assumed spherical with radius of
  // 6,371,229.0 m") - a fixed value the spec defines, not an
  // approximation choice. Every real domain this project decodes with a
  // POLAR_STEREOGRAPHIC or LAMBERT_CONFORMAL grid declares exactly this
  // shapeOfTheEarth, so this is the radius their forward/inverse
  // map-projection math must use to agree with the grid they're actually
  // projecting. Using EARTH_RADIUS_KM (a different generic mean-radius
  // value) here instead introduces a geometric scale error of about
  // 0.06% - small near a grid's own reference point, but up to several km
  // of real position error at the far edges of a continental-scale grid
  // like HRRR's. See Grib2ProjectionTest's lambert_getLonLat_allFourCorners_
  // mustExactlyMatchRealGeography_realHrrrGridParameters.
  static final double GRIB2_SPHERE_RADIUS_KM = 6371.229;

  static double sinAng (double a) {
    return Math.sin(a * PI_D / 180);
  }

  static double cosAng (double a) {
    return Math.cos(a * PI_D / 180);
  }

  static double tanAng (double a) {
    return Math.tan(a * PI_D / 180);
  }

  static double asinAng (double a) {
    return Math.asin(a) * 180 / PI_D;
  }

  static double acosAng (double a) {
    return Math.acos(a) * 180 / PI_D;
  }

  static double atanAng (double a) {
    return Math.atan(a) * 180 / PI_D;
  }

  static double atan2Ang (double a, double b) {
    return Math.atan2(a, b) * 180 / PI_D;
  }

  // Great-circle distance in km (haversine formula).
  static double distLonLat (double lon1, double lat1, double lon2, double lat2) {
    double dLon = lon2 - lon1;
    double dLat = lat2 - lat1;
    double a = sinAng(dLon / 2.0);
    double b = sinAng(dLat / 2.0) * sinAng(dLat / 2.0) + cosAng(lat1) * cosAng(lat2) * a * a;
    double d = 2 * Math.atan2(Math.sqrt(b), Math.sqrt(1 - b)) * EARTH_RADIUS_KM;
    return d;
  }

  // The lon/lat reached by travelling distanceKm from (lon1, lat1) along
  // compass bearing bearingDeg, along a great circle.
  static double[] destinationPoint (double lon1, double lat1, double bearingDeg, double distanceKm) {
    double angularDistanceDeg = (distanceKm / EARTH_RADIUS_KM) * (180.0 / PI_D);
    double lat2 = asinAng(
      sinAng(lat1) * cosAng(angularDistanceDeg) +
      cosAng(lat1) * sinAng(angularDistanceDeg) * cosAng(bearingDeg)
    );
    double lon2 = lon1 + atan2Ang(
      sinAng(bearingDeg) * sinAng(angularDistanceDeg) * cosAng(lat1),
      cosAng(angularDistanceDeg) - sinAng(lat1) * sinAng(lat2)
    );
    return new double[] { lon2, lat2 };
  }

  // The compass bearing (0-360, 0 = north) from (lon1, lat1) toward
  // (lon2, lat2) - the geometric inverse of destinationPoint.
  static double bearingBetween (double lon1, double lat1, double lon2, double lat2) {
    double deltaLon = lon2 - lon1;
    double bearingDeg = atan2Ang(
      sinAng(deltaLon) * cosAng(lat2),
      cosAng(lat1) * sinAng(lat2) - sinAng(lat1) * cosAng(lat2) * cosAng(deltaLon)
    );
    return (bearingDeg + 360) % 360;
  }

  // Bilinearly blends 4 corner angles (degrees - a compass bearing, GRIB2's
  // own "direction the wind is blowing FROM", a wave direction, ...) the
  // way that's actually correct for a circular quantity: convert each
  // corner to a unit vector (sin, cos), blend the vectors' components with
  // the exact same bilinear weights App.buildInterpolatedSampleXML uses
  // for an ordinary field, then convert the blended vector back to an
  // angle. Blending the raw degree numbers directly is wrong here
  // specifically because 0 and 360 are the same heading: corners at 350
  // and 10 would average to 180 (due south) under plain linear blending,
  // the exact opposite of the right answer (due north). See
  // App.isCircularDirectionParameter for which parameters this applies
  // to - never an ordinary field like temperature, which this would
  // corrupt.
  //
  // Degenerate case: if the 4 corners' vectors very nearly cancel (a
  // genuinely ambiguous/near-calm spot), sinBar and cosBar both land near
  // 0; Math.atan2(0, 0) is mathematically undefined but Java defines it
  // as exactly 0 rather than throwing, so this returns 0 (due north) in
  // that case rather than crashing.
  static double bilinearCircularMeanDeg (
    double a00, double a10, double a01, double a11, double fracX, double fracY
  ) {
    double sinBar =
      sinAng(a00) * (1 - fracX) * (1 - fracY) +
      sinAng(a10) * fracX       * (1 - fracY) +
      sinAng(a01) * (1 - fracX) * fracY +
      sinAng(a11) * fracX       * fracY;
    double cosBar =
      cosAng(a00) * (1 - fracX) * (1 - fracY) +
      cosAng(a10) * fracX       * (1 - fracY) +
      cosAng(a01) * (1 - fracX) * fracY +
      cosAng(a11) * fracX       * fracY;
    return (atan2Ang(sinBar, cosBar) + 360) % 360;
  }

  // --- float (f32) entry points -----------------------------------------
  //
  // Convenience methods for callers that are float-native end to end (a
  // future non-Processing, non-App.java consumer that never needs double
  // elsewhere, so a double call site plus its own narrowing cast would
  // be pure boilerplate). Each one just widens its arguments, calls the
  // double method above, and narrows the result back - no separate
  // logic, so there is nothing here that can drift out of sync with the
  // double implementation.
  //
  // Named distinctly (F32 suffix) rather than overloading the double
  // methods' own names above: overloading sinAng(double)/sinAng(float)
  // would change which method every *existing* int/float-literal call
  // site resolves to, silently and project-wide, since Java picks the
  // more specific applicable overload (float is more specific than
  // double here) rather than the one already in use - caught only by
  // every pre-existing caller suddenly getting a float[]/float result
  // where it expected double[]/double. A distinct name sidesteps that
  // class of bug entirely: nothing already written changes meaning, and
  // a float-native caller opts in explicitly.
  //
  // Internal decoder code (this class and Grib2Projection/
  // Grib2WindDerive, which call into this one) must keep calling the
  // double methods above directly, never these. Everything physically
  // inside the decoder module is double; these exist only to serve
  // float-typed values at the module's edge, the same boundary role
  // App.java's own wrappers play for Processing. Reaching for one of
  // these from inside the module would silently reintroduce the float
  // rounding this file was converted away from in 2026-12.

  static float sinAngF32 (float a) {
    return (float) sinAng((double) a);
  }

  static float cosAngF32 (float a) {
    return (float) cosAng((double) a);
  }

  static float tanAngF32 (float a) {
    return (float) tanAng((double) a);
  }

  static float asinAngF32 (float a) {
    return (float) asinAng((double) a);
  }

  static float acosAngF32 (float a) {
    return (float) acosAng((double) a);
  }

  static float atanAngF32 (float a) {
    return (float) atanAng((double) a);
  }

  static float atan2AngF32 (float a, float b) {
    return (float) atan2Ang((double) a, (double) b);
  }

  static float distLonLatF32 (float lon1, float lat1, float lon2, float lat2) {
    return (float) distLonLat((double) lon1, (double) lat1, (double) lon2, (double) lat2);
  }

  static float[] destinationPointF32 (float lon1, float lat1, float bearingDeg, float distanceKm) {
    double[] r = destinationPoint((double) lon1, (double) lat1, (double) bearingDeg, (double) distanceKm);
    return new float[] { (float) r[0], (float) r[1] };
  }

  static float bearingBetweenF32 (float lon1, float lat1, float lon2, float lat2) {
    return (float) bearingBetween((double) lon1, (double) lat1, (double) lon2, (double) lat2);
  }

  static float bilinearCircularMeanDegF32 (
    float a00, float a10, float a01, float a11, float fracX, float fracY
  ) {
    return (float) bilinearCircularMeanDeg(
      (double) a00, (double) a10, (double) a01, (double) a11, (double) fracX, (double) fracY
    );
  }
}
