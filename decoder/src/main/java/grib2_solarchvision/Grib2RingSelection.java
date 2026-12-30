package grib2_solarchvision;

/**
 * The KM semantics behind one stationAndNearbyPoints+=KM,LAT,LON[,NAME]
 * entry - pulled out of App.exportRunSamplesXML into their own small
 * file with **no Processing/Guava/etc. imports**, same reasoning as
 * Grib2NumericCodec's own doc comment.
 *
 *   km == 0             -> ring0 only   (1 point)
 *   km == -1             -> ring0+ring1 (5 points), never ring2 - the one
 *                            recognized negative sentinel
 *   any other km < 0     -> behaves the same as km == 0 (ring0 only)
 *   km > 0, ensemble      -> ring0+ring1 (5 points) - ring2 stays capped
 *                            off on an ensemble domain regardless of km,
 *                            since each ring2 point already costs
 *                            ~DATA_numMembers samples
 *   km > 0, deterministic -> ring0+ring1+ring2 (13 points)
 *
 * App keeps same-named, same-signature instance methods that delegate
 * here, so exportRunSamplesXML's call site is unchanged - see
 * AppDelegatesToCodecTest, which spot-checks App's wrappers agree with
 * this class.
 *
 * 2026-12: converted from float to double, alongside Grib2Geodesy/
 * Grib2Projection/Grib2MathUtil - all pure App-facing math with zero
 * GRIB2CLASS callers. App.java itself stays on float, narrowing
 * explicitly at its wantsRing1/wantsRing2/ringPointCount call sites.
 */
final class Grib2RingSelection {

  private Grib2RingSelection () {} // not instantiable - every member is static

  // ring1 is included whenever km > 0 OR km == -1 (the "ring1, never
  // ring2" sentinel) - it only needs the grid's own adjacency, not the
  // requested km itself.
  static boolean wantsRing1 (double stationKm) {
    return (stationKm > 0) || (stationKm == -1);
  }

  // ring2 is included only when km > 0 on a non-ensemble domain - never
  // for km == -1, and never for an ensemble domain regardless of km
  // (each ring2 point there already costs ~DATA_numMembers samples, so
  // ensemble domains stay capped at ring0+ring1).
  static boolean wantsRing2 (double stationKm, boolean isEnsemble) {
    return (stationKm > 0) && !isEnsemble;
  }

  // Total point count this station will export: ring0 (always 1) plus
  // ring1 (4, if wantsRing1) plus ring2 (8, if wantsRing2) - i.e. 1, 5,
  // or 13. Composed from the same two decisions exportRunSamplesXML
  // itself gates on, so it can't drift out of sync with the real export
  // path.
  static int ringPointCount (double stationKm, boolean isEnsemble) {
    int count = 1; // ring0
    if (wantsRing1(stationKm)) count += 4;
    if (wantsRing2(stationKm, isEnsemble)) count += 8;
    return count;
  }
}
