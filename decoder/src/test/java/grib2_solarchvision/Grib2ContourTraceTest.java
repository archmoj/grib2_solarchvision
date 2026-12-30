package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

/**
 * Unit tests for Grib2ContourTrace - the pure marching-squares cell
 * tracer ported from grib2class.js's postprocess.js traceContourCell
 * (grib2class itself has no standalone test file for it - these cases
 * are derived straight from reading that function's own logic/comments,
 * the same way Grib2ContourTrace's own header comment describes). Cell
 * corners are placed at plain integer (x, y) positions here - the
 * geometry is purely affine, so these results carry over unchanged to
 * whatever real screen-space mapping App.java's own drawing loop uses.
 */
class Grib2ContourTraceTest {

  private static final double EPS = 1e-9;

  // Unit square cell: 0=(0,0), 1=(1,0), 2=(1,1), 3=(0,1) - matches
  // Grib2ContourTrace's own corner-naming comment.
  private static final double[] P00 = { 0, 0 };
  private static final double[] P10 = { 1, 0 };
  private static final double[] P11 = { 1, 1 };
  private static final double[] P01 = { 0, 1 };

  private static void assertPoint (double expectedX, double expectedY, double[] actual) {
    assertEquals(expectedX, actual[0], EPS);
    assertEquals(expectedY, actual[1], EPS);
  }

  // ---------------------------------------------------------------
  // No crossing at all: every corner on the same side of threshold.
  // ---------------------------------------------------------------

  @Test
  void traceCell_allCornersBelowThreshold_returnsNoSegments () {
    List<Grib2ContourTrace.Segment> segments =
      Grib2ContourTrace.traceCell(10, 0, 0, 0, 0, P00, P10, P11, P01);
    assertTrue(segments.isEmpty());
  }

  @Test
  void traceCell_allCornersAboveThreshold_returnsNoSegments () {
    List<Grib2ContourTrace.Segment> segments =
      Grib2ContourTrace.traceCell(0, 10, 10, 10, 10, P00, P10, P11, P01);
    assertTrue(segments.isEmpty());
  }

  // ---------------------------------------------------------------
  // NaN handling: any NaN corner value skips the cell entirely, same
  // as traceContourCell's own isNaN guard (which, in JS, also catches
  // undefined - there is no such thing to catch in Java, NaN alone
  // covers this project's own "missing value" convention).
  // ---------------------------------------------------------------

  @Test
  void traceCell_anyNaNCorner_returnsNoSegments () {
    double nan = Double.NaN;
    assertTrue(Grib2ContourTrace.traceCell(5, nan, 10, 10, 10, P00, P10, P11, P01).isEmpty());
    assertTrue(Grib2ContourTrace.traceCell(5, 10, nan, 10, 10, P00, P10, P11, P01).isEmpty());
    assertTrue(Grib2ContourTrace.traceCell(5, 10, 10, nan, 10, P00, P10, P11, P01).isEmpty());
    assertTrue(Grib2ContourTrace.traceCell(5, 10, 10, 10, nan, P00, P10, P11, P01).isEmpty());
  }

  // ---------------------------------------------------------------
  // Single-edge-pair crossings: exactly two of the four corners cross
  // the threshold, giving one segment joining the two crossed edges'
  // interpolated points. One case per adjacent-corner pair.
  // ---------------------------------------------------------------

  @Test
  void traceCell_topRowAboveThreshold_cutsLeftAndRightEdges () {
    // v00=0, v10=0, v11=10, v01=10 at threshold=5: corners 2,3 (bottom
    // row) are above, corners 0,1 (top row) are below - eLeft and
    // eRight cross, eTop/eBottom don't (both their corners agree).
    List<Grib2ContourTrace.Segment> segments =
      Grib2ContourTrace.traceCell(5, 0, 0, 10, 10, P00, P10, P11, P01);

    assertEquals(1, segments.size());
    Grib2ContourTrace.Segment seg = segments.get(0);
    // Active edges are collected in Top, Right, Bottom, Left order, so
    // with only eRight and eLeft crossing here, pRight comes first.
    // pRight: between P10=(1,0) and P11=(1,1) at t=(5-0)/(10-0)=0.5 -> (1, 0.5)
    // pLeft: between P00=(0,0) and P01=(0,1) at t=(5-0)/(10-0)=0.5 -> (0, 0.5)
    assertPoint(1, 0.5, seg.a);
    assertPoint(0, 0.5, seg.b);
  }

