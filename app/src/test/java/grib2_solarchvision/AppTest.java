package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for App.parseArgs() - the ~700-line, pure static CLI argument
 * parser every production export job in both this repo's own
 * xml-export.yml and solarchvision_bim's xml-export.yml invokes, via
 * "./gradlew run --args=\"domain=X run=00Z begin=Y end=Z step=W auto=XML
 * ...\"" (see parseArgs()'s own body for the full key list: DEBUG,
 * TMPDIR, OUTDIR, PREFIX, DOMAIN, LEVELS+, STATIONANDNEARBYPOINTS+,
 * LAYERS+/LAYERS:, RUN, BEGIN, END, STEP, ATTEMPT, GIVEUP, DAY, MONTH,
 * YEAR, AUTO, ZOOM, CENX, CENY). Before this file, that function had no
 * test at all - a parsing regression here would break every one of the
 * 216+ CI matrix jobs that call it, silently, since nothing would catch
 * it before a live scheduled run did.
 *
 * This file previously held two placeholder tests left over from
 * "gradle init" (a bare "2 + 2 == 4" sanity check, and a reflection
 * check that App.main(String[]) exists) - removed, since neither
 * exercised any real behavior of this project.
 *
 * parseArgs() is static and mutates shared static fields (several of
 * them, like DATA_allLevels/DATA_allLayers/DATA_allStationKm and
 * DATA_ParameterLevel, cumulatively - it only ever appends to or
 * rewrites cells of these, never resets them). JUnit does not isolate
 * static state between test methods or give a guaranteed execution
 * order, so every test below either (a) asserts an end state that is
 * idempotent regardless of what ran before it (e.g. a NOAA field
 * substitution, which is a no-op once already applied), or (b) takes a
 * snapshot immediately before its own parseArgs() call and compares
 * against that snapshot afterward, rather than assuming some absolute
 * "pristine" starting state. Every test also always supplies its own
 * DOMAIN=... argument, even when that is not the key under test:
 * Current_domainID is only ever set by the DOMAIN branch, so a test
 * that omitted it would silently inherit whatever domain an earlier
 * test (in any order) last selected, and the post-loop code at the end
 * of parseArgs() unconditionally indexes DATA_allDomains[Current_domainID]
 * - never valid to leave unset.
 */
class AppTest {

  // ---- helpers -----------------------------------------------------

  /** DOMAIN_PROPERTY00 (display name) -> row index, scanning the live table directly. */
  private static int domainIndex (String displayName) {
    for (int i = 0; i < App.DATA_allDomains.length; i++) {
      if (App.DATA_allDomains[i][App.DOMAIN_PROPERTY00].equals(displayName)) return i;
    }
    throw new IllegalArgumentException("no such domain in DATA_allDomains: " + displayName);
  }

  private static String[][] deepCopy (String[][] src) {
    String[][] copy = new String[src.length][];
    for (int i = 0; i < src.length; i++) copy[i] = src[i].clone();
    return copy;
  }

  // ---- DOMAIN --------------------------------------------------------

