package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * App.screenYToGridIy(y) / App.gridIyToScreenY(iy) - a matched inverse
 * pair (per screenYToGridIy's own comment in App.java, debug-viewport-
 * only, used by the local interactive GUI, never by the XML export
 * path) - and the four trivial get_GRID_(Past)Mouse_X/Y subtractions
 * right next to them. All five are already pure (no refactor needed -
 * same situation as windVectorsAreGridRelative/
 * gridRelativeToEarthRelativeWind) and had zero test coverage before
 * this file.
 *
 * Both halves of the pair flip direction depending on the sign of
 * (gridLa2 - gridLa1), per their own shared comment: south-first grids
 * (La1 is the south pole, e.g. GDPS/GEPS/RDPS/HRDPS/REPS) take one
 * branch, north-first grids (La1 is the north pole, e.g. GFS/GEFS) take
 * the other - getting this backwards is exactly the "GEFS renders with
 * Antarctica at the top of the map" bug that comment describes having
 * been caught live. Both branches are exact algebraic inverses of each
 * other (screenYToGridIy(y) substituted straight into gridIyToScreenY
 * cancels back to y), so the round-trip test below checks that
 * property directly rather than only the two directions separately.
 */
class ScreenGridCoordinateTest {

  private static App gridWith (float la1, float la2, int ny, float viewportHeight) {
    App app = GribTestSupport.newApp();
    app.gridLa1 = la1;
    app.gridLa2 = la2;
    app.gridNy = ny;
    app.DATA_Viewport_Height = viewportHeight;
    return app;
  }

  // ---- south-first grid (La2 >= La1) ----------------------------------

  @Test
  void southFirstGrid_screenYToGridIy_matchesHandComputedValue () {
    App app = gridWith(-90, 90, 180, 360);
    // (Ny-1) - Ny*y/H = 179 - 180*100/360 = 179 - 50 = 129
    assertEquals(129f, app.screenYToGridIy(100), 0.0f);
  }

  @Test
  void southFirstGrid_gridIyToScreenY_matchesHandComputedValue () {
    App app = gridWith(-90, 90, 180, 360);
    // (Ny-1-iy)*H/Ny = (179-129)*360/180 = 50*2 = 100
    assertEquals(100f, app.gridIyToScreenY(129), 0.0f);
  }

  @Test
  void southFirstGrid_screenAndGridConversions_areInverses () {
    App app = gridWith(-90, 90, 180, 360);
    for (float y : new float[]{0f, 1f, 100f, 180f, 359f}) {
      float iy = app.screenYToGridIy(y);
      assertEquals(y, app.gridIyToScreenY(iy), 1e-3f, "round-trip at y=" + y);
    }
  }

  // ---- north-first grid (La2 < La1) ------------------------------------

  @Test
  void northFirstGrid_screenYToGridIy_matchesHandComputedValue () {
    App app = gridWith(90, -90, 180, 360);
    // Ny*y/H = 180*100/360 = 50
    assertEquals(50f, app.screenYToGridIy(100), 0.0f);
  }

  @Test
  void northFirstGrid_gridIyToScreenY_matchesHandComputedValue () {
    App app = gridWith(90, -90, 180, 360);
    // iy*H/Ny = 50*360/180 = 100
    assertEquals(100f, app.gridIyToScreenY(50), 0.0f);
  }

  @Test
  void northFirstGrid_screenAndGridConversions_areInverses () {
    App app = gridWith(90, -90, 180, 360);
    for (float y : new float[]{0f, 1f, 100f, 180f, 359f}) {
      float iy = app.screenYToGridIy(y);
      assertEquals(y, app.gridIyToScreenY(iy), 1e-3f, "round-trip at y=" + y);
    }
  }

  @Test
  void southAndNorthFirstGrids_disagreeOnTheSameScreenY () {
    // The whole reason this branches on gridLa2 vs gridLa1 at all - the
    // two grid orientations must map the same screen y to different
    // grid rows (confirming the branch is actually exercised and not
    // accidentally a no-op), same y=100 case as both hand-computed
    // tests above: south-first gives 129, north-first gives 50.
    App south = gridWith(-90, 90, 180, 360);
    App north = gridWith(90, -90, 180, 360);
    assertNotEquals(south.screenYToGridIy(100), north.screenYToGridIy(100));
  }

  // ---- get_GRID_(Past)Mouse_X/Y ------------------------------------------

  @Test
  void gridMouseCoordinates_subtractTheViewportCorner () {
    App app = GribTestSupport.newApp();
    app.DATA_Viewport_CornerX = 30;
    app.DATA_Viewport_CornerY = 20;
    app.mouseX = 130;
    app.mouseY = 125;
    app.pmouseX = 110;
    app.pmouseY = 100;

    assertEquals(100, app.get_GRID_Mouse_X());
    assertEquals(105, app.get_GRID_Mouse_Y());
    assertEquals(80, app.get_GRID_PastMouse_X());
    assertEquals(80, app.get_GRID_PastMouse_Y());
  }
}