  @Test
  void traceCell_leftColumnAboveThreshold_cutsTopAndBottomEdges () {
    // v00=10, v10=0, v11=0, v01=10 at threshold=5: left column (0,3)
    // above, right column (1,2) below - eTop and eBottom cross.
    List<Grib2ContourTrace.Segment> segments =
      Grib2ContourTrace.traceCell(5, 10, 0, 0, 10, P00, P10, P11, P01);

    assertEquals(1, segments.size());
    Grib2ContourTrace.Segment seg = segments.get(0);
    // pTop: between P00=(0,0) and P10=(1,0) at t=(5-10)/(0-10)=0.5 -> (0.5, 0)
    // pBottom: between P01=(0,1) and P11=(1,1) at t=(5-10)/(0-10)=0.5 -> (0.5, 1)
    assertPoint(0.5, 0, seg.a);
    assertPoint(0.5, 1, seg.b);
  }

  @Test
  void traceCell_singleCornerAboveThreshold_cutsItsTwoAdjacentEdges () {
    // Only corner 0 (v00) above threshold: eTop (0-1) and eLeft (0-3)
    // cross, eRight/eBottom don't.
    List<Grib2ContourTrace.Segment> segments =
      Grib2ContourTrace.traceCell(5, 10, 0, 0, 0, P00, P10, P11, P01);

    assertEquals(1, segments.size());
    Grib2ContourTrace.Segment seg = segments.get(0);
    // pTop: t=(5-10)/(0-10)=0.5 -> (0.5, 0); pLeft: t=(5-10)/(0-10)=0.5 -> (0, 0.5)
    assertPoint(0.5, 0, seg.a);
    assertPoint(0, 0.5, seg.b);
  }

  // ---------------------------------------------------------------
  // Interpolation precision: threshold not at the cell's midpoint, to
  // confirm lerp uses the real value ratio rather than always 0.5.
  // ---------------------------------------------------------------

  @Test
  void traceCell_offCenterThreshold_interpolatesProportionally () {
    // v00=0, v10=20 along the top edge, threshold=5 -> t=0.25.
    List<Grib2ContourTrace.Segment> segments =
      Grib2ContourTrace.traceCell(5, 0, 20, 20, 0, P00, P10, P11, P01);

    assertEquals(1, segments.size());
    Grib2ContourTrace.Segment seg = segments.get(0);
    // eTop crosses (0 vs 20) at t=0.25 -> (0.25, 0); eBottom crosses
    // (20 vs 0, using v01/v11) at t=(5-0)/(20-0)=0.25 -> (0.25, 1).
    assertPoint(0.25, 0, seg.a);
    assertPoint(0.25, 1, seg.b);
  }

  // ---------------------------------------------------------------
  // Threshold exactly equal to a corner's value: traceContourCell's
  // own >= comparison means a corner sitting exactly on the threshold
  // counts as "above" (a0 = v00 >= threshold), not as a crossing by
  // itself - mirrored here bit for bit.
  // ---------------------------------------------------------------

  @Test
  void traceCell_thresholdExactlyAtOneCorner_treatsThatCornerAsAboveNotCrossing () {
    // v00=5 exactly at threshold=5 (a0=true), v10=0 (a1=false): eTop
    // still crosses between them (a0 != a1), same as any other case
    // where the two corners disagree - the only special behavior from
    // >= is which *side* the exact-match corner lands on, which this
    // asserts via the interpolated point landing exactly at corner 0's
    // own position (t = (5-5)/(0-5) = 0).
    List<Grib2ContourTrace.Segment> segments =
      Grib2ContourTrace.traceCell(5, 5, 0, 0, 5, P00, P10, P11, P01);

    assertEquals(1, segments.size());
    Grib2ContourTrace.Segment seg = segments.get(0);
    // eTop: t=(5-5)/(0-5)=0 -> P00=(0,0); eBottom: t=(5-5)/(0-5)=0 -> P01=(0,1).
    assertPoint(0, 0, seg.a);
    assertPoint(0, 1, seg.b);
  }

  // ---------------------------------------------------------------
  // Saddle case: all 4 edges cross (opposite corners agree, adjacent
  // corners disagree). The average-vs-threshold tie-break picks one of
  // two diagonal pairings - both orientations covered.
  // ---------------------------------------------------------------

