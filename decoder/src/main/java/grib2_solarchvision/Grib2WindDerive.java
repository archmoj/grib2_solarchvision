package grib2_solarchvision;

// Pure wind-vector derivation math, extracted out of App.java (2026-12)
// so it's independently unit-testable rather than only covered by slow,
// real-file cross-check tests (Grib2WindDerivationCrossCheckTest,
// WindVectorRotationRealDataTest). This is grib2_solarchvision's own
// decoder-module counterpart of grib2class's windDerive.js - same three
// operations (windVectorsAreGridRelative / gridRelativeToEarthRelativeWind
// / deriveWindSpeedDirection), same formulas, same meteorological
// "blowing FROM" direction convention - see that file's own header
// comment for the shared rationale.
//
// The parameter shapes differ from windDerive.js on purpose rather than
// by accident: grib2class.js hands these functions its own decoded
// "grid" object (with a getLonLat(ix,iy) method and a Flag_BitNumbers
// string already attached). This project's own App.java never retains a
// live GRIB2CLASS instance by the time wind is post-processed - only the
// scalar fields it already copied out of one (gridLa1, gridResolution
// AndComponentFlags, ...) - so this mirrors the shape Grib2Projection/
// Grib2Geodesy/Grib2MathUtil already use instead: raw scalars and a
// Grib2Projection.GridConfig, not a GRIB2CLASS reference. A caller that
// does hold a GRIB2CLASS instance (GRIB2CLASS itself already computes
// the same Flag_BitNumbers string windDerive.js reads) can pass
// grid.Flag_BitNumbers straight through.
//
// 2026-12: converted from float to double, same pass as Grib2Geodesy/
// Grib2Projection/Grib2MathUtil/Grib2RingSelection - this file's own
// rotation math runs straight through Grib2Projection.getLonLat and
// Grib2Geodesy.bearingBetween/sinAng/cosAng/atan2Ang, so leaving this
// file on float while those went to double would have bought nothing:
// the double inputs would just have been narrowed into float calls and
// widened back out, with the actual trig still computed in float
// internally. App.java itself stays on float (Processing/PApplet still
// needs float for rendering), narrowing explicitly at its
// windVectorsAreGridRelative/gridRelativeToEarthRelativeWind call sites.
final class Grib2WindDerive {

  private Grib2WindDerive () {}

  // True when Section 3's "Resolution and component flags" byte says u/v
  // are resolved relative to the grid's own x/y axes, not true east/
  // north. flagBits is that byte's 8-character binary string - App's own
  // binary(gridResolutionAndComponentFlags, 8), or GRIB2CLASS's own
  // Flag_BitNumbers field; both are the same string. Read per message,
  // never assumed from the domain name - empirical checks against
  // SpotWX and NAEFS showed the domain name is not a reliable predictor
  // of this.
  static boolean windVectorsAreGridRelative (String flagBits) {
    return flagBits.substring(4, 5).equals("1");
  }

  // Rotates a wind vector from grid-relative (u along the grid's local
  // "increasing x" axis, v along its local "increasing y" axis) to
  // earth-relative (u along true east, v along true north), at grid
  // point (ix, iy). Only meaningful - and only ever called - when
  // windVectorsAreGridRelative() is true for the message these came
  // from.
  //
  // Rather than deriving a separate analytic rotation-angle formula per
  // projection, this reuses the grid's own getLonLat(ix,iy) transform:
  // it takes one step in the +iy direction and measures the true
  // compass bearing of that step with Grib2Geodesy.bearingBetween. That
  // bearing is exactly the angle between the grid's local north (+y)
  // axis and true north at this point, for any conformal projection
  // this decoder supports, and naturally comes out at ~0 on a plain
  // (unrotated) lat-lon grid.
  //
  // step was tuned to 1.0 (one full grid cell, not grib2class.js's 0.01
  // sub-cell nudge) back when this ran in Java `float`, where a much
  // smaller step subtracted two nearly-identical lon/lat values with
  // only `float`'s ~7 significant digits, losing most of the delta's
  // precision to cancellation at km-scale grid spacings (see
  // WindVectorRotationRealDataTest's own step-sweep finding: mean
  // direction error fell from 27 degrees at step=0.0001 to 0.14 degrees
  // by step=1.0, then flat out to step=10). Now that this runs in
  // `double`, a much smaller step would no longer lose meaningful
  // precision to cancellation - but step is kept at 1.0 regardless,
  // since WindVectorRotationRealDataTest already measured that whole
  // plateau as equally accurate, and changing a tuned, test-verified
  // constant for no accuracy gain would only add risk.
  static double[] gridRelativeToEarthRelativeWind (Grib2Projection.GridConfig gridConfig, double ix, double iy, double uGrid, double vGrid) {
    double step = 1.0;
    double[] p0 = Grib2Projection.getLonLat(ix, iy, gridConfig);
    double[] p1 = Grib2Projection.getLonLat(ix, iy + step, gridConfig);

    double theta = Grib2Geodesy.bearingBetween(p0[0], p0[1], p1[0], p1[1]);

    double uEarth =  uGrid * Grib2Geodesy.cosAng(theta) + vGrid * Grib2Geodesy.sinAng(theta);
    double vEarth = -uGrid * Grib2Geodesy.sinAng(theta) + vGrid * Grib2Geodesy.cosAng(theta);

    return new double[] { uEarth, vEarth };
  }

