package grib2_solarchvision;

import java.util.Calendar;
import java.util.TimeZone;

// Dependency-free (no Processing/Guava/Unidata imports - see
// Grib2NumericCodec's own doc comment for why that matters). Pulled out
// of App.java's validTimeString/runTimeString/formatYYYYMMDDHH, which
// compute a model run's valid (forecast) time by adding forecastHour
// hours to the run's start time - real calendar arithmetic (month/year/
// leap-year rollovers). App.java's own formatYYYYMMDDHH used Processing's
// nf(value, digits) for zero-padding, not available outside a Processing
// sketch, so this class uses String.format("%0Nd", ...) instead -
// verified to produce identical output for the non-negative, fixed-width
// values this project ever passes it.
final class Grib2TimeFormat {

  private Grib2TimeFormat () {}

  // Same zero-padding behavior as Processing's nf(value, digits) for the
  // non-negative values used here.
  static String formatYYYYMMDDHH (int y, int mo, int d, int h) {
    return String.format("%04d%02d%02d%02d", y, mo, d, h);
  }

  // forecastHour hours after the model run's start time, as YYYYMMDDHH.
  // Uses java.util.Calendar in UTC so month/year/leap-year rollovers (Dec
  // 31 -> Jan 1, Feb 28/29, an hour count that pushes past 24) are handled
  // by the JDK's own calendar arithmetic rather than hand-rolled modular
  // math - see Grib2TimeFormatTest for the specific rollovers this guards.
  static String validTimeString (int modelYear, int modelMonth, int modelDay, int modelRun, int forecastHour) {
    Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
    cal.clear();
    cal.set(modelYear, modelMonth - 1, modelDay, modelRun, 0, 0);
    cal.add(Calendar.HOUR_OF_DAY, forecastHour);
    return formatYYYYMMDDHH(
      cal.get(Calendar.YEAR),
      cal.get(Calendar.MONTH) + 1,
      cal.get(Calendar.DAY_OF_MONTH),
      cal.get(Calendar.HOUR_OF_DAY)
    );
  }
}
