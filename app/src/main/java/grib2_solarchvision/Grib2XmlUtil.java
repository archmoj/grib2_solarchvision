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
}