  @Test
  void traceCell_saddle_highCornersAtTopLeftAndBottomRight_pairsTopLeftAndRightBottom () {
    // v00=10 (corner 0, top-left), v11=10 (corner 2, bottom-right) high;
    // v10=0 (corner 1), v01=0 (corner 3) low. threshold=5: a0=true,
    // a1=false, a2=true, a3=false - all 4 edges cross. avg=(10+0+10+0)/4=5,
    // avg>=5 is true, a0 (true) == true -> pairs [pTop,pLeft],[pRight,pBottom].
    List<Grib2ContourTrace.Segment> segments =
      Grib2ContourTrace.traceCell(5, 10, 0, 10, 0, P00, P10, P11, P01);

    assertEquals(2, segments.size());

    // pTop: between P00(10) and P10(0) at t=(5-10)/(0-10)=0.5 -> (0.5, 0)
    // pRight: between P10(0) and P11(10) at t=(5-0)/(10-0)=0.5 -> (1, 0.5)
    // pBottom: between P01(0) and P11(10) at t=(5-0)/(10-0)=0.5 -> (0.5, 1)
    // pLeft: between P00(10) and P01(0) at t=(5-10)/(0-10)=0.5 -> (0, 0.5)
    assertPoint(0.5, 0, segments.get(0).a);
    assertPoint(0, 0.5, segments.get(0).b);
    assertPoint(1, 0.5, segments.get(1).a);
    assertPoint(0.5, 1, segments.get(1).b);
  }

  @Test
  void traceCell_saddle_lowAverage_pairsOppositeDiagonal () {
    // Same corner pattern (0 and 2 high, 1 and 3 low) but shifted so the
    // cell's average sits BELOW threshold instead of at/above it, to
    // exercise the other half of the tie-break branch: a0 (true) ==
    // (avg>=threshold) is now false -> pairs [pTop,pRight],[pLeft,pBottom].
    // v00=6, v10=0, v11=6, v01=0, threshold=5: a0=true,a1=false,a2=true,
    // a3=false (same 4-crossing pattern), avg=(6+0+6+0)/4=3, 3>=5 is false.
    List<Grib2ContourTrace.Segment> segments =
      Grib2ContourTrace.traceCell(5, 6, 0, 6, 0, P00, P10, P11, P01);

    assertEquals(2, segments.size());

    // pTop: t=(5-6)/(0-6)=1/6 -> (1/6, 0)
    // pRight: t=(5-0)/(6-0)=5/6 -> (1, 5/6)
    // pLeft: t=(5-6)/(0-6)=1/6 -> (0, 1/6)
    // pBottom: t=(5-0)/(6-0)=5/6 -> (5/6, 1)
    assertPoint(1.0 / 6, 0, segments.get(0).a);
    assertPoint(1, 5.0 / 6, segments.get(0).b);
    assertPoint(0, 1.0 / 6, segments.get(1).a);
    assertPoint(5.0 / 6, 1, segments.get(1).b);
  }

  // ---------------------------------------------------------------
  // Coordinate-space agnosticism: the same value pattern traced with
  // corner positions in a totally different (non-unit, offset) space
  // produces the proportionally-equivalent result - confirming the
  // geometry only depends on the given positions, never on grid index
  // or any assumed unit spacing. This is what lets App.java pass real
  // screen-pixel positions straight through unchanged.
  // ---------------------------------------------------------------

  @Test
  void traceCell_nonUnitCornerSpacing_interpolatesInThatSpace () {
    double[] q00 = { 100, 200 };
    double[] q10 = { 140, 200 };
    double[] q11 = { 140, 240 };
    double[] q01 = { 100, 240 };

    List<Grib2ContourTrace.Segment> segments =
      Grib2ContourTrace.traceCell(5, 0, 0, 10, 10, q00, q10, q11, q01);

    assertEquals(1, segments.size());
    Grib2ContourTrace.Segment seg = segments.get(0);
    // Same 0.5 interpolation fraction and Right-before-Left edge order
    // as the unit-square case above, just applied across this cell's
    // own 40-wide/40-tall span.
    assertPoint(140, 220, seg.a);
    assertPoint(100, 220, seg.b);
  }
}
