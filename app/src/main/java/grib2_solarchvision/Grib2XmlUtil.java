package grib2_solarchvision;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters).
//
// Pulled out of App.java's xmlEscape and the name/unit-splitting logic
// inlined in buildParameterLegendXML. Both are small, but xmlEscape guards
// every piece of text that goes into the exported XML (parameter names,
// units, station names) and splitNameAndUnit has real edge cases (no
// parens at all, an unmatched opening paren, a name that itself contains
// parens) that were untested before this extraction - every case below was
// verified via a standalone javac/java run before this file was written.
final class Grib2XmlUtil {

  private Grib2XmlUtil () {}

  static String xmlEscape (String s) {
    if (s == null) return "";
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }

  // Splits the on-screen "Name(unit)" convention (e.g. "Temperature(C)")
  // back into { name, unit }. Falls back to { nameAndUnit, "" } whenever
  // there's no "(...)" suffix to split off - no opening paren at all, or
  // an opening paren that isn't matched by a closing one at the very end
  // of the string (the convention only recognizes a unit when the whole
  // remainder after the LAST '(' is "...)", so a name that itself
  // legitimately contains parens, e.g. "A(b)(c)", splits as name="A(b)",
  // unit="c" - the innermost/last parenthesized group wins).
  static String[] splitNameAndUnit (String nameAndUnit) {
    if (nameAndUnit == null) nameAndUnit = "";

    String name = nameAndUnit;
    String unit = "";
    int openParen = nameAndUnit.lastIndexOf('(');
    if ((openParen >= 0) && nameAndUnit.endsWith(")")) {
      name = nameAndUnit.substring(0, openParen);
      unit = nameAndUnit.substring(openParen + 1, nameAndUnit.length() - 1);
    }
    return new String[] { name, unit };
  }

  // A categorical field's own code numbers aren't a physical quantity -
  // they're an arbitrary index into some GRIB2 code table (e.g.
  // Categorical Rain/Freezing Rain/Ice Pellets/Snow, Code table 4.222 -
  // see App.java's own "case 33"/"case 34"/... ParameterNameAndUnit
  // assignments). Bilinearly blending two of those the way
  // App.buildInterpolatedSampleXML does for every other (physical) field
  // would produce something like 2.5 sitting "between" Freezing Rain and
  // Ice Pellets - a value the table doesn't define. This mirrors the
  // grib2class sibling project's own identical fix (see that project's
  // demo/render.js isCategoricalVariable): every categorical parameter's
  // own ParameterNameAndUnit string already marks this for us, the same
  // way there - the "unit" half (after splitNameAndUnit splits off the
  // trailing "(...)") mentions "Code table" somewhere, either as
  // "Code table N.M" directly or as "see Code table N.M" for a couple of
  // binary-probability parameters - rather than a physical unit like "K"
  // or "Pa". Checking for that one substring covers every one of them
  // (present or future) without a hardcoded parameter-number list.
  static boolean isCategoricalUnit (String unit) {
    return (unit != null) && unit.contains("Code table");
  }

  // Is this a plain-degree angular unit (a compass-style 0-360 value),
  // as opposed to some other unit that merely happens to contain the
  // word "degree" (e.g. "degree per day", a temperature TREND, not an
  // angle - confirmed via App.java's own "Surface Temperature
  // Trend(degree per day)")? Every genuinely angular unit actually used
  // in App.java's own ParameterNameAndUnit assignments is one of this
  // exact handful of spellings - "true" (the oceanic convention of
  // dropping the word "degree" and keeping only "true", e.g. "Wind
  // Direction (from which blowing)(true)"), "deg"/"Deg", "degree",
  // "degree true"/"degree True", or the bare "°" glyph - confirmed via
  // grep against App.java at the time this was written, so this checks
  // for those exact spellings (case-insensitively) rather than merely
  // containing "degree", which "degree per day" would also wrongly
  // match. Not exported on its own - see isCircularDirectionNameAndUnit
  // below, which also requires the parameter's own NAME to say
  // "direction": unit alone isn't enough, since a handful of other,
  // non-circular GRIB2 parameters (lon/lat coordinates, "Critical
  // Angle(Degree)") also happen to use a plain degree unit without being
  // something a ring0 sample should ever circularly average.
  private static boolean isPlainDegreeUnit (String unit) {
    if (unit == null) return false;
    String u = unit.trim().toLowerCase();
    return u.equals("true") || u.equals("deg") || u.equals("degree") || u.equals("degree true") || u.equals("°");
  }

  // Is this a circular/angular field (wind direction, wave direction,
  // current direction, ...) that a dist_ring="0" sample must interpolate
  // by circular mean (see Grib2Geodesy.bilinearCircularMeanDeg) rather
  // than by the ordinary bilinear blend App.buildInterpolatedSampleXML
  // uses for every other (non-circular) field? Two-part check, both
  // required: the parameter's own NAME (the half of "Name(unit)" before
  // the unit - see splitNameAndUnit) mentions "direction" - matching
  // every circular-direction parameter this project decodes (Wind
  // Direction, Geostrophic/Transport/Tropical Wind Direction, Direction
  // of Wind/Swell Waves, Primary/Secondary/Peak Wave Direction, Current
  // Direction, Direction of Ice Drift, ... - confirmed via grep against
  // App.java at the time this was written) - AND its own unit is a plain
  // degree unit (isPlainDegreeUnit above). Neither check alone is
  // reliable: "Wave Directional Width(-)" and "Bidirectional Reflecance
  // Factor(Numeric)" both contain "direction" as a substring without
  // being an angle at all (their own units, "-" and "Numeric", correctly
  // fail the unit check); "Latitude of Presure Point(deg)" and "Critical
  // Angle(Degree)" both use a plain degree unit without being a
  // direction (their own names correctly fail the name check); and
  // "Drainage Direction(See Table 4.250)" has "direction" in its name but
  // a code-table unit, not a continuous degree value, so it fails the
  // unit check too (and is itself a categorical field - see
  // isCategoricalUnit above - not a circular one). Requiring both
  // together is what actually isolates "a continuous, wraps-at-360
  // bearing" from everything else in this file's own vocabulary.
  static boolean isCircularDirectionNameAndUnit (String nameAndUnit) {
    String[] parts = splitNameAndUnit(nameAndUnit);
    String name = parts[0];
    String unit = parts[1];
    return (name != null) && name.toLowerCase().contains("direction") && isPlainDegreeUnit(unit);
  }
}
