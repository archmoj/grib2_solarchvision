package grib2_solarchvision;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

// Regression guard for Grib2XmlUtil, which guards every piece of text
// placed into the exported XML. splitNameAndUnit's edge cases (no parens,
// an unmatched opening paren, a name that itself contains parens) were
// untested before this extraction - every case here was independently
// verified via a standalone javac/java run before this test was written.
class Grib2XmlUtilTest {

  @Test
  void xmlEscape_escapesAllFourSpecialCharacters () {
    assertEquals("A &amp; B &lt;tag&gt; &quot;quoted&quot;",
      Grib2XmlUtil.xmlEscape("A & B <tag> \"quoted\""));
  }

  @Test
  void xmlEscape_nullInput_returnsEmptyString () {
    assertEquals("", Grib2XmlUtil.xmlEscape(null));
  }

  @Test
  void xmlEscape_plainText_isUnchanged () {
    assertEquals("Temperature", Grib2XmlUtil.xmlEscape("Temperature"));
  }

  @Test
  void splitNameAndUnit_typicalNameUnit () {
    assertArrayEquals(new String[] { "Temperature", "C" },
      Grib2XmlUtil.splitNameAndUnit("Temperature(C)"));
  }

  @Test
  void splitNameAndUnit_noParens_wholeStringIsName () {
    assertArrayEquals(new String[] { "NoParens", "" },
      Grib2XmlUtil.splitNameAndUnit("NoParens"));
  }

  @Test
  void splitNameAndUnit_unmatchedOpenParen_wholeStringIsName () {
    // No trailing ")" - doesn't match the "Name(unit)" convention, so the
    // whole string is treated as the name rather than guessing.
    assertArrayEquals(new String[] { "Unmatched(Paren", "" },
      Grib2XmlUtil.splitNameAndUnit("Unmatched(Paren"));
  }

  @Test
  void splitNameAndUnit_nameItselfContainsParens_splitsOnTheLastOne () {
    assertArrayEquals(new String[] { "A(b)", "c" },
      Grib2XmlUtil.splitNameAndUnit("A(b)(c)"));
  }

  @Test
  void splitNameAndUnit_emptyString () {
    assertArrayEquals(new String[] { "", "" },
      Grib2XmlUtil.splitNameAndUnit(""));
  }

  @Test
  void splitNameAndUnit_onlyAUnit_emptyName () {
    assertArrayEquals(new String[] { "", "OnlyUnit" },
      Grib2XmlUtil.splitNameAndUnit("(OnlyUnit)"));
  }

  @Test
  void splitNameAndUnit_nullInput_treatedAsEmptyString () {
    assertArrayEquals(new String[] { "", "" },
      Grib2XmlUtil.splitNameAndUnit(null));
  }

  // isCategoricalUnit: a dist_ring="0" sample should be nearest-neighbor,
  // not bilinear, for exactly these units - see App.isCategoricalParameter/
  // buildNearestRing0SampleXML. Every string below is a real "unit" half
  // App.java's own ParameterNameAndUnit assignments produce (confirmed via
  // grep against App.java at the time this was written), not a made-up
  // example, so this doubles as a regression guard against a future
  // ParameterNameAndUnit edit drifting away from the "Code table" wording
  // this detection relies on.

  @Test
  void isCategoricalUnit_codeTableDirectly_categorical () {
    // e.g. "Categorical Rain(Code table 4.222)"
    assertEquals(true, Grib2XmlUtil.isCategoricalUnit("Code table 4.222"));
  }

  @Test
  void isCategoricalUnit_anotherCodeTableNumber_categorical () {
    // e.g. "Cloud Top Height Quality Indicator(Code table 4.219)"
    assertEquals(true, Grib2XmlUtil.isCategoricalUnit("Code table 4.219"));
  }

  @Test
  void isCategoricalUnit_seeCodeTablePrefix_categorical () {
    // e.g. "Binary Probability of Precipitation Exceeding Average
    // Recurrence Intervals (ARI)(see Code table 4.222)" - "Code table"
    // isn't the first word here, so this only passes if the check looks
    // for the substring anywhere, not just at the start.
    assertEquals(true, Grib2XmlUtil.isCategoricalUnit("see Code table 4.222"));
  }

  @Test
  void isCategoricalUnit_physicalUnit_notCategorical () {
    assertEquals(false, Grib2XmlUtil.isCategoricalUnit("K"));
  }