  // The inverse of gridRelativeToEarthRelativeWind above: rotates a wind
  // vector from earth-relative (u along true east, v along true north)
  // to grid-relative (u along the grid's local "increasing x" axis, v
  // along its local "increasing y" axis), at grid point (ix, iy). Only
  // meaningful - and only ever needed - when windVectorsAreGridRelative()
  // is FALSE for the message these came from, yet the caller still needs
  // a direction expressed in the grid's own pixel axes rather than true
  // compass terms - e.g. drawing a wind arrow directly onto a flat,
  // unprojected (one screen pixel per native grid point - see App.java's
  // own draw() for LAYER_flowXonly/flowXmeanpressure/flowXprecipitation/
  // flowXdirecteffect) rendering, where "screen up" is the grid's own
  // +iy axis, not true north, except by coincidence (an unrotated plain
  // lat-lon grid). That drawing code's own teta = atan2(u, v) only comes
  // out right when u/v already share the same reference frame as the
  // pixels it is drawn into, which requires exactly this rotation
  // whenever the decoded message's own u/v were earth-relative instead.
  //
  // theta is computed exactly the same way as gridRelativeToEarthRelative
  // Wind's own (same one-grid-cell +iy step, same bearingBetween call) -
  // the rotation this undoes is by that same angle, just applied with
  // its matrix transposed (the rotation matrix above is orthogonal, so
  // its inverse is its own transpose) rather than re-derived from
  // scratch, so the two functions can never quietly drift out of sync
  // with each other.
  static double[] earthRelativeToGridRelativeWind (Grib2Projection.GridConfig gridConfig, double ix, double iy, double uEarth, double vEarth) {
    double step = 1.0;
    double[] p0 = Grib2Projection.getLonLat(ix, iy, gridConfig);
    double[] p1 = Grib2Projection.getLonLat(ix, iy + step, gridConfig);

    double theta = Grib2Geodesy.bearingBetween(p0[0], p0[1], p1[0], p1[1]);

    double uGrid = uEarth * Grib2Geodesy.cosAng(theta) - vEarth * Grib2Geodesy.sinAng(theta);
    double vGrid = uEarth * Grib2Geodesy.sinAng(theta) + vEarth * Grib2Geodesy.cosAng(theta);

    return new double[] { uGrid, vGrid };
  }

  // Returns {speed, direction}: speed in the input's own units (m/s for
  // GRIB2 wind), direction in degrees 0-360 (meteorological convention -
  // the direction the wind is blowing FROM). Rotates grid-relative
  // components to earth-relative first when flagBits says they need it.
  //
  // Mirrors grib2class's windDerive.js deriveWindSpeedDirection()
  // exactly. App.java's own post-processing loop does not currently
  // call this - it inlines the same three lines itself against its own
  // WIND_SPEED/WIND_DIR fields - but this is provided so the decoder
  // module exposes the same API surface grib2class.js does, with its
  // own direct unit coverage of the "blowing from" convention
  // independent of App's loop (see Grib2WindDeriveTest).
  static double[] deriveWindSpeedDirection (Grib2Projection.GridConfig gridConfig, String flagBits, double ix, double iy, double u, double v) {
    if (windVectorsAreGridRelative(flagBits)) {
      double[] earthWind = gridRelativeToEarthRelativeWind(gridConfig, ix, iy, u, v);
      u = earthWind[0];
      v = earthWind[1];
    }

    double speed = Math.sqrt(u * u + v * v);
    double direction = (Grib2Geodesy.atan2Ang(-u, -v) + 360) % 360;

    return new double[] { speed, direction };
  }

  // --- float (f32) entry points -----------------------------------------
  //
  // Convenience methods for callers that are float-native end to end -
  // see Grib2Geodesy's own "float (f32) entry points" section for the
  // full rationale, including why these are named distinctly (F32
  // suffix) rather than overloading these methods' own names: App.java's
  // existing gridRelativeToEarthRelativeWind call site (and the
  // wind-derive test suite) passes float values that would otherwise be
  // silently redirected to a same-named float overload instead of
  // double's. These simply widen into the double methods above, so they
  // carry no risk of reintroducing the float-cancellation issue the
  // double conversion's own header comment describes - that issue was in
  // this class's internal step-subtraction math, which still always runs
  // in double here regardless of which entry point a caller used to get
  // in.
  //
  // Internal decoder code must keep calling the double methods above
  // directly, never these.

  static float[] gridRelativeToEarthRelativeWindF32 (Grib2Projection.GridConfig gridConfig, float ix, float iy, float uGrid, float vGrid) {
    double[] r = gridRelativeToEarthRelativeWind(gridConfig, (double) ix, (double) iy, (double) uGrid, (double) vGrid);
    return new float[] { (float) r[0], (float) r[1] };
  }

  static float[] earthRelativeToGridRelativeWindF32 (Grib2Projection.GridConfig gridConfig, float ix, float iy, float uEarth, float vEarth) {
    double[] r = earthRelativeToGridRelativeWind(gridConfig, (double) ix, (double) iy, (double) uEarth, (double) vEarth);
    return new float[] { (float) r[0], (float) r[1] };
  }

  static float[] deriveWindSpeedDirectionF32 (Grib2Projection.GridConfig gridConfig, String flagBits, float ix, float iy, float u, float v) {
    double[] r = deriveWindSpeedDirection(gridConfig, flagBits, (double) ix, (double) iy, (double) u, (double) v);
    return new float[] { (float) r[0], (float) r[1] };
  }
}
