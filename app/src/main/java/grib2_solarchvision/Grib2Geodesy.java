package grib2_solarchvision;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters).
//
// Pulled out of App.java's degree-based trig helpers (sin_ang/cos_ang/
// tan_ang/asin_ang/acos_ang/atan_ang/atan2_ang - thin wrappers Processing's
// own sin()/cos()/etc., which are themselves thin float wrappers over
// java.lang.Math) and its great-circle geodesy (dist_lon_lat,
// destinationPoint, bearingBetween). destinationPoint/bearingBetween are
// what actually place ring2's sample points and compute the XML
// "dist_angle" attribute - RingSelectionTest only ever checked ring point
// *counts*, never that a point lands at the right position/bearing, so
// this was a real coverage gap despite the earlier ring-selection
// extraction. Every value below was verified against independently-known
// results (half-angle sin/cos/tan identities, a known ~111.1 km-per-degree
// equatorial longitude spacing, and destinationPoint/bearingBetween being
// checked as inverses of each other) via a standalone javac/java run
// before this file was written - see Grib2GeodesyTest.
//
// Processing's sin(float)/cos(float)/etc. are exactly
// "(float) Math.sin(angle)" etc. (same translation already used for
// Grib2NumericCodec's IEEE32.pow()), and Processing's PI constant is
// exactly "(float) Math.PI" - so these are bit-for-bit equivalent to the
// original App.java versions, not just numerically close.
final class Grib2Geodesy {

  private Grib2Geodesy () {}

  private static final float PI_F = (float) Math.PI;

  // Mean Earth radius in km, matching App.java's own FLOAT_r_Earth_km
  // field. Used only by distLonLat and the angular-distance helper below
  // (general-purpose great-circle distance between two already-decoded
  // lat/lon points, e.g. station-to-grid-point distance for ring
  // selection) - NOT by the map-projection formulas in Grib2Projection,
  // which need GRIB2_SPHERE_RADIUS_KM below instead. (App.java's
  // FLOAT_r_Earth_km field itself turned out to be otherwise unused -
  // declared but never read anywhere else in App.java - so there is no
  // other call site this needs to match.)
  static final float EARTH_RADIUS_KM = 6367.470f;

  // The Earth radius GRIB2 itself specifies for "shapeOfTheEarth" code 6
  // (GRIB2 Code Table 3.2: "Earth assumed spherical with radius of
  // 6,371,229.0 m") - not an approximation choice, a fixed value the
  // spec defines. Every real domain this project decodes with a
  // POLAR_STEREOGRAPHIC or LAMBERT_CONFORMAL grid (HRRR, RAP,
  // REFS-CONUS, RRFS, REFS-AK) declares exactly this shapeOfTheEarth
  // (confirmed via eccodes on each one's own sample file), so this is
  // the radius their forward/inverse map-projection math must use to
  // agree with the grid they're actually projecting. Using
  // EARTH_RADIUS_KM (6367.470, a different generic mean-radius value)
  // here instead was a real bug: it introduced a geometric scale error
  // of about 0.06% - small near a grid's own reference point, but up to
  // several km of real position error at the far edges of a
  // continental-scale grid like HRRR's. See
  // Grib2ProjectionTest's lambert_getLonLat_allFourCorners_
  // mustExactlyMatchRealGeography_realHrrrGridParameters for the
  // measured before/after.
  static final float GRIB2_SPHERE_RADIUS_KM = 6371.229f;

  static float sinAng (float a) {
    return (float) Math.sin(a * PI_F / 180);
  }

  static float cosAng (float a) {
    return (float) Math.cos(a * PI_F / 180);
  }

  static float tanAng (float a) {
    return (float) Math.tan(a * PI_F / 180);
  }

  static float asinAng (float a) {
    return (float) Math.asin(a) * 180 / PI_F;
  }

  static float acosAng (float a) {
    return (float) Math.acos(a) * 180 / PI_F;
  }

  static float atanAng (float a) {
    return (float) Math.atan(a) * 180 / PI_F;
  }