  @Test
  void isCategoricalUnit_emptyUnit_notCategorical () {
    assertEquals(false, Grib2XmlUtil.isCategoricalUnit(""));
  }

  @Test
  void isCategoricalUnit_nullUnit_notCategorical () {
    assertEquals(false, Grib2XmlUtil.isCategoricalUnit(null));
  }

  // isCircularDirectionNameAndUnit: a dist_ring="0" sample should be
  // circularly averaged, not bilinearly blended as raw numbers, for
  // exactly these full "Name(unit)" strings - see App.
  // isCircularDirectionParameter/buildInterpolatedSampleXML and
  // Grib2Geodesy.bilinearCircularMeanDeg. Every string below (both the
  // ones expected true and the ones expected false) is a real
  // ParameterNameAndUnit value App.java's own case labels produce
  // (confirmed via grep against App.java at the time this was written),
  // chosen specifically because each false case fails only ONE of the
  // two required signals (name mentions "direction", unit is a plain
  // degree unit) - proving both are actually load-bearing, not just one
  // of them doing all the work.

  @Test
  void isCircularDirectionNameAndUnit_windDirection_true () {
    assertEquals(true, Grib2XmlUtil.isCircularDirectionNameAndUnit("Wind Direction (from which blowing)(true)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_geostrophicWindDirection_degreeSymbol () {
    assertEquals(true, Grib2XmlUtil.isCircularDirectionNameAndUnit("Geostrophic Wind Direction(°)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_transportWindDirection_deg () {
    assertEquals(true, Grib2XmlUtil.isCircularDirectionNameAndUnit("Transport Wind Direction(Deg)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_directionOfWindWaves_degreeTrue () {
    assertEquals(true, Grib2XmlUtil.isCircularDirectionNameAndUnit("Direction of Wind Waves(degree true)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_currentDirection_degreeTrueCapitalized () {
    assertEquals(true, Grib2XmlUtil.isCircularDirectionNameAndUnit("Current Direction(degree True)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_meanDirectionOfTotalSwell_plainDegree () {
    assertEquals(true, Grib2XmlUtil.isCircularDirectionNameAndUnit("Mean Direction of Total Swell(degree)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_waveDirectionalWidth_rightUnitWrongName_notCircular () {
    // Contains "direction" (as a substring of "Directional") but its own
    // unit, "-", is not a degree unit at all: this is a width/spread
    // value, not an angle.
    assertEquals(false, Grib2XmlUtil.isCircularDirectionNameAndUnit("Wave Directional Width(-)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_bidirectionalReflectanceFactor_notCircular () {
    // Also contains "direction" (as a substring of "Bidirectional") with
    // a non-degree unit ("Numeric") - the same failure mode as above,
    // different parameter.
    assertEquals(false, Grib2XmlUtil.isCircularDirectionNameAndUnit("Bidirectional Reflecance Factor(Numeric)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_latitudeOfPressurePoint_rightUnitWrongName_notCircular () {
    // Plain degree unit ("deg") but its own name doesn't say "direction" -
    // this is a coordinate, not a heading, and (unlike a compass bearing)
    // isn't something a ring0 sample should circularly average.
    assertEquals(false, Grib2XmlUtil.isCircularDirectionNameAndUnit("Latitude of Presure Point(deg)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_criticalAngle_rightUnitWrongName_notCircular () {
    assertEquals(false, Grib2XmlUtil.isCircularDirectionNameAndUnit("Critical Angle(Degree)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_drainageDirection_rightNameWrongUnit_notCircular () {
    // Its name says "Direction", but its own unit is a GRIB2 code table
    // reference, not a continuous degree value - this is itself a
    // categorical field (see isCategoricalUnit), not a circular one.
    assertEquals(false, Grib2XmlUtil.isCircularDirectionNameAndUnit("Drainage Direction(See Table 4.250)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_surfaceTemperatureTrend_degreePerDay_notCircular () {
    // "degree per day" contains the substring "degree" but is a
    // temperature TREND (a rate), not an angle - this is also excluded
    // by the name check (no "direction"), but exists specifically to
    // prove isPlainDegreeUnit itself doesn't match on "contains degree".
    assertEquals(false, Grib2XmlUtil.isCircularDirectionNameAndUnit("Surface Temperature Trend(degree per day)"));
  }

  @Test
  void isCircularDirectionNameAndUnit_nullInput_notCircular () {
    assertEquals(false, Grib2XmlUtil.isCircularDirectionNameAndUnit(null));
  }
}