  @Test
  void domain_selectsMatchingRow () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3"});
    assertEquals(domainIndex("GDPS"), App.Current_domainID);
  }

  // ---- RUN / BEGIN / END / STEP ---------------------------------------

  @Test
  void run_stripsTrailingZ () {
    App.parseArgs(new String[]{"domain=GDPS", "run=12Z", "begin=6", "end=12", "step=3"});
    assertEquals(12, App.DATA_ModelRun);
  }

  @Test
  void beginEndStep_setFields () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=15", "end=33", "step=6"});
    assertEquals(15, App.DATA_ModelBegin);
    assertEquals(33, App.DATA_ModelEnd);
    assertEquals(6, App.DATA_ModelStep);
  }

  @Test
  void step_omitted_fallsBackToDomainsOwnDefault () {
    // "default interval value of the model" - DOMAIN_PROPERTY10, read
    // straight off the live table rather than assumed, so this stays
    // correct even if that row's own value is edited later.
    int idx = domainIndex("HRDPS");
    int domainsOwnDefaultStep = Integer.parseInt(App.DATA_allDomains[idx][App.DOMAIN_PROPERTY10]);

    // DATA_ModelStep is only ever recomputed from the domain's own
    // default when it is currently the -1 sentinel - parseArgs() never
    // resets it itself, so an earlier test in this class setting it to
    // a concrete value (e.g. beginEndStep_setFields's step=6) would
    // otherwise leak into this one and make it pass or fail by
    // accident rather than by actually exercising the fallback.
    // Force the sentinel explicitly so this test means what it says
    // regardless of what ran before it.
    App.DATA_ModelStep = -1;

    App.parseArgs(new String[]{"domain=HRDPS", "begin=6", "end=12"}); // no step=...
    assertEquals(domainsOwnDefaultStep, App.DATA_ModelStep);
  }

  @Test
  void numTimes_computedFromBeginEndStep () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=24", "step=6"});
    assertEquals(1 + (24 - 6) / 6, App.DATA_numTimes);
  }

  // ---- DAY / MONTH / YEAR / ATTEMPT / GIVEUP --------------------------

  @Test
  void day_month_year_setFields () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3",
      "year=2026", "month=11", "day=5"});
    assertEquals(2026, App.DATA_ModelYear);
    assertEquals(11, App.DATA_ModelMonth);
    assertEquals(5, App.DATA_ModelDay);
  }

  @Test
  void attempt_giveup_setFields () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3",
      "attempt=5", "giveup=7"});
    assertEquals(5, App.DATA_OptionalAttempt);
    assertEquals(7, App.DATA_OptionalGiveup);
  }

  // ---- DEBUG / TMPDIR / OUTDIR / PREFIX --------------------------------

  @Test
  void debug_tmpdir_outdir_setFields () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3",
      "debug=1", "tmpdir=/tmp/x", "outdir=/tmp/y"});
    assertEquals(1, App.debug);
    assertEquals("/tmp/x", App.TempFolder);
    assertEquals("/tmp/y", App.OutputFolder);
  }

  @Test
  void prefix_setsDigits_ignoresNegative () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "prefix=4"});
    assertEquals(4, App.outputPrefixDigits);

    // A negative value is explicitly guarded against (`if (input_int >=
    // 0)`) - confirm it really is ignored rather than accepted, by
    // sending a negative value right after a known-good one and
    // checking the field did not change.
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "prefix=-3"});
    assertEquals(4, App.outputPrefixDigits, "a negative prefix= must be ignored, not accepted");
  }

  // ---- AUTO ------------------------------------------------------------

  @Test
  void auto_recognizedValue_setsAutomated () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "auto=XML"});
    assertEquals(App.AUTO_XML, App.automated);
  }

  @Test
  void auto_unrecognizedValue_leavesAutomatedUnchanged () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "auto=XML"});
    assertEquals(App.AUTO_XML, App.automated);

    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "auto=NOT_A_REAL_FORMAT"});
    assertEquals(App.AUTO_XML, App.automated, "an unrecognized auto= value must be ignored, not clear the prior one");
  }

  // ---- ZOOM / CENX / CENY ------------------------------------------------

  @Test
  void zoom_cenx_ceny_setFields () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3",
      "zoom=2.5", "cenx=10.5", "ceny=-20.25"});
    assertEquals(2.5f, App.initialZoom, 0.0f);
    assertEquals(10.5f, App.initialCenX, 0.0f);
    assertEquals(-20.25f, App.initialCenY, 0.0f);
  }

  // ---- LEVELS+ -----------------------------------------------------------

  @Test
  void levelsPlus_knownName_appendsOneLevel () {
    int before = App.DATA_allLevels.length;
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "levels+=80m"});
    assertEquals(before + 1, App.DATA_allLevels.length);
    assertEquals(App.LEVEL_80m, App.DATA_allLevels[App.DATA_allLevels.length - 1]);
    assertEquals("80M", App.DATA_levelNames[App.DATA_levelNames.length - 1]);
  }

  @Test
  void levelsPlus_unknownName_appendsNothing () {
    int before = App.DATA_allLevels.length;
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "levels+=not_a_real_level"});
    assertEquals(before, App.DATA_allLevels.length, "an unrecognized levels+= name must not be appended");
  }

  // ---- LAYERS+ / LAYERS: / the "?optional" prefix -------------------------

  @Test
  void layersPlus_requiredLayer_recordedAsRequired () {
    int before = App.DATA_allLayers.length;
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "layers+=rain"});
    int last = App.DATA_allLayers.length - 1;
    assertEquals(before + 1, App.DATA_allLayers.length);
    assertEquals(App.LAYER_rain, App.DATA_allLayers[last]);
    assertTrue(App.DATA_recLayers[last], "layers+= must record the layer as required (DATA_recLayers=true)");
    assertFalse(App.DATA_optionalLayers[last], "plain layers+= (no '?') must not be marked optional");
  }

  @Test
  void layersColon_recordedAsNotRequired () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "layers:=snow"});
    int last = App.DATA_allLayers.length - 1;
    assertEquals(App.LAYER_snow, App.DATA_allLayers[last]);
    assertFalse(App.DATA_recLayers[last], "layers:= must record the layer as not required (DATA_recLayers=false)");
  }

  @Test
  void layersPlus_optionalPrefix_stripsQuestionMark_marksOptional () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "layers+=?cloudhigh"});
    int last = App.DATA_allLayers.length - 1;
    assertEquals(App.LAYER_cloudhigh, App.DATA_allLayers[last]);
    assertTrue(App.DATA_optionalLayers[last], "a '?'-prefixed layers+= name must be marked optional");
    assertEquals("CLOUDHIGH", App.DATA_layerNames[App.DATA_layerNames.length - 1],
      "the '?' marker itself must not end up in the stored layer name");
  }

  // ---- LAYERS+ "|threshold,..." contour/isoline suffix ----------------------

  @Test
  void layersPlus_noPipeSuffix_contourThresholdsIsEmpty () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "layers+=rain"});
    int last = App.DATA_allLayers.length - 1;
    assertNotNull(App.DATA_layerContourThresholds[last], "must never be null, even with no '|' suffix");
    assertEquals(0, App.DATA_layerContourThresholds[last].length,
      "a plain layers+=name (no '|') must request no contour lines");
  }

  @Test
  void layersPlus_pipeSuffix_parsesCommaSeparatedThresholds_preservingSignAndOrder () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3",
      "layers+=drybulb|-20,-10,0,10,20"});
    int last = App.DATA_allLayers.length - 1;
    assertEquals(App.LAYER_drybulb, App.DATA_allLayers[last]);
    assertEquals("DRYBULB", App.DATA_layerNames[last],
      "the '|thresholds' suffix must not leak into the stored layer name");
    assertArrayEquals(new float[]{-20, -10, 0, 10, 20}, App.DATA_layerContourThresholds[last], 0.0f);
  }

  @Test
  void layersPlus_pipeSuffix_singleThreshold () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3", "layers+=drybulb|0"});
    int last = App.DATA_allLayers.length - 1;
    assertArrayEquals(new float[]{0}, App.DATA_layerContourThresholds[last], 0.0f);
  }

  @Test
  void layersPlus_optionalPrefixCombinedWithPipeSuffix_bothApply () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3",
      "layers+=?drybulb|-20,-10,0,10,20"});
    int last = App.DATA_allLayers.length - 1;
    assertEquals(App.LAYER_drybulb, App.DATA_allLayers[last]);
    assertTrue(App.DATA_optionalLayers[last], "'?' must still mark the layer optional alongside a '|' suffix");
    assertEquals("DRYBULB", App.DATA_layerNames[last],
      "neither the '?' marker nor the '|thresholds' suffix must leak into the stored layer name");
    assertArrayEquals(new float[]{-20, -10, 0, 10, 20}, App.DATA_layerContourThresholds[last], 0.0f);
  }

  @Test
  void layersPlus_pipeSuffix_onFlowXLayer_isRecordedTheSameWay () {
    // Parsing itself doesn't care which layer the suffix is attached to -
    // the flowX*-specific "contour wind speed instead of a decoded field"
    // interpretation happens later in draw(), not here (see App's own
    // contourValueAt()). This only confirms the parser treats flowXonly
    // like any other layer name for "|thresholds" purposes.
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3",
      "layers+=flowXonly|10,20,30"});
    int last = App.DATA_allLayers.length - 1;
    assertEquals(App.LAYER_flowXonly, App.DATA_allLayers[last]);
    assertArrayEquals(new float[]{10, 20, 30}, App.DATA_layerContourThresholds[last], 0.0f);
  }

  // ---- STATIONANDNEARBYPOINTS+ ---------------------------------------------

  @Test
  void stationAndNearbyPoints_threeTokenForm_derivesNameFromLatLon () {
    int before = App.DATA_allStationKm.length;
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3",
      "stationAndNearbyPoints+=10,43.7,-79.4"});
    int last = App.DATA_allStationKm.length - 1;
    assertEquals(before + 1, App.DATA_allStationKm.length);
    assertEquals(10f, App.DATA_allStationKm[last], 0.0f);
    assertEquals(43.7f, App.DATA_allStationLat[last], 0.0f);
    assertEquals(-79.4f, App.DATA_allStationLon[last], 0.0f);
    assertEquals("43.7_-79.4", App.DATA_allStationName[last]);
  }

  @Test
  void stationAndNearbyPoints_fourTokenForm_usesGivenName () {
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3",
      "stationAndNearbyPoints+=0,45.4,-73.7,Montreal"});
    int last = App.DATA_allStationKm.length - 1;
    assertEquals(0f, App.DATA_allStationKm[last], 0.0f);
    assertEquals("Montreal", App.DATA_allStationName[last]);
  }

  @Test
  void stationAndNearbyPoints_wrongTokenCount_isIgnored () {
    int before = App.DATA_allStationKm.length;
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3",
      "stationAndNearbyPoints+=10,43.7"}); // only 2 tokens - needs 3 or 4
    assertEquals(before, App.DATA_allStationKm.length, "a malformed stationAndNearbyPoints+= must be ignored, not partially applied");
  }

  // ---- NOAA field-name substitution (bundled into parseArgs' tail) ---------

  @Test
  void noaaDomain_substitutesPrmslForHrrr () {
    // Idempotent and order-independent: once substituted, re-running
    // leaves it at "MSLMA_MSL" either way, so this does not depend on
    // what any earlier test in this class already did to the shared
    // static DATA_ParameterLevel table.
    App.parseArgs(new String[]{"domain=HRRR", "begin=6", "end=12", "step=3"});

    boolean found = false;
    for (String[] row : App.DATA_ParameterLevel) {
      for (String cell : row) {
        if (cell.equals("PRMSL_MSL")) fail("PRMSL_MSL must be substituted to MSLMA_MSL for HRRR");
        if (cell.equals("MSLMA_MSL")) found = true;
      }
    }
    assertTrue(found, "expected MSLMA_MSL somewhere in DATA_ParameterLevel after an HRRR run");
  }

  @Test
  void cmcDomain_leavesParameterLevelTableUnchanged () {
    String[][] before = deepCopy(App.DATA_ParameterLevel);
    App.parseArgs(new String[]{"domain=GDPS", "begin=6", "end=12", "step=3"});
    assertArrayEquals(before, App.DATA_ParameterLevel,
      "a CMC domain run must not touch DATA_ParameterLevel at all - substitution is NOAA-only");
  }
}