  static float atan2Ang (float a, float b) {
    return (float) Math.atan2(a, b) * 180 / PI_F;
  }

  // Great-circle distance in km (haversine formula).
  static float distLonLat (double lon1, double lat1, double lon2, double lat2) {
    float dLon = (float) (lon2 - lon1);
    float dLat = (float) (lat2 - lat1);
    float a = sinAng(dLon / 2.0f);
    float b = sinAng(dLat / 2.0f) * sinAng(dLat / 2.0f) + cosAng((float) lat1) * cosAng((float) lat2) * a * a;
    float d = 2 * (float) Math.atan2(Math.sqrt(b), Math.sqrt(1 - b)) * EARTH_RADIUS_KM;
    return d;
  }

  // The lon/lat reached by travelling distanceKm from (lon1, lat1) along
  // compass bearing bearingDeg, along a great circle.
  static float[] destinationPoint (float lon1, float lat1, float bearingDeg, float distanceKm) {
    float angularDistanceDeg = (distanceKm / EARTH_RADIUS_KM) * (180.0f / PI_F);
    float lat2 = asinAng(
      sinAng(lat1) * cosAng(angularDistanceDeg) +
      cosAng(lat1) * sinAng(angularDistanceDeg) * cosAng(bearingDeg)
    );
    float lon2 = lon1 + atan2Ang(
      sinAng(bearingDeg) * sinAng(angularDistanceDeg) * cosAng(lat1),
      cosAng(angularDistanceDeg) - sinAng(lat1) * sinAng(lat2)
    );
    return new float[] { lon2, lat2 };
  }

  // The compass bearing (0-360, 0 = north) from (lon1, lat1) toward
  // (lon2, lat2) - the geometric inverse of destinationPoint.
  static float bearingBetween (float lon1, float lat1, float lon2, float lat2) {
    float deltaLon = lon2 - lon1;
    float bearingDeg = atan2Ang(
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
  // for an ordinary (non-circular) physical field, then convert the
  // blended vector back to an angle. Blending the raw degree numbers
  // directly - correct for every other field, but not this one - is wrong
  // here specifically because 0 and 360 are the same heading: corners at
  // 350 and 10 would average to 180 (due south) under plain linear
  // blending with equal weight, the exact opposite of the right answer
  // (due north, ~0/360). Converting to vectors first sidesteps the
  // 360-degree wraparound entirely - the same reason compass headings are
  // always averaged this way in meteorology, never by arithmetic mean of
  // the raw degree values. See App.isCircularDirectionParameter for which
  // parameters this applies to (wind/wave/current direction and similar -
  // never an ordinary field like temperature or pressure, which this
  // would corrupt: e.g. blending 2 degC and 4 degC this way would not give
  // 3 degC).
  //
  // Degenerate case: if the 4 corners' vectors very nearly cancel (e.g.
  // close to opposite headings with similar weight - a genuinely
  // ambiguous/near-calm spot), sinBar and cosBar both land near 0;
  // Math.atan2(0, 0) is mathematically undefined but Java defines it as
  // exactly 0 rather than throwing, so this returns 0 (due north) in that
  // case rather than crashing - a reasonable fallback for an inherently
  // ill-defined input, not a case this needs to special-case further.
  static float bilinearCircularMeanDeg (
    float a00, float a10, float a01, float a11, float fracX, float fracY
  ) {
    float sinBar =
      sinAng(a00) * (1 - fracX) * (1 - fracY) +
      sinAng(a10) * fracX       * (1 - fracY) +
      sinAng(a01) * (1 - fracX) * fracY +
      sinAng(a11) * fracX       * fracY;
    float cosBar =
      cosAng(a00) * (1 - fracX) * (1 - fracY) +
      cosAng(a10) * fracX       * (1 - fracY) +
      cosAng(a01) * (1 - fracX) * fracY +
      cosAng(a11) * fracX       * fracY;
    return (atan2Ang(sinBar, cosBar) + 360) % 360;
  }
}
