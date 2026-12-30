package grib2_solarchvision;


import processing.core.*;
import processing.data.*;
import processing.event.*;
import processing.pdf.*;

import gifAnimation.*;

import java.util.Arrays;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;

import java.io.File;
import java.io.IOException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

public class App extends PApplet {

  static int SOLARCHVISION_H_Pixel = 750;
  static int SOLARCHVISION_W_Pixel = PApplet.parseInt(SOLARCHVISION_H_Pixel * 2.0f);

  static float MessageSize =  12.0f;

  static int SOLARCHVISION_A_Pixel = 0; // menu bar
  static int SOLARCHVISION_B_Pixel = PApplet.parseInt(3.0f * MessageSize); // tool bar
  static int SOLARCHVISION_C_Pixel = PApplet.parseInt(3.0f * MessageSize); // command bar
  static int SOLARCHVISION_D_Pixel = PApplet.parseInt(7.5f * MessageSize); // time bar

  static float initialZoom = 1; //2;
  static float initialCenX = 0; //0.5f;
  static float initialCenY = 0; //0.25f;

  public void settings() {
    size(
      SOLARCHVISION_W_Pixel,
      SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + SOLARCHVISION_C_Pixel + SOLARCHVISION_D_Pixel,
      P2D
    );
  }

  static public void main(String[] passedArgs) {
    String[] appletArgs = new String[] { "grib2_solarchvision.App" };

    if (passedArgs == null || passedArgs.length == 0) {
      passedArgs = new String[] {
        //"domain=HRRR",
        //"domain=GFS",
        //"domain=GEFS",
        //"domain=GEPS",
        //"domain=REPS",
        //"domain=GDPS",
        "domain=RDPS",
        //"domain=HRDPS",
        //"domain=GDWPS",
        //"domain=Lake-Erie",
        //"domain=Lake-Huron-Michigan",
        //"domain=Lake-Ontario",
        //"domain=Lake-Superior",
        //"domain=RDWPS",
        //"domain=RDPA",
        //"domain=HRDPA",
        //"domain=RRFS",
        //"domain=REFS-CONUS",
        //"domain=REFS-AK",
        //"domain=REFS-HI",
        //"domain=REFS-PR",

        //"year="  + nf(year() , 4),
        //"month=" + nf(month(), 2),
        //"day="   + nf(day()  , 2)

        "run=00Z",
        "begin=0",
        "end=3",
        "step=24",

        //"layers+=swellwavesheight",
        //"layers+=windwavesheight",
        //"layers+=swellwavesheight",
        //"layers+=combwavesheight",
        //"layers+=peakwaveperiod",
        //"layers+=windwaveperiod",
        //"layers+=swellwaveperiod",

        //"layers+=flowXmeanpressure",
        "layers+=flowXprecipitation",

        "layers:=windU",
        "layers:=windV",

        "layers+=precipitation",
        //"layers+=drybulb",
        //"layers:=meanpressure",
        //"layers+=cloudcover",
        //"layers+=albedo",
        //"layers+=glohorrad",
        //"layers+=difhorrad",
        //"layers+=dirnorrad",
        //"layers+=dirnoreff",
        //"layers+=south00",
        //"layers+=windspd",

        //"layers+=pastprecip",

        "levels+=surface",

        "auto=USER",
        //"auto=GIF",

        //"tmpdir=/home/solarch/org/grib2_solarchvision/temp/",
        //"outdir=/home/solarch/org/grib2_solarchvision/screenshot/",

        //"DEBUG=1",
      };
    }

    println("BaseFolder: " + BaseFolder);

    println("args:");
    println(Arrays.toString(passedArgs));

    parseArgs(passedArgs);

    if (automated == AUTO_PREFLIGHT) {
      // Deliberately never reaches PApplet.main() below - that's what
      // creates the window/P2D renderer, which is the only reason any
      // other run of this app needs xvfb at all. parseArgs() just
      // above has already resolved the domain, run, layers and levels
      // (all static fields), which is everything printPreflightReport()
      // needs, so a bare `new App()` is enough to call its instance
      // methods (getGrib2Filename/getGrib2Link/probeUrlExists/
      // rrfsMatchLayerInIndex) - none of them touch anything
      // Processing-GUI-related, only HTTP and the static DATA_* fields.
      new App().printPreflightReport();
      return;
    }

    println("Launching app...");

    PApplet.main(concat(appletArgs, passedArgs));
  }

  static String BaseFolder = System.getProperty("user.dir") + "/..";

  boolean log = false;

  void sout(String a) {
    if (log) {
      _println(a);
    }
  }

  String[] getfiles (String _Folder) {
    sout("IN='" + _Folder + "'");

    File dir = new File(_Folder);

    String[] filenames = dir.list();

    if (filenames == null) {
      filenames = new String [0];
    }

    sout("[");
    for (int i = 0; i < filenames.length; i++) {
      sout("\t'" + filenames[i] + "'");
    }
    sout("]");

    return filenames;
  }

  static String CITIES_Coordinates = BaseFolder + "/input/coordinate/cities.txt";
  static String COUNTRY_Coordinates = BaseFolder + "/input/coordinate/boundaries.txt";
  static String SHOP_Coordinates = BaseFolder + "/input/coordinate/shop.csv";

  static String TempFolder = BaseFolder + "/temp/";
  static String OutputFolder = BaseFolder + "/output/";

  static String Jpeg2000Folder = TempFolder + "jp2/";
  static String PngFolder = TempFolder + "png/";
  static String CcsdsFolder = TempFolder + "ccsds/";
  static String Grib2Folder = TempFolder + "grib2/";

  static boolean SaveGrib2 = false;

  static String RECENT_OBSERVED_directory = TempFolder + "swob/";
  String[] RECENT_OBSERVED_XML_Files = getfiles(RECENT_OBSERVED_directory);
  int Download_RECENT_OBSERVED = 1;

  int numberOfNearestStations_RECENT_OBSERVED = 1063; // <<<<<<<
  int[] nearest_Station_RECENT_OBSERVED_id = new int [numberOfNearestStations_RECENT_OBSERVED];
  float[] nearest_Station_RECENT_OBSERVED_dist = new float [numberOfNearestStations_RECENT_OBSERVED];

  PImage[] EARTH_IMAGES;
  float[][] EARTH_IMAGES_BoundariesX;
  float[][] EARTH_IMAGES_BoundariesY;
  String EARTH_IMAGES_Path = BaseFolder + "/input/earth_map";
  String[] EARTH_IMAGES_Filenames = sort(getfiles(EARTH_IMAGES_Path));

  final int STAT_N_Base = 0;

  final int STAT_N_MidLow = 1;
  final int STAT_N_Middle = 2;
  final int STAT_N_MidHigh = 3;

  final int STAT_N_M25 = 4;
  final int STAT_N_M50 = 5;
  final int STAT_N_M75 = 6;

  final int STAT_N_Min = 7;
  final int STAT_N_Ave = 8;
  final int STAT_N_Max = 9;

  final int STAT_N_SpecialMention = 10;

  String[] STAT_N_Title = {
    "Base Scenarios ",

    "Mid-LOW*       ",
    "MIDDLE*        ",
    "Mid-HIGH*      ",

    "25th Percentile",
    "50th P.(Median)",
    "75th Percentile",

    "MINIMUM        ",
    "AVERAGE        ",
    "MAXIMUM        ",

    "SPECIAL-MENTION"
  };

  PGraphics pdfExport;
  GifMaker gifExport;

  static final int USER_INT = 0; // User interface
  static final int AUTO_PDF = 1; // Auto PDF
  static final int AUTO_GIF = 2; // Auto GIF
  static final int AUTO_BMP = 3; // Auto BMP
  static final int AUTO_JPG = 4; // Auto JPG
  static final int AUTO_PNG = 5; // Auto PNG
  static final int AUTO_TIF = 6; // Auto TIF
  static final int AUTO_XML = 7; // Auto XML point-sample export
  static final int AUTO_PREFLIGHT = 8; // Auto Preflight: NDJSON per-layer/level
    // availability report for CMC/NOAA domains' optional layers, printed
    // to stdout by printPreflightReport() straight from the static
    // main() below, never entering PApplet.main()/setup()/draw() - no
    // window, no renderer, no xvfb needed, so it runs from a plain
    // command line. See printPreflightReport()'s own comment for the
    // output format.

  static int automated = USER_INT;

  static String dataCentre = "";
  static int dataCentreID = 0; // raw GRIB2 Section 1 originating/generating centre code (e.g. 54=CMC, 7=NOAA)

  static int DATA_ModelYear = year();
  static int DATA_ModelMonth = month();
  static int DATA_ModelDay = day();

  static int DATA_ModelRun = -1;
  static int DATA_ModelTime = -1; // i.e. forecast hour
  static int DATA_ModelBegin = -1;
  static int DATA_ModelStep = -1;
  static int DATA_ModelEnd = -1;
  // Defaults for the optional-layer retry/giveup mechanism (see the
  // ATTEMPT/GIVEUP config parsing and DOWNLOAD_DATA_GRID below) -
  // overridable per run via "attempt="/"giveup=" config lines, added
  // 2026-12-06.
  static int DATA_OptionalAttempt = 2;
  static int DATA_OptionalGiveup = 3;

  static int[] DATA_allStatistics = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10}; // 0:Base 1:Mid-Low 2:Middle 3:Mid-High 4:25th-Percentile 5:Median 6:75th-Percentile 7:Minimum 8:Average 9:Maximum 10:Spetial-Mention

  static int DATA_numLevels = -1;
  static int DATA_numLayers = -1;
  static int DATA_numMembers = -1;
  static int DATA_numTimes = -1; // download n grib2 files in front

  static final int DOMAIN_PROPERTY00 = 0; // desirable name for model outside program
  static final int DOMAIN_PROPERTY01 = 1; // type of model
  static final int DOMAIN_PROPERTY02 = 2;
  static final int DOMAIN_PROPERTY03 = 3;
  static final int DOMAIN_PROPERTY04 = 4;
  static final int DOMAIN_PROPERTY05 = 5;
  static final int DOMAIN_PROPERTY06 = 6;
  static final int DOMAIN_PROPERTY07 = 7;
  static final int DOMAIN_PROPERTY08 = 8;
  static final int DOMAIN_PROPERTY09 = 9;
  static final int DOMAIN_PROPERTY10 = 10;
  static final int DOMAIN_PROPERTY11 = 11;

  static String[][] DATA_allDomains = {
    { "CanSIPS", "CanSIPS", "CMC", "https://dd.weather.gc.ca/", "model_cansips/100km/forecast", "MSC_CanSIPS", "LatLon1.0", ".grib2", "100", "40", "1", "1" },

    { "GEPS", "GEPS", "CMC", "https://dd.weather.gc.ca/", "ensemble/geps/grib2/raw", "CMC_geps-raw", "latlon0p5x0p5", "_allmbrs.grib2", "100", "21", "6", "384" },

    { "REPS", "REPS", "CMC", "https://dd.weather.gc.ca/", "ensemble/reps/10km/grib2", "MSC_REPS", "RLatLon0.09x0.09", ".grib2", "15", "21", "3", "72" },

    { "GDPS", "GDPS", "CMC", "https://dd.weather.gc.ca/", "model_gdps/15km", "MSC_GDPS", "LatLon0.15", ".grib2", "25", "1", "1", "240" },

    // RDPS's forecast-hour folders run 000 through 084 on MSC Datamart.
    { "RDPS", "RDPS", "CMC", "https://dd.weather.gc.ca/", "model_rdps/10km", "MSC_RDPS", "RLatLon0.09", ".grib2", "10", "1", "1", "84" },

    { "HRDPS", "HRDPS", "CMC", "https://dd.weather.gc.ca/", "model_hrdps/continental/2.5km", "MSC_HRDPS", "RLatLon0.0225", ".grib2", "2.5", "1", "1", "48" },

    { "GDWPS", "GDWPS", "CMC", "https://dd.weather.gc.ca/", "model_gdwps/25km", "MSC_GDWPS", "LatLon0.25", ".grib2", "25", "1", "1", "48" },

    { "Lake-Erie", "RDWPS", "CMC", "https://dd.weather.gc.ca/", "model_rdwps/erie/1km", "MSC_RDWPS-Lake-Erie", "LatLon0.009x0.012", ".grib2", "5", "1", "1", "48" },
    { "Lake-Huron-Michigan", "RDWPS", "CMC", "https://dd.weather.gc.ca/", "model_rdwps/huron-michigan/1km", "MSC_RDWPS-Lake-Huron-Michigan", "LatLon0.009x0.012", ".grib2", "5", "1", "1", "48" },
    { "Lake-Ontario", "RDWPS", "CMC", "https://dd.weather.gc.ca/", "model_rdwps/ontario/1km", "MSC_RDWPS-Lake-Ontario", "LatLon0.009x0.012", ".grib2", "5", "1", "1", "48" },
    { "Lake-Superior", "RDWPS", "CMC", "https://dd.weather.gc.ca/", "model_rdwps/superior/1km", "MSC_RDWPS-Lake-Superior", "LatLon0.009x0.012", ".grib2", "5", "1", "1", "48" },
    { "RDWPS", "RDWPS", "CMC", "https://dd.weather.gc.ca/", "model_rdwps/national/2.5km", "MSC_RDWPS", "RLatLon0.0225", ".grib2", "5", "1", "1", "48" },

    { "RDPA", "RDPA", "CMC", "https://dd.weather.gc.ca/", "model_rdpa/10km", "MSC_RDPA", "RLatLon0.09", ".grib2", "5", "1", "6", "1" },

    { "HRDPA", "HRDPA", "CMC", "https://dd.weather.gc.ca/", "model_hrdpa/2.5km", "MSC_HRDPA", "RLatLon0.0225", ".grib2", "5", "1", "6", "1" },

    { "Montreal-TroisRivieres",               "SHOP", "CMC", "https://collaboration.cmc.ec.gc.ca/cmc/cmoi/", "SHOP/data/csv", "CMC_shop-analysis", "Montreal-TroisRivieres", ".csv", "1", "1", "24", "0" },
/*
    { "Montreal-TroisRivieres-Assomption",    "SHOP", "CMC", "https://collaboration.cmc.ec.gc.ca/cmc/cmoi/", "SHOP/data/csv", "CMC_shop-analysis", "Montreal-TroisRivieres-Assomption", ".csv", "1", "1", "24", "0" },
    { "Montreal-TroisRivieres-DuLoup",        "SHOP", "CMC", "https://collaboration.cmc.ec.gc.ca/cmc/cmoi/", "SHOP/data/csv", "CMC_shop-analysis", "Montreal-TroisRivieres-DuLoup", ".csv", "1", "1", "24", "0" },
    { "Montreal-TroisRivieres-GreatLakes",    "SHOP", "CMC", "https://collaboration.cmc.ec.gc.ca/cmc/cmoi/", "SHOP/data/csv", "CMC_shop-analysis", "Montreal-TroisRivieres-GreatLakes", ".csv", "1", "1", "24", "0" },
    { "Montreal-TroisRivieres-Maskinonge",    "SHOP", "CMC", "https://collaboration.cmc.ec.gc.ca/cmc/cmoi/", "SHOP/data/csv", "CMC_shop-analysis", "Montreal-TroisRivieres-Maskinonge", ".csv", "1", "1", "24", "0" },
    { "Montreal-TroisRivieres-Mip",           "SHOP", "CMC", "https://collaboration.cmc.ec.gc.ca/cmc/cmoi/", "SHOP/data/csv", "CMC_shop-analysis", "Montreal-TroisRivieres-Mip", ".csv", "1", "1", "24", "0" },
    { "Montreal-TroisRivieres-Nicolet",       "SHOP", "CMC", "https://collaboration.cmc.ec.gc.ca/cmc/cmoi/", "SHOP/data/csv", "CMC_shop-analysis", "Montreal-TroisRivieres-Nicolet", ".csv", "1", "1", "24", "0" },
    { "Montreal-TroisRivieres-Richelieu",     "SHOP", "CMC", "https://collaboration.cmc.ec.gc.ca/cmc/cmoi/", "SHOP/data/csv", "CMC_shop-analysis", "Montreal-TroisRivieres-Richelieu", ".csv", "1", "1", "24", "0" },
    { "Montreal-TroisRivieres-RiveSudCanal",  "SHOP", "CMC", "https://collaboration.cmc.ec.gc.ca/cmc/cmoi/", "SHOP/data/csv", "CMC_shop-analysis", "Montreal-TroisRivieres-RiveSudCanal", ".csv", "1", "1", "24", "0" },
    { "Montreal-TroisRivieres-SaintFrancois", "SHOP", "CMC", "https://collaboration.cmc.ec.gc.ca/cmc/cmoi/", "SHOP/data/csv", "CMC_shop-analysis", "Montreal-TroisRivieres-SaintFrancois", ".csv", "1", "1", "24", "0" },
*/

    { "IFS", "IFS", "ECMWF", "https://data.ecmwf.int/forecasts", "ifs/0p25/oper", "oper", "fc", ".grib2", "9", "1", "3", "360" },

    { "GEFS", "GEFS", "NOAA", "https://nomads.ncep.noaa.gov/cgi-bin/filter", "_gefs_atmos_0p25s.pl", "gefs", "0p25", "pgrb2s.0p25", "100", "1", "6", "384" },

    { "GFS", "GFS", "NOAA", "https://nomads.ncep.noaa.gov/cgi-bin/filter", ".pl", "gfs", "0p25", "pgrb2", "25", "1", "1", "384" },

    // NAM11 (awak3d/Alaska), NAM12 (conusnest.hiresf) and NAM32 (awip32)
    // are gone: NOAA retired the entire NAM model (NOAA Service Change
    // Notice SCN26-47) effective 2026-11-03 1200 UTC, replaced by RRFS.
    // Every NAM NOMADS URL this app could build 404s permanently now, so
    // there's nothing left to point these 3 domain rows at. RRFS/REFS
    // (SCN26-48) have no equivalent grib-filter CGI - only https-only
    // full 3km-resolution files per forecast hour - so reinstating these
    // against RRFS would need new download/subsetting logic, not a
    // parameter swap in these rows.

    { "RAP", "RAP", "NOAA", "https://nomads.ncep.noaa.gov/cgi-bin/filter", ".pl", "rap", "awp130pgrbf", "grib2", "13", "1", "1", "18" },

    // HRRR's 00Z run has hourly files f00 through f48 on NOMADS (48 is
    // HRRR's normal reach on 00/06/12/18Z; other cycles are shorter, but
    // the app always hardcodes run=00Z here - see xml-export.yml).
    { "HRRR", "HRRR", "NOAA", "https://nomads.ncep.noaa.gov/cgi-bin/filter", "_2d.pl", "hrrr", "wrfsfcf", "grib2", "3", "1", "1", "48" },

    { "GLWU", "GLWU", "NOAA", "https://nomads.ncep.noaa.gov/cgi-bin/filter", ".pl", "glwu", "glwu.grlr_500m", "grib2", "0.5", "1", "1", "23"},

    // RRFS, NOAA's 2026-11-03 replacement for the retired NAM (see the
    // comment above). No grib-filter CGI exists for this domain - NOMADS
    // only publishes an HTTPS link for RRFS, no "grib filter" link like
    // GFS/HRRR/RAP each have. Every forecast hour is one large
    // multi-message file (rrfs.tCCz.2dfld.3km.fFFF.conus.grib2) with a
    // companion ":"-delimited text .idx index alongside it, same as
    // every other NCEP grib2 product. Fetched the same way IFS is below
    // (a per-hour index lookup, then one byte-range HTTP GET per layer)
    // - see the RRFS branch in getGrib2Link()/getGrib2Filename() and the
    // big per-layer fetch block further down. Hourly cycles, f000-f084,
    // 3km CONUS grid.
    { "RRFS", "RRFS", "NOAA", "https://nomads.ncep.noaa.gov/pub/data/nccf/com/rrfs/prod/rrfs.", "2dfld.3km", "conus", "", ".grib2", "3", "1", "1", "84" },

    // REFS, RRFS's ensemble companion (NOAA Service Change Notice
    // SCN26-48, same notice that introduced RRFS above) - replaces
    // HREF/SREF/HiresW. Five real ensemble members exist underneath,
    // but this app only fetches the "mean" product type (one of eight
    // REFS publishes: mean/sprd/pmmn/lpmm/avrg/prob/eas/ffri) - the only
    // one whose fields are plain scalar grids like every other domain
    // here; the rest are spread/probability/exceedance products with no
    // single-value-per-point meaning to render. DOMAIN_PROPERTY09 is "1"
    // for exactly that reason (an already-aggregated field, not an
    // undercount the way GEFS's "1" is - see the GEFS domain row's own
    // comment).
    //
    // URL shape:
    //   https://nomads.ncep.noaa.gov/pub/data/nccf/com/refs/prod/refs.YYYYMMDD/HH/ensprod/
    //     (HH: 00/06/12/18, same cycles as RRFS) holds
    //     refs.tHHz.mean.fFF.DOMAIN.grib2 (+ matching .grib2.idx), FF
    //     2-digit (01-60, hourly), DOMAIN one of conus/ak/hi/pr. One
    //     extra "ensprod/" path segment that RRFS's own URL doesn't have
    //     - see the new REFS branch in getGrib2Link() below.
    //
    // Fetched the same idx+byte-range way as RRFS (rrfsMatchLayerInIndex
    // is shared between them, including the two places it needs a
    // REFS-specific override - see that method's own comments). Its
    // field set (temp/dewpoint/wind/cloud cover/CAPE/HLCY/soil/precip)
    // overlaps most of what RRFS already provides but has genuinely NO
    // solar-radiation or albedo fields, unlike every other domain this
    // app renders. Left as ordinary optional layers below rather than
    // hidden - they report "unavailable" through the usual pre-flight
    // mechanism instead of silently never being offered.
    { "REFS-CONUS", "REFS", "NOAA", "https://nomads.ncep.noaa.gov/pub/data/nccf/com/refs/prod/refs.", "mean", "conus", "", ".grib2", "3", "1", "1", "60" },
    { "REFS-AK", "REFS", "NOAA", "https://nomads.ncep.noaa.gov/pub/data/nccf/com/refs/prod/refs.", "mean", "ak", "", ".grib2", "3", "1", "1", "60" },
    { "REFS-HI", "REFS", "NOAA", "https://nomads.ncep.noaa.gov/pub/data/nccf/com/refs/prod/refs.", "mean", "hi", "", ".grib2", "3", "1", "1", "60" },
    { "REFS-PR", "REFS", "NOAA", "https://nomads.ncep.noaa.gov/pub/data/nccf/com/refs/prod/refs.", "mean", "pr", "", ".grib2", "3", "1", "1", "60" }
  };

  static int Current_domainID = -1;

  static String[][] DATA_ParameterLevel = {
    // Fixed 2026-12-06: was "APCP-Accum6h_Sfc" (hyphen before "Accum"),
    // which the GDPS/RDPS .replace() chain below never matches (it only
    // matches "APCP_", underscore) - this row passed through unchanged
    // and never matched the real file. Confirmed live on RDPS the same
    // day: the real file is "Precip-Accum6h_Sfc". Renamed to match the
    // naming convention already used for the 3h rows below it
    // ("ARAIN3H_" etc.) - a number+H suffix glued onto the prefix with
    // no hyphen - and paired with a new .replace() rule
    // ("APCP6H_"->"Precip-Accum6h_") in the GDPS/RDPS chain.
    {"APCP6H_Sfc", "", "", "", "", "", "", "", ""},

    {"PRATE_Sfc", "", "", "", "", "", "", "", ""},
    {"APCP_Sfc", "", "", "", "", "", "", "", ""}, // accumuative
    {"ARAIN_Sfc", "", "", "", "", "", "", "", ""}, // accumuative
    {"AFRAIN_Sfc", "", "", "", "", "", "", "", ""}, // accumuative
    {"AICEP_Sfc", "", "", "", "", "", "", "", ""}, // accumuative
    {"ASNOW_Sfc", "", "", "", "", "", "", "", ""}, // accumuative

    // These are 3-hour accumulated-by-type fields (matching this app's
    // own 3h XML export/import step):
    //   - GDPS/RDPS: Rain-Accum3h / FreezingRain-Accum3h /
    //     IcePellets-Accum3h / Snow-Accum3h
    //   - HRDPS: WEARN-Accum1h / WEAFR-Accum1h / WEAPE-Accum1h /
    //     WEASN-Accum1h (HRDPS has no 3h variant of these, only 1h or the
    //     full since-forecast-start "-Accum", so it falls back to 1h,
    //     the finest available window)
    // The default rows below ("ARAIN3H_Sfc" etc.) are placeholder tokens
    // in the same family as the pre-existing ARAIN_Sfc/AFRAIN_Sfc/
    // AICEP_Sfc/ASNOW_Sfc rows above (LAYER_rain etc.'s own defaults) -
    // getGrib2Filename()'s GDPS/RDPS .replace() chain turns them into the
    // real "...-Accum3h_" names, and its CMC/HRDPS branch overrides F_L
    // outright to the real "WEARN-Accum1h_Sfc" etc. names, the same way
    // it already does for LAYER_rain/freezingrain/icepellets/snow.
    //
    // NOAA side: no equivalent accumulated-by-type field exists for
    // rain/freezing-rain/ice-pellets on any NOAA domain, so those 3 rows
    // are left as-is (will come back empty on NOAA) - consistent with
    // this project's "per domain, not unified" acceptance of uneven
    // coverage. Snow is the one exception: NOAA's WEASD ("Water
    // Equivalent of Accumulated Snow Depth", 0|1|13) is real, so the
    // NOAA substitution block below wires it in for that one row.
    {"ARAIN3H_Sfc", "", "", "", "", "", "", "", ""},
    {"ASNOW3H_Sfc", "", "", "", "", "", "", "", ""},
    {"AFRAIN3H_Sfc", "", "", "", "", "", "", "", ""},
    {"AICEP3H_Sfc", "", "", "", "", "", "", "", ""},

    // VIS is NCEP's own real field (surface, meters), present in actual
    // GFS/HRRR inventories, so this row works for those 2 domains. CMC's
    // raw GDPS/RDPS/HRDPS downloads (the model_gdps/model_rdps/
    // model_hrdps product line this project pulls from) carry no plain
    // Visibility field - CMC only publishes "Visibility through liquid
    // fog" and "Visibility through ice fog" separately, and only in
    // their WEonG product, which isn't downloaded here. So expect this
    // populated for GFS/HRRR, missing for the other 5.
    {"VIS_Sfc", "", "", "", "", "", "", "", ""},

    {"DSWRF_NTAtm", "", "", "", "", "", "", "", ""}, // accumuative
    {"NLWRS_Sfc", "", "", "", "", "", "", "", ""}, // accumuative
    {"NSWRS_Sfc", "", "", "", "", "", "", "", ""}, // accumuative
    {"DLWRF_Sfc", "", "", "", "", "", "", "", ""}, // accumuative
    {"DSWRF_Sfc", "", "", "", "", "", "", "", ""}, // accumuative

    // These 2 rows are positional (this array is indexed by layer ID, in
    // addLayer() declaration order) - LAYER_solaruplong comes before
    // LAYER_solarupshort, so this row (not the next one) is the one that
    // feeds solaruplong. Previously this row was "USWRF_NTAtm" (upward
    // SHORTwave) even though it feeds the "uplong" layer, and the next
    // row was "ULWRF_NTAtm" (upward LONGwave) feeding "upshort" - the two
    // were swapped relative to their names. Fixed 2026-12-06.
    {"ULWRF_NTAtm", "", "", "", "", "", "", "", ""}, // not accumuative W/m2
    {"USWRF_NTAtm", "", "", "", "", "", "", "", ""}, // not accumuative W/m2
    {"SHTFL_Sfc", "", "", "", "", "", "", "", ""}, // not accumuative W/m2
    {"LHTFL_Sfc", "", "", "", "", "", "", "", ""}, // not accumuative W/m2

    {"SHOWA_Sfc", "", "", "", "", "", "", "", ""},
    {"4LFTX_Sfc", "", "", "", "", "", "", "", ""},
    // CAPE/HLCY level fixed 2026-12-06: was "ETAL_10000", a placeholder
    // that never matched anything real. Confirmed live on MSC Datamart
    // the same day that CAPE is "Sfc" on all 3 of GDPS/RDPS/HRDPS, and
    // HLCY is "Sfc" too on HRDPS (not confirmed present at all on
    // GDPS/RDPS - same uneven-per-domain-coverage situation as VIS_Sfc
    // above, so leaving it as "Sfc" is harmless there: still empty, but
    // because the field doesn't exist, not because of a bad level name).
    // Neither CAPE_ nor HLCY_ has a GDPS/RDPS .replace() rule below, so
    // they pass through to the filename unchanged on every CMC domain.
    {"CAPE_Sfc", "", "", "", "", "", "", "", ""},
    {"HLCY_Sfc", "", "", "", "", "", "", "", ""},

    {"WTMP_Sfc", "", "", "", "", "", "", "", ""},
    {"ICEC_Sfc", "", "", "", "", "", "", "", ""},
    {"LAND_Sfc", "", "", "", "", "", "", "", ""},

    {"SNOD_Sfc", "", "", "", "", "", "", "", ""},
    {"WEASD_Sfc", "", "", "", "", "", "", "", ""},

    // TSOIL/VSOILM fixed 2026-12-06: were "DBLL_10c", a level string that
    // doesn't match anything on any domain (also missing the trailing
    // "m"). Confirmed live on MSC Datamart the same day:
    // - GDPS/RDPS publish these translated, as "SoilTemp_DBS-0to10cm"
    //   and "SoilVolumetricWaterContent_DBS-0to10cm" (note "0to10cm",
    //   not a hyphen) - see the 2 new .replace() rules below that turn
    //   this row's "TSOIL_"/"VSOILM_" prefix into those real names.
    // - HRDPS does NOT translate these (its filename branch uses F_L
    //   directly) and uses a different level-string format, "DBS-0-10cm"
    //   (hyphen, not "to"), plus a different field name for soil
    //   moisture, "SOILW_" rather than "VSOILM_" - see the HRDPS-specific
    //   overrides below for both rows.
    {"TSOIL_DBS-0to10cm", "", "", "", "", "", "", "", ""},
    {"VSOILM_DBS-0to10cm", "", "", "", "", "", "", "", ""},

    {""         ,             "",             "",             "", "ABSV_ISBL_1000", "ABSV_ISBL_0850", "ABSV_ISBL_0700", "ABSV_ISBL_0500", "ABSV_ISBL_0250"},
    {""         ,             "",             "",             "", "VVEL_ISBL_1000", "VVEL_ISBL_0850", "VVEL_ISBL_0700", "VVEL_ISBL_0500", "VVEL_ISBL_0250"},
    {"HGT_Sfc",             "",             "",             "",  "HGT_ISBL_1000",  "HGT_ISBL_0850",  "HGT_ISBL_0700",  "HGT_ISBL_0500",  "HGT_ISBL_0250"},

    {"TMP_AGL-2m",    "TMP_AGL-40m",  "TMP_AGL-80m",  "TMP_AGL-120m",  "TMP_ISBL_1000", "TMP_ISBL_0850",  "TMP_ISBL_0700",  "TMP_ISBL_0500",  "TMP_ISBL_0250"},
    {"DPT_AGL-2m",    "DPT_AGL-40m",  "DPT_AGL-80m",  "DPT_AGL-120m",               "",              "",               "",               "",               ""},
    {"DEPR_AGL-2m",  "DEPR_AGL-40m", "DEPR_AGL-80m", "DEPR_AGL-120m", "DEPR_ISBL_1000", "DEPR_ISBL_0850", "DEPR_ISBL_0700", "DEPR_ISBL_0500", "DEPR_ISBL_0250"},
    {"SPFH_AGL-2m",  "SPFH_AGL-40m", "SPFH_AGL-80m", "SPFH_AGL-120m", "SPFH_ISBL_1000", "SPFH_ISBL_0850", "SPFH_ISBL_0700", "SPFH_ISBL_0500", "SPFH_ISBL_0250"},
    {"RH_AGL-2m",      "RH_AGL-40m",   "RH_AGL-80m",   "RH_AGL-120m",   "RH_ISBL_1000",   "RH_ISBL_0850",   "RH_ISBL_0700",   "RH_ISBL_0500",   "RH_ISBL_0250"},

    {"UGRD_AGL-10m", "UGRD_AGL-40m", "UGRD_AGL-80m", "UGRD_AGL-120m", "UGRD_ISBL_1000", "UGRD_ISBL_0850", "UGRD_ISBL_0700", "UGRD_ISBL_0500", "UGRD_ISBL_0250"},
    {"VGRD_AGL-10m", "VGRD_AGL-40m", "VGRD_AGL-80m", "VGRD_AGL-120m", "VGRD_ISBL_1000", "VGRD_ISBL_0850", "VGRD_ISBL_0700", "VGRD_ISBL_0500", "VGRD_ISBL_0250"},
    {"WIND_AGL-10m", "WIND_AGL-40m", "WIND_AGL-80m", "WIND_AGL-120m", "WIND_ISBL_1000", "WIND_ISBL_0850", "WIND_ISBL_0700", "WIND_ISBL_0500", "WIND_ISBL_0250"},
    {"WDIR_AGL-10m", "WDIR_AGL-40m", "WDIR_AGL-80m", "WDIR_AGL-120m", "WDIR_ISBL_1000", "WDIR_ISBL_0850", "WDIR_ISBL_0700", "WDIR_ISBL_0500", "WDIR_ISBL_0250"},

    {"WVDIR_Sfc", "", "", "", "", "", "", "", ""},
    // GDWPS/WAVEWATCH III's swell fields use "first swell" (FSWEL)
    // partition naming, matching the real SWHFSWEL (height) and
    // PWPFSWEL (period) rows below - the matching direction field is
    // MWDFSWEL ("MSC_GDWPS_MWDFSWEL_Sfc_..."), not SWDIR.
    {"MWDFSWEL_Sfc", "", "", "", "", "", "", "", ""},
    {"WVHGT_Sfc", "", "", "", "", "", "", "", ""},
    {"SWHFSWEL_Sfc", "", "", "", "", "", "", "", ""},
    {"HTSGW_Sfc", "", "", "", "", "", "", "", ""},
    {"PWPER_Sfc", "", "", "", "", "", "", "", ""},
    {"PPERWW_Sfc", "", "", "", "", "", "", "", ""},
    {"PWPFSWEL_Sfc", "", "", "", "", "", "", "", ""},

    {"HG_TGL_0", "", "", "", "", "", "", "", ""},
    {"WVX_TGL_0", "", "", "", "", "", "", "", ""},
    {"WVY_TGL_0", "", "", "", "", "", "", "", ""},
    {"WVMD_TGL_0", "", "", "", "", "", "", "", ""},
    {"WVDR_TGL_0", "", "", "", "", "", "", "", ""},
    {"FRO_TGL_0", "", "", "", "", "", "", "", ""},
    {"VCIS_TGL_0", "", "", "", "", "", "", "", ""},
    {"QSP_TGL_0", "", "", "", "", "", "", "", ""},
    {"TDI_TGL_0", "", "", "", "", "", "", "", ""},
    {"TMPIL_TGL_0", "", "", "", "", "", "", "", ""},

    {"PRMSL_MSL", "", "", "", "", "", "", "", ""},
    {"PRES_Sfc", "", "", "", "", "", "", "", ""},
    {"HGT", "", "", "", "", "", "", "", ""}, // cloud ceiling
    {"HGT", "", "", "", "", "", "", "", ""}, // cloud top
    {"HCDC_Sfc", "", "", "", "", "", "", "", ""},
    {"MCDC_Sfc", "", "", "", "", "", "", "", ""},
    {"LCDC_Sfc", "", "", "", "", "", "", "", ""},
    {"TCDC_Sfc", "", "", "", "", "", "", "", ""},
    {"ALBDO_Sfc", "", "", "", "", "", "", "", ""},

    {"SOLAR_HOR", "", "", "", "", "", "", "", ""}, // to be post-processed
    {"SOLAR_DIF", "", "", "", "", "", "", "", ""}, // to be post-processed
    {"SOLAR_DIR", "", "", "", "", "", "", "", ""}, // to be post-processed

    {"EFFECT_DIR", "", "", "", "", "", "", "", ""}, // to be post-processed
    {"EFFECT_DIF", "", "", "", "", "", "", "", ""}, // to be post-processed

    {"SOLAR_TRK", "", "", "", "", "", "", "", ""}, // to be post-processed
    {"SOLAR_LAT", "", "", "", "", "", "", "", ""}, // to be post-processed
    {"SOLAR_S45", "", "", "", "", "", "", "", ""}, // to be post-processed
    {"SOLAR_S00", "", "", "", "", "", "", "", ""}, // to be post-processed
    {"SOLAR_N00", "", "", "", "", "", "", "", ""}, // to be post-processed
    {"SOLAR_E00", "", "", "", "", "", "", "", ""}, // to be post-processed
    {"SOLAR_W00", "", "", "", "", "", "", "", ""}, // to be post-processed

    {"WPOW_AGL-10m", "WPOW_AGL-40m", "WPOW_AGL-80m", "WPOW_AGL-120m", "WPOW_ISBL_1000", "WPOW_ISBL_0850", "WPOW_ISBL_0700", "WPOW_ISBL_0500", "WPOW_ISBL_0250"}, // to be post-processed

    {"FLOWxONLY_AGL-10m", "FLOWxONLY_AGL-40m", "FLOWxONLY_AGL-80m", "FLOWxONLY_AGL-120m", "FLOWxONLY_ISBL_1000", "FLOWxONLY_ISBL_0850", "FLOWxONLY_ISBL_0700", "FLOWxONLY_ISBL_0500", "FLOWxONLY_ISBL_0250"}, // to be post-processed
    {"FLOWxPRM_AGL-10m",  "FLOWxPRM_AGL-40m",  "FLOWxPRM_AGL-80m",  "FLOWxPRM_AGL-120m",  "FLOWxPRM_ISBL_1000",  "FLOWxPRM_ISBL_0850",   "FLOWxPRM_ISBL_0700",  "FLOWxPRM_ISBL_0500",  "FLOWxPRM_ISBL_0250"}, // to be post-processed
    {"FLOWxPCP_AGL-10m",  "FLOWxPCP_AGL-40m",  "FLOWxPCP_AGL-80m",  "FLOWxPCP_AGL-120m",  "FLOWxPCP_ISBL_1000",  "FLOWxPCP_ISBL_0850",   "FLOWxPCP_ISBL_0700",  "FLOWxPCP_ISBL_0500",  "FLOWxPCP_ISBL_0250"}, // to be post-processed
    {"FLOWxEFF_AGL-10m",  "FLOWxEFF_AGL-40m",  "FLOWxEFF_AGL-80m",  "FLOWxEFF_AGL-120m",  "FLOWxEFF_ISBL_1000",  "FLOWxEFF_ISBL_0850",   "FLOWxEFF_ISBL_0700",  "FLOWxEFF_ISBL_0500",  "FLOWxEFF_ISBL_0250"}, // to be post-processed

  };

  static int num_Levels = 0;
  static int addLevel () {
    num_Levels += 1;
    return(num_Levels - 1);
  }

  static int LEVEL_surface    = addLevel();
  static int LEVEL_40m        = addLevel();
  static int LEVEL_80m        = addLevel();
  static int LEVEL_120m       = addLevel();
  static int LEVEL_ISBL_1000  = addLevel();
  static int LEVEL_ISBL_0850  = addLevel();
  static int LEVEL_ISBL_0650  = addLevel();
  static int LEVEL_ISBL_0450  = addLevel();
  static int LEVEL_ISBL_0250  = addLevel();

  static int num_Layers = 0;
  static int addLayer () {
    num_Layers += 1;
    return(num_Layers - 1);
  }

  static int LAYER_pastprecip         = addLayer();
  static int LAYER_preciprate         = addLayer();
  static int LAYER_precipitation      = addLayer();
  static int LAYER_rain               = addLayer();
  static int LAYER_freezingrain       = addLayer();
  static int LAYER_icepellets         = addLayer();
  static int LAYER_snow               = addLayer();

  // Accumulated precipitation BY TYPE (kg m-2 over a 3-hour window,
  // matching this app's own 3h XML export/import step) - distinct from
  // LAYER_rain/freezingrain/icepellets/snow just above, which are the 0/1
  // categorical "is it happening right now" flags (Code table 4.222,
  // CRAIN/CFRZR/CICEP/CSNOW on NOAA domains, WEARN/WEAFR/WEAPE/WEASN-style
  // codes on CMC ones). These 4 started as a precipitation-RATE-by-type
  // attempt (kg m-2 s-1, WMO numbers 65-68) that turned out not to be
  // produced by any domain this project uses; switched to accumulation
  // after a live MSC Datamart directory listing (2026-12-06) confirmed
  // real accumulated-by-type fields exist on GDPS/RDPS ("Rain-Accum3h"
  // etc.) and HRDPS ("WEARN-Accum1h" etc. - no 3h variant there, so it
  // falls back to 1h). See DATA_ParameterLevel's own comment on these 4
  // rows and getGrib2Filename()'s CMC branch for the real per-domain
  // field names. NOAA side stays unmapped for rain/freezing-rain/ice-
  // pellets (no equivalent field found there); snow is wired to NOAA's
  // own real WEASD field via the NOAA substitution block.
  static int LAYER_rainaccum          = addLayer();
  static int LAYER_snowaccum          = addLayer();
  static int LAYER_freezingrainaccum  = addLayer();
  static int LAYER_icepelletsaccum    = addLayer();

  // Visibility (m, WMO GRIB2 discipline 0 / category 19 / number 0) - same
  // unverified-default caveat as the 4 rate layers above.
  static int LAYER_visibility         = addLayer();

  static int LAYER_solarcomingshort   = addLayer();
  static int LAYER_solarabsrbdlong    = addLayer();
  static int LAYER_solarabsrbdshort   = addLayer();
  static int LAYER_solardownlong      = addLayer();
  static int LAYER_solardownshort     = addLayer();
  static int LAYER_solaruplong        = addLayer();
  static int LAYER_solarupshort       = addLayer();
  static int LAYER_surfsensibleheat   = addLayer();
  static int LAYER_surflatentheat     = addLayer();

  static int LAYER_surfshowalter      = addLayer();
  static int LAYER_surflifted         = addLayer();

  static int LAYER_convpotenergy      = addLayer();
  static int LAYER_surfhelicity       = addLayer();

  static int LAYER_watertemperature   = addLayer();
  static int LAYER_ice                = addLayer();
  static int LAYER_land               = addLayer();

  static int LAYER_depthsnow          = addLayer();
  static int LAYER_watersnow          = addLayer();
  static int LAYER_soiltemperature    = addLayer();
  static int LAYER_soilmoisture       = addLayer();

  static int LAYER_absolutevorticity  = addLayer();
  static int LAYER_verticalvelocity   = addLayer();
  static int LAYER_height             = addLayer();

  static int LAYER_drybulb            = addLayer();
  static int LAYER_dewpoint           = addLayer();
  static int LAYER_depression         = addLayer();
  static int LAYER_spchum             = addLayer();
  static int LAYER_relhum             = addLayer();

  static int LAYER_windU              = addLayer();
  static int LAYER_windV              = addLayer();
  static int LAYER_windspd            = addLayer();
  static int LAYER_winddir            = addLayer();

  static int LAYER_windwavedirtrue    = addLayer();
  static int LAYER_swellwavedirtrue   = addLayer();
  static int LAYER_windwavesheight    = addLayer();
  static int LAYER_swellwavesheight   = addLayer();
  static int LAYER_combwavesheight    = addLayer();
  static int LAYER_peakwaveperiod     = addLayer();
  static int LAYER_windwaveperiod     = addLayer();
  static int LAYER_swellwaveperiod    = addLayer();

  static int LAYER_Water_level_above_mean_sea_level  = addLayer();
  static int LAYER_X_component_of_the_water_velocity = addLayer();
  static int LAYER_Y_component_of_the_water_velocity = addLayer();
  static int LAYER_Modulus_of_the_water_velocity     = addLayer();
  static int LAYER_Direction_of_the_water_velocity   = addLayer();
  static int LAYER_Froude_number                     = addLayer();
  static int LAYER_Shear_of_the_water_velocity       = addLayer();
  static int LAYER_Specific_discharge                = addLayer();
  static int LAYER_Water_Transport_Diffusion_Index   = addLayer();
  static int LAYER_Water_temperature                 = addLayer();

  static int LAYER_meanpressure       = addLayer();
  static int LAYER_surfpressure       = addLayer();
  static int LAYER_cloudceiling       = addLayer();
  static int LAYER_cloudtop           = addLayer();
  static int LAYER_cloudhigh          = addLayer();
  static int LAYER_cloudmiddle        = addLayer();
  static int LAYER_cloudlow           = addLayer();
  static int LAYER_cloudcover         = addLayer();
  static int LAYER_albedo             = addLayer();
  //---------------------------
  static int NumberOfRawDataLayers = LAYER_albedo;
  //---------------------------
  static int LAYER_glohorrad          = addLayer();
  static int LAYER_difhorrad          = addLayer();
  static int LAYER_dirnorrad          = addLayer();
  static int LAYER_dirnoreff          = addLayer();
  static int LAYER_difhoreff          = addLayer();
  static int LAYER_tracker            = addLayer();
  static int LAYER_fixlat             = addLayer();
  static int LAYER_south45            = addLayer();
  static int LAYER_south00            = addLayer();
  static int LAYER_north00            = addLayer();
  static int LAYER_east00             = addLayer();
  static int LAYER_west00             = addLayer();

  static int LAYER_windpower          = addLayer();
  static int LAYER_flowXonly          = addLayer();
  static int LAYER_flowXmeanpressure  = addLayer();
  static int LAYER_flowXprecipitation = addLayer();
  static int LAYER_flowXdirecteffect  = addLayer();

  static boolean[] DATA_recLayers = new boolean[0];
  // Parallel to DATA_allLayers: true for a layer requested as
  // "layers+=?name" / "layers:=?name" (leading "?" right after "=",
  // same position "+="/":=" already occupy as a compound operator). An
  // optional layer whose GRIB2 fetch fails is filled with
  // FLOAT_undefined and logged instead of aborting the whole run -
  // level and time stay non-optional by design, since domain coverage
  // varies by layer, not by level or time. See the fetch loop below
  // (search DATA_optionalLayers) and DATA_skippedOptionalLayers for
  // the end-of-run summary.
  static boolean[] DATA_optionalLayers = new boolean[0];
  // One entry per optional-layer fetch that actually got skipped during
  // this run, built up as the download proceeds and printed as one
  // summary block at the end (search printSkippedOptionalLayersSummary).
  static String[] DATA_skippedOptionalLayers = new String[0];
  // Parallel to DATA_allLayers, same index - the literal "layers+=X"
  // token as typed in the grid file (uppercased, "?" already stripped),
  // kept purely so pre-flight and summary prints can name a layer
  // without needing a LAYER_* -> string reverse-lookup table (there
  // isn't one - the parser below only ever goes name -> LAYER_*).
  // Filtered in lockstep with DATA_allLayers/DATA_recLayers/
  // DATA_optionalLayers wherever those are rebuilt (currently only
  // dropOptionalLayersUnavailableForThisDomain()).
  static String[] DATA_layerNames = new String[0];
  static int[] DATA_allLayers = new int[0];
  // Parallel to DATA_allLayers, same index - the contour/isoline
  // threshold values requested for this layer via "layers+=NAME|
  // threshold,threshold,..." (e.g. "layers+=drybulb|-20,-10,0,10,20"),
  // or an empty (never null) array when no "|" suffix was given, which
  // is the overwhelming majority of layers. Drawn as an overlay on top
  // of whatever this layer already renders (its own color-fill raster,
  // or - for the flowX* layers - the wind arrows), not as a separate
  // mutually-exclusive layer the way LAYER_flowXonly etc. are - see
  // draw()'s own contour-drawing block and Grib2ContourTrace.java's
  // header comment for the full rationale. Filtered in lockstep with
  // DATA_allLayers/DATA_recLayers/DATA_optionalLayers/DATA_layerNames
  // wherever those are rebuilt (currently only
  // dropOptionalLayersUnavailableForThisDomain()).
  static float[][] DATA_layerContourThresholds = new float[0][];

  // Contour-line stroke color/opacity, shared by every threshold drawn
  // for one layers+=NAME|thresholds request - matches grib2class.js's
  // own drawFlatContour default (solid black, 85% opacity - see that
  // function's own "var alpha = nMembers > 1 ? 0.2 : 0.85" comment).
  // Kept as one named constant rather than varying per threshold, so a
  // multi-value request (e.g. -20,-10,0,10,20) reads as one coherent
  // isoline set instead of needing a legend to tell the lines apart by
  // shade.
  static final int CONTOUR_STROKE_RGB = 0; // black
  static final float CONTOUR_STROKE_OPACITY = 217; // 255 * 0.85, Processing's 0-255 alpha scale
  static int[] DATA_allLevels = new int[0];
  // Same purpose as DATA_layerNames just above, one array over -
  // parallel to DATA_allLevels, same index, the literal "levels+=X"
  // token as typed in the grid file (uppercased). Added for
  // printPreflightReport() (auto=PREFLIGHT), which needs a human
  // readable level name per DATA_allLevels entry and had the same
  // name->LEVEL_* -only parser problem DATA_layerNames was added to
  // solve. Never filtered/rebuilt elsewhere - unlike DATA_allLayers,
  // DATA_allLevels is never dropped or reordered after parsing.
  static String[] DATA_levelNames = new String[0];

  // XML export request stations (auto=XML), one entry per
  // stationAndNearbyPoints+= occurrence: KM search radius, the station's own
  // lat/lon, and its human-readable name (used for the per-location
  // output file and the XML root's own name="..." attribute - see
  // exportRunSamplesXML).
  static float[] DATA_allStationKm  = new float[0];
  static float[] DATA_allStationLat = new float[0];
  static float[] DATA_allStationLon = new float[0];
  static String[] DATA_allStationName = new String[0];

  // cash for ECMWF index files
  static String prev_indexLink = "";
  static String[] prev_indexLines = new String[0];

  static void parseArgs(String[] args) {
    for (int i = 0 ; i < args.length ; i++) {
      String CAP_arg = args[i].toUpperCase();

      int _at = 0;
      int input_int = 0;
      float input_float = 0;
      String input_str = "";
      String[] _tokens;

      _at = CAP_arg.indexOf("DEBUG");
      if (_at == 0) {
        _tokens = split(args[i], '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1]);
          debug = input_int;
          println("debug is set to: '" + debug + "'");
        }
      }

      _at = CAP_arg.indexOf("TMPDIR");
      if (_at == 0) {
        _tokens = split(args[i], '=');
        if (_tokens.length > 1) {
          input_str = _tokens[1];
          TempFolder = input_str;
          println("TempFolder is set to: '" + TempFolder + "'");
        }
      }

      _at = CAP_arg.indexOf("OUTDIR");
      if (_at == 0) {
        _tokens = split(args[i], '=');
        if (_tokens.length > 1) {
          input_str = _tokens[1];
          OutputFolder = input_str;
          println("OutputFolder is set to: '" + OutputFolder + "'");
        }
      }

      _at = CAP_arg.indexOf("SAVEGRIB2");
      if (_at == 0) {
        _tokens = split(args[i], '=');
        if (_tokens.length > 1) {
          SaveGrib2 = _tokens[1].equals("true");
          println("SaveGrib2 is set to: '" + SaveGrib2 + "'");
        }
      }

      _at = CAP_arg.indexOf("PREFIX");
      if (_at == 0) {
        _tokens = split(args[i], '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1]);
          if(input_int >= 0) {
            outputPrefixDigits = input_int;
            println("outputPrefixDigits is set to: '" + outputPrefixDigits + "'");
          }
        }
      }

      _at = CAP_arg.indexOf("DOMAIN");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_str = _tokens[1];

          Current_domainID = -1;
          for (int q = 0; q < DATA_allDomains.length; q++) {
            if (input_str.equals(DATA_allDomains[q][DOMAIN_PROPERTY00].toUpperCase())) {
              Current_domainID = q;
              println("Domain is set to:", DATA_allDomains[q][DOMAIN_PROPERTY00]);
              break;
            }
          }
        }
      }

      _at = CAP_arg.indexOf("LEVELS+");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_str = _tokens[1];

          int[] newLevel = {-1};

              if (input_str.equals("surface".toUpperCase())) {
                  newLevel[0] = LEVEL_surface;
          }
          else if (input_str.equals("40m".toUpperCase())) {
                  newLevel[0] = LEVEL_40m;
          }
          else if (input_str.equals("80m".toUpperCase())) {
                  newLevel[0] = LEVEL_80m;
          }
          else if (input_str.equals("120m".toUpperCase())) {
                  newLevel[0] = LEVEL_120m;
          }
          else if (input_str.equals("ISBL_1000".toUpperCase())) {
                  newLevel[0] = LEVEL_ISBL_1000;
          }
          else if (input_str.equals("ISBL_0850".toUpperCase())) {
                  newLevel[0] = LEVEL_ISBL_0850;
          }
          else if (input_str.equals("ISBL_0650".toUpperCase())) {
                  newLevel[0] = LEVEL_ISBL_0650;
          }
          else if (input_str.equals("ISBL_0450".toUpperCase())) {
                  newLevel[0] = LEVEL_ISBL_0450;
          }
          else if (input_str.equals("ISBL_0250".toUpperCase())) {
                  newLevel[0] = LEVEL_ISBL_0250;
          }

          if (newLevel[0] != -1) {
            DATA_allLevels = (int[]) concat (DATA_allLevels, newLevel);
            DATA_levelNames = (String[]) concat (DATA_levelNames,
              new String[] {input_str}
            );
          }
        }
      }

      // stationAndNearbyPoints+=KM,LAT,LON[,NAME] - one XML export request
      // station per occurrence. KM first (not LAT,LON,KM) so it can't be
      // misread as an elevation third field. KM=0 collapses that station
      // to its single nearest grid point (ring0 only); KM=-1 is a
      // sentinel requesting ring0+ring1 but never ring2, even on a
      // deterministic domain (see exportRunSamplesXML - ring2 is
      // otherwise included automatically for any KM>0 on a deterministic
      // domain). Any other negative value behaves the same as KM=0 -
      // -1 is the one recognized sentinel, not "any negative". NAME
      // is optional and human-readable (e.g. "Toronto") - every
      // station now gets its own output file (see exportRunSamplesXML)
      // and NAME is what names it and fills the XML root's own
      // name="..." attribute. When omitted, a lat/lon-derived name is
      // used instead so every station still gets a distinct,
      // filesystem-safe name.
      _at = CAP_arg.indexOf("STATIONANDNEARBYPOINTS+");
      if (_at == 0) {
        _tokens = split(args[i], '='); // args[i], not CAP_arg: keep original case/sign of the numbers and the name's own case
        if (_tokens.length > 1) {
          String[] stationTokens = split(_tokens[1], ',');
          if ((stationTokens.length == 3) || (stationTokens.length == 4)) {
            float[] newStationKm  = { PApplet.parseFloat(stationTokens[0]) };
            float[] newStationLat = { PApplet.parseFloat(stationTokens[1]) };
            float[] newStationLon = { PApplet.parseFloat(stationTokens[2]) };
            String[] newStationName = { (stationTokens.length == 4) ?
              stationTokens[3] :
              (stationTokens[1] + "_" + stationTokens[2]) };

            DATA_allStationKm  = (float[]) concat(DATA_allStationKm,  newStationKm);
            DATA_allStationLat = (float[]) concat(DATA_allStationLat, newStationLat);
            DATA_allStationLon = (float[]) concat(DATA_allStationLon, newStationLon);
            DATA_allStationName = (String[]) concat(DATA_allStationName, newStationName);

            println("Added station: name=" + newStationName[0] + " km=" + newStationKm[0] + " lat=" + newStationLat[0] + " lon=" + newStationLon[0]);
          }
          else {
            println("stationAndNearbyPoints+= expects 3 or 4 comma-separated values (KM,LAT,LON[,NAME]), got: " + _tokens[1]);
          }
        }
      }

      String[] layerOptions = {"LAYERS+", "LAYERS:"};
      for (String q : layerOptions) {
        _at = CAP_arg.indexOf(q);
        if (_at == 0) {
          _tokens = split(CAP_arg, '=');
          if (_tokens.length > 1) {
            input_str = _tokens[1];

            // Raw (non-uppercased) counterpart of input_str, split the
            // same way - needed below to recover the "|threshold,..."
            // suffix's numbers without CAP_arg's toUpperCase() anywhere
            // near them, same precaution STATIONANDNEARBYPOINTS+ already
            // takes with args[i] instead of CAP_arg for its own
            // comma-separated numbers (search that block's own comment:
            // "keep original case/sign of the numbers").
            String[] _tokensRaw = split(args[i], '=');
            String input_str_raw = (_tokensRaw.length > 1) ? _tokensRaw[1] : "";

            // "?" right after "=" marks this layer optional (e.g.
            // "layers+=?cloudhigh") - strip it before matching the
            // name below, same as the rest of this block does.
            boolean layerIsOptional = input_str.startsWith("?");
            if (layerIsOptional) {
              input_str = input_str.substring(1);
              input_str_raw = input_str_raw.substring(1);
            }

            // "|threshold,threshold,..." right after the layer name
            // (e.g. "layers+=drybulb|-20,-10,0,10,20") requests contour/
            // isoline lines for this layer at each given value, drawn
            // as an overlay on top of whatever this layer already
            // renders - see DATA_layerContourThresholds's own header
            // comment. Absent "|" (the overwhelming majority of layer
            // requests) leaves contourThresholds empty, same as today.
            // Split off before the name-matching chain below so that
            // chain only ever sees the bare layer name, unchanged from
            // before this feature existed.
            float[] contourThresholds = new float[0];
            int pipeAt = input_str.indexOf('|');
            if (pipeAt >= 0) {
              String thresholdsPart = input_str_raw.substring(pipeAt + 1);
              input_str = input_str.substring(0, pipeAt);

              String[] thresholdTokens = split(thresholdsPart, ',');
              contourThresholds = new float[thresholdTokens.length];
              for (int t = 0; t < thresholdTokens.length; t++) {
                contourThresholds[t] = PApplet.parseFloat(thresholdTokens[t]);
              }
            }

            int[] newLayer = {-1};

            if (input_str.equals("pastprecip".toUpperCase())) {
                    newLayer[0] = LAYER_pastprecip;
            }
            else if (input_str.equals("preciprate".toUpperCase())) {
                    newLayer[0] = LAYER_preciprate;
            }
            else if (input_str.equals("precipitation".toUpperCase())) {
                    newLayer[0] = LAYER_precipitation;
            }
            else if (input_str.equals("rain".toUpperCase())) {
                    newLayer[0] = LAYER_rain;
            }
            else if (input_str.equals("freezingrain".toUpperCase())) {
                    newLayer[0] = LAYER_freezingrain;
            }
            else if (input_str.equals("icepellets".toUpperCase())) {
                    newLayer[0] = LAYER_icepellets;
            }
            else if (input_str.equals("snow".toUpperCase())) {
                    newLayer[0] = LAYER_snow;
            }
            else if (input_str.equals("rainaccum".toUpperCase())) {
                    newLayer[0] = LAYER_rainaccum;
            }
            else if (input_str.equals("snowaccum".toUpperCase())) {
                    newLayer[0] = LAYER_snowaccum;
            }
            else if (input_str.equals("freezingrainaccum".toUpperCase())) {
                    newLayer[0] = LAYER_freezingrainaccum;
            }
            else if (input_str.equals("icepelletsaccum".toUpperCase())) {
                    newLayer[0] = LAYER_icepelletsaccum;
            }
            else if (input_str.equals("visibility".toUpperCase())) {
                    newLayer[0] = LAYER_visibility;
            }
            else if (input_str.equals("solarcomingshort".toUpperCase())) {
                    newLayer[0] = LAYER_solarcomingshort;
            }
            else if (input_str.equals("solarabsrbdlong".toUpperCase())) {
                    newLayer[0] = LAYER_solarabsrbdlong;
            }
            else if (input_str.equals("solarabsrbdshort".toUpperCase())) {
                    newLayer[0] = LAYER_solarabsrbdshort;
            }
            else if (input_str.equals("solardownlong".toUpperCase())) {
                    newLayer[0] = LAYER_solardownlong;
            }
            else if (input_str.equals("solardownshort".toUpperCase())) {
                    newLayer[0] = LAYER_solardownshort;
            }
            else if (input_str.equals("solaruplong".toUpperCase())) {
                    newLayer[0] = LAYER_solaruplong;
            }
            else if (input_str.equals("solarupshort".toUpperCase())) {
                    newLayer[0] = LAYER_solarupshort;
            }
            else if (input_str.equals("surfsensibleheat".toUpperCase())) {
                    newLayer[0] = LAYER_surfsensibleheat;
            }
            else if (input_str.equals("surflatentheat".toUpperCase())) {
                    newLayer[0] = LAYER_surflatentheat;
            }
            else if (input_str.equals("surfshowalter".toUpperCase())) {
                    newLayer[0] = LAYER_surfshowalter;
            }
            else if (input_str.equals("surflifted".toUpperCase())) {
                    newLayer[0] = LAYER_surflifted;
            }
            else if (input_str.equals("convpotenergy".toUpperCase())) {
                    newLayer[0] = LAYER_convpotenergy;
            }
            else if (input_str.equals("surfhelicity".toUpperCase())) {
                    newLayer[0] = LAYER_surfhelicity;
            }
            else if (input_str.equals("watertemperature".toUpperCase())) {
                    newLayer[0] = LAYER_watertemperature;
            }
            else if (input_str.equals("ice".toUpperCase())) {
                    newLayer[0] = LAYER_ice;
            }
            else if (input_str.equals("land".toUpperCase())) {
                    newLayer[0] = LAYER_land;
            }
            else if (input_str.equals("depthsnow".toUpperCase())) {
                    newLayer[0] = LAYER_depthsnow;
            }
            else if (input_str.equals("watersnow".toUpperCase())) {
                    newLayer[0] = LAYER_watersnow;
            }
            else if (input_str.equals("soiltemperature".toUpperCase())) {
                    newLayer[0] = LAYER_soiltemperature;
            }
            else if (input_str.equals("soilmoisture".toUpperCase())) {
                    newLayer[0] = LAYER_soilmoisture;
            }
            else if (input_str.equals("absolutevorticity".toUpperCase())) {
                    newLayer[0] = LAYER_absolutevorticity;
            }
            else if (input_str.equals("verticalvelocity".toUpperCase())) {
                    newLayer[0] = LAYER_verticalvelocity;
            }
            else if (input_str.equals("height".toUpperCase())) {
                    newLayer[0] = LAYER_height;
            }
            else if (input_str.equals("drybulb".toUpperCase())) {
                    newLayer[0] = LAYER_drybulb;
            }
            else if (input_str.equals("dewpoint".toUpperCase())) {
                    newLayer[0] = LAYER_dewpoint;
            }
            else if (input_str.equals("depression".toUpperCase())) {
                    newLayer[0] = LAYER_depression;
            }
            else if (input_str.equals("spchum".toUpperCase())) {
                    newLayer[0] = LAYER_spchum;
            }
            else if (input_str.equals("relhum".toUpperCase())) {
                    newLayer[0] = LAYER_relhum;
            }
            else if (input_str.equals("windU".toUpperCase())) {
                    newLayer[0] = LAYER_windU;
            }
            else if (input_str.equals("windV".toUpperCase())) {
                    newLayer[0] = LAYER_windV;
            }
            else if (input_str.equals("windspd".toUpperCase())) {
                    newLayer[0] = LAYER_windspd;
            }
            else if (input_str.equals("winddir".toUpperCase())) {
                    newLayer[0] = LAYER_winddir;
            }
            else if (input_str.equals("windwavedirtrue".toUpperCase())) {
                    newLayer[0] = LAYER_windwavedirtrue;
            }
            else if (input_str.equals("swellwavedirtrue".toUpperCase())) {
                    newLayer[0] = LAYER_swellwavedirtrue;
            }
            else if (input_str.equals("windwavesheight".toUpperCase())) {
                    newLayer[0] = LAYER_windwavesheight;
            }
            else if (input_str.equals("swellwavesheight".toUpperCase())) {
                    newLayer[0] = LAYER_swellwavesheight;
            }
            else if (input_str.equals("combwavesheight".toUpperCase())) {
                    newLayer[0] = LAYER_combwavesheight;
            }
            else if (input_str.equals("peakwaveperiod".toUpperCase())) {
                    newLayer[0] = LAYER_peakwaveperiod;
            }
            else if (input_str.equals("windwaveperiod".toUpperCase())) {
                    newLayer[0] = LAYER_windwaveperiod;
            }
            else if (input_str.equals("swellwaveperiod".toUpperCase())) {
                    newLayer[0] = LAYER_swellwaveperiod;
            }
            else if (input_str.equals("Water_level_above_mean_sea_level".toUpperCase())) {
                    newLayer[0] = LAYER_Water_level_above_mean_sea_level;
            }
            else if (input_str.equals("X_component_of_the_water_velocity".toUpperCase())) {
                    newLayer[0] = LAYER_X_component_of_the_water_velocity;
            }
            else if (input_str.equals("Y_component_of_the_water_velocity".toUpperCase())) {
                    newLayer[0] = LAYER_Y_component_of_the_water_velocity;
            }
            else if (input_str.equals("Modulus_of_the_water_velocity".toUpperCase())) {
                    newLayer[0] = LAYER_Modulus_of_the_water_velocity;
            }
            else if (input_str.equals("Direction_of_the_water_velocity".toUpperCase())) {
                    newLayer[0] = LAYER_Direction_of_the_water_velocity;
            }
            else if (input_str.equals("Froude_number".toUpperCase())) {
                    newLayer[0] = LAYER_Froude_number;
            }
            else if (input_str.equals("Shear_of_the_water_velocity".toUpperCase())) {
                    newLayer[0] = LAYER_Shear_of_the_water_velocity;
            }
            else if (input_str.equals("Specific_discharge".toUpperCase())) {
                    newLayer[0] = LAYER_Specific_discharge;
            }
            else if (input_str.equals("Water_Transport_Diffusion_Index".toUpperCase())) {
                    newLayer[0] = LAYER_Water_Transport_Diffusion_Index;
            }
            else if (input_str.equals("Water_temperature".toUpperCase())) {
                    newLayer[0] = LAYER_Water_temperature;
            }
            else if (input_str.equals("meanpressure".toUpperCase())) {
                    newLayer[0] = LAYER_meanpressure;
            }
            else if (input_str.equals("surfpressure".toUpperCase())) {
                    newLayer[0] = LAYER_surfpressure;
            }
            else if (input_str.equals("cloudceiling".toUpperCase())) {
                    newLayer[0] = LAYER_cloudceiling;
            }
            else if (input_str.equals("cloudtop".toUpperCase())) {
                    newLayer[0] = LAYER_cloudtop;
            }
            else if (input_str.equals("cloudhigh".toUpperCase())) {
                    newLayer[0] = LAYER_cloudhigh;
            }
            else if (input_str.equals("cloudmiddle".toUpperCase())) {
                    newLayer[0] = LAYER_cloudmiddle;
            }
            else if (input_str.equals("cloudlow".toUpperCase())) {
                    newLayer[0] = LAYER_cloudlow;
            }
            else if (input_str.equals("cloudcover".toUpperCase())) {
                    newLayer[0] = LAYER_cloudcover;
            }
            else if (input_str.equals("albedo".toUpperCase())) {
                    newLayer[0] = LAYER_albedo;
            }
            else if (input_str.equals("glohorrad".toUpperCase())) {
                    newLayer[0] = LAYER_glohorrad;
            }
            else if (input_str.equals("difhorrad".toUpperCase())) {
                    newLayer[0] = LAYER_difhorrad;
            }
            else if (input_str.equals("dirnorrad".toUpperCase())) {
                    newLayer[0] = LAYER_dirnorrad;
            }
            else if (input_str.equals("dirnoreff".toUpperCase())) {
                    newLayer[0] = LAYER_dirnoreff;
            }
            else if (input_str.equals("difhoreff".toUpperCase())) {
                    newLayer[0] = LAYER_difhoreff;
            }
            else if (input_str.equals("tracker".toUpperCase())) {
                    newLayer[0] = LAYER_tracker;
            }
            else if (input_str.equals("fixlat".toUpperCase())) {
                    newLayer[0] = LAYER_fixlat;
            }
            else if (input_str.equals("south45".toUpperCase())) {
                    newLayer[0] = LAYER_south45;
            }
            else if (input_str.equals("south00".toUpperCase())) {
                    newLayer[0] = LAYER_south00;
            }
            else if (input_str.equals("north00".toUpperCase())) {
                    newLayer[0] = LAYER_north00;
            }
            else if (input_str.equals("east00".toUpperCase())) {
                    newLayer[0] = LAYER_east00;
            }
            else if (input_str.equals("west00".toUpperCase())) {
                    newLayer[0] = LAYER_west00;
            }
            else if (input_str.equals("windpower".toUpperCase())) {
                    newLayer[0] = LAYER_windpower;
            }
            else if (input_str.equals("flowXonly".toUpperCase())) {
                    newLayer[0] = LAYER_flowXonly;
            }
            else if (input_str.equals("flowXmeanpressure".toUpperCase())) {
                    newLayer[0] = LAYER_flowXmeanpressure;
            }
            else if (input_str.equals("flowXprecipitation".toUpperCase())) {
                    newLayer[0] = LAYER_flowXprecipitation;
            }
            else if (input_str.equals("flowXdirecteffect".toUpperCase())) {
                    newLayer[0] = LAYER_flowXdirecteffect;
            }

            if (newLayer[0] != -1) {
              DATA_allLayers = (int[]) concat (DATA_allLayers, newLayer);
              DATA_recLayers = (boolean[]) concat (DATA_recLayers,
                new boolean[] {(q == "LAYERS:") ? false : true}
              );
              DATA_optionalLayers = (boolean[]) concat (DATA_optionalLayers,
                new boolean[] {layerIsOptional}
              );
              DATA_layerNames = (String[]) concat (DATA_layerNames,
                new String[] {input_str}
              );
              DATA_layerContourThresholds = (float[][]) concat (DATA_layerContourThresholds,
                new float[][] {contourThresholds}
              );
            }
          }
        }
      }

      _at = CAP_arg.indexOf("RUN");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1].replace("Z", ""));
          DATA_ModelRun = input_int;
          println("ModelRun is set to:", DATA_ModelRun);
        }
      }

      _at = CAP_arg.indexOf("BEGIN");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1]);
          DATA_ModelBegin = input_int;
          println("ModelBegin is set to:", DATA_ModelBegin);
        }
      }

      _at = CAP_arg.indexOf("END");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1]);
          DATA_ModelEnd = input_int;
          println("ModelEnd is set to:", DATA_ModelEnd);
        }
      }

      _at = CAP_arg.indexOf("STEP");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1]);
          DATA_ModelStep = input_int;
          println("ModelStep is set to:", DATA_ModelStep);
        }
      }

      // Global, run-wide settings for how optional ("layers+=?name")
      // layers are retried and eventually given up on - added
      // 2026-12-06. ATTEMPT is how many times a single forecast
      // hour's fetch is tried before it counts as a real miss (rules
      // out a one-off network blip). GIVEUP is how many consecutive
      // forecast-hour misses (after ATTEMPT retries each) a given
      // (layer, level) pair tolerates before DOWNLOAD_DATA_GRID stops
      // even trying it for the rest of the run (search
      // DATA_consecutiveFailures). Not config-file-required: both
      // default to sensible values (see the same defaults set where
      // DATA_OptionalAttempt/DATA_OptionalGiveup are declared) when
      // these lines are absent.
      _at = CAP_arg.indexOf("ATTEMPT");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1]);
          DATA_OptionalAttempt = input_int;
          println("OptionalAttempt is set to:", DATA_OptionalAttempt);
        }
      }

      _at = CAP_arg.indexOf("GIVEUP");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1]);
          DATA_OptionalGiveup = input_int;
          println("OptionalGiveup is set to:", DATA_OptionalGiveup);
        }
      }

      _at = CAP_arg.indexOf("DAY");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1]);
          DATA_ModelDay = input_int;
          println("ModelDay is set to:", DATA_ModelDay);
        }
      }

      _at = CAP_arg.indexOf("MONTH");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1]);
          DATA_ModelMonth = input_int;
          println("ModelMonth is set to:", DATA_ModelMonth);
        }
      }

      _at = CAP_arg.indexOf("YEAR");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_int = PApplet.parseInt(_tokens[1]);
          DATA_ModelYear = input_int;
          println("ModelYear is set to:", DATA_ModelYear);
        }
      }

      _at = CAP_arg.indexOf("AUTO");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_str = _tokens[1];
          if (input_str.equals("USER")) automated = USER_INT;
          else if (input_str.equals("PDF")) automated = AUTO_PDF;
          else if (input_str.equals("GIF")) automated = AUTO_GIF;
          else if (input_str.equals("BMP")) automated = AUTO_BMP;
          else if (input_str.equals("JPG")) automated = AUTO_JPG;
          else if (input_str.equals("PNG")) automated = AUTO_PNG;
          else if (input_str.equals("TIF")) automated = AUTO_TIF;
          else if (input_str.equals("XML")) automated = AUTO_XML;
          else if (input_str.equals("PREFLIGHT")) automated = AUTO_PREFLIGHT;
        }
      }

      _at = CAP_arg.indexOf("ZOOM");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_float = PApplet.parseFloat(_tokens[1]);
          initialZoom = input_float;
          println("initialZoom is set to:", initialZoom);
        }
      }

      _at = CAP_arg.indexOf("CENX");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_float = PApplet.parseFloat(_tokens[1]);
          initialCenX = input_float;
          println("initialCenX is set to:", initialCenX);
        }
      }

      _at = CAP_arg.indexOf("CENY");
      if (_at == 0) {
        _tokens = split(CAP_arg, '=');
        if (_tokens.length > 1) {
          input_float = PApplet.parseFloat(_tokens[1]);
          initialCenY = input_float;
          println("initialCenY is set to:", initialCenY);
        }
      }
    }


    DATA_numLevels = DATA_allLevels.length;
    DATA_numLayers = DATA_allLayers.length;
    DATA_numMembers = PApplet.parseInt(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY09]);
    if (DATA_ModelStep == -1) { // use the default interval value of the model, if the interval is not defined by the arguments
      DATA_ModelStep = PApplet.parseInt(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY10]);
    }
    DATA_numTimes = 1 + floor((DATA_ModelEnd - DATA_ModelBegin) / DATA_ModelStep);

    if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("NOAA")) {
      for (int i = 0; i < DATA_ParameterLevel.length; i++) {
        for (int j = 0; j < DATA_ParameterLevel[i].length; j++) {
          // RAP doesn't publish PRMSL either, same as HRRR ("PRMSL: Not
          // present. The closest entry is ... MSLMA M, at mean sea
          // level").
          if(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRRR") ||
             DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RAP")) {
            if (DATA_ParameterLevel[i][j].equals("PRMSL_MSL")) { DATA_ParameterLevel[i][j] = "MSLMA_MSL"; }
          }

          // GLWU (NOAA's Great Lakes Wave model) doesn't use CMC's
          // WAVEWATCH III "FSWEL"/"SSWEL" swell-partition naming at all
          // - it uses the plain WMO/NCEP wave abbreviations instead
          // (WVPER, SWELL, SWPER, SWDIR, PERPW at "surface" or "N in
          // sequence"; none of the CMC names appear at all).
          if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GLWU")) {
            if (DATA_ParameterLevel[i][j].equals("PPERWW_Sfc")) { DATA_ParameterLevel[i][j] = "WVPER_Sfc"; }
            if (DATA_ParameterLevel[i][j].equals("PWPER_Sfc")) { DATA_ParameterLevel[i][j] = "PERPW_Sfc"; }
            if (DATA_ParameterLevel[i][j].equals("SWHFSWEL_Sfc")) { DATA_ParameterLevel[i][j] = "SWELL_Sfc"; }
            if (DATA_ParameterLevel[i][j].equals("PWPFSWEL_Sfc")) { DATA_ParameterLevel[i][j] = "SWPER_Sfc"; }
            if (DATA_ParameterLevel[i][j].equals("MWDFSWEL_Sfc")) { DATA_ParameterLevel[i][j] = "SWDIR_Sfc"; }
          }

          if (DATA_ParameterLevel[i][j].equals("ARAIN_Sfc")) { DATA_ParameterLevel[i][j] = "CRAIN_Sfc"; }
          if (DATA_ParameterLevel[i][j].equals("AFRAIN_Sfc")) { DATA_ParameterLevel[i][j] = "CFRZR_Sfc"; }
          if (DATA_ParameterLevel[i][j].equals("AICEP_Sfc")) { DATA_ParameterLevel[i][j] = "CICEP_Sfc"; }
          if (DATA_ParameterLevel[i][j].equals("ASNOW_Sfc")) { DATA_ParameterLevel[i][j] = "CSNOW_Sfc"; }

          // LAYER_snowaccum's default ("ASNOW3H_Sfc") has a real NOAA
          // counterpart, unlike its 3 accum siblings (no equivalent
          // found for rain/freezing-rain/ice-pellets on any NOAA domain -
          // those stay unmapped here, same as the dead RPRATE/SPRATE/
          // FPRATE/IPRATE guesses they replaced): WEASD, "Water
          // Equivalent of Accumulated Snow Depth" (0|1|13), confirmed
          // real and in active use via HRRR's own published field table
          // and the hi-res window models' inventories.
          if (DATA_ParameterLevel[i][j].equals("ASNOW3H_Sfc")) { DATA_ParameterLevel[i][j] = "WEASD_Sfc"; }
        }
      }
    }

    // copying surface definitaion for levels above in case they were empty
    for (int i = 0; i < DATA_ParameterLevel.length; i++) {
      for (int j = 1; j < DATA_ParameterLevel[i].length; j++) {
        if (DATA_ParameterLevel[i][j].equals("")) {
          DATA_ParameterLevel[i][j] = DATA_ParameterLevel[i][0];
        }
      }
    }

    if (automated != USER_INT) { // remove upper and lower bars
      SOLARCHVISION_A_Pixel = 0;
      SOLARCHVISION_D_Pixel = 0;
    }
  }

  int SavedScreenShots = 0;

  int Current_statisticID = 0;
  int Current_layerID = 0;
  int Current_levelID = 0;
  int Current_memberID = 0;
  int Current_timeID = 0;

  int pre_Current_statisticID = -1;
  int pre_Current_layerID = -1;
  int pre_Current_levelID = -1;
  int pre_Current_memberID = -1;
  int pre_Current_timeID = -1;

  String[] downloadList;
  String[] postprocessList;

  // Console progress bar, added 2026-12-08 - one per phase
  // (downloading, then post-processing), driven from the same
  // progressID/downloadList.length/postprocessList.length state the
  // existing on-canvas rect() bar already uses just above in draw(),
  // so there's no separate counting logic to keep in sync. This is
  // for the console (every headless/CI xvfb-run and every GUI run
  // alike - there's no reason to withhold it from GUI mode just
  // because it also has the pixel bar) - deliberately left
  // interleaved with the existing per-item println() calls in
  // DOWNLOAD_DATA_GRID()/POST_PROCESS_WIND_AND_SOLAR() rather than
  // gating those behind debug=1, per discussion. Each tick is its
  // own complete println() line, never a \r-redrawn one, so it can't
  // come out torn or garbled when other output lands between ticks -
  // a real risk with CI log viewers, which often don't handle \r the
  // way a live terminal does.
  static final String PROGRESS_BAR_RULER =
    ".........|.........|.........|.........|.........|.........|.........|.........|.........|.........|";
  int DATA_ProgressLastTickDownload = -1;
  int DATA_ProgressLastTickPostprocess = -1;

  void progressBarHeader (String label) {
    println(label);
    println("       10%       20%       30%       40%       50%       60%       70%       80%       90%       100%");
    println(PROGRESS_BAR_RULER);
  }

  // Builds one 100-character line: the first `percent` characters
  // become '#' (progress "eaten into" the ruler so far), the rest is
  // left as the original ruler text, so every printed tick still
  // lines up under the header's percent markers above it.
  String progressBarLine (int percent) {
    if (percent < 0) percent = 0;
    if (percent > 100) percent = 100;

    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < percent; i++) {
      sb.append('#');
    }
    sb.append(PROGRESS_BAR_RULER.substring(percent));
    return sb.toString();
  }

  public void setup () {
    // Must run here, not in the static parseArgs() that originally
    // set DATA_numLayers - this calls getGrib2Filename()/getGrib2Link()
    // /printSkipped(), all non-static, which need an App instance that
    // doesn't exist yet while parseArgs() is still running in main().
    // A handful of small instance fields keyed by DATA_numLayers
    // (DATA_consecutiveFailures, gridPalettes, the gridYear/Month/...
    // family, allParameterNamesAndUnits and its siblings) were already
    // allocated at construction time, just before setup() runs, using
    // the pre-drop count set in parseArgs() - harmlessly oversized,
    // never indexed past the smaller count set here. The one array
    // actually sized to matter, allDataValues (and its allDataTitles/
    // allDataMembers siblings), is allocated later, inside
    // DOWNLOAD_DATA_GRID, by which point DATA_numLayers below is
    // already final for this domain.
    dropOptionalLayersUnavailableForThisDomain();
    DATA_numLayers = DATA_allLayers.length;

    // Set a global handler for any thread that encounters an unhandled runtime error
    Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
      @Override
      public void uncaughtException(Thread t, Throwable e) {
        // Print the error details to the console log
        System.err.println("Fatal error in thread " + t.getName() + ": " + e.getMessage());
        e.printStackTrace();

        // Force terminate the entire Processing application immediately
        System.exit(1);
      }
    });

    windowTitle("grib2_solarchvision");

    LOAD_EARTH_IMAGES();

    LOAD_COUNTRIES();

    LOAD_LOCATIONS();

    if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("SHOP")) {
      LOAD_SHOP_POSITIONS();
    }

    downloadList    = DOWNLOAD_DATA_GRID(-1);          // passing with -1 to create the list
    postprocessList = POST_PROCESS_WIND_AND_SOLAR(-1); // passing with -1 to create the list

    textSize(80); // help initialization of fonts

    for (int layerID = 0; layerID < DATA_numLayers; layerID += 1) {
      create_gridPalettes(layerID);
    }

    for (int layerID = 0; layerID < DATA_numLayers; layerID += 1) {
      for (int levelID = 0; levelID < DATA_numLevels; levelID += 1) {
        allParameterNamesAndUnits[layerID][levelID] = "";
      }
    }
  }

  float DATA_Viewport_Zoom = initialZoom;
  float DATA_Viewport_Width = SOLARCHVISION_W_Pixel;;
  float DATA_Viewport_Height = SOLARCHVISION_H_Pixel;;
  float DATA_Viewport_CenX = initialCenX * DATA_Viewport_Width;
  float DATA_Viewport_CenY = initialCenY * DATA_Viewport_Height;

  int DATA_Viewport_CornerX = 0;
  int DATA_Viewport_CornerY = SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel;

  boolean DATA_Viewport_Update = true;

  boolean DATA_Downloaded = false;
  boolean DATA_Postprocessed = false;

  int progressID = -1;

  public void draw () {
    if ((DATA_Downloaded == false) || (DATA_Postprocessed == false)) {
      background(223);

      noStroke();
      textAlign(CENTER, CENTER);
      fill(191,191,63);
      textSize(80);
      text("SOLARCHVISION", width / 2, height / 2);
      fill(0);
      textSize(30);
      text("GRIB2 Data Processing & Visualization\ndeveloped by Mojtaba Samimi (© 2016-2026)", width / 2, height / 4);

      noStroke();
      fill(255);
      rect(0, 3 * height / 4 - 20, width, 40);

      float progressRatio = 1.0f;
      if (DATA_Downloaded == false) {
        if (downloadList.length != 0) {
          progressRatio = (progressID + 1) / PApplet.parseFloat(downloadList.length);
        }
        fill(0, 127, 255);
      }
      else if (DATA_Postprocessed == false) {
        if (postprocessList.length != 0) {
          progressRatio = (progressID + 1) / PApplet.parseFloat(postprocessList.length);
        }
        fill(255, 127, 0);
      }
      if (progressRatio > 1.0f) progressRatio = 1.0f;
      rect(0 , 3 * height / 4 - 20, width * progressRatio, 40);

      textAlign(CENTER, CENTER);
      textSize(20);
      if (progressRatio < 1) {
        if (progressID + 1 >= 0) {
          if (DATA_Downloaded == false) {
            if (progressID + 1 < downloadList.length) {
              fill(0);
              text(downloadList[progressID + 1], width / 2, 3 * height / 4);
            }
          }
          else if (DATA_Postprocessed == false) {
            if (progressID + 1 < postprocessList.length) {
              fill(0);
              text(postprocessList[progressID + 1], width / 2, 3 * height / 4);
            }
          }
        }
      }
      else {
        fill(255);
        text("Please wait...", width / 2, 3 * height / 4);
      }

      if (DATA_Downloaded == false) {
        if ((progressID >= 0) && (progressID < downloadList.length)) {
          if (progressID == 0) {
            DATA_ProgressLastTickDownload = -1;
            progressBarHeader("Downloading (" + downloadList.length + " item(s)):");
          }

          DOWNLOAD_DATA_GRID(progressID);

          int completed = progressID + 1;
          int percent = (downloadList.length > 0) ? (completed * 100) / downloadList.length : 100;
          if (percent > DATA_ProgressLastTickDownload) {
            println(progressBarLine(percent));
            DATA_ProgressLastTickDownload = percent;
          }
        }
      }
      else if (DATA_Postprocessed == false) {
        if ((progressID >= 0) && (progressID < postprocessList.length)) {
          if (progressID == 0) {
            DATA_ProgressLastTickPostprocess = -1;
            progressBarHeader("Post-processing (" + postprocessList.length + " item(s)):");
          }

          SCALE_PERCENT_LAYERS_ECMWF();
          POST_PROCESS_WIND_AND_SOLAR(progressID);

          int completed = progressID + 1;
          int percent = (postprocessList.length > 0) ? (completed * 100) / postprocessList.length : 100;
          if (percent > DATA_ProgressLastTickPostprocess) {
            println(progressBarLine(percent));
            DATA_ProgressLastTickPostprocess = percent;
          }
        }
      }
      progressID++;

      if (DATA_Downloaded == false) {
        if (progressID == downloadList.length) {
          DATA_Downloaded = true;
          progressID = -1;

          printSkippedOptionalLayersSummary();

          POST_PROCESS_RATES_FROM_ACCUMULATIONS();
        }
      }
      else if (DATA_Postprocessed == false) {
        if (progressID == postprocessList.length) {
          DATA_Postprocessed = true;

          FILL_INFO_FOR_POST_PROCESSED_LAYERS();
        }
      }
    }
    else {
      if (DATA_Viewport_Update == true) {
        if (automated == AUTO_PDF) {
          pdfExport = createGraphics(width, height, PDF,
            getOutputFolder(Current_timeID, Current_layerID, Current_levelID, Current_memberID) + "/" +
                  FileStamp(Current_timeID, Current_layerID, Current_levelID, Current_memberID) + ".pdf");

          beginRecord(pdfExport);
        }

        // _println(frameCount);

        pushMatrix();
        translate(DATA_Viewport_CornerX, DATA_Viewport_CornerY);

        tint(255);

        noStroke();

        fill(0);
        rect(0, 0, DATA_Viewport_Width, DATA_Viewport_Height);

        noFill();

        SOLARCHVISION_draw_EARTH();

        int scenarios_DisplayOption = 0; // 0: (loop) single 1: overlay <<<<<<<< Note: overlay now only works well with interactive window! should modify the cases in the draw function

        int num_forecastOverlay = 1;
        int num_memberOverlay = 1;
        int num_levelOverlay = 1;

        int memberDir = 1;

        if (STUDY_memberBegin != STUDY_memberEnd) scenarios_DisplayOption = 1;

        if (scenarios_DisplayOption == 1) {
          if (STUDY_memberBegin < STUDY_memberEnd) {
            num_memberOverlay = 1 + STUDY_memberEnd - STUDY_memberBegin;
            memberDir = 1;
          }
          else if (STUDY_memberBegin > STUDY_memberEnd) {
            num_memberOverlay = 1 + STUDY_memberEnd - STUDY_memberBegin + DATA_numMembers;
            memberDir = -1;
          }
        }

        int timeDir = 1;

        if (STUDY_timeBegin != STUDY_timeEnd) scenarios_DisplayOption = 1;

        if (scenarios_DisplayOption == 1) {
          if (STUDY_timeBegin < STUDY_timeEnd) {
            num_forecastOverlay = 1 + STUDY_timeEnd - STUDY_timeBegin;
            timeDir = 1;
          }
          else if (STUDY_timeBegin > STUDY_timeEnd) {
            num_forecastOverlay = 1 + STUDY_timeEnd - STUDY_timeBegin + DATA_numTimes;
            timeDir = -1;
          }
        }

        int levelDir = 1;

        if (STUDY_levelBegin != STUDY_levelEnd) scenarios_DisplayOption = 1;

        if (scenarios_DisplayOption == 1) {
          if (STUDY_levelBegin < STUDY_levelEnd) {
            num_levelOverlay = 1 + STUDY_levelEnd - STUDY_levelBegin;
            levelDir = 1;
          }
          else if (STUDY_levelBegin > STUDY_levelEnd) {
            num_levelOverlay = 1 + STUDY_levelEnd - STUDY_levelBegin + DATA_numLevels;
            levelDir = -1;
          }
        }

        if (pre_Current_timeID != Current_timeID) {
          pre_Current_timeID = Current_timeID;
        }
        if (pre_Current_memberID != Current_memberID) {
          pre_Current_memberID = Current_memberID;
        }
        if (pre_Current_levelID != Current_levelID) {
          pre_Current_levelID = Current_levelID;
        }
        if (pre_Current_layerID != Current_layerID) {
          pre_Current_layerID = Current_layerID;
        }
        if (pre_Current_statisticID != Current_statisticID) {
          pre_Current_statisticID = Current_statisticID;
        }

        int num_overlay = num_forecastOverlay * num_memberOverlay * num_levelOverlay;

        int[] timeIDs = new int[num_overlay];
        int[] memberIDs = new int[num_overlay];
        int[] levelIDs = new int[num_overlay];

        {
          int nDrw = 0;

          for (int f = 0; f < num_forecastOverlay; f += 1) {
            for (int m = 0; m < num_memberOverlay; m += 1) {
              for (int l = 0; l < num_levelOverlay; l += 1) {
                timeIDs[nDrw] = Current_timeID;
                memberIDs[nDrw] = Current_memberID;
                levelIDs[nDrw] = Current_levelID;

                nDrw += 1;

                Current_levelID += levelDir;
                if ((Current_levelID > DATA_numLevels - 1) || (Current_levelID < 0)) {
                  Current_levelID = (Current_levelID + DATA_numLevels) % DATA_numLevels;
                }
              }
              Current_levelID = pre_Current_levelID;

              Current_memberID += memberDir;
              if ((Current_memberID > DATA_numMembers - 1) || (Current_memberID < 0)) {
                Current_memberID = (Current_memberID + DATA_numMembers) % DATA_numMembers;
              }
            }
            Current_memberID = pre_Current_memberID;

            Current_timeID += timeDir;
            if ((Current_timeID > DATA_numTimes - 1) || (Current_timeID < 0)) {
              Current_timeID = (Current_timeID + DATA_numTimes) % DATA_numTimes;
            }
          }
          Current_timeID = pre_Current_timeID;

        }

        for (int nDrw = 0; nDrw < num_overlay; nDrw += 1) {
          Current_timeID = timeIDs[nDrw];
          Current_memberID = memberIDs[nDrw];
          Current_levelID = levelIDs[nDrw];

          boolean write_map_info_now = false;
          if (nDrw == num_overlay - 1) write_map_info_now = true;

          PImage img;

          imageMode(CENTER);
          if (DATA_allStatistics[Current_statisticID] == 0) {
            tint(255, 255 / PApplet.parseFloat(num_overlay));

            if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("SHOP")) {
              img = create_gridImage_SHOP(Current_timeID, Current_layerID, Current_levelID, Current_memberID);
            }
            else {
              img = create_gridImage_basic(Current_timeID, Current_layerID, Current_levelID, Current_memberID);
            }

            image(img, DATA_Viewport_CenX + DATA_Viewport_Width / 2, DATA_Viewport_CenY + DATA_Viewport_Height / 2, DATA_Viewport_Width * DATA_Viewport_Zoom, DATA_Viewport_Height * DATA_Viewport_Zoom);
          }
          else {
            if (nDrw == 0) {
              tint(255, 255);

              img = create_gridImage_statistics(timeIDs, Current_layerID, levelIDs, memberIDs, num_overlay);

              image(img, DATA_Viewport_CenX + DATA_Viewport_Width / 2, DATA_Viewport_CenY + DATA_Viewport_Height / 2, DATA_Viewport_Width * DATA_Viewport_Zoom, DATA_Viewport_Height * DATA_Viewport_Zoom);
            }
          }
          imageMode(CORNER);

          if ((DATA_allLayers[Current_layerID] == LAYER_flowXonly) ||
              (DATA_allLayers[Current_layerID] == LAYER_flowXmeanpressure) ||
              (DATA_allLayers[Current_layerID] == LAYER_flowXprecipitation) ||
              (DATA_allLayers[Current_layerID] == LAYER_flowXdirecteffect)) {
            int AirTemperature_layerID = -1;
            int WindU_layerID = -1;
            int WindV_layerID = -1;
            int MeanPressure_layerID = -1;
            int Precipitation_layerID = -1;
            int DirectEffect_layerID = -1;

            for (int id = 0; id < DATA_numLayers; id++) {
              if (DATA_allLayers[id] == LAYER_drybulb) AirTemperature_layerID = id;
              if (DATA_allLayers[id] == LAYER_windU) WindU_layerID = id;
              if (DATA_allLayers[id] == LAYER_windV) WindV_layerID = id;
              if (DATA_allLayers[id] == LAYER_meanpressure) MeanPressure_layerID = id;
              if (DATA_allLayers[id] == LAYER_precipitation) Precipitation_layerID = id;
              if (DATA_allLayers[id] == LAYER_dirnoreff) DirectEffect_layerID = id;
            }

            if ((WindU_layerID != -1) && (WindV_layerID != -1)) {
              float Aspect = (gridNy / PApplet.parseFloat(gridNx)) / (DATA_Viewport_Width / (float) DATA_Viewport_Height);

              int stp = 16;

              if (Precipitation_layerID != -1) {
                if ((DATA_allLayers[Current_layerID] == LAYER_flowXmeanpressure) ||
                    (DATA_allLayers[Current_layerID] == LAYER_flowXdirecteffect)) {
                  strokeWeight(1);
                  stroke(0);

                  for (int Px = 0; Px < DATA_Viewport_Width; Px += stp / 2) {
                    for (int Py = 0; Py < DATA_Viewport_Height;  Py += stp / 2) {
                      float x = (Px - DATA_Viewport_Width / 2 - DATA_Viewport_CenX) / DATA_Viewport_Zoom + DATA_Viewport_Width / 2;
                      float y = (Py - DATA_Viewport_Height / 2 - DATA_Viewport_CenY) / DATA_Viewport_Zoom + DATA_Viewport_Height / 2;

                      int ix = PApplet.parseInt(roundTo(gridNx * x / (float) DATA_Viewport_Width, 1));
                      int iy = PApplet.parseInt(roundTo(screenYToGridIy(y), 1));

                      if ((0 <= ix) && (ix < gridNx) && (0 <= iy) && (iy < gridNy)) {
                        pushMatrix();
                        translate(Px, Py);

                        float PRECIPITATION = allDataValues[Current_timeID][Precipitation_layerID][Current_levelID][Current_memberID][iy * gridNx + ix];

                        if (is_undefined_FLOAT(PRECIPITATION) == false) {
                          float _val = -0.15f * PRECIPITATION;

                          if (DATA_allLayers[Current_layerID] == LAYER_flowXdirecteffect) _val *= -1;

                          float _u = 0.5f + 0.5f * 0.75f * _val;

                          float[] COL = SOLARCHVISION_GET_COLOR_STYLE(_u);

                          //fill(COL[1], COL[2], COL[3], COL[0]);
                          //fill(COL[1], COL[2], COL[3], 127);
                          fill(COL[1], COL[2], COL[3], 255 / PApplet.parseFloat(num_overlay));

                          float d = 0.2f * stp * pow(PRECIPITATION, 0.5f);

                          ellipse(0, 0, d, d);
                        }

                        popMatrix();

                      }
                    }
                  }
                }
              }

              {
                strokeWeight(1);
                stroke(127);

                for (int Px = 0; Px < DATA_Viewport_Width; Px += stp) {
                  for (int Py = 0; Py < DATA_Viewport_Height;  Py += stp) {
                    float x = (Px - DATA_Viewport_Width / 2 - DATA_Viewport_CenX) / DATA_Viewport_Zoom + DATA_Viewport_Width / 2;
                    float y = (Py - DATA_Viewport_Height / 2 - DATA_Viewport_CenY) / DATA_Viewport_Zoom + DATA_Viewport_Height / 2;

                    int ix = PApplet.parseInt(roundTo(gridNx * x / (float) DATA_Viewport_Width, 1));
                    int iy = PApplet.parseInt(roundTo(screenYToGridIy(y), 1));

                    if ((0 <= ix) && (ix < gridNx) && (0 <= iy) && (iy < gridNy)) {
                      pushMatrix();
                      translate(Px, Py);

                      float AIR_TEMPERATURE = 0;
                      if (DATA_allLayers[Current_layerID] == LAYER_flowXdirecteffect) AIR_TEMPERATURE = allDataValues[Current_timeID][AirTemperature_layerID][Current_levelID][Current_memberID][iy * gridNx + ix];

                      float WIND_U = allDataValues[Current_timeID][WindU_layerID][Current_levelID][Current_memberID][iy * gridNx + ix];
                      float WIND_V = allDataValues[Current_timeID][WindV_layerID][Current_levelID][Current_memberID][iy * gridNx + ix];

                      if (is_undefined_FLOAT(WIND_U) == false) {
                        // teta below is a SCREEN-space rotation, drawn
                        // directly onto this flat, unprojected view (one
                        // screen pixel per native grid point - Px/Py map
                        // straight to ix/iy above, no reprojection), so
                        // "screen up" is the grid's own +iy axis. That
                        // only lines up with WIND_U/WIND_V as decoded
                        // when this message's own u/v are grid-relative
                        // (windVectorsAreGridRelative() true) - rotate
                        // into the grid's own axes first when they are
                        // not, the same way DERIVE_DATA_GRID's own wind
                        // post-processing loop already does in the
                        // opposite direction for WindSpeed_layerID/
                        // WindDir_layerID (see earthRelativeToGridRelative
                        // Wind's own doc comment).
                        if (windVectorsAreGridRelative() == false) {
                          float[] gridWind = earthRelativeToGridRelativeWind((float) ix, (float) iy, WIND_U, WIND_V);
                          WIND_U = gridWind[0];
                          WIND_V = gridWind[1];
                        }

                        float WIND_SPEED = pow(WIND_U * WIND_U + WIND_V * WIND_V, 0.5f);

                        float teta = 180 + atan2_ang(WIND_U, WIND_V * Aspect);
                        float D_teta = 15;
                        float R = WIND_SPEED * 0.15f * stp; // <<<<<<<<<<<<

                        if (R > 2) {
                          float R_in = 0.0f * R;
                          float x1 = (R_in * cos_ang(90 - (teta - 0.5f * D_teta)));
                          float y1 = (R_in * -sin_ang(90 - (teta - 0.5f * D_teta)));
                          float x2 = (R_in * cos_ang(90 - (teta + 0.5f * D_teta)));
                          float y2 = (R_in * -sin_ang(90 - (teta + 0.5f * D_teta)));

                          float x4 = (R * cos_ang(90 - (teta - 0.5f * D_teta)));
                          float y4 = (R * -sin_ang(90 - (teta - 0.5f * D_teta)));
                          float x3 = (R * cos_ang(90 - (teta + 0.5f * D_teta)));
                          float y3 = (R * -sin_ang(90 - (teta + 0.5f * D_teta)));

                          float ox = -2 * (R * cos_ang(90 - teta)) / 3.0f;
                          float oy = -2 * (R * -sin_ang(90 - teta)) / 3.0f;

                          float _val = 0.2f * WIND_SPEED;

                          if (DATA_allLayers[Current_layerID] == LAYER_flowXdirecteffect) _val *= 0.2f * (AIR_TEMPERATURE - 18);

                          float _u = 0.5f + 0.5f * 0.75f * _val;

                          float[] COL = SOLARCHVISION_GET_COLOR_STYLE(_u);

                          //fill(COL[1], COL[2], COL[3], COL[0]);
                          fill(COL[1], COL[2], COL[3], 255 / PApplet.parseFloat(num_overlay));

                          quad(x1 + ox, y1 + oy, x2 + ox, y2 + oy, x3 + ox, y3 + oy, x4 + ox, y4 + oy);
                        }
                      }

                      popMatrix();
                    }
                  }
                }
              }
            }
          }

          // Contour/isoline overlay - see drawContourOverlay's own
          // header comment for what this draws and why the actual
          // drawing call lives in a separate pg-parameterized method
          // rather than inline here.
          drawContourOverlay(this.g);

          if (write_map_info_now == true) {
            strokeWeight(1);
            stroke(127);

            for (float lat = 90 - 5; lat > -90; lat -= 5) {
              for (float lon = 180; lon > -180; lon -= 2.5f) {
                float[] Pa = getIxIy(lon, lat);
                float[] Pb = getIxIy(lon - 2.5f, lat);

                float ix1 = Pa[0];
                float iy1 = Pa[1];

                float ix2 = Pb[0];
                float iy2 = Pb[1];

                float x1 = ix1 * DATA_Viewport_Width / gridNx;
                float y1 = gridIyToScreenY(iy1);

                float x2 = ix2 * DATA_Viewport_Width / gridNx;
                float y2 = gridIyToScreenY(iy2);

                x1 = (x1 - DATA_Viewport_Width / 2) * DATA_Viewport_Zoom + DATA_Viewport_Width / 2 + DATA_Viewport_CenX;
                x2 = (x2 - DATA_Viewport_Width / 2) * DATA_Viewport_Zoom + DATA_Viewport_Width / 2 + DATA_Viewport_CenX;

                y1 = (y1 - DATA_Viewport_Height / 2) * DATA_Viewport_Zoom + DATA_Viewport_Height / 2 + DATA_Viewport_CenY;
                y2 = (y2 - DATA_Viewport_Height / 2) * DATA_Viewport_Zoom + DATA_Viewport_Height / 2 + DATA_Viewport_CenY;

                if ((isInside (x1, y1, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1) ||
                    (isInside (x2, y2, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1)) {
                  if (dist(x1, y1, x2, y2) < DATA_Viewport_Height) {
                      line(x1, y1, x2, y2);
                  }
                }
              }
            }

            for (float lon = 180; lon > -180; lon -= 5) {
              for (float lat = 90 - 5; lat > -90; lat -= 5) {
                float[] Pa = getIxIy(lon, lat);
                float[] Pb = getIxIy(lon, lat - 5);

                float ix1 = Pa[0];
                float iy1 = Pa[1];

                float ix2 = Pb[0];
                float iy2 = Pb[1];

                float x1 = ix1 * DATA_Viewport_Width / gridNx;
                float y1 = gridIyToScreenY(iy1);

                float x2 = ix2 * DATA_Viewport_Width / gridNx;
                float y2 = gridIyToScreenY(iy2);

                x1 = (x1 - DATA_Viewport_Width / 2) * DATA_Viewport_Zoom + DATA_Viewport_Width / 2 + DATA_Viewport_CenX;
                x2 = (x2 - DATA_Viewport_Width / 2) * DATA_Viewport_Zoom + DATA_Viewport_Width / 2 + DATA_Viewport_CenX;

                y1 = (y1 - DATA_Viewport_Height / 2) * DATA_Viewport_Zoom + DATA_Viewport_Height / 2 + DATA_Viewport_CenY;
                y2 = (y2 - DATA_Viewport_Height / 2) * DATA_Viewport_Zoom + DATA_Viewport_Height / 2 + DATA_Viewport_CenY;

                if ((isInside (x1, y1, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1) ||
                    (isInside (x2, y2, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1)) {
                  if (dist(x1, y1, x2, y2) < DATA_Viewport_Height) {
                    line(x1, y1, x2, y2);
                  }
                }
              }
            }

            stroke(255, 127);
            fill(0);
            strokeWeight(1);

            for (int n_Countries = 0; n_Countries < COUNTRIES_NUMBER; n_Countries += 1){
              //stroke(random(255));

              for (int f = PApplet.parseInt(COUNTRIES_INFO[n_Countries][0]); f < PApplet.parseInt(COUNTRIES_INFO[n_Countries][1]) - 1; f += 1){
                float lon1 = COUNTRIES_SEGMENTS[f][0];
                float lat1 = COUNTRIES_SEGMENTS[f][1];

                float lon2 = COUNTRIES_SEGMENTS[f + 1][0];
                float lat2 = COUNTRIES_SEGMENTS[f + 1][1];

                if (dist_lon_lat(lon1, lat1, lon2, lat2) < 400) {
                  float[] Pa = getIxIy(lon1, lat1);
                  float[] Pb = getIxIy(lon2, lat2);

                  float ix1 = Pa[0];
                  float iy1 = Pa[1];

                  float ix2 = Pb[0];
                  float iy2 = Pb[1];

                  float x1 = ix1 * DATA_Viewport_Width / gridNx;
                  float y1 = gridIyToScreenY(iy1);

                  float x2 = ix2 * DATA_Viewport_Width / gridNx;
                  float y2 = gridIyToScreenY(iy2);

                  if (dist(ix1, iy1, ix2, iy2) < 150) // not the best way of doing it!
                  {
                    x1 = (x1 - DATA_Viewport_Width / 2) * DATA_Viewport_Zoom + DATA_Viewport_Width / 2 + DATA_Viewport_CenX;
                    x2 = (x2 - DATA_Viewport_Width / 2) * DATA_Viewport_Zoom + DATA_Viewport_Width / 2 + DATA_Viewport_CenX;

                    y1 = (y1 - DATA_Viewport_Height / 2) * DATA_Viewport_Zoom + DATA_Viewport_Height / 2 + DATA_Viewport_CenY;
                    y2 = (y2 - DATA_Viewport_Height / 2) * DATA_Viewport_Zoom + DATA_Viewport_Height / 2 + DATA_Viewport_CenY;

                    if ((isInside (x1, y1, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1) ||
                        (isInside (x2, y2, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1)) {
                        line(x1, y1, x2, y2);

                    }
                  }
                }
              }
            }

            strokeWeight(0);
            noStroke();
            fill(0);



            textAlign(CENTER, CENTER);

            float[] drawnX1 = new float[0];
            float[] drawnY1 = new float[0];
            float[] drawnX2 = new float[0];
            float[] drawnY2 = new float[0];

            for (int pass = 0; pass < 10; pass++) { // draw cities in order of scaleRank
              for (int q = 0; q < LOCATIONS_NUMBER; q++) {
                int scaleRank = PApplet.parseInt(LOCATIONS_INFO[q][5]);
                if(scaleRank != pass) continue;

                float lat = PApplet.parseFloat(LOCATIONS_INFO[q][3]);
                float lon = PApplet.parseFloat(LOCATIONS_INFO[q][4]);

                float[] P = getIxIy(lon, lat);

                float ix = P[0];
                float iy = P[1];

                float x = ix * DATA_Viewport_Width / gridNx;
                float y = gridIyToScreenY(iy);

                x = (x - DATA_Viewport_Width / 2) * DATA_Viewport_Zoom + DATA_Viewport_Width / 2 + DATA_Viewport_CenX;
                y = (y - DATA_Viewport_Height / 2) * DATA_Viewport_Zoom + DATA_Viewport_Height / 2 + DATA_Viewport_CenY;

                if (isInside(x, y, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1) {
                  float[] P2 = getIxIy(
                    lon,
                    lat + 0.1f // pick a point close to the city to calculate refScale
                  );

                  float ix2 = P2[0];
                  float iy2 = P2[1];

                  float x2 = ix2 * DATA_Viewport_Width / gridNx;
                  float y2 = gridIyToScreenY(iy2);

                  x2 = (x2 - DATA_Viewport_Width / 2) * DATA_Viewport_Zoom + DATA_Viewport_Width / 2 + DATA_Viewport_CenX;
                  y2 = (y2 - DATA_Viewport_Height / 2) * DATA_Viewport_Zoom + DATA_Viewport_Height / 2 + DATA_Viewport_CenY;

                  float refScale = pow(pow(x2 - x, 2) + pow(y2 - y, 2), 0.5f);
                  float rankEffect = pow(11 - scaleRank, 2);
                  float text_size = 1.0f * rankEffect * refScale;
                  if (text_size < 10.0f) continue;
                  if (text_size > 20.0f) text_size = 20.0f;

                  String label = LOCATIONS_INFO[q][0];
                  float h = text_size;
                  float w = text_size * label.length();

                  // adjust spacing needed
                  h *= 1.5f;
                  w *= 0.6f;

                  boolean display_it = true;
                  for (int i = 0; i < drawnX1.length; i++) {
                    for (int k = 0; k < 5; k++) {
                      float testX =
                        (k == 1) ? x - w / 2 :
                        (k == 2) ? x - w / 2 :
                        (k == 3) ? x + w / 2 :
                        (k == 4) ? x + w / 2 :
                        x;

                      float testY =
                        (k == 1) ? y - h / 2 :
                        (k == 2) ? y + h / 2 :
                        (k == 3) ? y - h / 2 :
                        (k == 4) ? y + h / 2 :
                        y;

                      if (isInside(testX, testY, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 0) {
                        display_it = false;
                        break;
                      }

                      if (isInside(testX, testY, drawnX1[i], drawnY1[i], drawnX2[i], drawnY2[i]) == 1) {
                        display_it = false;
                        break;
                      }
                    }
                    if(display_it == false) break;
                  }

                  if (display_it == true) {
                    //fill(255);
                    //rect(x - w / 2, y - h / 2, w, h);
                    //fill(0);

                    textSize(text_size);
                    text(label, x, y);

                    drawnX1 = (float[]) concat (drawnX1, new float[] {x - w / 2});
                    drawnY1 = (float[]) concat (drawnY1, new float[] {y - h / 2});
                    drawnX2 = (float[]) concat (drawnX2, new float[] {x + w / 2});
                    drawnY2 = (float[]) concat (drawnY2, new float[] {y + h / 2});
                  }
                }
              }
            }

            if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY00].startsWith("Lake-")) {
              float x = DATA_Viewport_Width / 2;
              float y = DATA_Viewport_Height / 2;

              x = (x - DATA_Viewport_Width / 2) * DATA_Viewport_Zoom + DATA_Viewport_Width / 2 + DATA_Viewport_CenX;
              y = (y - DATA_Viewport_Height / 2) * DATA_Viewport_Zoom + DATA_Viewport_Height / 2 + DATA_Viewport_CenY;

              if (isInside (x, y, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1) {
                textSize(50.0f);
                textAlign(CENTER, CENTER);

                text(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY00].replace("Lake-", "Lake "), x, y);
              }
            }

            strokeWeight(0);
            noStroke();
            fill(0);
          }
        }

        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("SHOP")) {
        }
        else {
          if (automated == USER_INT) {
            float x = (get_GRID_Mouse_X() - DATA_Viewport_Width / 2 - DATA_Viewport_CenX) / DATA_Viewport_Zoom + DATA_Viewport_Width / 2;
            float y = (get_GRID_Mouse_Y() - DATA_Viewport_Height / 2 - DATA_Viewport_CenY) / DATA_Viewport_Zoom + DATA_Viewport_Height / 2;

            int ix = PApplet.parseInt(roundTo(gridNx * x / (float) DATA_Viewport_Width, 1));
            int iy = PApplet.parseInt(roundTo(screenYToGridIy(y), 1));

            float[] P = getLonLat(ix, iy);

            float lon = P[0];
            float lat = P[1];

            textSize(20);

            textAlign(CENTER, BOTTOM);
            text(nf(lon, 0, 2) + "X" + nf(lat, 0, 2), mouseX, mouseY);

            if ((0 <= ix) && (ix < gridNx) && (0 <= iy) && (iy < gridNy)) {
              textAlign(CENTER, BOTTOM);
              text("[" + nf(ix, 0) + "][" + nf(iy, 0) + "]\n", mouseX, mouseY);

              textAlign(RIGHT, TOP);

              float _val = 0;

              if (DATA_allStatistics[Current_statisticID] == 0) {
                _val = allDataValues[Current_timeID][Current_layerID][Current_levelID][Current_memberID][iy * gridNx + ix];
              }
              else {
                float[] _values = new float[num_overlay];

                for (int nDrw = 0; nDrw < num_overlay; nDrw += 1) {
                  Current_timeID = timeIDs[nDrw];
                  Current_memberID = memberIDs[nDrw];
                  Current_levelID = levelIDs[nDrw];

                  _values[nDrw] = allDataValues[Current_timeID][Current_layerID][Current_levelID][Current_memberID][iy * gridNx + ix];
                }

                float[] normals = SOLARCHVISION_NORMAL(_values);

                _val = normals[DATA_allStatistics[Current_statisticID]];

              }

              String txt = STRING_undefined;

              if (is_undefined_FLOAT(_val) == false) txt = nf(_val, 0, 3);
              text(txt, mouseX, mouseY);
            }
          }
        }

        Current_timeID = pre_Current_timeID;
        Current_memberID = pre_Current_memberID;
        Current_levelID = pre_Current_levelID;

        popMatrix();
      }

      if ((DATA_Viewport_Update == true)) {
        tint(255);

        noStroke();
        fill(63);
        rect(0, SOLARCHVISION_A_Pixel, width, SOLARCHVISION_B_Pixel);

        noStroke();
        fill(255);
        textSize(1.75f * MessageSize);
        textAlign(LEFT, CENTER);
        text("SOLARCHVISION-GRIB2 Data Processing & Visualization:", 10, SOLARCHVISION_A_Pixel + 0.5f * SOLARCHVISION_B_Pixel);

        noStroke();
        fill(255);
        textSize(1.5f * MessageSize);
        textAlign(RIGHT, CENTER);

        String attribution = "Based on data of the ";
        String id = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02];
        if (id.equals("CMC")) attribution += "Canadian Meteorological Centre";
        else if (id.equals("NOAA")) attribution += "National Centers for Environmental Prediction";
        else if (id.equals("ECMWF")) attribution += "European Centre for Medium-Range Weather Forecasts (ECMWF)";
        else attribution += dataCentre;

        String title = allDataTitles[Current_timeID][Current_layerID][Current_levelID][Current_memberID];
        if (title != null) {
          if (id.equals("NOAA")) {
            // adjust long titles - but not every NOAA title is the long
            // "&leftlon=..."-suffixed form getGrib2Filename() builds. A
            // forecast-hour-0 accumulative layer's title comes from
            // FileStamp() instead (a short stamp like
            // "20261207_GFS00Z_UGRD_Fhr000"), a failed optional layer's
            // is STRING_undefined ("N/A"), and SHOP's is the raw
            // DATA_Filename - none of those contain "&left", so indexOf
            // returned -1 and substring(0, -1) threw
            // StringIndexOutOfBoundsException. Only truncate when the
            // marker is actually present; otherwise the title is
            // already short and can be shown as-is.
            int leftMarker = title.indexOf("&left");
            if (leftMarker >= 0) {
              title = title.substring(0, leftMarker);
            }
          }

          attribution += " | " + title;
        }

        text(attribution, SOLARCHVISION_W_Pixel - 10, SOLARCHVISION_A_Pixel + 0.5f * SOLARCHVISION_B_Pixel);

        noStroke();
        fill(191);
        rect(0, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel, width, SOLARCHVISION_C_Pixel);

        imageMode(CENTER);
        image(gridPalettes[Current_layerID], 0.5f * SOLARCHVISION_W_Pixel, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + 0.5f * SOLARCHVISION_C_Pixel);
        imageMode(CORNER);

        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("SHOP")) {
        }
        else {
          noStroke();
          fill(0);
          textSize(2.0f * MessageSize);
          textAlign(LEFT, CENTER);
          text(allParameterNamesAndUnits[Current_layerID][Current_levelID], 10, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + 0.5f * SOLARCHVISION_C_Pixel);

          noStroke();
          fill(0);
          textSize(2.0f * MessageSize);
          textAlign(RIGHT, CENTER);
          /*
          text(
              nf(gridYear                 [Current_timeID][Current_layerID][Current_levelID][Current_memberID], 4) + "-" +
              nf(gridMonth                [Current_timeID][Current_layerID][Current_levelID][Current_memberID], 2) + "-" +
              nf(gridDay                  [Current_timeID][Current_layerID][Current_levelID][Current_memberID], 2) + "T" +
              nf(gridHour                 [Current_timeID][Current_layerID][Current_levelID][Current_memberID], 2) + ":" +
              nf(gridMinute               [Current_timeID][Current_layerID][Current_levelID][Current_memberID], 2) + ":" +
              nf(gridSecond               [Current_timeID][Current_layerID][Current_levelID][Current_memberID], 2) + "Z-P" +
              nf(gridForecastConvertedTime[Current_timeID][Current_layerID][Current_levelID][Current_memberID], 3, 2),
                SOLARCHVISION_W_Pixel - 10, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + 0.5f * SOLARCHVISION_C_Pixel);
          */

          Calendar timeNow = Calendar.getInstance();
          timeNow.set(Calendar.YEAR,   gridYear  [Current_timeID][Current_layerID][Current_levelID][Current_memberID]);
          timeNow.set(Calendar.MONTH,  gridMonth [Current_timeID][Current_layerID][Current_levelID][Current_memberID] - 1);
          timeNow.set(Calendar.DATE,   gridDay   [Current_timeID][Current_layerID][Current_levelID][Current_memberID]);

          timeNow.set(Calendar.HOUR_OF_DAY,       gridHour                 [Current_timeID][Current_layerID][Current_levelID][Current_memberID]);
          timeNow.add(Calendar.HOUR_OF_DAY, (int) gridForecastConvertedTime[Current_timeID][Current_layerID][Current_levelID][Current_memberID]);

          timeNow.set(Calendar.MINUTE, gridMinute[Current_timeID][Current_layerID][Current_levelID][Current_memberID]);
          timeNow.add(Calendar.MINUTE, (int) (
            (gridForecastConvertedTime[Current_timeID][Current_layerID][Current_levelID][Current_memberID] % 1.0) * 60
          ));

          timeNow.set(Calendar.SECOND, gridSecond[Current_timeID][Current_layerID][Current_levelID][Current_memberID]);
          // TODO: add remainder of gridForecastConvertedTime when needed

          text(
              nf(timeNow.get(Calendar.YEAR), 4) + "-" +
              nf(timeNow.get(Calendar.MONTH) + 1, 2) + "-" +
              nf(timeNow.get(Calendar.DATE), 2) + " " +
              nf(timeNow.get(Calendar.HOUR_OF_DAY), 2) + ":" +
              nf(timeNow.get(Calendar.MINUTE), 2) +
              // ":" + nf(timeNow.get(Calendar.SECOND), 2) +
              "Z",
              SOLARCHVISION_W_Pixel - 10, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + 0.5f * SOLARCHVISION_C_Pixel);

        }
      }

      if (DATA_Viewport_Update == true) {
        UI_BAR_d_Update = true;
      }

      if (automated == USER_INT) {
        DATA_Viewport_Update = false;

        frameRate(16);

    /*
        if (frameCount % 16 == 0) {
          Current_timeID += 1;
          Current_timeID %= DATA_numTimes;

          if (DATA_numTimes > 1) {
            DATA_Viewport_Update = true;
            UI_BAR_d_Update = true;
          }
        }

        if (scenarios_DisplayOption == 0) {
          if (frameCount % 1 == 0) {
            Current_memberID += 1;
            Current_memberID %= DATA_numMembers;

            if (DATA_numMembers > 1) {
              DATA_Viewport_Update = true;
              UI_BAR_d_Update = true;
            }
          }
        }

    */

      }
      else if ((automated == AUTO_BMP) ||
              (automated == AUTO_JPG) ||
              (automated == AUTO_PNG) ||
              (automated == AUTO_TIF) ||
              (automated == AUTO_PDF)) {
        if (automated == AUTO_PDF) {
          endRecord();
        }
        else {
          if (DATA_recLayers[Current_layerID]) {
            recordFrame(Current_timeID, Current_layerID, Current_levelID, Current_memberID);
          }
        }

        Current_timeID += 1;
        if (Current_timeID == DATA_numTimes) {
          Current_timeID = 0;
        /*
          Current_memberID += 1;
        }
        if (Current_memberID == DATA_numMembers) {
          Current_memberID = 0;
        */
          Current_layerID += 1;
        }
        if (Current_layerID == DATA_numLayers) {
          Current_layerID = 0;
          Current_levelID += 1;
        }
        if (Current_levelID == DATA_numLevels) exit();
      }

      else if (automated == AUTO_GIF) {
        if (Current_timeID == 0) {
          gifExport = new GifMaker(this,
            getOutputFolder(Current_timeID, Current_layerID, Current_levelID, Current_memberID) + "/" +
                  FileStamp(Current_timeID, Current_layerID, Current_levelID, Current_memberID) + ".gif");

          gifExport.setQuality(255);               // default: 10
          gifExport.setRepeat(0);                  // make it an "endless" animation
          //gifExport.setTransparent(255,255,255);   // white is transparent
        }

        // we decided not to add the very first frame to solve the issue with the display of zero values of the accumulative layers.
        if (Current_timeID > 0) {
          gifExport.setDelay(1000);
          gifExport.addFrame();
        }

        Current_timeID += 1;
        if (Current_timeID == DATA_numTimes) {
          gifExport.finish();

          Current_timeID = 0;
          Current_layerID += 1;
        }
        if (Current_layerID == DATA_numLayers) {
          Current_layerID = 0;
          Current_levelID += 1;
        }
        if (Current_levelID == DATA_numLevels) exit();

      }

      else if (automated == AUTO_XML) {
        // Unlike the image AUTO_* modes above, this doesn't need to
        // advance Current_timeID/layerID/levelID frame by frame -
        // exportRunSamplesXML loops every loaded time/layer/level/
        // member itself in one pass. By the time this branch is
        // reachable, DATA_Downloaded and DATA_Postprocessed are both
        // already true (same gate the image AUTO_* modes rely on),
        // so allDataValues is fully populated. One file per
        // stationAndNearbyPoints+= location (not one shared file for all of
        // them), so fire once per station and exit.
        for (int c = 0; c < DATA_allStationLat.length; c++) {
          String outFile = OutputFolder +
            runTimeString() + "_" +
            DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01] + "_" +
            DATA_allStationName[c] + ".xml";

          exportRunSamplesXML(DATA_allStationKm[c], DATA_allStationLat[c], DATA_allStationLon[c], DATA_allStationName[c], outFile);
        }

        exit();
      }

      if (UI_BAR_d_Update == true) {
        if (automated == USER_INT) {
          //////////////////////////////////////

          UI_BAR_d_Update = true; //<<<<
          SOLARCHVISION_draw_window_BAR_d(); // <<<<<<<<<<<<<<<

          //////////////////////////////////////
        }
      }
    }

/*
    gridSouthLat = -(90.0f - 180.0f * (mouseY - (SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel)) / (1.0f * SOLARCHVISION_H_Pixel));
    gridSouthLon = -180.0f + 360.0f * mouseX / (1.0f * SOLARCHVISION_W_Pixel);

    DATA_Viewport_Update = true;

    textSize(25);
    text("gridSouthLat = " + nf(gridSouthLat, 0, 0) + "\n" +
        "gridSouthLon = " + nf(gridSouthLon, 0, 0) + "\n" +
        "gridRotation = " + nf(gridRotation, 0, 0), width/2, height/2);
*/

  }

  String DATA_Filename = "";

  String getGrib2Link () {
    String l = "";

    if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("CMC")) {
      String b = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY03];
      if (!(
        (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RDPA")) ||
        (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPA")) ||
        (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("SHOP"))
      )) {
        b += nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + "/WXO-DD/";
      }

      if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("SHOP")) {
        l = b + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + "/" + DATA_Filename;
      }
      else if ((DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RDPA")) ||
              (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPA"))) {
        Calendar timeNow = Calendar.getInstance();
        timeNow.set(Calendar.YEAR,  DATA_ModelYear);
        timeNow.set(Calendar.MONTH, DATA_ModelMonth - 1);
        timeNow.set(Calendar.DATE,  DATA_ModelDay);
        timeNow.set(Calendar.HOUR_OF_DAY, DATA_ModelRun);
        timeNow.add(Calendar.HOUR_OF_DAY, DATA_ModelTime);

        b += nf(timeNow.get(Calendar.YEAR), 4) + nf(timeNow.get(Calendar.MONTH) + 1, 2) + nf(timeNow.get(Calendar.DATE), 2) + "/WXO-DD/";

        l = b + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + "/" + nf(timeNow.get(Calendar.HOUR_OF_DAY), 2) + "/" + DATA_Filename;
      }
      else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("CanSIPS")) {
        l = b + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + "/" + nf(DATA_ModelYear, 2) + "/" + nf(DATA_ModelMonth, 2) + "/" + DATA_Filename;
      }
      else if ((DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GDWPS")) ||
              (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RDWPS"))) {
        l = b + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + "/" + nf(DATA_ModelRun, 2) + "/" + DATA_Filename;
      }
      else {
        l = b + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + "/" + nf(DATA_ModelRun, 2) + "/" + nf(DATA_ModelTime, 3) + "/" + DATA_Filename;
      }
    }
    else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("NOAA")) {
      if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RRFS")) {
        // No grib-filter CGI for RRFS (see the domain-row comment) -
        // a plain HTTPS path straight to the one real file for this
        // forecast hour: .../rrfs.<prod>/rrfs.YYYYMMDD/HH/<DATA_Filename>
        l = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY03] +
          nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + "/" +
          nf(DATA_ModelRun, 2) + "/" + DATA_Filename;
      }
      else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REFS")) {
        // Same idea as RRFS just above, with one extra "ensprod/" path
        // segment that REFS's own directory layout has and RRFS's
        // doesn't (see the REFS domain rows' comment):
        // .../refs.<prod>/refs.YYYYMMDD/HH/ensprod/<DATA_Filename>
        l = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY03] +
          nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + "/" +
          nf(DATA_ModelRun, 2) + "/ensprod/" + DATA_Filename;
      }
      else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEFS")) {
        l = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY03] + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + "?file=" + DATA_Filename;
        l += "&dir=%2F" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "." + nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + "%2F" + nf(DATA_ModelRun, 2) + "%2Fatmos%2Fpgrb2sp25";
      }
      else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GFS")) {
        l = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY03] + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + "?file=" + DATA_Filename;
        l += "&dir=%2F" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "." + nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + "%2F" + nf(DATA_ModelRun, 2) + "%2Fatmos";
      }
      else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GLWU")) {
        l = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY03] + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + "?file=" + DATA_Filename;
        l += "&dir=%2F" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "." + nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2);
      }
      else {
        l = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY03] + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + "?file=" + DATA_Filename;
        l += "&dir=%2F" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "." + nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2);
      }

      if(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRRR")) {
        l += "%2Fconus";
      }
    }
    else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("ECMWF")) {
      l =
        DATA_allDomains[Current_domainID][DOMAIN_PROPERTY03] + "/" +
        nf(DATA_ModelYear, 4) +
        nf(DATA_ModelMonth, 2) +
        nf(DATA_ModelDay, 2) + "/" +
        nf(DATA_ModelRun, 2) + "z/" +
        DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + "/" +
        DATA_Filename;
    }

    return l;
  }

  // CMC/NOAA only - ECMWF's own per-hour .index lookup already
  // covers every layer in one shared, cheap request, so there's
  // nothing to pre-check there. Rebuilds DATA_allLayers/DATA_recLayers
  // /DATA_optionalLayers in place, dropping any optional layer absent
  // at every one of a few probed forecast hours (not just the first -
  // forecast hour 0 itself is known to lack proper files for several
  // accumulation-type fields even on domains that publish them
  // reliably from hour 1 onward, so a single-hour check could wrongly
  // drop a layer we'll actually need). Required layers are never
  // probed or dropped - a required layer missing entirely still
  // aborts the run via the usual fetchFailed handling, as before.
  void dropOptionalLayersUnavailableForThisDomain () {
    if (!DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("CMC") &&
        !DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("NOAA")) {
      return;
    }

    // REFS added alongside RRFS 2026-12-08 - same idx+byte-range
    // mechanism (REFS's .idx files follow the same NCEP ":"-delimited
    // format), so it reuses this exact branch rather than getting its
    // own. The name "isRRFS" is kept (not renamed to something like
    // "isIdxBased") to keep this diff small - read it as "is one of
    // the index-based NOAA domains" everywhere it's used below.
    boolean isRRFS = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RRFS") ||
      DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REFS");

    LinkedHashSet<Integer> probeHours = new LinkedHashSet<Integer>();
    probeHours.add(DATA_ModelBegin);
    probeHours.add(min(DATA_ModelBegin + DATA_ModelStep, DATA_ModelEnd));
    probeHours.add(min(DATA_ModelBegin + 2 * DATA_ModelStep, DATA_ModelEnd));

    int savedModelTime = DATA_ModelTime;
    String savedFilename = DATA_Filename;

    int[] newAllLayers = new int[0];
    boolean[] newRecLayers = new boolean[0];
    boolean[] newOptionalLayers = new boolean[0];
    String[] newLayerNames = new String[0];
    float[][] newLayerContourThresholds = new float[0][];

    // Printed as a summary once the loop below finishes - requested so
    // a glance at the CI log shows at once which optional layers this
    // domain actually has this run, without reading one printSkipped
    // line per drop. Required layers aren't probed at all (see the
    // DATA_optionalLayers check below), so they're never listed here -
    // they always run, and a real miss on one still aborts the whole
    // run the normal way, not through this pre-flight pass.
    String availableNames = "";
    String skippedNames = "";

    for (int layerID = 0; layerID < DATA_allLayers.length; layerID++) {
      boolean keep = true;

      if (DATA_optionalLayers[layerID]) {
        boolean foundAtAnyProbeHour = false;
        String lastTriedFilename = "";

        // RRFS's grib2Link is the one same file for every layer (field
        // selection happens via the index+byte-range mechanism, not a
        // layer-specific URL), so probeUrlExists() would only ever
        // test "does this hour's file exist at all" - true or false
        // for every layer alike, never whether a specific field is
        // actually inside it. Checked against the same per-hour .idx
        // this domain's real fetch uses instead (via the shared
        // rrfsMatchLayerInIndex, same rules as the main fetch loop),
        // reusing the prev_indexLink/prev_indexLines cache so each
        // distinct probe hour's index is only ever fetched once here,
        // however many optional layers are being checked against it.
        if (isRRFS) {
          for (int hour : probeHours) {
            DATA_ModelTime = hour;
            DATA_Filename = getGrib2Filename(hour, DATA_allLayers[layerID], DATA_allLevels[0]);
            lastTriedFilename = DATA_Filename;

            String indexLink = getGrib2Link() + ".idx";
            String[] indexLines = prev_indexLines;
            if (!prev_indexLink.equals(indexLink)) {
              prev_indexLink = indexLink;
              indexLines = loadStrings(indexLink);
              prev_indexLines = indexLines;
            }

            if (rrfsMatchLayerInIndex(DATA_allLayers[layerID], indexLines)[0] >= 0) {
              foundAtAnyProbeHour = true;
              break;
            }
          }
        }
        else {
          for (int levelID = 0; (levelID < DATA_allLevels.length) && !foundAtAnyProbeHour; levelID++) {
            for (int hour : probeHours) {
              DATA_ModelTime = hour;
              DATA_Filename = getGrib2Filename(hour, DATA_allLayers[layerID], DATA_allLevels[levelID]);
              lastTriedFilename = DATA_Filename;

              if (probeUrlExists(getGrib2Link())) {
                foundAtAnyProbeHour = true;
                break;
              }
            }
          }
        }

        if (!foundAtAnyProbeHour) {
          keep = false;
          printSkipped("domain=" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01] +
            " file=" + lastTriedFilename +
            " - optional layer not available at any of " + probeHours.size() +
            " probed forecast hour(s) for this domain - excluded from this run entirely, no memory allocated for it");
        }
      }

      if (keep) {
        newAllLayers = (int[]) concat(newAllLayers, new int[] { DATA_allLayers[layerID] });
        newRecLayers = (boolean[]) concat(newRecLayers, new boolean[] { DATA_recLayers[layerID] });
        newOptionalLayers = (boolean[]) concat(newOptionalLayers, new boolean[] { DATA_optionalLayers[layerID] });
        newLayerNames = (String[]) concat(newLayerNames, new String[] { DATA_layerNames[layerID] });
        newLayerContourThresholds = (float[][]) concat(newLayerContourThresholds, new float[][] { DATA_layerContourThresholds[layerID] });
        if (DATA_optionalLayers[layerID]) {
          availableNames += (availableNames.equals("") ? "" : ", ") + DATA_layerNames[layerID];
        }
      }
      else {
        skippedNames += (skippedNames.equals("") ? "" : ", ") + DATA_layerNames[layerID];
      }
    }

    DATA_allLayers = newAllLayers;
    DATA_recLayers = newRecLayers;
    DATA_optionalLayers = newOptionalLayers;
    DATA_layerNames = newLayerNames;
    DATA_layerContourThresholds = newLayerContourThresholds;

    println("-----------------------------");
    println("Pre-flight check complete for domain=" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01] + ":");
    println("  Available optional layers (" + (availableNames.equals("") ? 0 : availableNames.split(", ").length) + "): " +
      (availableNames.equals("") ? "(none)" : availableNames));
    println("  Skipped optional layers (" + (skippedNames.equals("") ? 0 : skippedNames.split(", ").length) + "): " +
      (skippedNames.equals("") ? "(none)" : skippedNames));
    println("-----------------------------");

    DATA_ModelTime = savedModelTime;
    DATA_Filename = savedFilename;
  }

  // A 1-byte ranged GET rather than HEAD: some of these URLs (NOAA's
  // grib-filter CGI endpoints in particular) are dynamic, not static
  // files, and a HEAD request isn't reliably honored by every such
  // endpoint the way a plain ranged GET is. 200 (server ignored the
  // range, sent the whole thing) or 206 (partial content) both mean
  // the file exists; anything else, or a thrown exception, means it
  // doesn't - same "absent" treatment either way.
  boolean probeUrlExists (String link) {
    try {
      HttpClient client = HttpClient.newHttpClient();

      HttpRequest request = HttpRequest.newBuilder()
        .uri(URI.create(link))
        .header("Range", "bytes=0-0")
        .GET()
        .build();

      HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
      int status = response.statusCode();
      return (status == 200) || (status == 206);
    }
    catch (Exception e) {
      return false;
    }
  }

  // Plain HttpClient GET + split-on-newline, built for exactly one
  // caller: printPreflightReport()'s RRFS branch, which cannot use
  // Processing's own loadStrings() the way the real RRFS fetch path
  // (dropOptionalLayersUnavailableForThisDomain() and the main
  // per-layer fetch loop) safely does. Confirmed live, not just by
  // inspection: a bare `new App()` that never went through
  // PApplet.main()'s real sketch lifecycle - exactly what
  // auto=PREFLIGHT's headless bypass in main() creates - throws
  // "RuntimeException: Files must be loaded inside setup() or after
  // it has been called." the instant loadStrings() is called, before
  // it even attempts the network request (reproduced directly against
  // a bare PApplet instance to confirm root cause). probeUrlExists()
  // just above never hit this because java.net.http.HttpClient has no
  // such lifecycle gate - this method gives the RRFS idx-fetch path
  // that same lifecycle-independence, deliberately not touched in the
  // two production call sites, which keep using loadStrings() since
  // they run after a real setup() and have already shipped working.
  String[] fetchTextLinesOverHttp (String url) {
    try {
      HttpClient client = HttpClient.newHttpClient();

      HttpRequest request = HttpRequest.newBuilder()
        .uri(URI.create(url))
        .GET()
        .build();

      HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() != 200) {
        return new String[0];
      }

      return split(response.body(), '\n');
    }
    catch (Exception e) {
      return new String[0];
    }
  }

  // RRFS's field-matching logic against one already-loaded NOAA .idx
  // file's lines (format and every VAR/LEVEL/FCST mapping documented at
  // this method's one call site in the main per-layer fetch loop, and
  // in the domain-row comment near the top of this file). Shared with
  // dropOptionalLayersUnavailableForThisDomain()'s RRFS pre-flight
  // probe below, so both places use exactly the same matching rules -
  // extracted 2026-12-08 rather than duplicated, after the pre-flight
  // probe needed the same logic. Returns {offset, length}, or
  // {-1, -1} if this layer has no match in these index lines.
  long[] rrfsMatchLayerInIndex (int layerID, String[] indexLines) {
    long _offset = -1;
    long _length = -1;

    // Shared with REFS - most of the var/level rules below already
    // match REFS's real "mean"-product inventory field-for-field with no
    // change at all (TMP/DPT @ 2m, UGRD/VGRD @ 10m, MSLET, CAPE @
    // surface, HLCY, VIS, TCDC/LCDC/MCDC/HCDC, the CRAIN/CFRZR/CICEP/
    // CSNOW precip-type flags, HGT @ "cloud ceiling"). isREFS below
    // exists only for the handful of rules where REFS genuinely differs
    // from RRFS, not as a parallel table - everything else runs off the
    // exact same RRFS-authored condition on purpose.
    boolean isREFS = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REFS");

    if (indexLines != null) {
      for (int i = 0; i < indexLines.length; i++) {
        String[] fields = indexLines[i].split(":");
        if (fields.length < 5) continue;

        long thisOffset;
        try {
          thisOffset = Long.parseLong(fields[1]);
        } catch (Exception e) {
          continue;
        }

        String var = fields[3];
        String level = fields[4];
        // Only consulted below to tell apart an instantaneous vs a
        // time-averaged record sharing the same VAR+LEVEL (RRFS
        // publishes both for several flux/radiation fields).
        String fcst = (fields.length > 5) ? fields[5] : "";

        boolean foundParam = false;

        if ((layerID == LAYER_drybulb) && var.equals("TMP") && level.equals("2 m above ground")) foundParam = true;
        if ((layerID == LAYER_dewpoint) && var.equals("DPT") && level.equals("2 m above ground")) foundParam = true;
        if ((layerID == LAYER_spchum) && var.equals("SPFH") && level.equals("2 m above ground")) foundParam = true;
        if ((layerID == LAYER_relhum) && var.equals("RH") && level.equals("2 m above ground")) foundParam = true;
        if ((layerID == LAYER_windU) && var.equals("UGRD") && level.equals("10 m above ground")) foundParam = true;
        if ((layerID == LAYER_windV) && var.equals("VGRD") && level.equals("10 m above ground")) foundParam = true;
        if ((layerID == LAYER_surfpressure) && var.equals("PRES") && level.equals("surface")) foundParam = true;
        // RRFS publishes MSLET ("Eta model reduction"), not PRMSL/MSLMA
        // - its own inventory has no PRMSL/MSLMA row at all.
        if ((layerID == LAYER_meanpressure) && var.equals("MSLET") && level.equals("mean sea level")) foundParam = true;
        if ((layerID == LAYER_visibility) && var.equals("VIS") && level.equals("surface")) foundParam = true;
        if ((layerID == LAYER_preciprate) && var.equals("PRATE") && level.equals("surface") && fcst.contains("fcst") && !fcst.contains("ave") && !fcst.contains("max")) foundParam = true;
        // Accumulated-since-run-start window (e.g. "0-4 hour acc" at
        // f004), matching this app's own accumuative-precipitation
        // convention used on every other domain. Deliberately excluded
        // for REFS (!isREFS): REFS's own APCP accumulation window is a
        // rolling 1-hour one (e.g. "21-22 hour acc" at f22), not
        // cumulative-since-run-start - so fcst.startsWith("0-") would
        // happen to match REFS too, but only coincidentally, at
        // whichever early forecast hour's window happens to still start
        // at "0-" (f01's "0-1 hour acc"), then silently stop matching
        // every hour after as the window rolls forward. That's a worse
        // failure mode than just reporting the layer unavailable for
        // REFS outright, so it's excluded here instead.
        if ((layerID == LAYER_precipitation) && var.equals("APCP") && level.equals("surface") && fcst.startsWith("0-") && !isREFS) foundParam = true;
        if ((layerID == LAYER_depthsnow) && var.equals("SNOD") && level.equals("surface")) foundParam = true;
        // watersnow/snowaccum have no such fcst-window check to begin
        // with (just var+level), so they match REFS's WEASD @
        // "surface" the same as RRFS's - but REFS's own accumulation
        // window for it is that same rolling 1-hour one, not
        // cumulative-since-run-start, unlike what "snowaccum" implies
        // on every other domain. Left matching (no fetch-failure risk
        // here, unlike precipitation above - REFS always has a fresh
        // WEASD@surface record every hour, so there's no mid-run drop
        // off), but flagged: the number behind this layer means
        // something different for REFS than it does everywhere else.
        if ((layerID == LAYER_watersnow) && var.equals("WEASD") && level.equals("surface")) foundParam = true;
        if ((layerID == LAYER_snowaccum) && var.equals("WEASD") && level.equals("surface")) foundParam = true;
        if ((layerID == LAYER_rain) && var.equals("CRAIN") && level.equals("surface")) foundParam = true;
        if ((layerID == LAYER_freezingrain) && var.equals("CFRZR") && level.equals("surface")) foundParam = true;
        if ((layerID == LAYER_icepellets) && var.equals("CICEP") && level.equals("surface")) foundParam = true;
        if ((layerID == LAYER_snow) && var.equals("CSNOW") && level.equals("surface")) foundParam = true;
        if ((layerID == LAYER_surfhelicity) && var.equals("HLCY") && level.equals("3000-0 m above ground")) foundParam = true;
        if ((layerID == LAYER_surflifted) && var.equals("4LFTX") && level.equals("180-0 mb above ground")) foundParam = true;
        if ((layerID == LAYER_convpotenergy) && var.equals("CAPE") && level.equals("surface")) foundParam = true;
        if ((layerID == LAYER_cloudhigh) && var.equals("HCDC") && level.equals("high cloud layer")) foundParam = true;
        if ((layerID == LAYER_cloudmiddle) && var.equals("MCDC") && level.equals("middle cloud layer")) foundParam = true;
        if ((layerID == LAYER_cloudlow) && var.equals("LCDC") && level.equals("low cloud layer")) foundParam = true;
        if ((layerID == LAYER_cloudcover) && var.equals("TCDC") && level.startsWith("entire atmosphere") && fcst.contains("fcst") && !fcst.contains("ave")) foundParam = true;
        if ((layerID == LAYER_cloudceiling) && var.equals("HGT") && level.equals("cloud ceiling")) foundParam = true;
        if ((layerID == LAYER_cloudtop) && var.equals("HGT") && level.equals("cloud top")) foundParam = true;
        if ((layerID == LAYER_ice) && var.equals("ICEC") && level.equals("surface")) foundParam = true;
        if ((layerID == LAYER_land) && var.equals("LAND") && level.equals("surface")) foundParam = true;
        // RRFS's land-surface-model soil layers don't match the
        // "0-0.1 m below ground" string GFS/HRRR use (RRFS's own depths
        // are 0/0.01/0.04/0.1/0.3/0.6/1/1.6/3 m below ground, a
        // different land model's scheme) - "0.1-0.1 m below ground" is
        // this app's judgment-call closest equivalent to the ~10cm
        // shallow layer used elsewhere. REFS's own "mean" inventory uses
        // yet a third string for the same idea - "0-0 m below ground" -
        // since it's the ensemble system's own single soil layer, not
        // RRFS's multi-level land-surface-model output passed through.
        if ((layerID == LAYER_soiltemperature) && var.equals("TSOIL") && level.equals(isREFS ? "0-0 m below ground" : "0.1-0.1 m below ground")) foundParam = true;
        if ((layerID == LAYER_soilmoisture) && var.equals("SOILW") && level.equals(isREFS ? "0-0 m below ground" : "0.1-0.1 m below ground")) foundParam = true;
        if ((layerID == LAYER_solardownshort) && var.equals("DSWRF") && level.equals("surface") && fcst.contains("ave")) foundParam = true;
        if ((layerID == LAYER_solardownlong) && var.equals("DLWRF") && level.equals("surface") && fcst.contains("ave")) foundParam = true;
        if ((layerID == LAYER_solarupshort) && var.equals("USWRF") && level.equals("top of atmosphere") && fcst.contains("ave")) foundParam = true;
        if ((layerID == LAYER_solaruplong) && var.equals("ULWRF") && level.equals("top of atmosphere") && fcst.contains("ave")) foundParam = true;
        if ((layerID == LAYER_surfsensibleheat) && var.equals("SHTFL") && level.equals("surface") && fcst.contains("ave")) foundParam = true;
        if ((layerID == LAYER_surflatentheat) && var.equals("LHTFL") && level.equals("surface") && fcst.contains("ave")) foundParam = true;

        if (foundParam) {
          _offset = thisOffset;
          _length = 20000000L; // sentinel for the last message - see this method's own call site comment
          if (i + 1 < indexLines.length) {
            String[] nextFields = indexLines[i + 1].split(":");
            if (nextFields.length > 1) {
              try {
                _length = Long.parseLong(nextFields[1]) - thisOffset;
              } catch (Exception e) {
                // keep the sentinel length
              }
            }
          }
          break;
        }
      }
    }

    return new long[] { _offset, _length };
  }

  // auto=PREFLIGHT: prints one NDJSON (newline-delimited JSON) document
  // to stdout - a header line, then one line per optional layer x
  // level this domain's grid file requested, each line independently
  // valid JSON so it can be read either by eye or piped through `jq`
  // one line at a time. Required (non-optional) layers are never probed
  // or printed here, matching dropOptionalLayersUnavailableForThisDomain()
  // - this report is about layers that might be missing, not ones the
  // run would abort over anyway.
  //
  // Unlike that function, this one does NOT stop at the first level
  // that succeeds for a given layer: it probes and reports every level
  // separately. It never mutates DATA_allLayers/DATA_optionalLayers/etc
  // - read-only, run instead of a real fetch, not alongside one.
  //
  // Header line:
  //   {"domain":"RRFS","run":"2026120706","beginHour":0,"endHour":84,
  //    "probedHours":[0,3,6],"generatedUtc":"2026-12-08T08:14:33Z"}
  // Per layer/level line (CGI domain, e.g. GDPS/GFS/HRRR):
  //   {"name":"drybulb","level":"SURFACE","available":true,
  //    "url":"https://..."}
  // Per layer/level line (RRFS, index+byte-range):
  //   {"name":"drybulb","level":"SURFACE","available":true,
  //    "url":"https://...conus.grib2","byteStart":1048576,
  //    "byteLength":1048575}
  // Unavailable layer/level line (either kind):
  //   {"name":"convpotenergy","level":"SURFACE","available":false}
  //
  // Each line below is printed via JSONObject.format(-1), not the bare
  // .toString() used elsewhere in this file - Processing's JSONObject
  // .toString() is pretty-printed (multi-line) by default, so the
  // compact single-line-per-record shape here comes from passing -1
  // specifically.
  //
  // Exit code is 0 for a report that completed, whatever it found - an
  // unavailable optional layer is routine, not a failure. Non-zero only
  // if the probe itself couldn't run (a network/index-fetch error),
  // since that's the one case the JSON above can't be trusted to
  // reflect real layer availability.
  void printPreflightReport () {
    int exitCode = 0;

    try {
      LinkedHashSet<Integer> probeHours = new LinkedHashSet<Integer>();
      probeHours.add(DATA_ModelBegin);
      probeHours.add(min(DATA_ModelBegin + DATA_ModelStep, DATA_ModelEnd));
      probeHours.add(min(DATA_ModelBegin + 2 * DATA_ModelStep, DATA_ModelEnd));

      // See dropOptionalLayersUnavailableForThisDomain()'s own comment -
      // REFS shares RRFS's idx+byte-range branch everywhere "isRRFS" is
      // read below.
      boolean isRRFS = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RRFS") ||
        DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REFS");
      boolean isCmcOrNoaa = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("CMC") ||
        DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("NOAA");

      JSONArray probeHoursJson = new JSONArray();
      for (int hour : probeHours) {
        probeHoursJson.append(hour);
      }

      JSONObject header = new JSONObject();
      header.setString("domain", DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01]);
      header.setString("run", nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + nf(DATA_ModelRun, 2));
      header.setInt("beginHour", DATA_ModelBegin);
      header.setInt("endHour", DATA_ModelEnd);
      header.setJSONArray("probedHours", probeHoursJson);
      header.setString("generatedUtc", java.time.Instant.now().toString());
      println(header.format(-1)); // compact one line, not the default pretty-printed toString()

      if (!isCmcOrNoaa) {
        // ECMWF/IFS (the one other domain family) fetches everything
        // through its own always-present .index file with no
        // optional/required distinction at all (see IFS.txt - it has
        // no "?"-prefixed layers), so there is nothing for this
        // report to probe here - same scope as
        // dropOptionalLayersUnavailableForThisDomain() above.
        JSONObject note = new JSONObject();
        note.setString("note", "domain is not a CMC/NOAA domain - auto=PREFLIGHT only probes optional layers on those");
        println(note.format(-1));
      }
      else {
        int savedModelTime = DATA_ModelTime;
        String savedFilename = DATA_Filename;

        for (int layerID = 0; layerID < DATA_allLayers.length; layerID++) {
          if (!DATA_optionalLayers[layerID]) {
            continue; // required layers are never probed, same as above
          }

          for (int levelID = 0; levelID < DATA_allLevels.length; levelID++) {
            // Each layer/level probe gets its own try/catch rather
            // than one try around the whole function (as this
            // originally shipped) - once this report started being
            // asked to probe every known layer against every domain,
            // including combinations that were never curated by hand
            // (a layer genuinely meaningless for a given domain, an
            // unmapped name, a malformed URL from an edge case
            // combination), one throw could no longer be allowed to
            // abort the rest of the domain's report. A failed probe
            // is printed as its own entry with an "error" field and
            // available=false, same as a routine miss, and the loop
            // moves on. exitCode is only ever set non-zero now by the
            // outer catch below, which is left in place purely for
            // whatever happens before this loop even starts (the
            // header line, the domain lookup) - a failure there means
            // the report never produced anything meaningful at all,
            // unlike a single bad layer/level combination.
            try {
              boolean available = false;
              String foundUrl = "";
              long foundOffset = -1;
              long foundLength = -1;

              for (int hour : probeHours) {
                DATA_ModelTime = hour;
                DATA_Filename = getGrib2Filename(hour, DATA_allLayers[layerID], DATA_allLevels[levelID]);

                if (isRRFS) {
                  String indexLink = getGrib2Link() + ".idx";
                  String[] indexLines = prev_indexLines;
                  if (!prev_indexLink.equals(indexLink)) {
                    prev_indexLink = indexLink;
                    // fetchTextLinesOverHttp(), not loadStrings() - see
                    // that method's own comment: loadStrings() throws
                    // on the bare, lifecycle-less App instance this
                    // report runs on.
                    indexLines = fetchTextLinesOverHttp(indexLink);
                    prev_indexLines = indexLines;
                  }

                  long[] match = rrfsMatchLayerInIndex(DATA_allLayers[layerID], indexLines);
                  if (match[0] >= 0) {
                    available = true;
                    foundUrl = getGrib2Link();
                    foundOffset = match[0];
                    foundLength = match[1];
                    break;
                  }
                }
                else if (probeUrlExists(getGrib2Link())) {
                  available = true;
                  foundUrl = getGrib2Link();
                  break;
                }
              }

              JSONObject entry = new JSONObject();
              entry.setString("name", DATA_layerNames[layerID]);
              entry.setString("level", DATA_levelNames[levelID]);
              entry.setBoolean("available", available);
              if (available) {
                entry.setString("url", foundUrl);
                if (isRRFS) {
                  entry.setLong("byteStart", foundOffset);
                  entry.setLong("byteLength", foundLength);
                }
              }
              println(entry.format(-1)); // one compact line per layer/level, as requested
            }
            catch (Exception e) {
              JSONObject entry = new JSONObject();
              entry.setString("name", DATA_layerNames[layerID]);
              entry.setString("level", DATA_levelNames[levelID]);
              entry.setBoolean("available", false);
              entry.setString("error", String.valueOf(e.getMessage()));
              println(entry.format(-1));
            }
          }
        }

        DATA_ModelTime = savedModelTime;
        DATA_Filename = savedFilename;
      }
    }
    catch (Exception e) {
      // Only reached by a failure before/around the per-layer loop
      // itself (e.g. Current_domainID never resolved) - a real,
      // report-wide failure, unlike a single bad layer/level
      // combination above, which is why this is the one case that
      // still sets a non-zero exit code.
      JSONObject error = new JSONObject();
      error.setString("error", String.valueOf(e.getMessage()));
      println(error.format(-1));
      exitCode = 1;
    }

    System.exit(exitCode);
  }

  String getGrib2Filename (int k, int l, int h) {
    String return_txt = "";

    String F_L = DATA_ParameterLevel[l][h];

    if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("CMC")) {
      if (l == LAYER_rain) {
        if ((DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GDPS")) ||
            (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RDPS")) ||
            (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS"))) {
          F_L = "WEARN_Sfc";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_freezingrain) {
        if ((DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GDPS")) ||
            (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RDPS")) ||
            (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS"))) {
          F_L = "WEAFR_Sfc";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_icepellets) {
        if ((DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GDPS")) ||
            (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RDPS")) ||
            (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS"))) {
          F_L = "WEAPE_Sfc";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_snow) {
        if ((DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GDPS")) ||
            (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RDPS")) ||
            (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS"))) {
          F_L = "WEASN_Sfc";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      // GDPS/RDPS don't need an override here - their generic
      // DATA_ParameterLevel default ("ARAIN3H_Sfc" etc.) is turned into
      // the real "Rain-Accum3h_" etc. name by the .replace() chain
      // further below, the same way ARAIN_Sfc already becomes
      // "Rain-Accum_" for LAYER_rain. HRDPS needs an explicit override
      // (not a .replace(), since its own filename branch below uses F_L
      // directly) because its real field only exists at a 1h window, not
      // 3h: confirmed via a live MSC Datamart listing, 2026-12-06.
      if (l == LAYER_rainaccum) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS")) {
          F_L = "WEARN-Accum1h_Sfc";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_freezingrainaccum) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS")) {
          F_L = "WEAFR-Accum1h_Sfc";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_icepelletsaccum) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS")) {
          F_L = "WEAPE-Accum1h_Sfc";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_snowaccum) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS")) {
          F_L = "WEASN-Accum1h_Sfc";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      // The 3 top-of-atmosphere radiation rows default to level "NTAtm"
      // (matches GDPS's and RDPS's real filenames, e.g.
      // "..._DownwardShortwaveRadiationFlux-Accum_NTAtm_..." for GDPS/RDPS,
      // and "..._UpwardLongwaveRadiationFlux_NTAtm_..." for RDPS). HRDPS
      // uses a different level string for the same level, "NTAT" (no
      // lowercase "tm"), e.g. "..._DSWRF_NTAT_...". HRDPS's filename
      // branch below uses F_L directly (no .replace() chain), so
      // without this override these 3 rows would build a filename MSC
      // Datamart never actually serves.
      if (l == LAYER_solarcomingshort) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS")) {
          F_L = "DSWRF_NTAT";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_solaruplong) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS")) {
          F_L = "ULWRF_NTAT";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_solarupshort) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS")) {
          F_L = "USWRF_NTAT";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_windU) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "UGRD_TGL_10m";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_windV) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "VGRD_TGL_10m";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_soilmoisture) {
        // GEPS and REPS turned out to need 2 DIFFERENT fixes, confirmed
        // live on MSC Datamart, 2026-12-06 - they were wrongly sharing
        // one override:
        // - GEPS's real field isn't named "VSOILM_" at all - it's
        //   "SWAT_", at level "DBLL_10cm" (matches GEPS's own TSOIL
        //   level below), e.g.
        //   "CMC_geps-raw_SWAT_DBLL_10cm_latlon0p5x0p5_..._allmbrs.grib2".
        // - REPS does use "VSOILM_", but at level "DBS-10cm" (hyphen,
        //   no leading "0-"), not "DBLL_10cm" - e.g.
        //   "..._MSC_REPS_VSOILM_DBS-10cm_RLatLon0.09x0.09_PT006H.grib2".
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "SWAT_DBLL_10cm";
          DATA_ParameterLevel[l][h] = F_L;
        }
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "VSOILM_DBS-10cm";
          DATA_ParameterLevel[l][h] = F_L;
        }
        // HRDPS doesn't translate this row (its filename branch uses F_L
        // directly) and its real field is named "SOILW_", not "VSOILM_",
        // at level "DBS-0-10cm" (hyphen, not "to").
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS")) {
          F_L = "SOILW_DBS-0-10cm";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_soiltemperature) {
        // GEPS's real TSOIL level is "DBLL_10cm" (matches the default
        // row already) - kept here anyway for symmetry/clarity with the
        // soilmoisture block above. REPS's real level is "DBS-10cm"
        // (hyphen, no leading "0-"), not "DBLL_10cm", e.g.
        // "..._MSC_REPS_TSOIL_DBS-10cm_RLatLon0.09x0.09_PT006H.grib2".
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "TSOIL_DBLL_10cm";
          DATA_ParameterLevel[l][h] = F_L;
        }
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "TSOIL_DBS-10cm";
          DATA_ParameterLevel[l][h] = F_L;
        }
        // HRDPS keeps the "TSOIL_" name but uses level "DBS-0-10cm"
        // (hyphen, not "to") rather than the GDPS/RDPS-style
        // "DBS-0to10cm".
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS")) {
          F_L = "TSOIL_DBS-0-10cm";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_drybulb) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "TMP_TGL_2m";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_dewpoint) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "DPT_TGL_2m";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_depression) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "DEPR_TGL_2m";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_relhum) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "RH_TGL_2m";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_spchum) {
        // GEPS's SPFH is at level "TGL_2" (no trailing "m"), unlike
        // TMP/RH's "TGL_2m" ("CMC_geps-raw_SPFH_TGL_2_latlon0p5x0p5_...").
        // DPT and DEPR (dewpoint/depression) don't appear anywhere in
        // GEPS's own listing at all, so those 2 overrides are left
        // as-is - empty either way.
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "SPFH_TGL_2";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_meanpressure) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "PRMSL_MSL_0";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_precipitation) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "APCP_SFC_0";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_precipitation) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "APCP_SFC";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_cloudcover) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "TCDC_SFC_0";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_cloudcover) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "TCDC_SFC";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      // REPS doesn't translate this row (uses F_L directly, like HRDPS)
      // and its real level string is all-caps "SFC", not the shared
      // default row's "Sfc" ("..._MSC_REPS_PRES_SFC_RLatLon0.09x0.09_...").
      // A case mismatch like this would silently 404 since the server
      // is case-sensitive. GEPS uses the same "_SFC_0" ensemble-style
      // suffix as PRMSL/APCP/TCDC/CAPE below
      // ("CMC_geps-raw_PRES_SFC_0_latlon0p5x0p5_...").
      if (l == LAYER_surfpressure) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "PRES_SFC";
          DATA_ParameterLevel[l][h] = F_L;
        }
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "PRES_SFC_0";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      // GEPS uses the same "_SFC_0" ensemble-style level suffix as
      // PRMSL/APCP/TCDC above for CAPE too, not the plain "Sfc" the
      // shared default row uses ("CMC_geps-raw_CAPE_SFC_0_latlon0p5x0p5_...").
      // HLCY wasn't found at all in GEPS's own listing, so it's left
      // as-is (comes back empty either way, same as GDPS/RDPS).
      if (l == LAYER_convpotenergy) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "CAPE_SFC_0";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      // Neither GEPS nor REPS translates these rows (both use F_L
      // directly, like HRDPS) - GEPS uses its usual "_SFC_0"
      // ensemble-style suffix, REPS uses plain all-caps "SFC"/"NTAT"
      // (REPS is case-sensitive; "NTAT", not the shared default row's
      // "NTAtm" - the same "NTAT not NTAtm" quirk HRDPS already needed
      // its own override for). solardownshort/solardownlong are present
      // on both GEPS and REPS; solaruplong is present on REPS only
      // (GEPS doesn't publish any "_NTAtm"-level radiation field at
      // all); depthsnow/surfsensibleheat/surflatentheat are present on
      // both.
      if (l == LAYER_depthsnow) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "SNOD_SFC_0";
          DATA_ParameterLevel[l][h] = F_L;
        }
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "SNOD_SFC";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_surfsensibleheat) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "SHTFL_SFC_0";
          DATA_ParameterLevel[l][h] = F_L;
        }
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "SHTFL_SFC";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_surflatentheat) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "LHTFL_SFC_0";
          DATA_ParameterLevel[l][h] = F_L;
        }
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "LHTFL_SFC";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_solardownshort) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "DSWRF_SFC_0";
          DATA_ParameterLevel[l][h] = F_L;
        }
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "DSWRF_SFC";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_solardownlong) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) {
          F_L = "DLWRF_SFC_0";
          DATA_ParameterLevel[l][h] = F_L;
        }
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "DLWRF_SFC";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (l == LAYER_solaruplong) {
        if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
          F_L = "ULWRF_NTAT";
          DATA_ParameterLevel[l][h] = F_L;
        }
      }

      if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("SHOP")) {
        Calendar timeNow = Calendar.getInstance();
        timeNow.set(Calendar.YEAR,  DATA_ModelYear);
        timeNow.set(Calendar.MONTH, DATA_ModelMonth - 1);
        timeNow.set(Calendar.DATE,  DATA_ModelDay);
        timeNow.set(Calendar.HOUR_OF_DAY, DATA_ModelRun);
        timeNow.add(Calendar.HOUR_OF_DAY, DATA_ModelTime);

        return_txt = nf(timeNow.get(Calendar.YEAR), 4) + nf(timeNow.get(Calendar.MONTH) + 1, 2) + nf(timeNow.get(Calendar.DATE), 2) + nf(timeNow.get(Calendar.HOUR_OF_DAY), 2) + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "_" + F_L + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + "_000" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
      }
      else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("CanSIPS")) {
        // CanSIPS publishes PrecipRate_Sfc, Pressure_MSL and
        // WaterTemp_Sfc - the default rows for preciprate/meanpressure/
        // watertemperature ("PRATE_Sfc"/"PRMSL_MSL"/"WTMP_Sfc") must be
        // translated below or they'd pass through unchanged and never
        // match a real file.
        return_txt = nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "_" +
          F_L
            // "WTMP_" must be replaced before "TMP_" below - "WTMP_"
            // itself contains "TMP_" as a substring, so doing "TMP_"
            // first would mangle it into "WAirTemp_" instead.
            .replace("WTMP_", "WaterTemp_")
            .replace("TMP_", "AirTemp_")
            .replace("PRATE_", "PrecipRate_")
            .replace("PRMSL_", "Pressure_")
        + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + "_P" + nf(DATA_ModelTime, 2) + "M" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
      }
      else if ((DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RDPA")) ||
              (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPA"))) {
        Calendar timeNow = Calendar.getInstance();
        timeNow.set(Calendar.YEAR,  DATA_ModelYear);
        timeNow.set(Calendar.MONTH, DATA_ModelMonth - 1);
        timeNow.set(Calendar.DATE,  DATA_ModelDay);
        timeNow.set(Calendar.HOUR_OF_DAY, DATA_ModelRun);
        timeNow.add(Calendar.HOUR_OF_DAY, DATA_ModelTime);

        // RDPA/HRDPA's raw F_L branch needs 2 fixes, both confirmed
        // live, 2026-12-06:
        // 1) This row's default ("APCP6H_Sfc") never matches anything
        //    real here - RDPA/HRDPA don't translate it like
        //    GDPS/RDPS do, they publish it literally as
        //    "APCP-Accum6h_Sfc" (hyphenated), so it needs the same
        //    override as the dedicated LAYER_rain/freezingrain/
        //    icepellets/snow overrides already use elsewhere.
        // 2) Every recent run (the only kind this app actually
        //    fetches) is published as "MSC_HRDPA-Prelim_..."/
        //    "MSC_RDPA-Prelim_..." - the plain "MSC_HRDPA_"/
        //    "MSC_RDPA_" name (no "-Prelim") only appears once MSC
        //    finalizes that hour, roughly 6 hours later - so the
        //    domain name needs the "-Prelim" suffix added here to
        //    match what is actually available for anything recent.
        String F_L_RDPA_HRDPA = F_L;
        if (F_L_RDPA_HRDPA.equals("APCP6H_Sfc")) { F_L_RDPA_HRDPA = "APCP-Accum6h_Sfc"; }
        return_txt = nf(timeNow.get(Calendar.YEAR), 4) + nf(timeNow.get(Calendar.MONTH) + 1, 2) + nf(timeNow.get(Calendar.DATE), 2) + "T" + nf(timeNow.get(Calendar.HOUR_OF_DAY), 2) + "Z_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "-Prelim_" + F_L_RDPA_HRDPA + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + "_PT0H" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
      }
      else if (
        (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) ||
        (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS"))
      ) {
        // The 4 accum layers below are confirmed (live MSC Datamart
        // listing, 2026-12-06) to live under HRDPS's separate "Weather
        // Elements on Grid" (WEonG) product, whose model-name segment is
        // "MSC_HRDPS-WEonG" rather than plain "MSC_HRDPS" - e.g.
        // 20261206T00Z_MSC_HRDPS-WEonG_WEARN-Accum1h_Sfc_RLatLon0.0225_PT003H.grib2
        // The pre-existing LAYER_rain/freezingrain/icepellets/snow
        // WEARN_Sfc/etc. wiring above likely has this same gap (it was
        // never WEonG-prefixed either) - left alone here since it's
        // outside what was asked this round, but worth the identical fix
        // if it's revisited.
        String domainNamePrefix = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05];
        if ((DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRDPS")) &&
            ((l == LAYER_rainaccum) || (l == LAYER_snowaccum) ||
             (l == LAYER_freezingrainaccum) || (l == LAYER_icepelletsaccum))) {
          domainNamePrefix += "-WEonG";
        }
        return_txt = nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + "T" + nf(DATA_ModelRun, 2) + "Z_" + domainNamePrefix + "_" + F_L + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + "_PT" + nf(k, 3) + "H" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
      }
      else if (
        (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GDPS")) ||
        (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RDPS"))
      ) {
        return_txt = nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + "T" + nf(DATA_ModelRun, 2) + "Z_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "_" + 
          F_L
            .replace("UGRD_", "WindU_")
            .replace("VGRD_", "WindV_")
            .replace("WIND_", "WindSpeed_")
            .replace("WDIR_", "WindDir_")
            .replace("TCDC_", "TotalCloudCover_")
            .replace("ALBDO_", "Albedo_")
            .replace("PRMSL_", "Pressure_")
            .replace("PRATE_", "PrecipRate_")
            .replace("APCP_", "Precip-Accum_")
            .replace("APCP6H_", "Precip-Accum6h_")
            .replace("ARAIN_", "Rain-Accum_")
            .replace("AFRAIN_", "FreezingRain-Accum_")
            .replace("AICEP_", "IcePellets-Accum_")
            .replace("ASNOW_", "Snow-Accum_")
            .replace("ARAIN3H_", "Rain-Accum3h_")
            .replace("AFRAIN3H_", "FreezingRain-Accum3h_")
            .replace("AICEP3H_", "IcePellets-Accum3h_")
            .replace("ASNOW3H_", "Snow-Accum3h_")
            .replace("DSWRF_", "DownwardShortwaveRadiationFlux-Accum_")
            .replace("NLWRS_", "NetLongwaveRadiationFlux-Accum_")
            .replace("NSWRS_", "NetShortwaveRadiationFlux-Accum_")
            .replace("DLWRF_", "DownwardLongwaveRadiationFlux-Accum_")
            .replace("DSWRF_", "DownwardShortwaveRadiationFlux-Accum_")
            .replace("ULWRF_", "UpwardLongwaveRadiationFlux_")
            .replace("USWRF_", "UpwardShortwaveRadiationFlux_")
            .replace("HGT_", "GeopotentialHeight_")
            .replace("RH_", "RelativeHumidity_")
            .replace("SPFH_", "SpecificHumidity_")
            .replace("DPT_", "DewPoint_")
            .replace("DEPR_", "DewPointDepression_")
            .replace("TMP_", "AirTemp_")
            .replace("TSOIL_", "SoilTemp_")
            .replace("VSOILM_", "SoilVolumetricWaterContent_")
            .replace("PRES_", "Pressure_")
            .replace("SHTFL_", "SensibleHeatNetFlux_")
            .replace("LHTFL_", "LatentHeatNetFlux_")
            .replace("SNOD_", "SnowDepth_")
          + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + "_PT" + nf(k, 3) + "H" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
      }
      else if (
        (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RDWPS")) ||
        (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GDWPS"))
      ) {
        return_txt = nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + "T" + nf(DATA_ModelRun, 2) + "Z_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "_" + F_L + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + "_PT" + nf(k, 3) + "H" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
      }
      else {
        return_txt = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "_" + F_L + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + "_" + nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + nf(DATA_ModelRun, 2) + "_P" + nf(k, 3) + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
      }
    }

    else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("NOAA")) {
      if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RRFS")) {
        // RRFS has no grib-filter CGI (see the domain-row comment), so
        // there's no var_X=on/lev_Y=on query string to build here -
        // just the one real filename for this forecast hour, the same
        // for every layer/level (layer selection happens via the
        // index+byte-range mechanism in the main fetch loop instead,
        // the same way IFS's ECMWF branch works). Returned early so
        // none of the var_X/lev_Y CGI-building logic below (which
        // doesn't apply to this domain at all) ever runs for it.
        return_txt = "rrfs.t" + nf(DATA_ModelRun, 2) + "z." +
          DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + ".f" + nf(k, 3) + "." +
          DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] +
          DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
        return return_txt;
      }

      if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REFS")) {
        // refs.tHHz.mean.fFF.DOMAIN.grib2 - PROPERTY04 carries the
        // product type ("mean", see the REFS domain rows' comment) in
        // the same slot RRFS uses for its own middle token. Forecast
        // hour is 2-digit here (REFS's real reach is 60h, f01 through
        // f60), unlike RRFS's 3-digit "f084".
        return_txt = "refs.t" + nf(DATA_ModelRun, 2) + "z." +
          DATA_allDomains[Current_domainID][DOMAIN_PROPERTY04] + ".f" + nf(k, 2) + "." +
          DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] +
          DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
        return return_txt;
      }

      if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEFS")) {
        //"gec00", "gep01", "gep02", ... "gep20"

        return_txt = "gep01" + ".t" + nf(DATA_ModelRun, 2) + "z." + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07] + ".f" + nf(k, 3);
      }
      else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GFS")) {
        return_txt = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + ".t" + nf(DATA_ModelRun, 2) + "z." + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07] + "." + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + ".f" + nf(k, 3);
      }
      else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GLWU")) {
        return_txt = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + ".t" + nf(DATA_ModelRun, 2) + "z." + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
      }
      else {
        return_txt = DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + ".t" + nf(DATA_ModelRun, 2) + "z." + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] + nf(k, 2) + "." + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
      }

      // LAYER_soilmoisture's row carries the CMC-side name "VSOILM_..."
      // (for GDPS/RDPS's .replace() chain) or the HRDPS-side "SOILW_..."
      // override, but GFS's own real var is "SOILW" too, not "VSOILM"
      // ("0-0.1 m below ground | SOILW | Volumetric Soil Moisture
      // Content"). HRRR doesn't publish any soil temperature/moisture
      // field at all in its main surface product, so no override is
      // added for it here - it stays empty either way. GEFS's pgrb2s
      // product carries the same TSOIL/SOILW pair at the same 0-0.1 m
      // below ground level as GFS, so it needs this same var override
      // too.
      if ((l == LAYER_soilmoisture) && (
        DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GFS") ||
        DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEFS")
      )) {
        return_txt += "&var_SOILW=on";
      }
      else {
        return_txt += "&var_" + split(F_L, "_")[0] +"=on";
      }

      if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GLWU")) {
        // The 3 swell fields (now SWELL/SWPER/SWDIR after the rename
        // above) aren't at "surface" on GLWU like the rest of its wave
        // fields - they're at "1 in sequence" (the first/dominant swell
        // partition), same as every other NCEP WAVEWATCH III wave
        // product (gfswave, gwes, akw).
        if ((l == LAYER_swellwavesheight) || (l == LAYER_swellwaveperiod) || (l == LAYER_swellwavedirtrue)) {
          return_txt += "&lev_1_in_sequence=on";
        }
        else {
          return_txt += "&lev_surface=on";
        }
      }
      else {
        if (l == LAYER_cloudcover) {
          return_txt += "&lev_entire_atmosphere=on";
        }
        else if (l == LAYER_cloudhigh) {
          return_txt += "&lev_high_cloud_layer=on";
        }
        else if (l == LAYER_cloudmiddle) {
          return_txt += "&lev_middle_cloud_layer=on";
        }
        else if (l == LAYER_cloudlow) {
          return_txt += "&lev_low_cloud_layer=on";
        }
        else if (l == LAYER_cloudceiling) {
          return_txt += "&lev_cloud_ceiling=on";
        }
        else if (l == LAYER_cloudtop) {
          return_txt += "&lev_cloud_top=on";
        }
        // GFS's TSOIL/SOILW are at "0-0.1 m below ground" for the
        // shallowest layer, not "surface".
        else if ((l == LAYER_soiltemperature) || (l == LAYER_soilmoisture)) {
          return_txt += "&lev_0-0.1_m_below_ground=on";
        }
        else if (l == LAYER_meanpressure) {
          return_txt += "&lev_mean_sea_level=on";
        }
        // HLCY (storm relative helicity) isn't published at "surface"
        // on NOAA domains ("row 134: 3000-0 m above ground, row 135:
        // 1000-0 m above ground" on HRRR); this wires in the standard
        // 0-3km layer, the one commonly used for storm-relative
        // helicity.
        else if (l == LAYER_surfhelicity) {
          return_txt += "&lev_3000-0_m_above_ground=on";
        }
        // ULWRF/USWRF (solaruplong/solarupshort): the CMC-style "_NTAtm"
        // default row these 2 layers carry means "top of atmosphere"
        // specifically, not surface - both are genuinely published at
        // "top of atmosphere" too (NCEP's own canonical level string for
        // this, per wgrib2's set_lev reference table), so without this
        // case the layer would silently fetch the wrong (surface) field
        // instead.
        else if ((l == LAYER_solaruplong) || (l == LAYER_solarupshort)) {
          return_txt += "&lev_top_of_atmosphere=on";
        }
        // 4LFTX (surflifted, the best 4-layer lifted index) is only
        // published at "180-0 mb above ground" on RAP/HRRR, never at
        // plain "surface". Scoped to RAP/HRRR specifically, not every
        // NOAA domain: GFS's own 4LFTX IS published at plain "surface",
        // so an unscoped version of this case would send GFS's
        // genuinely-published field to a level it doesn't have there,
        // turning a working fetch into a 404. Left to fall through to
        // the generic "surface" default below for every other NOAA
        // domain, GFS included.
        else if ((l == LAYER_surflifted) && (
          DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RAP") ||
          DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("HRRR")
        )) {
          return_txt += "&lev_180-0_mb_above_ground=on";
        }

        else {
          if (h == 0) {
            if ((l == LAYER_windU) ||
                (l == LAYER_windV) ||
                (l == LAYER_windspd) ||
                (l == LAYER_winddir)) {
              return_txt += "&lev_10_m_above_ground=on";
            }
            if ((l == LAYER_drybulb) ||
                (l == LAYER_dewpoint) ||
                (l == LAYER_depression) ||
                (l == LAYER_spchum) ||
                (l == LAYER_relhum)) {
              return_txt += "&lev_2_m_above_ground=on";
            }
            else {
              return_txt += "&lev_surface=on";
            }
          }
          else if ((h == 1) || (h == 2)) {
            return_txt += "&lev_80_m_above_ground=on";
          }
          else if (h == 3) {
            // Fixed 2026-12-06: was missing the trailing "n"
            // ("=o" instead of "=on"), which built an invalid
            // query parameter.
            return_txt += "&lev_100_m_above_ground=on";
          }
          else if (h == 4) {
            return_txt += "&lev_850_mb=on";
          }
          else if (h == 5) {
            return_txt += "&lev_700_mb=on";
          }
          else if (h == 6) {
            return_txt += "&lev_500_mb=on";
          }
          else if (h == 7) {
            return_txt += "&lev_250_mb=on";
          }
        }

        return_txt += "&leftlon=0&rightlon=360&toplat=90&bottomlat=-90";
      }
    }
    else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("ECMWF")) {
      return_txt =
        nf(DATA_ModelYear, 4) +
        nf(DATA_ModelMonth, 2) +
        nf(DATA_ModelDay, 2) + "000000-" + DATA_ModelTime + "h-" +
        DATA_allDomains[Current_domainID][DOMAIN_PROPERTY05] + "-" +
        DATA_allDomains[Current_domainID][DOMAIN_PROPERTY06] +
        DATA_allDomains[Current_domainID][DOMAIN_PROPERTY07];
    }

    return return_txt;
  }

  void setAdjustParameters (int layerID) {
    PAL_Multiplier = 1;
    PAL_Offset = 0;
    PAL_Scale = 1;
    Impact_TYPE = Impact_PASSIVE;

    if (DATA_allLayers[layerID] == LAYER_flowXonly) {
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_flowXmeanpressure) {
      PAL_Offset = 101325;
      PAL_Scale = 0.0005f;
    }

    else if (DATA_allLayers[layerID] == LAYER_meanpressure) {
      PAL_Offset = 101325;
      PAL_Scale = 0.0005f;
    }

    else if (DATA_allLayers[layerID] == LAYER_surfpressure) {
      PAL_Offset = 101325;
      PAL_Scale = 0.00005f;
    }

    else if (DATA_allLayers[layerID] == LAYER_surfshowalter) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.1f;
    }

    else if (DATA_allLayers[layerID] == LAYER_surflifted) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.1f;
    }

    else if (DATA_allLayers[layerID] == LAYER_convpotenergy) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.001f;
    }

    else if (DATA_allLayers[layerID] == LAYER_surfhelicity) {
      PAL_Scale = 0.01f;
    }

    else if (DATA_allLayers[layerID] == LAYER_surfsensibleheat) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_surflatentheat) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_solarcomingshort) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_solarabsrbdshort) {
      PAL_Scale = 0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_solarabsrbdlong) {
      PAL_Scale = 0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_solarupshort) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_solaruplong) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_solardownshort) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_solardownlong) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_glohorrad) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_difhorrad) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_dirnorrad) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_tracker) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_fixlat) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_south45) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_south00) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_north00) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_east00) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_west00) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.002f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_difhoreff) {
      PAL_Scale = 0.0001f;
    }

    else if (DATA_allLayers[layerID] == LAYER_dirnoreff) {
      PAL_Scale = 0.0001f;
    }

    else if (DATA_allLayers[layerID] == LAYER_flowXdirecteffect) {
      PAL_Scale = 0.0001f;
    }

    else if (DATA_allLayers[layerID] == LAYER_windpower) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.001f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_flowXprecipitation) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.4f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if ((DATA_allLayers[layerID] == LAYER_precipitation) ||
            (DATA_allLayers[layerID] == LAYER_rain) ||
            (DATA_allLayers[layerID] == LAYER_freezingrain) ||
            (DATA_allLayers[layerID] == LAYER_icepellets) ||
            (DATA_allLayers[layerID] == LAYER_snow)) {
      PAL_Scale = 0.4f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_preciprate) {
      PAL_Scale = 0.4f * 3600;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_pastprecip) {
      PAL_Scale = 0.4f * 1 / 6.0f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_cloudcover) {
      PAL_Multiplier = 0.5f;
      PAL_Scale = 0.01f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_cloudhigh) {
      PAL_Multiplier = 0.5f;
      PAL_Scale = 0.01f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_cloudmiddle) {
      PAL_Multiplier = 0.5f;
      PAL_Scale = 0.01f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_cloudlow) {
      PAL_Multiplier = 0.5f;
      PAL_Scale = 0.01f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_relhum) {
      PAL_Scale = 0.04f;
      PAL_Offset = 50;
    }

    else if (DATA_allLayers[layerID] == LAYER_albedo) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.04f;
      PAL_Offset = 50;
    }

    else if (DATA_allLayers[layerID] == LAYER_land) {
      PAL_Offset = 0.5f;
      PAL_Multiplier = -1;
      PAL_Scale = -2.5f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_ice) {
      PAL_Offset = 0.5f;
      PAL_Scale = 2.5f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_depthsnow) {
      PAL_Offset = 0;
      PAL_Scale = 0.125f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_watersnow) {
      PAL_Offset = 0;
      PAL_Scale = 0.001f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_height) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.00075f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_cloudtop) {
      PAL_Scale = 0.001f;
    }

    else if (DATA_allLayers[layerID] == LAYER_cloudceiling) {
      PAL_Scale = 0.001f;
    }
    else if (DATA_allLayers[layerID] == LAYER_combwavesheight) {
      PAL_Scale = 0.4f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_swellwavesheight) {
      PAL_Scale = 0.4f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_windwavesheight) {
      PAL_Scale = 0.4f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_windwaveperiod) {
      PAL_Scale = 0.1f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_swellwaveperiod) {
      PAL_Scale = 0.1f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_peakwaveperiod) {
      PAL_Scale = 0.1f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_spchum) {
      PAL_Scale = 200;
      PAL_Offset = 0.01f;
    }

    else if (DATA_allLayers[layerID] == LAYER_soilmoisture) {
      PAL_Scale = 2;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_soiltemperature) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.05f;
    }

    else if (DATA_allLayers[layerID] == LAYER_watertemperature) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.05f;
    }

    else if (DATA_allLayers[layerID] == LAYER_drybulb) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.05f;
    }

    else if (DATA_allLayers[layerID] == LAYER_dewpoint) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.05f;
    }

    else if (DATA_allLayers[layerID] == LAYER_depression) {
      PAL_Multiplier = -1;
      PAL_Scale = -0.05f;
    }

    else if (DATA_allLayers[layerID] == LAYER_swellwavedirtrue) {
      PAL_Offset = 180;
      PAL_Multiplier = -1;
      PAL_Scale = -0.01f;
    }

    else if (DATA_allLayers[layerID] == LAYER_windwavedirtrue) {
      PAL_Offset = 180;
      PAL_Multiplier = -1;
      PAL_Scale = -0.01f;
    }

    else if (DATA_allLayers[layerID] == LAYER_winddir) {
      PAL_Offset = 180;
      PAL_Multiplier = -1;
      PAL_Scale = -1 / 90.0f;
    }

    else if (DATA_allLayers[layerID] == LAYER_windspd) {
      PAL_Scale = 0.1f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_windU) {
      PAL_Scale = 0.1f;
    }

    else if (DATA_allLayers[layerID] == LAYER_windV) {
      PAL_Scale = 0.1f;
    }

    else if (DATA_allLayers[layerID] == LAYER_verticalvelocity) {
    }

    else if (DATA_allLayers[layerID] == LAYER_absolutevorticity) {
      PAL_Scale = 3600.0f;
    }

    else if (DATA_allLayers[layerID] == LAYER_Water_level_above_mean_sea_level) {
      PAL_Offset = 5;
      PAL_Multiplier = -1;
      PAL_Scale = -1;
    }

    else if (DATA_allLayers[layerID] == LAYER_X_component_of_the_water_velocity) {
      PAL_Scale = 2;
    }

    else if (DATA_allLayers[layerID] == LAYER_Y_component_of_the_water_velocity) {
      PAL_Scale = 2;
    }

    else if (DATA_allLayers[layerID] == LAYER_Modulus_of_the_water_velocity) {
      PAL_Scale = 2;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_Direction_of_the_water_velocity) {
      PAL_Offset = 180;
      PAL_Scale = 1 / 90.0f;
    }

    else if (DATA_allLayers[layerID] == LAYER_Froude_number) {
      PAL_Scale = 10;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_Shear_of_the_water_velocity) {
      PAL_Scale = 50;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_Specific_discharge) {
      PAL_Scale = 0.25f;
      Impact_TYPE = Impact_ACTIVE;
    }

    else if (DATA_allLayers[layerID] == LAYER_Water_Transport_Diffusion_Index) {
      PAL_Scale = 100.0f;
      Impact_TYPE = Impact_ACTIVE;
    }

    if(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY00].startsWith("Lake-")) {
      if(!(
        (DATA_allLayers[layerID] == LAYER_windU) ||
        (DATA_allLayers[layerID] == LAYER_windV) ||
        (DATA_allLayers[layerID] == LAYER_flowXonly)
      )) {
        PAL_Scale *= 2;
      }
    }
  }

  float AdjustValue (float _val) {
    float _u = PAL_Scale * (_val - PAL_Offset);

    _u = 0.5f + 0.5f * _u;

    if (PAL_DIR == -1) _u = 1 - _u;
    if (PAL_DIR == -2) _u = 0.5f - 0.5f * _u;
    if (PAL_DIR == 2) _u =  0.5f * _u;

    return _u;

  }

  void create_gridPalettes (int layerID) {
    int pal_length = SOLARCHVISION_W_Pixel / 3;

    int RES1 = pal_length;
    int RES2 = PApplet.parseInt(0.05f * pal_length);

    PGraphics tmpGraphics = createGraphics(RES1, RES2);

    tmpGraphics.beginDraw();

    tmpGraphics.background(0);

    setAdjustParameters(layerID);

    for (int q = 0; q < 11; q += 1) {
      float _val = (q - 5) * 0.4f;

      if (Impact_TYPE == Impact_ACTIVE) _val = q * 0.2f;

      _val *= PAL_Multiplier;

      _val /= PAL_Scale;
      _val += PAL_Offset;

      float _u = AdjustValue(_val);

      float[] COL = SOLARCHVISION_GET_COLOR_STYLE(_u);

      tmpGraphics.strokeWeight(0);
      tmpGraphics.stroke(COL[1], COL[2], COL[3], COL[0]);
      tmpGraphics.fill(COL[1], COL[2], COL[3], COL[0]);

      float x1 = q * (pal_length / 11.0f);
      float x2 = x1 + pal_length / 11.0f;
      float y1 = 0;
      float y2 = RES2;

      tmpGraphics.beginShape();
      tmpGraphics.vertex(x1, y1);
      tmpGraphics.vertex(x1, y2);
      tmpGraphics.vertex(x2, y2);
      tmpGraphics.vertex(x2, y1);
      tmpGraphics.endShape(CLOSE);

      if (COL[1] + COL[2] + COL[3] > 1.75f * 255) {
        tmpGraphics.stroke(127);
        tmpGraphics.fill(127);
        tmpGraphics.strokeWeight(0);
      } else {
        tmpGraphics.stroke(255);
        tmpGraphics.fill(255);
        tmpGraphics.strokeWeight(2);
      }

      String txtNumber = "";

      if (abs(_val) < 1) txtNumber = nf((roundTo(_val, 0.001f)), 1, 3);
      else if (abs(_val) < 100) txtNumber = nf((roundTo(_val, 0.1f)), 1, 1);
      else txtNumber = nf(PApplet.parseInt(roundTo(_val, 1)), 0);

      float txtSize = 0.5f * (y2 - y1);
      if (abs(_val) > 1000) txtSize *= 0.75f;

      tmpGraphics.textSize(txtSize);
      tmpGraphics.textAlign(CENTER, CENTER);

      tmpGraphics.text(txtNumber, 0.5f * (x1 + x2), 0.5f * (y1 + y2) - 0.1f * txtSize, 0);

    }

    tmpGraphics.endDraw();

    gridPalettes[layerID] = tmpGraphics;

  }

  float[][] gridPositions; // used for SHOP models

  float[][][][][] allDataValues;
  boolean Allocated_allDataValues = false;

  PImage[] gridPalettes = new PImage[DATA_numLayers];

  PImage gridStatistics;

  int Impact_ACTIVE = 1;
  int Impact_PASSIVE = 2;

  int Impact_TYPE = Impact_PASSIVE;

  int PAL_DIR = 1;

  float PAL_Multiplier = 1;
  float PAL_Scale = 1;
  float PAL_Offset = 0;

  PImage create_gridImage_basic (int timeID, int layerID, int levelID, int memberID) {
    int RES1 = gridNx;
    int RES2 = gridNy;

    PImage img = createImage(RES1, RES2, ARGB);

    img.loadPixels();

    setAdjustParameters(layerID);

    boolean isLake = (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY00].startsWith("Lake-"));

    // Raw data array row iy=0 corresponds to gridLa1 (the grid's first
    // declared latitude). For a south-first grid (La1 the south pole,
    // e.g. CMC's GDPS/RDPS/HRDPS/GEPS/REPS: gridLa2 >= gridLa1) row 0 is
    // the south pole, so it needs flipping to put north at the top of
    // the PNG - the unconditional flip below. For a north-first grid
    // (La1 the north pole, e.g. GFS/GEFS/IFS: La1=90/La2=-90) row 0 is
    // already the north pole, so flipping it puts Antarctica at the top
    // instead. Same gridLa1/gridLa2 sign check used by screenYToGridIy
    // further down.
    boolean flipRows = (gridLa2 >= gridLa1);

    for (int i = 0; i < gridNx * gridNy; i++) {
      int x = i % RES1;
      int y = i / RES1;
      int imgRow = flipRows ? (RES2 - y - 1) : y;

      float _val = allDataValues[timeID][layerID][levelID][memberID][i];

      if (is_undefined_FLOAT(_val) == false) {
        float _u = AdjustValue(_val);

        float[] COL = SOLARCHVISION_GET_COLOR_STYLE(_u);

        if (!isLake && (COL[1] > 254) && (COL[2] > 254) && (COL[3] > 254)) COL[0] = 0;

        img.pixels[imgRow * RES1 + x] = color(COL[1], COL[2], COL[3], COL[0]);
      }
      else {
        img.pixels[imgRow * RES1 + x] = isLake ?
          color(255, 255, 255, 255) :
          color(0, 0, 0, 0);
      }
    }

    img.updatePixels();

    return img;
  }

  PImage create_gridImage_statistics (int[] timeIDs, int layerID, int[] levelIDs, int[] memberIDs, int num_overlay) {
    int RES1 = gridNx;
    int RES2 = gridNy;

    // note: there is no need to process when n==0 i.e. case of Base Scenarios

    PImage img = createImage(RES1, RES2, ARGB);

    img.loadPixels();

    setAdjustParameters(Current_layerID);

    boolean isLake = (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY00].startsWith("Lake-"));

    // See the matching comment in create_gridImage_basic just above -
    // same south-first-vs-north-first row-order fix, same gridLa1/
    // gridLa2 check.
    boolean flipRows = (gridLa2 >= gridLa1);

    for (int i = 0; i < gridNx * gridNy; i++) {
      int x = i % RES1;
      int y = i / RES1;
      int imgRow = flipRows ? (RES2 - y - 1) : y;

      float[] _values = new float[num_overlay];

      for (int nDrw = 0; nDrw < num_overlay; nDrw += 1) {
        Current_timeID = timeIDs[nDrw];
        Current_memberID = memberIDs[nDrw];
        Current_levelID = levelIDs[nDrw];

        _values[nDrw] = allDataValues[Current_timeID][Current_layerID][Current_levelID][Current_memberID][i];
      }

      float[] normals = SOLARCHVISION_NORMAL(_values);

      float _val = normals[DATA_allStatistics[Current_statisticID]];

      if (is_undefined_FLOAT(_val) == false) {
        float _u = AdjustValue(_val);

        float[] COL = SOLARCHVISION_GET_COLOR_STYLE(_u);

        if (!isLake && (COL[1] > 254) && (COL[2] > 254) && (COL[3] > 254)) COL[0] = 0;

        img.pixels[imgRow * RES1 + x] = color(COL[1], COL[2], COL[3], COL[0]);
      }
      else {
        img.pixels[imgRow * RES1 + x] = isLake ?
          color(255, 255, 255, 255) :
          color(0, 0, 0, 0);

      }
    }

    img.updatePixels();

    return img;
  }

  PImage create_gridImage_SHOP (int timeID, int layerID, int levelID, int memberID) {
    int RES1 = gridNx;
    int RES2 = gridNy;

    PGraphics graphic = createGraphics(RES1, RES2);

    graphic.beginDraw();

    setAdjustParameters(layerID);

    for (int i = 0; i < SHOP_num_points; i++) {
      float _val = allDataValues[timeID][layerID][levelID][memberID][i];

      if (is_undefined_FLOAT(_val) == false) {
        float _u = AdjustValue(_val);

        float[] COL = SOLARCHVISION_GET_COLOR_STYLE(_u);

        graphic.fill(COL[1], COL[2], COL[3], COL[0]);
        graphic.noStroke();

        float lon = gridPositions[i][0];
        float lat = gridPositions[i][1];

        float x = RES1 * (lon - SHOP_min_lon) / (SHOP_max_lon - SHOP_min_lon);
        float y = RES2 * (lat - SHOP_min_lat) / (SHOP_max_lat - SHOP_min_lat);

        graphic.ellipse(x, (RES2 - 1) - y, 3, 3);

      }
      else {
      }
    }

    graphic.endDraw();

    return graphic;
  }

  // COORDINATE TRANSFORM - see Grib2Projection, a separate, dependency-free
  // file that actually implements this now (all 4 projection types: plain
  // lat/lon, rotated lat/lon, polar stereographic, Lambert conformal).
  // currentGridConfig() bundles this instance's grid-definition fields
  // into the GridConfig both getLonLat and getIxIy need.
  private Grib2Projection.GridConfig currentGridConfig () {
    return new Grib2Projection.GridConfig(
      gridTypeOfProjection,
      gridLa1, gridLo1, gridLa2, gridLo2,
      gridNx, gridNy,
      gridSouthLon, gridSouthLat, gridRotation,
      gridLaD, gridLoV, gridDx, gridDy,
      gridScanX, gridScanY, gridPCF,
      gridFirstLatIn, gridSecondLatIn
    );
  }

  float[] getLonLat (float ix , float iy) {
    // Grib2Projection stays double internally (App-facing, extracted
    // purely for reuse/testability, not part of the decode path
    // GRIB2CLASS itself calls - see Grib2Projection's own 2026-12 header
    // note); its float overload (2026-12) does the widen/narrow for us,
    // since App's own callers (rendering, XML sampling) all still work
    // in float.
    return Grib2Projection.getLonLatF32(ix, iy, currentGridConfig());
  }

  // true when Section 3's "Resolution and component flags" byte for the
  // most recently decoded message says u/v wind components are resolved
  // relative to the grid's own x/y axes rather than already relative to
  // true east/north. Read per message (gridResolutionAndComponentFlags),
  // never assumed from the domain name - empirical checks against SpotWX
  // and NAEFS showed the domain name is not a reliable predictor of this.
  //
  // See Grib2WindDerive, a separate, dependency-free decoder-module file
  // that actually implements this now (2026-12) - same pattern as
  // asin_ang/atan2_ang below delegating to Grib2Geodesy. Kept as a
  // same-named/same-signature instance method so every existing call
  // site is unchanged.
  boolean windVectorsAreGridRelative () {
    return Grib2WindDerive.windVectorsAreGridRelative(binary(gridResolutionAndComponentFlags, 8));
  }

  // Rotates a wind vector from grid-relative (u along the grid's local
  // "increasing x" axis, v along its local "increasing y" axis) to
  // earth-relative (u along true east, v along true north), at grid
  // point (ix, iy). Only meaningful - and only ever called - when
  // windVectorsAreGridRelative() is true for the message these came from.
  //
  // See Grib2WindDerive, a separate, dependency-free decoder-module file
  // that actually implements this now (2026-12), including the full
  // rationale for measuring a bearing instead of an analytic
  // per-projection rotation formula, and for step=1.0 instead of a
  // smaller sub-cell nudge (float-precision cancellation at km-scale
  // grid spacings - see WindVectorRotationRealDataTest). Kept as a
  // same-named/same-signature instance method so every existing call
  // site is unchanged.
  float[] gridRelativeToEarthRelativeWind (float ix, float iy, float u_grid, float v_grid) {
    return Grib2WindDerive.gridRelativeToEarthRelativeWindF32(currentGridConfig(), ix, iy, u_grid, v_grid);
  }

  // The inverse of gridRelativeToEarthRelativeWind above - only needed
  // when windVectorsAreGridRelative() is FALSE (the decoded u/v are
  // already earth-relative) yet a caller still needs them expressed in
  // the grid's own pixel axes - see the flowX* wind-arrow drawing in
  // draw() below, which renders one screen pixel per native grid point
  // with no reprojection, so "screen up" is the grid's own +iy axis, not
  // true north, except by coincidence.
  //
  // See Grib2WindDerive's own doc comment on earthRelativeToGridRelative
  // Wind for the full rationale.
  float[] earthRelativeToGridRelativeWind (float ix, float iy, float u_earth, float v_earth) {
    return Grib2WindDerive.earthRelativeToGridRelativeWindF32(currentGridConfig(), ix, iy, u_earth, v_earth);
  }

  float[] getIxIy (float lon, float lat) {
    return Grib2Projection.getIxIyF32(lon, lat, currentGridConfig());
  }

  // Debug-viewport-only screen<->grid-row helpers (used only by the local
  // interactive GUI/visualizer, never by the XML point-sample export path,
  // which samples via getIxIy(lon, lat) directly). Screen y runs
  // top-to-bottom; geographic latitude must run north-to-south as y
  // increases, regardless of which grid happens to be loaded in the
  // viewer. getLonLat computes lat = iy*(gridLa2-gridLa1)/gridNy + gridLa1,
  // so lat increases with iy when gridLa2 > gridLa1 (south-first grids,
  // e.g. GDPS/GEPS/RDPS/HRDPS/REPS: La1 is the south pole) and decreases
  // with iy when gridLa2 < gridLa1 (north-first grids, e.g. GFS/GEFS: La1
  // is the north pole). The screen<->iy flip direction must match that
  // sign or a north-first grid renders upside down while a south-first one
  // happens to look correct - confirmed via a GEFS debug run (La1=90,
  // La2=-90) rendering with Antarctica at the top of the map. Never assume
  // either direction from the domain name; always read gridLa1/gridLa2 of
  // whichever grid is actually loaded.
  float screenYToGridIy (float y) {
    if (gridLa2 >= gridLa1) {
      return (gridNy - 1) - gridNy * y / (float) DATA_Viewport_Height;
    } else {
      return gridNy * y / (float) DATA_Viewport_Height;
    }
  }

  float gridIyToScreenY (float iy) {
    if (gridLa2 >= gridLa1) {
      return (gridNy - 1 - iy) * DATA_Viewport_Height / (float) gridNy;
    } else {
      return iy * DATA_Viewport_Height / (float) gridNy;
    }
  }

  // Scalar value to contour at native grid point (ix, iy), for whatever
  // layer/time/level/member draw()'s contour-drawing block is currently
  // on - used only by that block. An ordinary scalar layer reads its
  // own decoded/derived value directly. The flowX* layers have no such
  // value of their own - a flowX "layer" is a draw mode built from
  // separate WindU/WindV (and optionally precipitation/pressure/direct-
  // effect) layers looked up by name, not a decoded field in its own
  // right (see Grib2ContourTrace.java's own header comment) - so
  // layers+=flowXonly|thresholds... (and the other 3 flowX variants)
  // instead contours wind SPEED (sqrt(u^2+v^2)), the one scalar every
  // flowX variant already computes for its own arrows just above in
  // draw(). Magnitude is rotation-invariant, so this needs no
  // windVectorsAreGridRelative()/earthRelativeToGridRelativeWind
  // correction the way that arrow-angle code does: u^2+v^2 comes out
  // identical whichever axes u/v happen to be resolved against.
  //
  // Returns Float.NaN (not FLOAT_undefined's own sentinel) for a
  // missing value, matching Grib2ContourTrace.traceCell's own
  // Double.isNaN guard - FLOAT_undefined is a huge positive sentinel,
  // not NaN, and would otherwise read as "always above any real
  // threshold" instead of being skipped.
  float contourValueAt (boolean isFlowXLayer, int windULayerID, int windVLayerID, int ix, int iy) {
    if (isFlowXLayer) {
      float u = allDataValues[Current_timeID][windULayerID][Current_levelID][Current_memberID][iy * gridNx + ix];
      float v = allDataValues[Current_timeID][windVLayerID][Current_levelID][Current_memberID][iy * gridNx + ix];
      if (is_undefined_FLOAT(u) || is_undefined_FLOAT(v)) return Float.NaN;
      return pow(u * u + v * v, 0.5f);
    }

    float value = allDataValues[Current_timeID][Current_layerID][Current_levelID][Current_memberID][iy * gridNx + ix];
    return is_undefined_FLOAT(value) ? Float.NaN : value;
  }

  // Native-grid-point (ix, iy) -> final on-screen pixel, accounting for
  // the viewport's current zoom/pan. Same forward transform the
  // graticule-drawing code in draw() already uses (x = ix*W/gridNx,
  // y = gridIyToScreenY(iy), then the shared zoom/pan affine step),
  // reused here rather than re-derived so contour lines can never drift
  // out of sync with where everything else on screen actually lands.
  double[] contourScreenPos (int ix, int iy) {
    float x = ix * DATA_Viewport_Width / (float) gridNx;
    float y = gridIyToScreenY(iy);

    x = (x - DATA_Viewport_Width / 2) * DATA_Viewport_Zoom + DATA_Viewport_Width / 2 + DATA_Viewport_CenX;
    y = (y - DATA_Viewport_Height / 2) * DATA_Viewport_Zoom + DATA_Viewport_Height / 2 + DATA_Viewport_CenY;

    return new double[] { x, y };
  }

  // Draws isolines for Current_layerID at every threshold requested via
  // "layers+=NAME|threshold,threshold,..." (see
  // DATA_layerContourThresholds's own header comment), on top of
  // whatever this layer already rendered above: its own color-fill
  // raster for an ordinary layer, or the wind arrows just drawn for a
  // flowX* one. A no-op (the overwhelming majority of layers) when no
  // "|" suffix was given. Uses Grib2ContourTrace.traceCell, the pure
  // marching-squares port of grib2class.js's own traceContourCell - see
  // that class's own header comment for why the actual cell logic lives
  // in the decoder module rather than here; this method only does the
  // per-cell iteration and the actual drawing calls, same split as
  // every other decoder/app boundary in this file.
  //
  // Takes an explicit PGraphics rather than calling the bare, implicitly-
  // this.g-targeting line()/stroke()/strokeWeight() App inherits from
  // PApplet (which is what calling them unqualified from inside draw()
  // actually does - PApplet's own line()/stroke()/etc. are thin wrappers
  // over this.g's own same-named methods). draw() below passes this.g,
  // so production behavior is unchanged; a test can instead pass an
  // offscreen PGraphics (via createGraphics(w, h, JAVA2D), independent
  // of any visible window/display) and read back actual drawn pixel
  // colors afterward - the same kind of real-renderer pixel assertion
  // grib2class.js's own "image tests" (test/imageRender.test.js) do
  // against a headless node-canvas, which this project's test suite had
  // no equivalent of until now.
  void drawContourOverlay (PGraphics pg) {
    if ((DATA_layerContourThresholds[Current_layerID] == null) ||
        (DATA_layerContourThresholds[Current_layerID].length == 0)) {
      return;
    }

    boolean isFlowXLayer =
      (DATA_allLayers[Current_layerID] == LAYER_flowXonly) ||
      (DATA_allLayers[Current_layerID] == LAYER_flowXmeanpressure) ||
      (DATA_allLayers[Current_layerID] == LAYER_flowXprecipitation) ||
      (DATA_allLayers[Current_layerID] == LAYER_flowXdirecteffect);

    int ContourWindU_layerID = -1;
    int ContourWindV_layerID = -1;
    if (isFlowXLayer) {
      for (int id = 0; id < DATA_numLayers; id++) {
        if (DATA_allLayers[id] == LAYER_windU) ContourWindU_layerID = id;
        if (DATA_allLayers[id] == LAYER_windV) ContourWindV_layerID = id;
      }
    }

    // A flowX* layer with no WindU/WindV decoded alongside it has
    // nothing to contour (same precondition the arrow-drawing block
    // requires) - skip silently rather than tracing an all-NaN field.
    if (isFlowXLayer && ((ContourWindU_layerID == -1) || (ContourWindV_layerID == -1))) {
      return;
    }

    pg.stroke(CONTOUR_STROKE_RGB, CONTOUR_STROKE_OPACITY);
    pg.strokeWeight(1);

    for (int cIy = 0; cIy < gridNy - 1; cIy++) {
      for (int cIx = 0; cIx < gridNx - 1; cIx++) {
        double v00 = contourValueAt(isFlowXLayer, ContourWindU_layerID, ContourWindV_layerID, cIx,     cIy);
        double v10 = contourValueAt(isFlowXLayer, ContourWindU_layerID, ContourWindV_layerID, cIx + 1, cIy);
        double v11 = contourValueAt(isFlowXLayer, ContourWindU_layerID, ContourWindV_layerID, cIx + 1, cIy + 1);
        double v01 = contourValueAt(isFlowXLayer, ContourWindU_layerID, ContourWindV_layerID, cIx,     cIy + 1);

        double[] p00 = contourScreenPos(cIx,     cIy);
        double[] p10 = contourScreenPos(cIx + 1, cIy);
        double[] p11 = contourScreenPos(cIx + 1, cIy + 1);
        double[] p01 = contourScreenPos(cIx,     cIy + 1);

        for (float threshold : DATA_layerContourThresholds[Current_layerID]) {
          List<Grib2ContourTrace.Segment> segs =
            Grib2ContourTrace.traceCell(threshold, v00, v10, v11, v01, p00, p10, p11, p01);
          for (Grib2ContourTrace.Segment seg : segs) {
            pg.line((float) seg.a[0], (float) seg.a[1], (float) seg.b[0], (float) seg.b[1]);
          }
        }
      }
    }
  }

  // TRIG - see Grib2Geodesy, a separate, dependency-free file that
  // actually implements these now (double internally since 2026-12, with
  // a float overload added the same month - see its own header note).
  // Kept as same-named/same-signature instance methods here, calling the
  // float overload at each one, so every existing call site (there are
  // dozens, across solar-position, map-projection and wind-rotation
  // code) is unchanged - see AppDelegatesToCodecTest.
  float asin_ang (float a) {
    return Grib2Geodesy.asinAngF32(a);
  }

  float acos_ang (float a) {
    return Grib2Geodesy.acosAngF32(a);
  }

  float atan_ang (float a) {
    return Grib2Geodesy.atanAngF32(a);
  }

  float atan2_ang (float a, float b) {
    return Grib2Geodesy.atan2AngF32(a, b);
  }

  float sin_ang (float a) {
    return Grib2Geodesy.sinAngF32(a);
  }

  float cos_ang (float a) {
    return Grib2Geodesy.cosAngF32(a);
  }

  float tan_ang (float a) {
    return Grib2Geodesy.tanAngF32(a);
  }

  // MATH UTIL - see Grib2MathUtil, a separate, dependency-free file that
  // actually implements this now (double internally since 2026-12, with
  // a float overload added the same month).
  float roundTo (float a, float b) {
    return Grib2MathUtil.roundToF32(a, b);
  }

  String STRING_undefined = "N/A";
  float FLOAT_undefined = 2000000000; // it must be a positive big number that is not included in any data
  float FLOAT_max_defined = 0.95f * FLOAT_undefined;

  boolean is_undefined_FLOAT (float a) {
    boolean b = false;
    if (a > FLOAT_max_defined) {
      b = true;
    }
    return b;
  }

  // Central console logging - same ANSI constants and printError()
  // styling as solarchvision_bim's own uiConsoleBar.pde (the sibling
  // repo this is vendored into), kept to just the subset this tool
  // actually needs (no logLevel/GUI gating here, since this is a
  // plain command-line fetch tool, not the BIM app's windowed UI).
  // Added 2026-12-06 for the optional-layer retry/giveup messages
  // below (search printSkipped/printGiveup/printError in
  // DOWNLOAD_DATA_GRID). Always emits the ANSI codes, same as
  // solarchvision_bim's own printError()/printFeedback() do (they
  // gate on logLevel/GUI mode, not on terminal type) - deliberately
  // not gated on System.console() here either, since that returns
  // null under "./gradlew run" even in a normal interactive
  // terminal, which would have silently disabled color in the most
  // common way this tool gets invoked. If output is ever piped to a
  // log file, the raw escape codes will show up as literal text
  // there - same trade-off the sibling app already accepts.
  final String ANSI_RESET    = "\u001B[0m";
  final String ANSI_RED      = "\u001B[31m";
  final String ANSI_YELLOW   = "\u001B[33m";
  final String ANSI_RED_BG   = "\u001B[41m";

  final String ERROR_HEAD = "<Error>: ";
  final String SKIP_HEAD  = "Skipped: ";
  final String GIVEUP_HEAD = "Giveup: ";

  // Fatal/required-layer failures - red text on a red background,
  // same combination solarchvision_bim's own printError() uses, so a
  // crash reads the same way in either app's console output.
  void printError (String txt) {
    println("\n" + ERROR_HEAD + ANSI_YELLOW + ANSI_RED_BG + txt + ANSI_RESET);
  }

  // A single optional-layer forecast hour miss, or a quiet
  // already-given-up skip - plain yellow, nothing alarming.
  void printSkipped (String txt) {
    println(ANSI_YELLOW + SKIP_HEAD + txt + ANSI_RESET);
  }

  // The one-time event of a (layer, level) crossing the giveup
  // threshold - same yellow family as printSkipped but on a red
  // background, to stand out from the routine single-hour misses
  // around it without being as alarming as a full printError().
  void printGiveup (String txt) {
    println(ANSI_YELLOW + ANSI_RED_BG + GIVEUP_HEAD + txt + ANSI_RESET);
  }

  float FLOAT_r_Earth_km = 6367.470f;

  float[] SOLARCHVISION_DRYWCBD (float _variable) {
    _variable *= 1.5f;

    float v;
    float[] COL = {
      255, 0, 0, 0
    };
    if (_variable <= -2.75f) {
      COL[1] = 63;
      COL[2] = 0;
      COL[3] = 0;
    } else if (_variable < -2) {
      v = (-(_variable + 2) * 255);
      COL[1] = 255 - v;
      COL[2] = 0;
      COL[3] = 0;
    } else if (_variable < -1) {
      v = (-(_variable + 1) * 255);
      COL[1] = 255;
      COL[2] = 255 - v;
      COL[3] = 0;
    } else if (_variable < 0) {
      v = (-_variable * 255);
      COL[1] = 255;
      COL[2] = 255;
      COL[3] = 255 - v;
    } else if (_variable < 1) {
      v = (_variable * 255);
      COL[1] = 255 - v;
      COL[2] = 255;
      COL[3] = 255;
    } else if (_variable < 2) {
      v = ((_variable - 1) * 255);
      COL[1] = 0;
      COL[2] = 255 - v;
      COL[3] = 255;
    } else if (_variable < 2.75f) {
      v = ((_variable - 2) * 255);
      COL[1] = 0;
      COL[2] = 0;
      COL[3] = 255 - v;
    } else {
      COL[1] = 0;
      COL[2] = 0;
      COL[3] = 63;
    }

    return COL;
  }

  // Was a dispatcher over 20 named palettes (SOLARCHVISION_BGR,
  // SOLARCHVISION_WBGRW, SOLARCHVISION_VDWBGR, etc.), selected by a
  // COLOR_STYLE_Active/PAL_TYPE argument - but PAL_TYPE was hardcoded to
  // 1 at every one of its 3 declarations/call sites project-wide (none
  // of setAdjustParameters' own per-layer branches ever touched it), so
  // only the COLOR_STYLE_Active == 1 branch (this one, built on
  // SOLARCHVISION_DRYWCBD) was ever reachable. Removed the dead
  // branches, the 9 palette functions only those branches called
  // (SOLARCHVISION_BGR/WBGRW/DBGR/DWBGR/DWYR/VDWBGR/DBCW/DRYW, plus
  // SOLARCHVISION_WYRD which wasn't even wired into the dispatcher),
  // STUDY_O_scale (only read from two of those dead branches), and the
  // now-pointless COLOR_STYLE_Active parameter itself, rather than leave
  // a single-branch if-statement whose "selector" could never select
  // anything else.
  float[] SOLARCHVISION_GET_COLOR_STYLE (float j) {
    float[] c = {
      255, 0, 0, 0
    };

    float[] COL = SOLARCHVISION_DRYWCBD(2.0f * (j - 0.5f));
    c[0] = 255;
    c[1] = COL[1];
    c[2] = COL[2];
    c[3] = COL[3];

    return c;
  }

  float EquationOfTime (float DateAngle) {
    float b = DateAngle;

    return 0.01f  * (9.87f * sin_ang(2 * b) - 7.53f * cos_ang(b) - 1.5f * sin_ang(b));
  }

  float FLOAT_e = 2.7182818284f;

  float[] SOLARCHVISION_SunPositionRadiation (float DateAngle, float HourAngleOrigin, float LocationLatitude, float SurfacePressure, float CloudCover) {
  // note the input variables are differnet from the other tools!

    float HourAngle = HourAngleOrigin + EquationOfTime(DateAngle);

    float Declination = 23.45f * sin_ang(DateAngle - 180.0f);

    float a = sin_ang(Declination);
    float b = cos_ang(Declination) * -cos_ang(15.0f * HourAngleOrigin);
    float c = cos_ang(Declination) *  sin_ang(15.0f * HourAngleOrigin);

    float x = c;
    float y = -(a * cos_ang(LocationLatitude) + b * sin_ang(LocationLatitude));
    float z = -a * sin_ang(LocationLatitude) + b * cos_ang(LocationLatitude);

    float Io = 1367.0f; // W/m²
    Io = Io * (1.0f - (0.0334f * sin_ang(DateAngle)));

    float ALT_ = (asin_ang(z)) * PI / 180;
    float ALT_true = ALT_ + 0.061359f * (0.1594f + 1.1230f * ALT_ + 0.065656f * ALT_ * ALT_) / (1 + 28.9344f * ALT_ + 277.3971f * ALT_ * ALT_);

    //////////////////////////////////////////////
    float LocationElevation = 0; //<<<<<<<<<<<<<<<<<<<<<< should compute elevation from pressure!
    //////////////////////////////////////////////

    float PPo = pow(FLOAT_e, (-LocationElevation / 8435.2f));

    float Bb = ((sin_ang (ALT_true * 180 / PI)) + (0.50572f * pow((57.29578f * ALT_true + 6.07995f), -1.6364f)));
    float m = PPo / Bb;

    float StationTurbidity;

    //StationTurbidity = (2.0 - 0.2) * (0.01 * CloudCover) + 0.2;
    //StationTurbidity = (1.0 - 0.2) * (0.01 * CloudCover) + 0.2;
    //StationTurbidity = (2.0 - 0.4) * (0.01 * CloudCover) + 0.4;
    StationTurbidity = (2.0f - 0.3f) * (0.01f * CloudCover) + 0.3f;

    float AtmosphereRatio;
    if (z < 0.01f) AtmosphereRatio = 0.0f;
    else AtmosphereRatio = pow(FLOAT_e, (-m * StationTurbidity));

    float Idirect = Io * AtmosphereRatio; // Optical air mass: global Meteorological Database for Engineers, Planners and Education; Version 5.00 - Edition 2003

    float Idiffuse;
    if (z < 0.01f) Idiffuse = 0.0f;
    //else Idiffuse = ((0.5 + 0.5 * (0.01 * CloudCover)) * z * (Io - Idirect)) / (1.0 - 1.4 * z * log(Idirect / Io));
    else Idiffuse = (0.5f * z * (Io - Idirect)) / (1.0f - 1.4f * z * log(Idirect / Io));

    float[] return_array = {
      0, x, y, z, Idirect, Idiffuse
    };
    return return_array;
  }

  float SolarAtSurface (float SunR1, float SunR2, float SunR3, float SunR4, float SunR5, float Alpha, float Beta, float THE_ALBEDO) {
    float return_value = 0;

    float[] VECT = {0, 0, 0};

    if (abs(Alpha) > 89.99f) {
      VECT[0] = 0;
      VECT[1] = 0;
      VECT[2] = 1;
    } else if (Alpha < -89.99f) {
      VECT[0] = 0;
      VECT[1] = 0;
      VECT[2] = -1;
    } else {
      VECT[0] = sin_ang(Beta);
      VECT[1] = -cos_ang(Beta);
      VECT[2] = tan_ang(Alpha);
    }

    VECT = fn_normalize(VECT);

    float[] SunV = {SunR1, SunR2, SunR3};

    float SunMask = fn_dot(fn_normalize(SunV), fn_normalize(VECT));
    if (SunMask <= 0) SunMask = 0; // removes backing faces

    float SkyMask = (0.5f * (1.0f + (Alpha / 90.0f)));

    return_value = (SunR4 * SunMask) + (SunR5 * SkyMask);

    float[] REF_SunV = {SunR1, SunR2, -SunR3};

    float REF_SunMask = fn_dot(fn_normalize(REF_SunV), fn_normalize(VECT));
    if (REF_SunMask <= 0) REF_SunMask = 0; // removes backing faces

    float REF_SkyMask = 1 - (0.5f * (1.0f + (Alpha / 90.0f)));

    return_value += THE_ALBEDO * ((SunR4 * REF_SunMask) + (SunR5 * REF_SkyMask));

    return (return_value);
  }

  float[] fn_normalize (float[] a) {
    float[] b = a;
    float d = 0;
    for (int i = 0; i < a.length; i++) {
      d += pow(a[i], 2);
    }
    d = pow(d, 0.5f);

    for (int i = 0; i < a.length; i++) {
      if (d != 0) b[i] = a[i]/d;
      else {
        b[i] = 0;
        //b[1] = 1; // << to have a normal vector.
      }
    }
    return b;
  }

  float fn_dot (float[] a, float b[]) {
    float d = 0;
    for (int i = 0; i < min (a.length, b.length); i++) {
      d += a[i] * b[i];
    }
    return d;
  }

  int isInside (float x, float y, float x1, float y1, float x2, float y2) {
    return Grib2MathUtil.isInside(x, y, x1, y1, x2, y2);
  }

  // GEODESY - see Grib2Geodesy, a separate, dependency-free file that
  // actually implements this now (same delegation pattern as the trig
  // helpers above).
  float dist_lon_lat (double lon1, double lat1, double lon2, double lat2) {
    return (float) Grib2Geodesy.distLonLat(lon1, lat1, lon2, lat2);
  }

  int LOCATIONS_NUMBER = 0;

  String[][] LOCATIONS_INFO;

  void LOAD_LOCATIONS () {
    int n_Locations = 0;

    String[] FileALL = loadStrings(CITIES_Coordinates);

    String lineSTR;
    String[] input;

    int pre_LOCATIONS_NUMBER = LOCATIONS_NUMBER;
    LOCATIONS_NUMBER += FileALL.length - 1; // to skip the first description line

    LOCATIONS_INFO = new String[LOCATIONS_NUMBER][8];

    for (int f = pre_LOCATIONS_NUMBER; f < LOCATIONS_NUMBER; f += 1) {
      lineSTR = FileALL[f + 1 - pre_LOCATIONS_NUMBER]; // to skip the first description line

      String[] parts = split(lineSTR, '\t');

      if (23 < parts.length) {
        LOCATIONS_INFO[n_Locations][0] = parts[8];
        LOCATIONS_INFO[n_Locations][1] = parts[18];
        LOCATIONS_INFO[n_Locations][2] = parts[15]; //14, 15, 19
        LOCATIONS_INFO[n_Locations][3] = parts[21].replace(",", ".");
        LOCATIONS_INFO[n_Locations][4] = parts[22].replace(",", ".");
        LOCATIONS_INFO[n_Locations][5] = parts[0]; // ScaleRank

        n_Locations += 1;

      }
    }

    LOCATIONS_NUMBER = n_Locations;

  }

  float SHOP_min_lon = 360;
  float SHOP_min_lat = 90;
  float SHOP_max_lon = -360;
  float SHOP_max_lat = -90;

  float SHOP_num_points = 0;

  void LOAD_SHOP_POSITIONS () {
    String[] fileStrings = loadStrings(SHOP_Coordinates); // loading the data as String array

    gridPositions = new float[fileStrings.length][2];

    int n = 0;

    for (int i = 0; i < fileStrings.length; i++) {
      String[] parts = split(fileStrings[i], ',');

      float lon = PApplet.parseFloat(parts[2]);
      float lat = PApplet.parseFloat(parts[1]);

      gridPositions[n][0] = lon;
      gridPositions[n][1] = lat;

      n += 1;

      if (SHOP_min_lon > lon) SHOP_min_lon = lon;
      if (SHOP_max_lon < lon) SHOP_max_lon = lon;
      if (SHOP_min_lat > lat) SHOP_min_lat = lat;
      if (SHOP_max_lat < lat) SHOP_max_lat = lat;
    }

    SHOP_num_points = n;

    allDataValues = new float[DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers][n];

    allDataTitles = new String[DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];

    allDataMembers = new int[DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];
    for (int[][][] t : allDataMembers) for (int[][] l : t) for (int[] v : l) java.util.Arrays.fill(v, -1);

    gridTypeOfProjection = 0; //Latitude/longitude

    gridLo1 = SHOP_min_lon;
    gridLo2 = SHOP_max_lon;

    gridLa1 = SHOP_min_lat;
    gridLa2 = SHOP_max_lat;

    gridNx = 4 * SOLARCHVISION_W_Pixel;
    gridNy = 4 * SOLARCHVISION_H_Pixel;

  }

  // Prints the collected "layers+=?name" skip messages (built up by
  // DOWNLOAD_DATA_GRID, search DATA_skippedOptionalLayers) as one
  // block once the whole download finishes, so a run with several
  // optional misses doesn't scatter them across thousands of
  // in-progress console lines. Added 2026-12-06.
  void printSkippedOptionalLayersSummary () {
    if (DATA_skippedOptionalLayers.length == 0) {
      return;
    }
    println("=============================================================");
    println(DATA_skippedOptionalLayers.length + " optional layer fetch(es) were skipped during this run:");
    for (int i = 0; i < DATA_skippedOptionalLayers.length; i++) {
      // printSkipped() already prefixes its own SKIP_HEAD marker, so
      // each summary line reads the same as it did live, just grouped
      // together here instead of scattered through the console.
      printSkipped(DATA_skippedOptionalLayers[i]);
    }
    println("=============================================================");
  }

  String [] DOWNLOAD_DATA_GRID (int progressID) {
    String[] progressList = new String[0];

    int itemNumber = -1;

    // downloads required GRIB files and then load the values into memory.

    // Forward order (Begin -> End, oldest forecast hour first) -
    // changed from backward (End -> Begin) on 2026-12-06. Backward
    // order's original purpose was to fail fast on a required layer
    // if the model run was still mid-upload (the newest hour 404s
    // immediately instead of downloading everything first). But it
    // interacts badly with a changing publish cadence (e.g. 0.25deg
    // GFS: hourly to F120, 3-hourly to F240, 12-hourly to F384): an
    // optional layer's consecutive-failure giveup counter (see
    // DATA_consecutiveFailures/DATA_OptionalGiveup below) would hit
    // its threshold almost immediately in the sparse tail and
    // blacklist the layer before ever reaching the dense data close
    // to now. Forward order collects all the dense, valid data first
    // and only gives up once it reaches a genuinely sparse/missing
    // tail, so the giveup mechanism self-adapts to cadence changes
    // instead of being tripped by the coarsest part of the range.
    DATA_ModelTime = DATA_ModelBegin - DATA_ModelStep;

    for (int timeID = 0; timeID < DATA_numTimes; timeID += 1) {
      DATA_ModelTime += DATA_ModelStep;

      for (int levelID = 0; levelID < DATA_numLevels; levelID += 1) {
        for (int layerID = 0; layerID < DATA_numLayers; layerID += 1) {
          if ((DATA_allLayers[layerID] > NumberOfRawDataLayers) ||
              (DATA_allLayers[layerID] == LAYER_windspd) ||
              (DATA_allLayers[layerID] == LAYER_winddir)) {
            // windspd/winddir are always derived from windU/windV in
            // post-processing now (see DERIVE_DATA_GRID's windVectorsAreGridRelative/
            // gridRelativeToEarthRelativeWind rotation + WindSpeed_layerID/
            // WindDir_layerID writes) - never fetched as their own GRIB2
            // message. They sit below NumberOfRawDataLayers (declared
            // alongside windU/windV) so without this explicit check the
            // loop would otherwise try a real network fetch for them,
            // which: (a) is redundant, since post-processing overwrites
            // whatever it got anyway, and (b) has no graceful fallback if
            // the fetch/decode fails (would propagate as an uncaught
            // exception - see getGrib2Filename/loadBytes/GRIB2CLASS below).

          }
          else {
            DATA_Filename = getGrib2Filename(DATA_ModelTime, DATA_allLayers[layerID], DATA_allLevels[levelID]);

            if (progressID == -1) {
              String[] newItem = {DATA_Filename};
              progressList = (String[]) concat(progressList, newItem);
            }
            else {
              itemNumber++;
              if (itemNumber == progressID) {
                if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("SHOP")) {
                  String[] fileStrings = loadStrings(getGrib2Link());
                  for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
                    for (int i = 0; i < fileStrings.length; i++) {
                      allDataValues[timeID][layerID][levelID][memberID][i] = PApplet.parseFloat(fileStrings[i]);
                    }

                    allDataTitles[timeID][layerID][levelID][memberID] = DATA_Filename;
                  }
                  println("SHOP model loaded");
                }
                else {
                  if ((DATA_ModelTime == 0) && (isAccumulativeLayer(layerID) == true)) {
                    for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
                      for (int q = 0; q < gridNx * gridNy; q++) {
                        allDataValues[timeID][layerID][levelID][memberID][q] = 0;
                      }
                      allDataTitles[timeID][layerID][levelID][memberID] = FileStamp(timeID, layerID, levelID, memberID); // <<<< should add title here!
                    }
                  }
                  else {
                    String grib2Link = getGrib2Link();

                    // If this (layer, level) is optional and already
                    // hit DATA_OptionalGiveup consecutive misses on an
                    // earlier forecast hour this run, don't even attempt
                    // the network call - go straight to the "skip"
                    // handling below. Required layers are never given up
                    // on (DATA_optionalLayers[layerID] guards this), so
                    // they always try.
                    boolean alreadyGivenUp = DATA_optionalLayers[layerID] &&
                      (DATA_consecutiveFailures[layerID][levelID] >= DATA_OptionalGiveup);

                    byte fileBytes[] = new byte[0];

                    // Retry a single forecast hour's fetch up to
                    // DATA_OptionalAttempt times before counting it as
                    // a real miss, to rule out a one-off network blip
                    // rather than a genuinely missing field - applies
                    // to every fetch, required or optional, since it's
                    // a pure robustness improvement either way. For
                    // ECMWF, only the final ranged HTTP GET is re-done
                    // on a retry (the index lookup above this block is
                    // already cached via prev_indexLink/prev_indexLines,
                    // and the param/level match it feeds from is cheap
                    // CPU work, not a network call). Added 2026-12-06.
                    for (int attemptNum = 1; attemptNum <= max(1, DATA_OptionalAttempt); attemptNum += 1) {
                      if (alreadyGivenUp) {
                        break;
                      }

                    if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("RRFS") ||
                        DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REFS")) {
                      // RRFS (and REFS, its ensemble companion, added
                      // 2026-12-08 - same NCEP idx format, just a
                      // different URL shape built in getGrib2Link()/
                      // getGrib2Filename() above) has no grib-filter
                      // CGI (see the domain-row comments) - this
                      // mirrors IFS's own index+byte-range mechanism
                      // just below, but parses NOAA's plain
                      // ":"-delimited text .idx
                      // format instead of ECMWF's JSON one. Format
                      // (confirmed universal across every other NCEP
                      // grib2 product's own NCO inventory .shtml page,
                      // which is generated straight from this same
                      // index - could not be fetched and read byte-for-
                      // byte directly for RRFS itself, 2026-12-08, so
                      // this is high-confidence inference from every
                      // other NCEP product's behaviour, not a live
                      // RRFS-specific confirmation):
                      //   N:OFFSET:dYYYYMMDDHH:VAR:LEVEL:FCST:
                      // One message's byte range runs from its own
                      // OFFSET to the next message's OFFSET; the idx
                      // carries no file-size field, so the last message
                      // in the file falls back to a generous sentinel
                      // length - an HTTP range past the real end of
                      // file is still honored up to the real end by
                      // every server this app ranges against.
                      String indexLink = grib2Link + ".idx";

                      String[] indexLines = prev_indexLines;
                      if(!prev_indexLink.equals(indexLink)) {
                        prev_indexLink = indexLink;
                        println(indexLink);
                        indexLines = loadStrings(indexLink);
                        prev_indexLines = indexLines;
                      }

                      long[] match = rrfsMatchLayerInIndex(DATA_allLayers[layerID], indexLines);
                      long _offset = match[0];
                      long _length = match[1];

                      if (_offset >= 0 && _length > 0) {
                        long startByte = _offset;
                        long endByte = _offset + _length;

                        try {
                          println("Requesting bytes from " + startByte + " to " + endByte);

                          HttpClient client = HttpClient.newHttpClient();

                          HttpRequest request = HttpRequest.newBuilder()
                            .uri(URI.create(grib2Link))
                            .header("Range", "bytes=" + startByte + "-" + endByte)
                            .GET()
                            .build();

                          HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());

                          if (response.statusCode() == 206) {
                              fileBytes = response.body();
                              println("Successfully loaded " + fileBytes.length + " bytes.");
                          } else {
                              println("Server returned status: " + response.statusCode());
                          }
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                      }
                    }
                    else if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("ECMWF")) {
                      String indexLink = grib2Link.replace(".grib2", ".index");

                      String[] indexLines = prev_indexLines;
                      if(!prev_indexLink.equals(indexLink)) {
                        prev_indexLink = indexLink;
                        println(indexLink);
                        indexLines = loadStrings(indexLink);
                        prev_indexLines = indexLines;
                      }

                      String jsonString = "[" + join(indexLines, ", ") + "]";

                      JSONArray jsonArray = parseJSONArray(jsonString);

                      long _offset = -1;
                      long _length = -1;

                      if (jsonArray == null) {
                        println("Error: Could not parse the JSON string:", jsonString);
                      } else {
                        for (int i = 0; i < jsonArray.size(); i++) {
                          JSONObject item = jsonArray.getJSONObject(i);

                          String param = item.getString("param");
                          String levtype = item.getString("levtype");

                          // "levelist" (a quoted string, e.g. "850",
                          // "2") only appears on pl/sol records -
                          // confirmed absent on sfc records like "2t"
                          // in the live index checked 2026-12-06.
                          String levelist = item.hasKey("levelist") ? item.getString("levelist") : "";

                          boolean foundParam = false;
                          boolean foundLevel = false;

                          // Soil layers don't have height/pressure
                          // variants in this app, so they always
                          // target the shallowest soil layer
                          // (levelist "1", ECMWF's 0-7cm layer,
                          // matching the "0 to ~10cm" convention used
                          // for soil on every other domain) regardless
                          // of which height bucket (DATA_allLevels[
                          // levelID]) is actually being requested.
                          if ((DATA_allLayers[layerID] == LAYER_soiltemperature) ||
                              (DATA_allLayers[layerID] == LAYER_soilmoisture)) {
                            if (levtype.equals("sol") && levelist.equals("1")) foundLevel = true;
                          }
                          else if (DATA_allLevels[levelID] == LEVEL_surface) {
                            if (levtype.equals("sfc")) foundLevel = true;
                          }
                          // IFS's pressure-level ("pl") fields: only 14
                          // real levels exist (10/50/100/150/200/250/
                          // 300/400/500/600/700/850/925/1000 mb), not the
                          // literal numbers in these bucket names (there
                          // is no 650 or 450 mb level), so this mirrors
                          // the same 850/700/500/250 mb substitution
                          // already used for GFS/HRRR's own same-named
                          // buckets.
                          else if (DATA_allLevels[levelID] == LEVEL_ISBL_1000) {
                            if (levtype.equals("pl") && levelist.equals("1000")) foundLevel = true;
                          }
                          else if (DATA_allLevels[levelID] == LEVEL_ISBL_0850) {
                            if (levtype.equals("pl") && levelist.equals("850")) foundLevel = true;
                          }
                          else if (DATA_allLevels[levelID] == LEVEL_ISBL_0650) {
                            if (levtype.equals("pl") && levelist.equals("700")) foundLevel = true;
                          }
                          else if (DATA_allLevels[levelID] == LEVEL_ISBL_0450) {
                            if (levtype.equals("pl") && levelist.equals("500")) foundLevel = true;
                          }
                          else if (DATA_allLevels[levelID] == LEVEL_ISBL_0250) {
                            if (levtype.equals("pl") && levelist.equals("250")) foundLevel = true;
                          }
                          // LEVEL_40m/80m/120m have no real IFS
                          // equivalent (its only above-surface,
                          // below-pressure-level wind field is 100m,
                          // already a near-miss for all 3 buckets and
                          // not worth guessing which one it should
                          // stand in for) - left unmatched, same as
                          // every other field this sweep found
                          // genuinely absent elsewhere.

                          if ((DATA_allLayers[layerID] == LAYER_cloudcover) && (param.equals("tcc"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_precipitation) && (param.equals("tp"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_surfpressure) && (param.equals("sp"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_meanpressure) && (param.equals("msl"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_drybulb) && (param.equals("2t"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_dewpoint) && (param.equals("2d"))) foundParam = true;
                          // Was flagged 2026-12-06 as permanently dead
                          // (no "r" field existed at levtype "sfc" at
                          // all) - now reachable via the new pl levels
                          // added below, since "r" does exist there.
                          // Still comes back empty for a plain surface
                          // request, same as before.
                          if ((DATA_allLayers[layerID] == LAYER_relhum) && (param.equals("r"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_windU) && (param.equals("10u"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_windV) && (param.equals("10v"))) foundParam = true;
                          // Pressure-level fields, added 2026-12-06 -
                          // all confirmed present at levtype "pl" with
                          // all 14 levels in the live index.
                          if ((DATA_allLayers[layerID] == LAYER_drybulb) && (param.equals("t"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_windU) && (param.equals("u"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_windV) && (param.equals("v"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_spchum) && (param.equals("q"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_height) && (param.equals("gh"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_verticalvelocity) && (param.equals("w"))) foundParam = true;
                          // ECMWF's "vo" is relative vorticity, not
                          // absolute (= relative + Coriolis term) -
                          // the closest available field, same kind of
                          // substitution as mucape for CAPE below, but
                          // worth noting since the two aren't the same
                          // physical quantity.
                          if ((DATA_allLayers[layerID] == LAYER_absolutevorticity) && (param.equals("vo"))) foundParam = true;
                          // Soil fields, added 2026-12-06 - confirmed
                          // present at levtype "sol", levelist 1-4.
                          if ((DATA_allLayers[layerID] == LAYER_soiltemperature) && (param.equals("sot"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_soilmoisture) && (param.equals("vsw"))) foundParam = true;
                          // The rest of these are new, added 2026-12-06
                          // to complete IFS's links - all confirmed
                          // present at levtype "sfc" in the same live
                          // index file used above.
                          if ((DATA_allLayers[layerID] == LAYER_cloudhigh) && (param.equals("hcc"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_cloudmiddle) && (param.equals("mcc"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_cloudlow) && (param.equals("lcc"))) foundParam = true;
                          // Downward components map 1:1 (ssrd/strd are
                          // literally "surface solar/thermal radiation
                          // downwards"). The "absorbed" layers are
                          // mapped to ECMWF's *net* radiation fields
                          // (ssr/str = down minus up) as the closest
                          // available equivalent - ECMWF's open data
                          // doesn't expose the upward component on its
                          // own, so LAYER_solaruplong/solarupshort have
                          // no equivalent here and are left unmapped,
                          // same as on domains that don't publish them.
                          if ((DATA_allLayers[layerID] == LAYER_solardownshort) && (param.equals("ssrd"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_solardownlong) && (param.equals("strd"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_solarabsrbdshort) && (param.equals("ssr"))) foundParam = true;
                          if ((DATA_allLayers[layerID] == LAYER_solarabsrbdlong) && (param.equals("str"))) foundParam = true;
                          // ECMWF open data's only CAPE field is
                          // "mucape" (most-unstable CAPE, not a plain
                          // surface-based CAPE) - confirmed it's the
                          // only "cape"-family param in the live index,
                          // so it's the closest available fit for this
                          // layer.
                          if ((DATA_allLayers[layerID] == LAYER_convpotenergy) && (param.equals("mucape"))) foundParam = true;
                          // "sf" (snowfall water equivalent, accumulated
                          // since forecast start) is ECMWF's direct
                          // counterpart to the accumulated-snow layer.
                          if ((DATA_allLayers[layerID] == LAYER_snowaccum) && (param.equals("sf"))) foundParam = true;
                          // "sd" (snow depth) is documented by ECMWF as
                          // being in metres of water equivalent, not
                          // physical snow depth - so it matches this
                          // app's "water equivalent of snow" layer, not
                          // LAYER_depthsnow (which has no equivalent
                          // field here and is left unmapped).
                          if ((DATA_allLayers[layerID] == LAYER_watersnow) && (param.equals("sd"))) foundParam = true;

                          if (foundLevel && foundParam) {
                            _offset = item.getLong("_offset");
                            _length = item.getLong("_length");
                            break;
                          }
                        }
                      }

                      if(_offset >= 0 && _length > 0) {
                        long startByte = _offset;
                        long endByte = _offset + _length;

                        try {
                          println("Requesting bytes from " + startByte + " to " + endByte);

                          HttpClient client = HttpClient.newHttpClient();

                          HttpRequest request = HttpRequest.newBuilder()
                            .uri(URI.create(grib2Link))
                            .header("Range", "bytes=" + startByte + "-" + endByte)
                            .GET()
                            .build();

                          HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());

                          // Status 206 means "Partial Content"
                          if (response.statusCode() == 206) {
                              fileBytes = response.body();
                              println("Successfully loaded " + fileBytes.length + " bytes.");
                          } else {
                              println("Server returned status: " + response.statusCode());
                          }
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                      }
                    } else {
                      // A plain HTTP GET, not Processing's own
                      // loadBytes() - loadBytes() prints a verbose,
                      // uncolored "is missing or inaccessible" line
                      // straight to stderr on any 404/unreachable URL
                      // before returning null, which happens on every
                      // single miss an optional layer's retry/giveup
                      // mechanism produces (the common, expected case,
                      // not an error worth its own console line). The
                      // fetchFailed handling below already reports
                      // every miss with a clear, colored message sized
                      // to whether the layer is optional or required
                      // (printSkipped/printGiveup/printError) - a
                      // second, Processing-internal message for the
                      // same miss would only be noise. Left null (not
                      // normalized to byte[0] here) on any non-200
                      // status or network-level failure (DNS,
                      // connection refused, timeout, etc.) - the
                      // "fileBytes = new byte[0]" normalization right
                      // after this if/else block already covers that.
                      try {
                        HttpClient client = HttpClient.newHttpClient();

                        HttpRequest request = HttpRequest.newBuilder()
                          .uri(URI.create(grib2Link))
                          .GET()
                          .build();

                        HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());

                        if (response.statusCode() == 200) {
                          fileBytes = response.body();
                        }
                      }
                      catch (Exception e) {
                        // Swallowed deliberately - see the comment
                        // above this try/catch: fetchFailed's own
                        // handling below is what reports this miss.
                      }
                    }

                      if ((fileBytes != null) && (fileBytes.length > 0)) {
                        break; // got real data, no need to retry further
                      }
                      fileBytes = new byte[0]; // normalize a null result so the next attempt (or the failure handling below) has a consistent empty-but-non-null value
                    } // for (attemptNum)

                    // fileBytes is null on a 404/unreachable fetch for
                    // CMC/NOAA (loadBytes' own behaviour), or a
                    // present-but-empty byte[0] for ECMWF when the
                    // param/level pair was never found in the live
                    // .index (search "_offset >= 0 && _length > 0"
                    // above). Either way, handing this to
                    // readGrib2Members would throw (NPE or an
                    // array-index exception reading the header off a
                    // null/0-length array) - added 2026-12-06 so an
                    // optional layer ("layers+=?name") degrades
                    // gracefully instead of aborting the whole run,
                    // while a required layer still aborts, now with a
                    // clear message first instead of a raw exception.
                    boolean fetchFailed = (fileBytes == null) || (fileBytes.length == 0);

                    if (SaveGrib2 && !fetchFailed &&
                        ((layerID == LAYER_drybulb) || (layerID == LAYER_windspd))) {
                      saveBytes(Grib2Folder + DATA_Filename, fileBytes);
                    }

                    if (fetchFailed) {
                      String what = "domain=" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01] +
                        " file=" + DATA_Filename +
                        " hour=" + DATA_ModelTime;

                      if (DATA_optionalLayers[layerID]) {
                        String msg;
                        boolean crossedGiveupThreshold = false;

                        if (alreadyGivenUp) {
                          // No network call was even made this time
                          // (see the "for (attemptNum)" loop above) -
                          // just a quiet, cheap skip, still counted in
                          // the end-of-run summary.
                          msg = what + " - gave up on this layer+level after " +
                            DATA_OptionalGiveup + " consecutive misses, not retrying";
                          printSkipped(msg);
                        }
                        else {
                          DATA_consecutiveFailures[layerID][levelID] += 1;
                          crossedGiveupThreshold =
                            DATA_consecutiveFailures[layerID][levelID] >= DATA_OptionalGiveup;

                          msg = what + " - optional layer fetch failed after " +
                            max(1, DATA_OptionalAttempt) + " attempt(s) (" +
                            DATA_consecutiveFailures[layerID][levelID] + "/" + DATA_OptionalGiveup +
                            " consecutive misses for this layer+level)";

                          if (crossedGiveupThreshold) {
                            msg += " - giving up on this layer+level for the rest of this run";
                            printGiveup(msg);
                          }
                          else {
                            printSkipped(msg);
                          }
                        }

                        // Stored plain (no ANSI codes) so the
                        // end-of-run summary can re-color it itself
                        // (search printSkippedOptionalLayersSummary) -
                        // keeps color a presentation concern, not
                        // baked into the data.
                        DATA_skippedOptionalLayers = (String[]) concat(DATA_skippedOptionalLayers, new String[] {msg});

                        // Sized by DATA_numLayers/DATA_numLevels (known
                        // from config parsing, unlike gridNx/gridNy),
                        // so this is safe even on the very-first-fetch
                        // edge case below. Needed so the K->C / J->W /
                        // gpm->m unit-conversion blocks further down,
                        // which call .replace(...) on this string,
                        // don't NPE on its otherwise-null default.
                        allParameterNamesAndUnits[layerID][levelID] = STRING_undefined;

                        if (Allocated_allDataValues) {
                          for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
                            for (int q = 0; q < gridNx * gridNy; q++) {
                              allDataValues[timeID][layerID][levelID][memberID][q] = FLOAT_undefined;
                            }
                            allDataTitles[timeID][layerID][levelID][memberID] = STRING_undefined;
                          }
                        }
                        else {
                          // This is the very first fetch of the whole
                          // run (grid size isn't known yet, since it
                          // only ever comes from a successful fetch's
                          // own header), and it happened to be an
                          // optional layer that failed - there's
                          // nothing to size the fill array to yet, so
                          // this slot is simply left at its Java
                          // default (0) rather than FLOAT_undefined.
                          println("NOTE: this was the first fetch of the run, so grid size isn't known yet - this slot stays at its default value rather than FLOAT_undefined.");
                        }
                      }
                      else {
                        // Required layers are never retried-and-given-up
                        // (alreadyGivenUp is always false for them, see
                        // its definition above) - they already got
                        // DATA_OptionalAttempt tries from the retry loop
                        // above, and a required layer genuinely missing
                        // data must stop the run rather than silently
                        // produce incomplete output. Wrapping the real
                        // fetch/decode below in "if (!fetchFailed)" means
                        // the exception readGrib2Members used to throw on
                        // null/empty bytes no longer happens on its own,
                        // so this throws explicitly instead.
                        String msg = "REQUIRED LAYER FAILED: " + what + " - aborting after " +
                          max(1, DATA_OptionalAttempt) + " attempt(s).";
                        printError(msg);
                        throw new RuntimeException(msg);
                      }
                    }
                    else if (DATA_optionalLayers[layerID]) {
                      // A later forecast hour for this layer+level
                      // succeeded after an earlier one failed - don't
                      // let a transient miss count toward giveup.
                      DATA_consecutiveFailures[layerID][levelID] = 0;
                    }

                    if (!fetchFailed) {
                    GRIB2CLASS myGrid = new GRIB2CLASS();

                    myGrid.fileBytes = fileBytes;
                    myGrid.Jpeg2000Folder = Jpeg2000Folder;
                    myGrid.PngFolder = PngFolder;
                    myGrid.CcsdsFolder = CcsdsFolder;
                    myGrid.SourceFilename = DATA_Filename;

                    myGrid.readGrib2Members(DATA_numMembers);

                    dataCentreID = myGrid.IdentificationOfCentre;
                    dataCentre = myGrid.dataCentre;

                    gridTypeOfProjection = myGrid.TypeOfProjection;

                    // GRIB2CLASS decodes these in double now (more accurate
                    // intermediate math - see GRIB2CLASS/Grib2NumericCodec's
                    // own comments), but App's own grid* fields stay float
                    // (Processing/PApplet still needs float throughout the
                    // rendering/GUI side), so each one is narrowed explicitly
                    // right here at the boundary, same as allDataValues below.
                    gridLa1 = (float) myGrid.La1;
                    gridLo1 = (float) myGrid.Lo1;
                    gridLa2 = (float) myGrid.La2;
                    gridLo2 = (float) myGrid.Lo2;

                    gridLaD = (float) myGrid.LaD;
                    gridLoV = (float) myGrid.LoV;
                    gridDx = (float) myGrid.Dx;
                    gridDy = (float) myGrid.Dy;

                    gridFirstLatIn = (float) myGrid.FirstLatIn;
                    gridSecondLatIn = (float) myGrid.SecondLatIn;
                    gridSouthLat = (float) myGrid.SouthLat;
                    gridSouthLon = (float) myGrid.SouthLon;
                    gridRotation = (float) myGrid.Rotation;

                    gridPCF = myGrid.PCF;

                    gridResolutionAndComponentFlags = myGrid.ResolutionAndComponentFlags;

                    gridScanX = myGrid.ScanX;
                    gridScanY = myGrid.ScanY;

                    gridScanningModeRaw = myGrid.ScanningMode;
                    gridDataRepresentationTemplateNumber = myGrid.DataRepresentationTemplateNumber;

                    gridNx = myGrid.Nx;
                    gridNy = myGrid.Ny;

                    if (Allocated_allDataValues == false) {
                      println("*****************************************");
                      println("*** Allocating memory to main data... ***");
                      allDataValues = new float [DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers][gridNx * gridNy];
                      Allocated_allDataValues = true;
                      println("*** Memory is allocated to main data. ***");
                      println("*****************************************");
                    }

                    for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
                      gridYear                 [timeID][layerID][levelID][memberID] = myGrid.Year;
                      gridMonth                [timeID][layerID][levelID][memberID] = myGrid.Month;
                      gridDay                  [timeID][layerID][levelID][memberID] = myGrid.Day;
                      gridHour                  [timeID][layerID][levelID][memberID] = myGrid.Hour;
                      gridMinute               [timeID][layerID][levelID][memberID] = myGrid.Minute;
                      gridSecond               [timeID][layerID][levelID][memberID] = myGrid.Second;
                      gridForecastConvertedTime[timeID][layerID][levelID][memberID] = (float) myGrid.ForecastConvertedTime;

                      for (int q = 0; q < gridNx * gridNy; q++) {
                        allDataValues[timeID][layerID][levelID][memberID][q] = (float) myGrid.DataValues[memberID][q];
                      }

                      allDataTitles[timeID][layerID][levelID][memberID] = myGrid.DataTitles[memberID];
                      if ((myGrid.DataPerturbationNumbers != null) && (memberID < myGrid.DataPerturbationNumbers.length)) {
                        allDataMembers[timeID][layerID][levelID][memberID] = myGrid.DataPerturbationNumbers[memberID];
                      }
                    }

                    allParameterNamesAndUnits[layerID][levelID] = myGrid.ParameterNameAndUnit;

                    allParameterDiscipline[layerID][levelID]  = myGrid.DisciplineOfProcessedData;
                    allParameterCategory[layerID][levelID]    = myGrid.CategoryOfParametersByProductDiscipline;
                    allParameterNumber[layerID][levelID]      = myGrid.ParameterNumberByProductDisciplineAndParameterCategory;
                    allParameterSurfaceType[layerID][levelID] = myGrid.TypeOfFirstFixedSurface;
                    } // if (!fetchFailed)
                  }

                  if ((DATA_allLayers[layerID] == LAYER_drybulb) ||
                      (DATA_allLayers[layerID] == LAYER_dewpoint) ||
                      (DATA_allLayers[layerID] == LAYER_watertemperature) ||
                      (DATA_allLayers[layerID] == LAYER_soiltemperature)) {
                    for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
                      for (int q = 0; q < gridNx * gridNy; q++) {
                        allDataValues[timeID][layerID][levelID][memberID][q] -= 273.15f; // °K > °C
                      }
                    }
                    allParameterNamesAndUnits[layerID][levelID] = allParameterNamesAndUnits[layerID][levelID].replace("(K)", "(C)");
                  }

                  if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("CMC")) {
                    if ((DATA_allLayers[layerID] == LAYER_solardownshort) ||
                        (DATA_allLayers[layerID] == LAYER_solardownlong) ||
                        (DATA_allLayers[layerID] == LAYER_solarcomingshort) ||
                        (DATA_allLayers[layerID] == LAYER_solarabsrbdshort) ||
                        (DATA_allLayers[layerID] == LAYER_solarabsrbdlong)) {
                      for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
                        for (int q = 0; q < gridNx * gridNy; q++) {
                          if (is_undefined_FLOAT(allDataValues[timeID][layerID][levelID][memberID][q]) == false) {
                            allDataValues[timeID][layerID][levelID][memberID][q] *= 0.001f / 3.6f; // J > W
                          }
                        }
                      }
                      // no need to change the unit text here!
                    }
                  }

                  if ((DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) ||
                      (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS"))) {
                    if (DATA_allLayers[layerID] == LAYER_height) {
                      for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
                        for (int q = 0; q < gridNx * gridNy; q++) {
                          if (is_undefined_FLOAT(allDataValues[timeID][layerID][levelID][memberID][q]) == false) {
                            allDataValues[timeID][layerID][levelID][memberID][q] *= 9.80665f; // gpm > m
                          }
                        }
                      }
                    }
                    allParameterNamesAndUnits[layerID][levelID] = allParameterNamesAndUnits[layerID][levelID].replace("(gpm)", "(m)");
                  }
                }
              }
            }
          }
        }
      }
    }

    return progressList;
  }

  void POST_PROCESS_RATES_FROM_ACCUMULATIONS () {
    for (int timeID = DATA_numTimes - 1; timeID >= 0; timeID -= 1) {
      for (int levelID = 0; levelID < DATA_numLevels; levelID += 1) {
        for (int layerID = 0; layerID < DATA_numLayers; layerID += 1) {
          for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
            if (isAccumulativeLayer(layerID) == true) {
              if ((DATA_allLayers[layerID] == LAYER_precipitation) ||
                  (DATA_allLayers[layerID] == LAYER_rain) ||
                  (DATA_allLayers[layerID] == LAYER_freezingrain) ||
                  (DATA_allLayers[layerID] == LAYER_icepellets) ||
                  (DATA_allLayers[layerID] == LAYER_snow) ||
                  (DATA_allLayers[layerID] == LAYER_solardownshort) ||
                  (DATA_allLayers[layerID] == LAYER_solardownlong) ||
                  (DATA_allLayers[layerID] == LAYER_solarcomingshort) ||
                  (DATA_allLayers[layerID] == LAYER_solarabsrbdshort) ||
                  (DATA_allLayers[layerID] == LAYER_solarabsrbdlong)) {
                if (timeID > 0) {
                  for (int q = 0; q < gridNx * gridNy; q++) {
                    if (is_undefined_FLOAT(allDataValues[timeID][layerID][levelID][memberID][q]) == false) {
                      if (is_undefined_FLOAT(allDataValues[timeID - 1][layerID][levelID][memberID][q]) == false) {
                        allDataValues[timeID][layerID][levelID][memberID][q] -= allDataValues[timeID - 1][layerID][levelID][memberID][q]; // converting from total accumolation to interval acculolation
                      }
                    }
                  }

                  for (int q = 0; q < gridNx * gridNy; q++) {
                    if (is_undefined_FLOAT(allDataValues[timeID][layerID][levelID][memberID][q]) == false) {
                      allDataValues[timeID][layerID][levelID][memberID][q] /= PApplet.parseFloat(DATA_ModelStep); // converting to hourly rate
                    }
                  }

                  //allDataTitles[timeID][layerID][levelID][memberID] += " - " + allDataTitles[timeID - 1][layerID][levelID][memberID] ;
                  //allDataTitles[timeID][layerID][levelID][memberID] += " devided by " + nf(DATA_ModelStep, 0);
                }
                else {
                  for (int q = 0; q < gridNx * gridNy; q++) {
                    allDataValues[timeID][layerID][levelID][memberID][q] = 0;
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  void FILL_INFO_FOR_POST_PROCESSED_LAYERS () {
    int layerID_withTime = -1;
    for (int timeID = 0; timeID < DATA_numTimes; timeID += 1) {
      for (int levelID = 0; levelID < DATA_numLevels; levelID += 1) {
        for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
          for (int layerID = 0; layerID < DATA_numLayers; layerID += 1) {
            if (gridYear[timeID][layerID][levelID][memberID] != 0) {
              layerID_withTime = layerID;
              break;
            }
          }
          if(layerID_withTime != -1) break;
        }
        if(layerID_withTime != -1) break;
      }
      if(layerID_withTime != -1) break;
    }

    if(layerID_withTime == -1) return;

    for (int timeID = 0; timeID < DATA_numTimes; timeID += 1) {
      for (int levelID = 0; levelID < DATA_numLevels; levelID += 1) {
        for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
          for (int layerID = 0; layerID < DATA_numLayers; layerID += 1) {
            if (gridYear[timeID][layerID][levelID][memberID] == 0) {
              gridYear                 [timeID][layerID][levelID][memberID] = gridYear                 [timeID][layerID_withTime][levelID][memberID];
              gridMonth                [timeID][layerID][levelID][memberID] = gridMonth                [timeID][layerID_withTime][levelID][memberID];
              gridDay                  [timeID][layerID][levelID][memberID] = gridDay                  [timeID][layerID_withTime][levelID][memberID];
              gridHour                 [timeID][layerID][levelID][memberID] = gridHour                 [timeID][layerID_withTime][levelID][memberID];
              gridMinute               [timeID][layerID][levelID][memberID] = gridMinute               [timeID][layerID_withTime][levelID][memberID];
              gridSecond               [timeID][layerID][levelID][memberID] = gridSecond               [timeID][layerID_withTime][levelID][memberID];
              gridForecastConvertedTime[timeID][layerID][levelID][memberID] = gridForecastConvertedTime[timeID][layerID_withTime][levelID][memberID];
            }
          }
        }
      }
    }
  }

  void SCALE_PERCENT_LAYERS_ECMWF () {
    if (!DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("ECMWF")) return;

    for (int layerID = 0; layerID < DATA_numLayers; layerID += 1) {
      if (
        (layerID == LAYER_cloudcover) ||
        (layerID == LAYER_cloudhigh) ||
        (layerID == LAYER_cloudmiddle) ||
        (layerID == LAYER_cloudlow)
        // TODO: Possibly add all the layers using (%)
      ) {
        for (int timeID = 0; timeID < DATA_numTimes; timeID += 1) {
          for (int levelID = 0; levelID < DATA_numLevels; levelID += 1) {
            for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {

              for (int q = 0; q < gridNx * gridNy; q++) {
                if (allDataValues[timeID][layerID][levelID][memberID][q] != FLOAT_undefined) {
                  allDataValues[timeID][layerID][levelID][memberID][q] *= 100;
                }
              }
            }
          }
        }
      }
    }
  }

  String[] POST_PROCESS_WIND_AND_SOLAR (int progressID) {
    String[] progressList = new String[0];

    int itemNumber = -1;

    int AirTemperature_layerID = -1;
    int MeanPressure_layerID = -1;
    int SurfacePressure_layerID = -1;
    int Precipitation_layerID = -1;
    int SurfaceAlbedo_layerID = -1;
    int CloudCover_layerID = -1;
    int GlobalHorizontal_layerID = -1;
    int DiffuseHorizontal_layerID = -1;
    int DirectNormal_layerID = -1;
    int DiffuseEffect_layerID = -1;
    int DirectEffect_layerID = -1;
    int SolarTracker_layerID = -1;
    int SolarFixLatitude_layerID = -1;
    int SolarSouth45_layerID = -1;
    int SolarSouth00_layerID = -1;
    int SolarNorth00_layerID = -1;
    int SolarEast00_layerID = -1;
    int SolarWest00_layerID = -1;
    int WindU_layerID = -1;
    int WindV_layerID = -1;
    int WindSpeed_layerID = -1;
    int WindDir_layerID = -1;
    int WindPower_layerID = -1;
    int FlowXOnly_layerID = -1;
    int FlowXMeanPressure_layerID = -1;
    int FlowXPrecipitation_layerID = -1;
    int FlowXDirectEffect_layerID = -1;

    boolean run_solar = false;
    boolean run_wind = false;

    for (int id = 0; id < DATA_numLayers; id++) {
      if (DATA_allLayers[id] == LAYER_drybulb) { AirTemperature_layerID = id; }
      if (DATA_allLayers[id] == LAYER_meanpressure) { MeanPressure_layerID = id; }
      if (DATA_allLayers[id] == LAYER_surfpressure) { SurfacePressure_layerID = id; }
      if (DATA_allLayers[id] == LAYER_precipitation) { Precipitation_layerID = id; }
      if (DATA_allLayers[id] == LAYER_albedo) { SurfaceAlbedo_layerID = id; }
      if (DATA_allLayers[id] == LAYER_cloudcover) { CloudCover_layerID = id; }
      if (DATA_allLayers[id] == LAYER_glohorrad) { GlobalHorizontal_layerID = id; run_solar = true; }
      if (DATA_allLayers[id] == LAYER_difhorrad) { DiffuseHorizontal_layerID = id; run_solar = true; }
      if (DATA_allLayers[id] == LAYER_dirnorrad) { DirectNormal_layerID = id; run_solar = true; }
      if (DATA_allLayers[id] == LAYER_difhoreff) { DiffuseEffect_layerID = id; run_solar = true; }
      if (DATA_allLayers[id] == LAYER_dirnoreff) { DirectEffect_layerID = id; run_solar = true; }

      if (DATA_allLayers[id] == LAYER_tracker) { SolarTracker_layerID = id; run_solar = true; }
      if (DATA_allLayers[id] == LAYER_fixlat) { SolarFixLatitude_layerID = id; run_solar = true; }
      if (DATA_allLayers[id] == LAYER_south45) { SolarSouth45_layerID = id; run_solar = true; }
      if (DATA_allLayers[id] == LAYER_south00) { SolarSouth00_layerID = id; run_solar = true; }
      if (DATA_allLayers[id] == LAYER_north00) { SolarNorth00_layerID = id; run_solar = true; }
      if (DATA_allLayers[id] == LAYER_east00) { SolarEast00_layerID = id; run_solar = true; }
      if (DATA_allLayers[id] == LAYER_west00) { SolarWest00_layerID = id; run_solar = true; }

      if (DATA_allLayers[id] == LAYER_windU) { WindU_layerID = id; run_wind = true; }
      if (DATA_allLayers[id] == LAYER_windV) { WindV_layerID = id; run_wind = true; }
      if (DATA_allLayers[id] == LAYER_windspd) { WindSpeed_layerID = id; run_wind = true; }
      if (DATA_allLayers[id] == LAYER_winddir) { WindDir_layerID = id; run_wind = true; }
      if (DATA_allLayers[id] == LAYER_windpower) { WindPower_layerID = id; run_wind = true; }
      if (DATA_allLayers[id] == LAYER_flowXonly) { FlowXOnly_layerID = id; run_wind = true; }
      if (DATA_allLayers[id] == LAYER_flowXmeanpressure) { FlowXMeanPressure_layerID = id; run_wind = true; }
      if (DATA_allLayers[id] == LAYER_flowXprecipitation) { FlowXPrecipitation_layerID = id; run_wind = true; }
      if (DATA_allLayers[id] == LAYER_flowXdirecteffect) { FlowXDirectEffect_layerID = id; run_wind = true; }
    }

    if (run_wind == true) {
      if ((WindU_layerID != -1) && (WindV_layerID != -1)) {
        for (int timeID = 0; timeID < DATA_numTimes; timeID += 1) {
          for (int levelID = 0; levelID < DATA_numLevels; levelID += 1) {
            for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
              if (progressID == -1) {
                String[] newItem = {"Post-processing wind data..."};
                progressList = (String[]) concat(progressList, newItem);
              }
              else {
                itemNumber++;
                if (itemNumber == progressID) {
                  // _println("post-processing wind energy data for progressID:", progressID);

                  for (int q = 0; q < gridNx * gridNy; q++) {
                    int ix = q % gridNx;
                    int iy = q / gridNx;

                    float WIND_U = allDataValues[timeID][WindU_layerID][levelID][memberID][iy * gridNx + ix];
                    float WIND_V = allDataValues[timeID][WindV_layerID][levelID][memberID][iy * gridNx + ix];

                    // The decoded U/V may still be grid-relative rather than
                    // earth-relative - per-message, not per-domain (see
                    // windVectorsAreGridRelative/gridRelativeToEarthRelativeWind
                    // above). Rotate once here so every downstream wind
                    // quantity (speed, direction, power) is consistent and
                    // correct, instead of leaving that to callers downstream
                    // who don't have the grid's own projection metadata.
                    if (windVectorsAreGridRelative()) {
                      float[] earthWind = gridRelativeToEarthRelativeWind((float) ix, (float) iy, WIND_U, WIND_V);
                      WIND_U = earthWind[0];
                      WIND_V = earthWind[1];
                    }

                    float WIND_SPEED = pow(WIND_U * WIND_U + WIND_V * WIND_V, 0.5f);

                    // Meteorological convention: the direction the wind is
                    // blowing FROM, 0-360 degrees clockwise from true north.
                    float WIND_DIR = (atan2_ang(-WIND_U, -WIND_V) + 360) % 360;

                    if (WindSpeed_layerID != -1) {
                      allDataValues[timeID][WindSpeed_layerID][levelID][memberID][q] = WIND_SPEED;
                      if (q == 0) {
                        allDataTitles[timeID][WindSpeed_layerID][levelID][memberID] = FileStamp(timeID, WindSpeed_layerID, levelID, memberID);
                        allParameterNamesAndUnits[WindSpeed_layerID][levelID] = "Wind Speed (m s-1)";
                        // windspd is derived here, not fetched from its own GRIB2
                        // message, so its composite param id (used in the XML
                        // export's param="discipline|category|number|surfaceType"
                        // attribute) is never populated by the normal per-layer
                        // download path. Mirror windU's discipline/category/
                        // surface type (same message family, category 2 =
                        // Momentum) and set its own GRIB2 parameter number
                        // (1 = Wind Speed) directly.
                        allParameterDiscipline[WindSpeed_layerID][levelID]  = allParameterDiscipline[WindU_layerID][levelID];
                        allParameterCategory[WindSpeed_layerID][levelID]    = allParameterCategory[WindU_layerID][levelID];
                        allParameterNumber[WindSpeed_layerID][levelID]      = 1; // Wind Speed
                        allParameterSurfaceType[WindSpeed_layerID][levelID] = allParameterSurfaceType[WindU_layerID][levelID];
                      }
                    }

                    if (WindDir_layerID != -1) {
                      allDataValues[timeID][WindDir_layerID][levelID][memberID][q] = WIND_DIR;
                      if (q == 0) {
                        allDataTitles[timeID][WindDir_layerID][levelID][memberID] = FileStamp(timeID, WindDir_layerID, levelID, memberID);
                        allParameterNamesAndUnits[WindDir_layerID][levelID] = "Wind Direction (from which blowing)(true)";
                        // Same reasoning as windspd above - set the composite
                        // param id directly (0 = Wind Direction).
                        allParameterDiscipline[WindDir_layerID][levelID]  = allParameterDiscipline[WindU_layerID][levelID];
                        allParameterCategory[WindDir_layerID][levelID]    = allParameterCategory[WindU_layerID][levelID];
                        allParameterNumber[WindDir_layerID][levelID]      = 0; // Wind Direction
                        allParameterSurfaceType[WindDir_layerID][levelID] = allParameterSurfaceType[WindU_layerID][levelID];
                      }
                    }

                    if (WindPower_layerID != -1) {
                      allDataValues[timeID][WindPower_layerID][levelID][memberID][q] = 0.5f * 1.23f * 1 * pow(WIND_SPEED, 3);
                      if (q == 0) {
                        allDataTitles[timeID][WindPower_layerID][levelID][memberID] = FileStamp(timeID, WindPower_layerID, levelID, memberID); // <<<< should add title here!
                        allParameterNamesAndUnits[WindPower_layerID][levelID] = "Wind Power (W m-2)";
                      }
                    }

                    if (FlowXOnly_layerID != -1) {
                      allDataValues[timeID][FlowXOnly_layerID][levelID][memberID][q] = FLOAT_undefined;
                      if (q == 0) {
                        allDataTitles[timeID][FlowXOnly_layerID][levelID][memberID] = allDataTitles[timeID][WindU_layerID][levelID][memberID].replace("UGRD", "UVGRD");
                        allParameterNamesAndUnits[FlowXOnly_layerID][levelID] = "Wind Direction and Speed";
                      }
                    }

                    // Bug fix 2026-12-08: each of these 3 blocks used to
                    // check only its own FlowX*_layerID != -1, never the
                    // *source* layer (MeanPressure/Precipitation/
                    // DirectEffect_layerID) it reads from - crashed live
                    // (ArrayIndexOutOfBoundsException, "Index -1 out of
                    // bounds") the first time a domain's grid file
                    // requested flowXprecipitation as a required layer
                    // while the raw precipitation it's derived from was
                    // optional and genuinely unavailable (REFS-AK: its
                    // "mean" product has no f00/hour-0 file at all, and
                    // this app deliberately never matches APCP for REFS
                    // at any hour - see rrfsMatchLayerInIndex()'s own
                    // comment - so Precipitation_layerID stayed -1 the
                    // whole run while FlowXPrecipitation_layerID, a
                    // required layer, did not). FlowXOnly above doesn't
                    // need this - it only reads WindU_layerID's title,
                    // and the whole run_wind block it's inside is
                    // already gated on WindU_layerID/WindV_layerID both
                    // being valid. These 3 are the ones that read a
                    // *different*, independently-optional layer's data
                    // by name, so each needs its own explicit check.
                    if ((FlowXMeanPressure_layerID != -1) && (MeanPressure_layerID != -1)) {
                      allDataValues[timeID][FlowXMeanPressure_layerID][levelID][memberID][q] = allDataValues[timeID][MeanPressure_layerID][levelID][memberID][q];
                      if (q == 0) {
                        allDataTitles[timeID][FlowXMeanPressure_layerID][levelID][memberID] = allDataTitles[timeID][MeanPressure_layerID][levelID][memberID];
                        allParameterNamesAndUnits[FlowXMeanPressure_layerID][levelID] = allParameterNamesAndUnits[MeanPressure_layerID][levelID];
                      }
                    }

                    if ((FlowXPrecipitation_layerID != -1) && (Precipitation_layerID != -1)) {
                      allDataValues[timeID][FlowXPrecipitation_layerID][levelID][memberID][q] = allDataValues[timeID][Precipitation_layerID][levelID][memberID][q];
                      if (q == 0) {
                        allDataTitles[timeID][FlowXPrecipitation_layerID][levelID][memberID] = allDataTitles[timeID][Precipitation_layerID][levelID][memberID];
                        allParameterNamesAndUnits[FlowXPrecipitation_layerID][levelID] = allParameterNamesAndUnits[Precipitation_layerID][levelID];
                      }
                    }

                    if ((FlowXDirectEffect_layerID != -1) && (DirectEffect_layerID != -1)) {
                      allDataValues[timeID][FlowXDirectEffect_layerID][levelID][memberID][q] = allDataValues[timeID][DirectEffect_layerID][levelID][memberID][q];
                      if (q == 0) {
                        allDataTitles[timeID][FlowXDirectEffect_layerID][levelID][memberID] = allDataTitles[timeID][DirectEffect_layerID][levelID][memberID];
                        allParameterNamesAndUnits[FlowXDirectEffect_layerID][levelID] = allParameterNamesAndUnits[DirectEffect_layerID][levelID];
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }

    if (run_solar == true) {
      if (CloudCover_layerID != -1) {
        for (int timeID = 0; timeID < DATA_numTimes; timeID += 1) {
          for (int levelID = 0; levelID < DATA_numLevels; levelID += 1) {
            for (int memberID = 0; memberID < DATA_numMembers; memberID += 1) {
              if (progressID == -1) {
                String[] newItem = {"Post-processing solar data..."};
                progressList = (String[]) concat(progressList, newItem);
              }
              else {
                itemNumber++;
                if (itemNumber == progressID) {
                  // _println("post-processing solar energy data for progressID:", progressID);

                  int NOW_MONTH = DATA_ModelMonth;
                  int NOW_DAY = DATA_ModelDay;

                  //int ElapsedTime = timeID * DATA_ModelStep + DATA_ModelBegin + DATA_ModelRun;
                  float ElapsedTime = (timeID + 0.5f) * DATA_ModelStep + DATA_ModelBegin + DATA_ModelRun;

                  if (PApplet.parseInt(roundTo((ElapsedTime / 24), 1)) > 0) {
                    NOW_DAY += ElapsedTime / 24;

                    if (NOW_DAY > CalendarLength[NOW_MONTH - 1]) {
                      NOW_DAY -= CalendarLength[NOW_MONTH - 1];
                      NOW_MONTH += 1;
                      if (NOW_MONTH == 12) NOW_MONTH = 0;
                    }
                  }
                  // above we assumed long-term forecast is not available more than two months.

                  float DATE_ANGLE = (360 * ((286 + Convert2Date(NOW_MONTH, NOW_DAY)) % 365) / 365.0f);

                  for (int q = 0; q < gridNx * gridNy; q++) {
                    int ix = q % gridNx;
                    int iy = q / gridNx;

                    float[] P = getLonLat(ix, iy);

                    float lon = P[0];
                    float lat = P[1];

                    float HOUR_ANGLE = ElapsedTime + (((lon + 360) % 360) / 15);

                    float CLOUD_COVER = allDataValues[timeID][CloudCover_layerID][levelID][memberID][iy * gridNx + ix];

                    if (is_undefined_FLOAT(CLOUD_COVER) == true) {
                      if (DirectEffect_layerID != -1) {
                        allDataValues[timeID][DirectEffect_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (DiffuseEffect_layerID != -1) {
                        allDataValues[timeID][DiffuseEffect_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (DirectNormal_layerID != -1) {
                        allDataValues[timeID][DirectNormal_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (DiffuseHorizontal_layerID != -1) {
                        allDataValues[timeID][DiffuseHorizontal_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (GlobalHorizontal_layerID != -1) {
                        allDataValues[timeID][GlobalHorizontal_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (SolarTracker_layerID != -1) {
                        allDataValues[timeID][SolarTracker_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (SolarFixLatitude_layerID != -1) {
                        allDataValues[timeID][SolarFixLatitude_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (SolarSouth45_layerID != -1) {
                        allDataValues[timeID][SolarSouth45_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (SolarSouth00_layerID != -1) {
                        allDataValues[timeID][SolarSouth00_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (SolarNorth00_layerID != -1) {
                        allDataValues[timeID][SolarNorth00_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (SolarEast00_layerID != -1) {
                        allDataValues[timeID][SolarEast00_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                      if (SolarWest00_layerID != -1) {
                        allDataValues[timeID][SolarWest00_layerID][levelID][memberID][q] = FLOAT_undefined;
                      }
                    }
                    else {
                      float SURFACE_ALBEDO = 0;
                      if (SurfaceAlbedo_layerID != -1) SURFACE_ALBEDO = 0.01f * allDataValues[timeID][SurfaceAlbedo_layerID][levelID][memberID][iy * gridNx + ix];

                      float SURFACE_PRESSURE = 101325;
                      if (SurfacePressure_layerID != -1) SURFACE_PRESSURE = allDataValues[timeID][SurfacePressure_layerID][levelID][memberID][iy * gridNx + ix];

                      float AIR_TEMPERATURE = 18;
                      if (AirTemperature_layerID != -1) AIR_TEMPERATURE = allDataValues[timeID][AirTemperature_layerID][levelID][memberID][iy * gridNx + ix];

                      float[] SunR = SOLARCHVISION_SunPositionRadiation(DATE_ANGLE, HOUR_ANGLE, lat, SURFACE_PRESSURE, CLOUD_COVER);

                      if (DirectEffect_layerID != -1) {
                        allDataValues[timeID][DirectEffect_layerID][levelID][memberID][q] = SunR[4] * (18 - AIR_TEMPERATURE);
                        if (q == 0) {
                          allDataTitles[timeID][DirectEffect_layerID][levelID][memberID] = FileStamp(timeID, DirectEffect_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[DirectEffect_layerID][levelID] = "Direct Normal Effect (C W m-2)";
                        }
                      }

                      if (DiffuseEffect_layerID != -1) {
                        allDataValues[timeID][DiffuseEffect_layerID][levelID][memberID][q] = SunR[5] * (18 - AIR_TEMPERATURE);
                        if (q == 0) {
                          allDataTitles[timeID][DiffuseEffect_layerID][levelID][memberID] = FileStamp(timeID, DiffuseEffect_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[DiffuseEffect_layerID][levelID] = "Diffuse Horizontal Effect (C W m-2)";
                        }
                      }

                      if (DirectNormal_layerID != -1) {
                        allDataValues[timeID][DirectNormal_layerID][levelID][memberID][q] = SunR[4];
                        if (q == 0) {
                          allDataTitles[timeID][DirectNormal_layerID][levelID][memberID] = FileStamp(timeID, DirectNormal_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[DirectNormal_layerID][levelID] = "Direct Normal Radiation (W m-2)";
                        }
                      }
                      if (DiffuseHorizontal_layerID != -1) {
                        allDataValues[timeID][DiffuseHorizontal_layerID][levelID][memberID][q] = SunR[5];
                        if (q == 0) {
                          allDataTitles[timeID][DiffuseHorizontal_layerID][levelID][memberID] = FileStamp(timeID, DiffuseHorizontal_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[DiffuseHorizontal_layerID][levelID] = "Diffuse Horizontal Radiation (W m-2)";
                        }
                      }
                      if (GlobalHorizontal_layerID != -1) {
                        allDataValues[timeID][GlobalHorizontal_layerID][levelID][memberID][q] = SunR[5] + SunR[4] * SunR[3];
                        if (q == 0) {
                          allDataTitles[timeID][GlobalHorizontal_layerID][levelID][memberID] = FileStamp(timeID, GlobalHorizontal_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[GlobalHorizontal_layerID][levelID] = "Global Horizontal Radiation (W m-2)";
                        }
                      }

                      float Alpha = asin_ang(SunR[3]);
                      float Beta = atan2_ang(SunR[2], SunR[1]) + 90;

                      if (SolarTracker_layerID != -1) {
                        allDataValues[timeID][SolarTracker_layerID][levelID][memberID][q] = SolarAtSurface(SunR[1], SunR[2], SunR[3], SunR[4], SunR[5], Alpha, Beta, SURFACE_ALBEDO);
                        if (q == 0) {
                          allDataTitles[timeID][SolarTracker_layerID][levelID][memberID] = FileStamp(timeID, SolarTracker_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[SolarTracker_layerID][levelID] = "Solar Tracker Radiation (W m-2)";
                        }
                      }

                      if (SolarFixLatitude_layerID != -1) {
                        float angle1 = 90 - lat;
                        float angle2 = 0;

                        if (lat < 0) {
                          angle1 = 90 + lat;
                          angle2 = 180;
                        }

                        allDataValues[timeID][SolarFixLatitude_layerID][levelID][memberID][q] = SolarAtSurface(SunR[1], SunR[2], SunR[3], SunR[4], SunR[5], angle1, angle2, SURFACE_ALBEDO);
                        if (q == 0) {
                          allDataTitles[timeID][SolarFixLatitude_layerID][levelID][memberID] = FileStamp(timeID, SolarFixLatitude_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[SolarFixLatitude_layerID][levelID] = "Solar Fix Latitude Radiation (W m-2)";
                        }
                      }

                      if (SolarSouth45_layerID != -1) {
                        allDataValues[timeID][SolarSouth45_layerID][levelID][memberID][q] = SolarAtSurface(SunR[1], SunR[2], SunR[3], SunR[4], SunR[5], 90 - 45, 0, SURFACE_ALBEDO);
                        if (q == 0) {
                          allDataTitles[timeID][SolarSouth45_layerID][levelID][memberID] = FileStamp(timeID, SolarSouth45_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[SolarSouth45_layerID][levelID] = "Solar South45 Radiation (W m-2)";
                        }
                      }

                      if (SolarSouth00_layerID != -1) {
                        allDataValues[timeID][SolarSouth00_layerID][levelID][memberID][q] = SolarAtSurface(SunR[1], SunR[2], SunR[3], SunR[4], SunR[5], 0, 0, SURFACE_ALBEDO);
                        if (q == 0) {
                          allDataTitles[timeID][SolarSouth00_layerID][levelID][memberID] = FileStamp(timeID, SolarSouth00_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[SolarSouth00_layerID][levelID] = "Solar South00 Radiation (W m-2)";
                        }
                      }

                      if (SolarNorth00_layerID != -1) {
                        allDataValues[timeID][SolarNorth00_layerID][levelID][memberID][q] = SolarAtSurface(SunR[1], SunR[2], SunR[3], SunR[4], SunR[5], 0, 180, SURFACE_ALBEDO);
                        if (q == 0) {
                          allDataTitles[timeID][SolarNorth00_layerID][levelID][memberID] = FileStamp(timeID, SolarNorth00_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[SolarNorth00_layerID][levelID] = "Solar North00 Radiation (W m-2)";
                        }
                      }

                      if (SolarEast00_layerID != -1) {
                        allDataValues[timeID][SolarEast00_layerID][levelID][memberID][q] = SolarAtSurface(SunR[1], SunR[2], SunR[3], SunR[4], SunR[5], 0, 90, SURFACE_ALBEDO);
                        if (q == 0) {
                          allDataTitles[timeID][SolarEast00_layerID][levelID][memberID] = FileStamp(timeID, SolarEast00_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[SolarEast00_layerID][levelID] = "Solar East00 Radiation (W m-2)";
                        }
                      }

                      if (SolarWest00_layerID != -1) {
                        allDataValues[timeID][SolarWest00_layerID][levelID][memberID][q] = SolarAtSurface(SunR[1], SunR[2], SunR[3], SunR[4], SunR[5], 0, 270, SURFACE_ALBEDO);
                        if (q == 0) {
                          allDataTitles[timeID][SolarWest00_layerID][levelID][memberID] = FileStamp(timeID, SolarWest00_layerID, levelID, memberID); // <<<< should add title here!
                          allParameterNamesAndUnits[SolarWest00_layerID][levelID] = "Solar West00 Radiation (W m-2)";
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }

    return progressList;
  }

  int X_click1 = -1;
  int Y_click1 = -1;
  int X_click2 = -1;
  int Y_click2 = -1;

  int dragging_started = 0;

  public void mouseDragged () {
    if (automated == USER_INT) {
      if (dragging_started == 0) {
        int x = get_GRID_PastMouse_X();
        int y = get_GRID_PastMouse_Y();

        if (isInside (x, y, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1) {
          X_click1 = x;
          Y_click1 = y;

          dragging_started = 1;
        }
      }

      if (isInside (mouseX, mouseY, 0, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + SOLARCHVISION_C_Pixel, width, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + SOLARCHVISION_C_Pixel + SOLARCHVISION_D_Pixel) == 1) {
        UI_BAR_d_Update = true;
      }
    }
  }

  public void mouseReleased () {
    if (automated == USER_INT) {
      int x = get_GRID_Mouse_X();
      int y = get_GRID_Mouse_Y();

      if (isInside (x, y, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1) {
        if (dragging_started != 0) {
          X_click2 = x;
          Y_click2 = y;

          DATA_Viewport_CenX += X_click2 - X_click1;
          DATA_Viewport_CenY += Y_click2 - Y_click1;

          dragging_started = 0;
        }

        DATA_Viewport_Update = true;
        EARTH_Background_Update = true;
      }

      if (isInside (mouseX, mouseY, 0, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + SOLARCHVISION_C_Pixel, width, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + SOLARCHVISION_C_Pixel + SOLARCHVISION_D_Pixel) == 1) {
        UI_BAR_d_Update = true;
      }
    }
  }

  float Wheel_Value = 0;

  int mouseWheelConsume = 0;

  public void mouseWheel (MouseEvent event) {
    if (automated == USER_INT) {
      mouseWheelConsume += 1;
      if (mouseWheelConsume % 2 == 0) {
        mouseWheelConsume = 0;

        Wheel_Value = event.getCount();

        if (isInside (get_GRID_Mouse_X(), get_GRID_Mouse_Y(), 0, 0, DATA_Viewport_Width, DATA_Viewport_Height) == 1) {
          float refZoom = 1;

          if (Wheel_Value > 0) refZoom = 1.1f;
          if (Wheel_Value < 0) refZoom = 1 / 1.1f;

          if (refZoom != 1) {
            float x0 = get_GRID_Mouse_X() - DATA_Viewport_Width / 2;
            float y0 = get_GRID_Mouse_Y() - DATA_Viewport_Height / 2;

            // See Grib2ViewportMath.zoomedCenter()'s own doc comment -
            // extracted from here unchanged, just moved out so the
            // zoom-around-the-cursor math is callable (and tested)
            // without a live mouse-wheel event.
            float[] newCenter = Grib2ViewportMath.zoomedCenter(
              DATA_Viewport_CenX, DATA_Viewport_CenY, x0, y0, refZoom
            );
            DATA_Viewport_CenX = newCenter[0];
            DATA_Viewport_CenY = newCenter[1];

            DATA_Viewport_Zoom *= refZoom;

            DATA_Viewport_Update = true;
            EARTH_Background_Update = true;

          }
        }

        if (isInside (mouseX, mouseY, 0, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + SOLARCHVISION_C_Pixel, width, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + SOLARCHVISION_C_Pixel + SOLARCHVISION_D_Pixel) == 1) {
          UI_BAR_d_Update = true;
        }
      }
    }
  }

  int get_GRID_Mouse_X () {
    return mouseX - DATA_Viewport_CornerX;
  }

  int get_GRID_Mouse_Y () {
    return mouseY - DATA_Viewport_CornerY;
  }

  int get_GRID_PastMouse_X () {
    return pmouseX - DATA_Viewport_CornerX;
  }

  int get_GRID_PastMouse_Y () {
    return pmouseY - DATA_Viewport_CornerY;
  }

  public void keyPressed (KeyEvent e) {
    if (automated == USER_INT) {
      if (e.isAltDown() == true) {
        if (key == CODED) {
          switch(keyCode) {
          }
        } else {
          switch(key) {
          }
        }
      } else if (e.isControlDown() == true) {
        if (key == CODED) {
          switch(keyCode) {
          }
        } else {
          switch(key) {
          }
        }
      } else if (e.isShiftDown() == true) {
        if (key == CODED) {
          switch(keyCode) {
          }
        }
      }

      if ((e.isAltDown() != true) && (e.isControlDown() != true) && (e.isShiftDown() != true)) {
        if (key == CODED) {
          switch(keyCode) {
            case RIGHT: Current_timeID = (Current_timeID + 1) % DATA_numTimes; DATA_Viewport_Update = true; UI_BAR_d_Update = true; break;
            case LEFT: Current_timeID = (Current_timeID - 1 + DATA_numTimes) % DATA_numTimes; DATA_Viewport_Update = true; UI_BAR_d_Update = true; break;

            case UP: Current_layerID = (Current_layerID + 1) % DATA_numLayers; DATA_Viewport_Update = true; UI_BAR_d_Update = true; break;
            case DOWN: Current_layerID = (Current_layerID - 1 + DATA_numLayers) % DATA_numLayers; DATA_Viewport_Update = true; UI_BAR_d_Update = true; break;

            case 33: Current_levelID = (Current_levelID + 1) % DATA_numLevels; DATA_Viewport_Update = true; UI_BAR_d_Update = true; break;
            case 34: Current_levelID = (Current_levelID - 1 + DATA_numLevels) % DATA_numLevels; DATA_Viewport_Update = true; UI_BAR_d_Update = true; break;

            case 35: Current_memberID = (Current_memberID + 1) % DATA_numMembers; DATA_Viewport_Update = true; UI_BAR_d_Update = true; break;
            case 36: Current_memberID = (Current_memberID - 1 + DATA_numMembers) % DATA_numMembers; DATA_Viewport_Update = true; UI_BAR_d_Update = true; break;

          }
        } else {
          switch(key) {
            case '0':
              DATA_Viewport_CenX = 0;
              DATA_Viewport_CenY = 0;
              DATA_Viewport_Zoom = 1;

              DATA_Viewport_Update = true;
              EARTH_Background_Update = true;
              break;

            case ']': Current_statisticID = (Current_statisticID + 1) % DATA_allStatistics.length; DATA_Viewport_Update = true; UI_BAR_d_Update = true; break;
            case '[': Current_statisticID = (Current_statisticID - 1 + DATA_allStatistics.length) % DATA_allStatistics.length; DATA_Viewport_Update = true; UI_BAR_d_Update = true; break;

            case ' ':

              SavedScreenShots += 1;

              recordFrame(Current_timeID, Current_layerID, Current_levelID, Current_memberID);
              break;

            case '+':
              //gridRotation += 5;
              gridSouthLon += 90;
              DATA_Viewport_Update = true;
              break;
            case '-':
              //gridRotation -= 5;
              gridSouthLon -= 90;
              DATA_Viewport_Update = true;
              break;

          }
        }
      }
    }
  }

  String getOutputFolder (int timeID, int layerID, int levelID, int memberID) {
    String s = OutputFolder;

    s += nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY00] + nf(DATA_ModelRun, 2) + "Z";

    return s;
  }

  static int outputPrefixDigits = 0;

  int recorded = 0;

  void recordFrame (int timeID, int layerID, int levelID, int memberID) {
    String s = getOutputFolder(Current_timeID, Current_layerID, Current_levelID, Current_memberID) + "/";
    if (outputPrefixDigits > 0) {
      s += nf(recorded, outputPrefixDigits) + "_";
      recorded++;
    }
    s += FileStamp(Current_timeID, Current_layerID, Current_levelID, Current_memberID);

        if (automated == AUTO_BMP) s += ".bmp";
    else if (automated == AUTO_JPG) s += ".jpg";
    else if (automated == AUTO_TIF) s += ".tif";
    else if (automated == AUTO_PNG) s += ".png";
    else s += ".jpg"; // default

    println(s);
    saveFrame(s);
  }

  String FileStamp (int timeID, int layerID, int levelID, int memberID) {
    String b = nf(DATA_ModelYear, 4) + nf(DATA_ModelMonth, 2) + nf(DATA_ModelDay, 2) + "_" + DATA_allDomains[Current_domainID][DOMAIN_PROPERTY00] + nf(DATA_ModelRun, 2) + "Z" + "_" + DATA_ParameterLevel[DATA_allLayers[layerID]][DATA_allLevels[levelID]];

    if (automated != AUTO_GIF) {
      if(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY00].equals("CanSIPS")) {
        b += "_P" + nf(timeID * DATA_ModelStep + DATA_ModelBegin, 2) + "M";
      } else {
        b += "_Fhr" + nf(timeID * DATA_ModelStep + DATA_ModelBegin, 3);
      }
    }

    if (PApplet.parseInt(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY09]) > 1) {
      if (STUDY_memberBegin == STUDY_memberEnd) {
        b += "_Mbr" + nf(Current_memberID, 2);
      }
    }
    return b;
  }

  float[][] COUNTRIES_SEGMENTS;
  String[][] COUNTRIES_INFO;
  int COUNTRIES_NUMBER = 0;
  int SEGMENTS_NUMBER = 0;

  void LOAD_COUNTRIES () {
    int MAX_COUNTRIES_NUMBER = 1100;
    int MAX_SEGMENTS_NUMBER = 26000;
    COUNTRIES_INFO = new String[MAX_COUNTRIES_NUMBER][4];
    COUNTRIES_SEGMENTS = new float[MAX_SEGMENTS_NUMBER][2];

    COUNTRIES_NUMBER = 0;
    int n_Countries = -1;
    int n_Segments = -1;
    int pre_n_Segments = 0;

    String lineSTR;
    float pre_X = 0;
    float pre_Y = 0;
    int get_first_point = 0;

    String[] FileALL = loadStrings(COUNTRY_Coordinates);
    for (int f = 1; f < FileALL.length; f += 1){ // to skip the first description line
      lineSTR = FileALL[f];

      String[] parts = split(lineSTR, ',');

      if (lineSTR.equals("{")) {
        n_Countries += 1;

        get_first_point = 1;

      }

      if (1 < parts.length) {
        if (n_Segments < MAX_SEGMENTS_NUMBER) {
          n_Segments += 1;

          COUNTRIES_SEGMENTS[n_Segments][0] = PApplet.parseFloat(parts[0]); // Longitude
          COUNTRIES_SEGMENTS[n_Segments][1] = PApplet.parseFloat(parts[1]); // Latitude

          if (get_first_point == 1){
            pre_X = COUNTRIES_SEGMENTS[n_Segments][0];
            pre_Y = COUNTRIES_SEGMENTS[n_Segments][1];

            get_first_point = 0;
          }
        }
      }

      if (lineSTR.equals("}")) {
        if (n_Segments < MAX_SEGMENTS_NUMBER) {
          n_Segments += 1;

          COUNTRIES_SEGMENTS[n_Segments][0] = pre_X;
          COUNTRIES_SEGMENTS[n_Segments][1] = pre_Y;

          COUNTRIES_INFO[n_Countries][0] = String.valueOf(pre_n_Segments); // First // ??????????
          COUNTRIES_INFO[n_Countries][1] = String.valueOf(n_Segments); // Last // ??????????

          pre_n_Segments = n_Segments;

        }
      }
    }

    COUNTRIES_NUMBER = n_Countries;
    SEGMENTS_NUMBER = n_Segments;

    println("COUNTRIES_NUMBER =", COUNTRIES_NUMBER);
    println("SEGMENTS_NUMBER =", SEGMENTS_NUMBER);
  }

  void LOAD_EARTH_IMAGES () {
    int n = EARTH_IMAGES_Filenames.length;

    EARTH_IMAGES = new PImage [n];

    EARTH_IMAGES_BoundariesX = new float [n][2];
    EARTH_IMAGES_BoundariesY = new float [n][2];

    for (int i = 0; i < EARTH_IMAGES_Filenames.length; i++) {
      String MapFilename = EARTH_IMAGES_Path + "/" + EARTH_IMAGES_Filenames[i];

      String[] Parts = split(EARTH_IMAGES_Filenames[i], '_');

      EARTH_IMAGES_BoundariesX[i][0] = -PApplet.parseFloat(Parts[1]) * 0.001f;
      EARTH_IMAGES_BoundariesY[i][0] =  PApplet.parseFloat(Parts[2]) * 0.001f;
      EARTH_IMAGES_BoundariesX[i][1] = -PApplet.parseFloat(Parts[3]) * 0.001f;
      EARTH_IMAGES_BoundariesY[i][1] =  PApplet.parseFloat(Parts[4]) * 0.001f;

      println("Loading:", MapFilename);

      EARTH_IMAGES[i] = loadImage(MapFilename);

    }
  }

  PImage EARTH_Background_Image;

  boolean EARTH_Background_Update = true;

  void SOLARCHVISION_draw_EARTH () {
    if (EARTH_Background_Update == true) {
      EARTH_Background_Image = create_EARTH_Background();

      EARTH_Background_Update = false;
    }

    image(EARTH_Background_Image, 0, 0, DATA_Viewport_Width, DATA_Viewport_Height);

  }

  int BACKGROUND_TILE_PIXELS = 5; // in pixel

  PImage create_EARTH_Background() {
    PGraphics graphic = createGraphics(PApplet.parseInt(DATA_Viewport_Width), PApplet.parseInt(DATA_Viewport_Height), P2D);

    graphic.beginDraw();

    int n = 0; // First Bitmap Choice

    float EARTH_IMAGES_ScaleX = (EARTH_IMAGES_BoundariesX[n][1] - EARTH_IMAGES_BoundariesX[n][0]) / 360.0f;
    float EARTH_IMAGES_ScaleY = (EARTH_IMAGES_BoundariesY[n][1] - EARTH_IMAGES_BoundariesY[n][0]) / 180.0f;

    float CEN_lon = 0.5f * (EARTH_IMAGES_BoundariesX[n][0] + EARTH_IMAGES_BoundariesX[n][1]);
    float CEN_lat = 0.5f * (EARTH_IMAGES_BoundariesY[n][0] + EARTH_IMAGES_BoundariesY[n][1]);

    int stp_i = BACKGROUND_TILE_PIXELS;
    int stp_j = stp_i;
    for (int i = 0; i < DATA_Viewport_Width; i += stp_i) {
      for (int j = 0; j < DATA_Viewport_Height; j += stp_j) {
        int[][] corners = {{i, j}, {i + stp_i, j}, {i + stp_i, j + stp_j}, {i, j + stp_j}};
        float[][] UV = {{0, 0}, {0, 0}, {0, 0}, {0, 0}};

        for (int k = 0; k < 4; k++)  {
          float x = (corners[k][0] - 0.5f * DATA_Viewport_Width - DATA_Viewport_CenX) / DATA_Viewport_Zoom + 0.5f * DATA_Viewport_Width;
          float y = (corners[k][1] - 0.5f * DATA_Viewport_Height - DATA_Viewport_CenY) / DATA_Viewport_Zoom + 0.5f * DATA_Viewport_Height;

          float ix = gridNx * x / (float) DATA_Viewport_Width;
          float iy = screenYToGridIy(y);

          float[] P = getLonLat(ix, iy);
          float lon = P[0];
          float lat = P[1];

          float u = ((lon - CEN_lon) / EARTH_IMAGES_ScaleX / 360.0f + 0.5f);
          float v = (-(lat - CEN_lat) / EARTH_IMAGES_ScaleY / 180.0f + 0.5f);

          if (u > 1) u %= 1;
          else if (u < 0) u = 1 - (-u % 1);

          if (v > 1) v %= 1;
          else if (v < 0) v = 1 - (-v % 1);

          UV[k][0] = u;
          UV[k][1] = v;
        }

        graphic.beginShape();
        graphic.noStroke();

        int EARTH_BitmapChoice = 0;
        for (int k = 0; k < 4; k++)  {
          float u = UV[k][0];

          // detect points close to Antimeridian
          if ((u > 0.9f) || (u < 0.1f)) { 
            // Second Bitmap Choice
            EARTH_BitmapChoice = 1;
          }
        }

        graphic.texture(EARTH_IMAGES[EARTH_BitmapChoice]);
        int w = EARTH_IMAGES[EARTH_BitmapChoice].width;
        int h = EARTH_IMAGES[EARTH_BitmapChoice].height;

        for (int k = 0; k < 4; k++)  {
          float u = UV[k][0];
          float v = UV[k][1];
          if(EARTH_BitmapChoice == 1) {
            u += 0.5f;
            u %= 1.0f;
          }
          graphic.vertex(corners[k][0], corners[k][1], w * u, h * v);
        }

        graphic.endShape(CLOSE);
      }
    }

    graphic.endDraw();

    return graphic;
  }

  // ForecastHour
  int STUDY_timeBegin = 0;
  int STUDY_timeEnd = 0; //DATA_numTimes - 1;

  // ForecastLayer
  int STUDY_layerBegin = 0;
  int STUDY_layerEnd = 0; //DATA_numLayers - 1;

  // ForecastLevel
  int STUDY_levelBegin = 0;
  int STUDY_levelEnd = 0; //DATA_numLevels - 1;

  // ForecastMember
  int STUDY_memberBegin = 0;
  int STUDY_memberEnd = DATA_numMembers - 1;

  // ForecastStatistic
  int STUDY_statisticBegin = 0;
  {
    //if (DATA_numMembers > 1) STUDY_statisticBegin = STAT_N_M50;
  }
  int STUDY_statisticEnd = STUDY_statisticBegin; //DATA_allStatistics.length - 1;

  float STUDY_X_control;
  float STUDY_Y_control;

  boolean UI_BAR_d_Update = true;

  float UI_BAR_d_tab;

  String[][] UI_BAR_d_Items = {
    {
      "ForecastLayer"
    }
    ,
    {
      "ForecastLevel"
    }
    ,
    {
      "ForecastMember"
    }
    ,
    {
      "ForecastHour"
    }

    ,
    {
      "ForecastStatistic"
    }
  };

  void SOLARCHVISION_draw_window_BAR_d () {
    ///// requires in case hot-keys pressed /////
    ////////////////////////////////////////////
    STUDY_timeBegin = Current_timeID;

    STUDY_layerBegin = Current_layerID;

    STUDY_levelBegin = Current_levelID;

    STUDY_memberBegin = Current_memberID;

    STUDY_statisticBegin = Current_statisticID;
    STUDY_statisticEnd = Current_statisticID;
    ////////////////////////////////////////////

    int SOLARCHVISION_X_clicked = mouseX;
    int SOLARCHVISION_Y_clicked = mouseY;

    if (UI_BAR_d_Update == true) {
      UI_BAR_d_Update = false;

      UI_BAR_d_tab = SOLARCHVISION_D_Pixel / PApplet.parseFloat(UI_BAR_d_Items.length);

      fill(191);
      noStroke();
      rect(0, SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + SOLARCHVISION_C_Pixel, SOLARCHVISION_W_Pixel, SOLARCHVISION_D_Pixel);

      float displayBarHeight = MessageSize;
      float displayBarWidth = SOLARCHVISION_W_Pixel;

      STUDY_X_control = 0.5f * displayBarWidth;
      STUDY_Y_control = SOLARCHVISION_A_Pixel + SOLARCHVISION_B_Pixel + SOLARCHVISION_H_Pixel + SOLARCHVISION_C_Pixel + 0.5f * UI_BAR_d_tab;

      for (int i = 0; i < UI_BAR_d_Items.length; i++) {
        float x1 = STUDY_X_control - 0.5f * displayBarWidth;
        float x2 = STUDY_X_control + 0.5f * displayBarWidth;
        float y1 = STUDY_Y_control - 0.5f * displayBarHeight;
        float y2 = STUDY_Y_control + 0.5f * displayBarHeight;

        fill(127);
        noStroke();
        rect(x1, y1, x2 - x1, y2 - y1);

        textAlign(RIGHT, CENTER);
        stroke(0);
        fill(0);
        textSize(1.25f * MessageSize);

        text(UI_BAR_d_Items[i][0] + ": ", x1, STUDY_Y_control - 0.2f * MessageSize);

        if (UI_BAR_d_Items[i][0].equals("ForecastHour")) {
          if (isInside(SOLARCHVISION_X_clicked, SOLARCHVISION_Y_clicked, x1, y1, x2, y2) == 1) {
            if (mouseButton == LEFT) {
              STUDY_timeBegin = PApplet.parseInt(roundTo(DATA_numTimes * (SOLARCHVISION_X_clicked - x1) / (x2 - x1) - 0.5f, 1));

              DATA_Viewport_Update = true;
            }

            if (mouseButton == RIGHT) {
              STUDY_timeEnd = PApplet.parseInt(roundTo(DATA_numTimes * (SOLARCHVISION_X_clicked - x1) / (x2 - x1) - 0.5f, 1));

              DATA_Viewport_Update = true;
            }

            if (Wheel_Value > 0) {
              STUDY_timeBegin += 1;
              STUDY_timeEnd += 1;

              DATA_Viewport_Update = true;
              Wheel_Value = 0;
            }
            if (Wheel_Value < 0) {
              STUDY_timeBegin -= 1;
              STUDY_timeEnd -= 1;

              DATA_Viewport_Update = true;
              Wheel_Value = 0;
            }

            if (STUDY_timeBegin > DATA_numTimes - 1) STUDY_timeBegin -= DATA_numTimes;
            if (STUDY_timeBegin < 0) STUDY_timeBegin += DATA_numTimes;

            if (STUDY_timeEnd > DATA_numTimes - 1) STUDY_timeEnd -= DATA_numTimes;
            if (STUDY_timeEnd < 0) STUDY_timeEnd += DATA_numTimes;

            Current_timeID = STUDY_timeBegin;
          }

          float x_begin = x1 + (x2 - x1) * (STUDY_timeBegin) / PApplet.parseFloat(DATA_numTimes);
          float x_end = x1 + (x2 - x1) * (STUDY_timeEnd + 1) / PApplet.parseFloat(DATA_numTimes);

          fill(0, 191, 0, 191);
          noStroke();

          if (STUDY_timeBegin <= STUDY_timeEnd) {
            rect(x_begin, y1, x_end - x_begin, y2 - y1);
          }
          else {
            rect(x1, y1, x_end - x1, y2 - y1);
            rect(x_begin, y1, x2 - x_begin, y2 - y1);
          }

          textAlign(CENTER, CENTER);
          stroke(0);
          fill(0);
          textSize(1.25f * MessageSize);

          for (int j = 0; j < DATA_numTimes; j += 1) {
            String txt = nf(j * DATA_ModelStep + DATA_ModelBegin, 0) + ":00";
            text(txt, x1 + (x2 - x1) * (j + 0.5f) / PApplet.parseFloat(DATA_numTimes), STUDY_Y_control - 0.2f * MessageSize);
          }
        }

        if (UI_BAR_d_Items[i][0].equals("ForecastMember")) {
          if (isInside(SOLARCHVISION_X_clicked, SOLARCHVISION_Y_clicked, x1, y1, x2, y2) == 1) {
            if (mouseButton == LEFT) {
              STUDY_memberBegin = PApplet.parseInt(roundTo(DATA_numMembers * (SOLARCHVISION_X_clicked - x1) / (x2 - x1) - 0.5f, 1));

              DATA_Viewport_Update = true;
            }

            if (mouseButton == RIGHT) {
              STUDY_memberEnd = PApplet.parseInt(roundTo(DATA_numMembers * (SOLARCHVISION_X_clicked - x1) / (x2 - x1) - 0.5f, 1));

              DATA_Viewport_Update = true;
            }

            if (Wheel_Value > 0) {
              STUDY_memberBegin += 1;
              STUDY_memberEnd += 1;

              DATA_Viewport_Update = true;
              Wheel_Value = 0;
            }
            if (Wheel_Value < 0) {
              STUDY_memberBegin -= 1;
              STUDY_memberEnd -= 1;

              DATA_Viewport_Update = true;
              Wheel_Value = 0;
            }

            if (STUDY_memberBegin > DATA_numMembers - 1) STUDY_memberBegin -= DATA_numMembers;
            if (STUDY_memberBegin < 0) STUDY_memberBegin += DATA_numMembers;

            if (STUDY_memberEnd > DATA_numMembers - 1) STUDY_memberEnd -= DATA_numMembers;
            if (STUDY_memberEnd < 0) STUDY_memberEnd += DATA_numMembers;

            Current_memberID = STUDY_memberBegin;
          }

          float x_begin = x1 + (x2 - x1) * (STUDY_memberBegin) / PApplet.parseFloat(DATA_numMembers);
          float x_end = x1 + (x2 - x1) * (STUDY_memberEnd + 1) / PApplet.parseFloat(DATA_numMembers);

          fill(0, 191, 0, 191);
          noStroke();

          if (STUDY_memberBegin <= STUDY_memberEnd) {
            rect(x_begin, y1, x_end - x_begin, y2 - y1);
          }
          else {
            rect(x1, y1, x_end - x1, y2 - y1);
            rect(x_begin, y1, x2 - x_begin, y2 - y1);
          }

          textAlign(CENTER, CENTER);
          stroke(0);
          fill(0);
          textSize(1.25f * MessageSize);

          for (int j = 0; j < DATA_numMembers; j += 1) {
            String txt = nf(j, 0);
            text(txt, x1 + (x2 - x1) * (j + 0.5f) / PApplet.parseFloat(DATA_numMembers), STUDY_Y_control - 0.2f * MessageSize);
          }
        }

        if (UI_BAR_d_Items[i][0].equals("ForecastLevel")) {
          if (isInside(SOLARCHVISION_X_clicked, SOLARCHVISION_Y_clicked, x1, y1, x2, y2) == 1) {
            if (mouseButton == LEFT) {
              STUDY_levelBegin = PApplet.parseInt(roundTo(DATA_numLevels * (SOLARCHVISION_X_clicked - x1) / (x2 - x1) - 0.5f, 1));

              DATA_Viewport_Update = true;
            }

            if (mouseButton == RIGHT) {
              STUDY_levelEnd = PApplet.parseInt(roundTo(DATA_numLevels * (SOLARCHVISION_X_clicked - x1) / (x2 - x1) - 0.5f, 1));

              DATA_Viewport_Update = true;
            }

            if (Wheel_Value > 0) {
              STUDY_levelBegin += 1;
              STUDY_levelEnd += 1;

              DATA_Viewport_Update = true;
              Wheel_Value = 0;
            }
            if (Wheel_Value < 0) {
              STUDY_levelBegin -= 1;
              STUDY_levelEnd -= 1;

              DATA_Viewport_Update = true;
              Wheel_Value = 0;
            }

            if (STUDY_levelBegin > DATA_numLevels - 1) STUDY_levelBegin -= DATA_numLevels;
            if (STUDY_levelBegin < 0) STUDY_levelBegin += DATA_numLevels;

            if (STUDY_levelEnd > DATA_numLevels - 1) STUDY_levelEnd -= DATA_numLevels;
            if (STUDY_levelEnd < 0) STUDY_levelEnd += DATA_numLevels;

            Current_levelID = STUDY_levelBegin;

          }

          float x_begin = x1 + (x2 - x1) * (STUDY_levelBegin) / PApplet.parseFloat(DATA_numLevels);
          float x_end = x1 + (x2 - x1) * (STUDY_levelEnd + 1) / PApplet.parseFloat(DATA_numLevels);

          fill(0, 191, 0, 191);
          noStroke();

          if (STUDY_levelBegin <= STUDY_levelEnd) {
            rect(x_begin, y1, x_end - x_begin, y2 - y1);
          }
          else {
            rect(x1, y1, x_end - x1, y2 - y1);
            rect(x_begin, y1, x2 - x_begin, y2 - y1);
          }

          textAlign(CENTER, CENTER);
          stroke(0);
          fill(0);
          textSize(1.25f * MessageSize);

          for (int j = 0; j < DATA_numLevels; j += 1) {
            String txt = "Level " + nf(j, 0);
            text(txt, x1 + (x2 - x1) * (j + 0.5f) / PApplet.parseFloat(DATA_numLevels), STUDY_Y_control - 0.2f * MessageSize);
          }
        }

        if (UI_BAR_d_Items[i][0].equals("ForecastLayer")) {
          if (isInside(SOLARCHVISION_X_clicked, SOLARCHVISION_Y_clicked, x1, y1, x2, y2) == 1) {
            if (mouseButton == LEFT) {
              STUDY_layerBegin = PApplet.parseInt(roundTo(DATA_numLayers * (SOLARCHVISION_X_clicked - x1) / (x2 - x1) - 0.5f, 1));

              DATA_Viewport_Update = true;
            }

            if (mouseButton == RIGHT) {
              STUDY_layerEnd = PApplet.parseInt(roundTo(DATA_numLayers * (SOLARCHVISION_X_clicked - x1) / (x2 - x1) - 0.5f, 1));

              DATA_Viewport_Update = true;
            }

            if (Wheel_Value > 0) {
              STUDY_layerBegin += 1;
              STUDY_layerEnd += 1;

              DATA_Viewport_Update = true;
              Wheel_Value = 0;
            }
            if (Wheel_Value < 0) {
              STUDY_layerBegin -= 1;
              STUDY_layerEnd -= 1;

              DATA_Viewport_Update = true;
              Wheel_Value = 0;
            }

            if (STUDY_layerBegin > DATA_numLayers - 1) STUDY_layerBegin -= DATA_numLayers;
            if (STUDY_layerBegin < 0) STUDY_layerBegin += DATA_numLayers;

            if (STUDY_layerEnd > DATA_numLayers - 1) STUDY_layerEnd -= DATA_numLayers;
            if (STUDY_layerEnd < 0) STUDY_layerEnd += DATA_numLayers;

            Current_layerID = STUDY_layerBegin;
            STUDY_layerEnd = STUDY_layerBegin; // <<<<<<<<<<<<<<<<<< force it to only use one!
          }

          float x_begin = x1 + (x2 - x1) * (STUDY_layerBegin) / PApplet.parseFloat(DATA_numLayers);
          float x_end = x1 + (x2 - x1) * (STUDY_layerEnd + 1) / PApplet.parseFloat(DATA_numLayers);

          fill(0, 191, 0, 191);
          noStroke();

          if (STUDY_layerBegin <= STUDY_layerEnd) {
            rect(x_begin, y1, x_end - x_begin, y2 - y1);
          }
          else {
            rect(x1, y1, x_end - x1, y2 - y1);
            rect(x_begin, y1, x2 - x_begin, y2 - y1);
          }

          textAlign(CENTER, CENTER);
          stroke(0);
          fill(0);
          textSize(1.25f * MessageSize);

          for (int j = 0; j < DATA_numLayers; j += 1) {
            String txt = DATA_ParameterLevel[DATA_allLayers[j]][DATA_allLevels[Current_levelID]];
            text(txt, x1 + (x2 - x1) * (j + 0.5f) / PApplet.parseFloat(DATA_numLayers), STUDY_Y_control - 0.2f * MessageSize);
          }
        }

        if (UI_BAR_d_Items[i][0].equals("ForecastStatistic")) {
          if (isInside(SOLARCHVISION_X_clicked, SOLARCHVISION_Y_clicked, x1, y1, x2, y2) == 1) {
            if (mouseButton == LEFT) {
              STUDY_statisticBegin = PApplet.parseInt(roundTo(DATA_allStatistics.length * (SOLARCHVISION_X_clicked - x1) / (x2 - x1) - 0.5f, 1));

              DATA_Viewport_Update = true;
            }

            if (mouseButton == RIGHT) {
              STUDY_statisticEnd = PApplet.parseInt(roundTo(DATA_allStatistics.length * (SOLARCHVISION_X_clicked - x1) / (x2 - x1) - 0.5f, 1));

              DATA_Viewport_Update = true;
            }

            if (Wheel_Value > 0) {
              STUDY_statisticBegin += 1;
              STUDY_statisticEnd += 1;

              DATA_Viewport_Update = true;
              Wheel_Value = 0;
            }
            if (Wheel_Value < 0) {
              STUDY_statisticBegin -= 1;
              STUDY_statisticEnd -= 1;

              DATA_Viewport_Update = true;
              Wheel_Value = 0;
            }

            if (STUDY_statisticBegin > DATA_allStatistics.length - 1) STUDY_statisticBegin -= DATA_allStatistics.length;
            if (STUDY_statisticBegin < 0) STUDY_statisticBegin += DATA_allStatistics.length;

            if (STUDY_statisticEnd > DATA_allStatistics.length - 1) STUDY_statisticEnd -= DATA_allStatistics.length;
            if (STUDY_statisticEnd < 0) STUDY_statisticEnd += DATA_allStatistics.length;

            Current_statisticID = STUDY_statisticBegin;
            STUDY_statisticEnd = STUDY_statisticBegin; // <<<<<<<<<<<<<<<<<< force it to only use one!

          }

          float x_begin = x1 + (x2 - x1) * (STUDY_statisticBegin) / PApplet.parseFloat(DATA_allStatistics.length);
          float x_end = x1 + (x2 - x1) * (STUDY_statisticEnd + 1) / PApplet.parseFloat(DATA_allStatistics.length);

          fill(0, 191, 0, 191);
          noStroke();

          if (STUDY_statisticBegin <= STUDY_statisticEnd) {
            rect(x_begin, y1, x_end - x_begin, y2 - y1);
          }
          else {
            rect(x1, y1, x_end - x1, y2 - y1);
            rect(x_begin, y1, x2 - x_begin, y2 - y1);
          }

          textAlign(CENTER, CENTER);
          stroke(0);
          fill(0);
          textSize(1.25f * MessageSize);

          for (int j = 0; j < DATA_allStatistics.length; j += 1) {
            String txt = STAT_N_Title[DATA_allStatistics[j]];
            text(txt, x1 + (x2 - x1) * (j + 0.5f) / PApplet.parseFloat(DATA_allStatistics.length), STUDY_Y_control - 0.2f * MessageSize);
          }
        }

        STUDY_Y_control += UI_BAR_d_tab;
      }

      SOLARCHVISION_X_clicked = -1;
      SOLARCHVISION_Y_clicked = -1;
    }
  }

  float[] SOLARCHVISION_NORMAL (float[] _values) {
    float[] weight_array = {
      0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    };
    float[] return_array = {
      0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0
    };

    int NV = 0; // the number of values without counting undefined values
    float _weight = 0;

    _values = sort(_values);
    for (int i = 0; i < _values.length; i += 1) {
      if (is_undefined_FLOAT(_values[i]) == false) NV += 1;
    }

    if (NV > 0) {
      for (int i = 0; i < NV; i += 1) {
        if (is_undefined_FLOAT(_values[i]) == false) {
          _weight = 1;
          weight_array[STAT_N_Ave] += _weight;
          return_array[STAT_N_Ave] += _values[i];

          _weight = (0.5f * (NV + 1)) - abs((0.5f * (NV + 1)) - (i + 1));
          weight_array[STAT_N_Middle] += _weight;
          return_array[STAT_N_Middle] += _values[i] * _weight;

          _weight = (i + 1);
          weight_array[STAT_N_MidHigh] += _weight;
          return_array[STAT_N_MidHigh] += _values[i] * _weight;

          _weight = (NV + 1 - i);
          weight_array[STAT_N_MidLow] += _weight;
          return_array[STAT_N_MidLow] += _values[i] * _weight;
        }
      }

      return_array[STAT_N_Ave] /= weight_array[STAT_N_Ave];
      return_array[STAT_N_Middle] /= weight_array[STAT_N_Middle];
      return_array[STAT_N_MidHigh] /= weight_array[STAT_N_MidHigh];
      return_array[STAT_N_MidLow] /= weight_array[STAT_N_MidLow];

      return_array[STAT_N_Max] = _values[(NV - 1)];
      return_array[STAT_N_Min] = _values[0];

      if (abs(return_array[STAT_N_Min] - return_array[STAT_N_Middle]) > abs(return_array[STAT_N_Max] - return_array[STAT_N_Middle])) {
        return_array[STAT_N_SpecialMention] = return_array[STAT_N_Min];
      }
      else {
        return_array[STAT_N_SpecialMention] = return_array[STAT_N_Max];
      }

      if ((NV % 2) == 1) {
        return_array[STAT_N_M50] = _values[(floor(NV / 2))];
      } else {
        return_array[STAT_N_M50] = 0.5f * (_values[(floor(NV / 2))] + _values[(floor(NV / 2) - 1)]);
      }

      int q;

      q = PApplet.parseInt(roundTo((NV * 0.75f), 1));
      if (q > NV - 1) q = NV - 1;
      return_array[STAT_N_M75] = _values[q];

      q = PApplet.parseInt(roundTo((NV * 0.25f), 1));
      if (q < 0) q = 0;
      return_array[STAT_N_M25] = _values[q];
    } else {
      for (int i = 0; i < return_array.length; i += 1) {
        return_array[i] = FLOAT_undefined;
      }
    }

    return return_array;
  }

  boolean isAccumulativeLayer (int layerID) {
    if ((DATA_allLayers[layerID] == LAYER_precipitation) ||
        (DATA_allLayers[layerID] == LAYER_rain) ||
        (DATA_allLayers[layerID] == LAYER_freezingrain) ||
        (DATA_allLayers[layerID] == LAYER_icepellets) ||
        (DATA_allLayers[layerID] == LAYER_snow)) {
      return true;
    }

    if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("CMC")) {
      if ((DATA_allLayers[layerID] == LAYER_solardownshort) ||
          (DATA_allLayers[layerID] == LAYER_solardownlong) ||
          (DATA_allLayers[layerID] == LAYER_solarcomingshort) ||
          (DATA_allLayers[layerID] == LAYER_solarabsrbdshort) ||
          (DATA_allLayers[layerID] == LAYER_solarabsrbdlong)) {
        return true;
      }

      // GEPS/REPS (ensemble products) don't compute surface flux or
      // TOA-radiation diagnostics at hour 0 (the raw ensemble IC, before
      // any model integration has elapsed to average over) - all first
      // appear at PT003H. The deterministic domains (GDPS/RDPS/HRDPS) DO
      // publish real hour-0 data for SHTFL/LHTFL (GDPS's own
      // ULWRF_NTAtm is hourly too, see the PT000H/PT001H/PT002H checks
      // above), so this is scoped to GEPS/REPS only, not a blanket CMC
      // rule - a blanket rule would zero-fill real data on those 3
      // domains instead of fetching it. solaruplong is REPS-only here
      // since GEPS doesn't request it at all (GEPS publishes no
      // TOA-level radiation field, period - see its own per-layer
      // override block above).
      if ((DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("GEPS")) ||
          (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS"))) {
        if ((DATA_allLayers[layerID] == LAYER_surfsensibleheat) ||
            (DATA_allLayers[layerID] == LAYER_surflatentheat)) {
          return true;
        }
      }

      if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01].equals("REPS")) {
        if (DATA_allLayers[layerID] == LAYER_solaruplong) {
          return true;
        }
      }
    }

    // Same pattern as the CMC block above, now on NOAA too. GFS's full
    // pgrb2 product at f000 (the analysis hour, before any forecast
    // integration has elapsed to average a flux over) is missing DSWRF,
    // DLWRF, SHTFL, LHTFL and ULWRF entirely - the same
    // "averaged/accumulated field absent at analysis time" shape as
    // APCP (the pre-existing precipitation layer) and the CMC/GEPS/REPS
    // cases above. Not scoped to one domain: this is a property of the
    // field category on NOAA's output in general, not a single
    // product's quirk (unlike cloudcover below, which stays unfixed -
    // see GEFS.txt). solarupshort (USWRF) is included even though GEFS
    // itself never requests it (no TOA USWRF there at all, see
    // GEFS.txt) - GFS/HRRR do request it and share the same f000 gap.
    if (DATA_allDomains[Current_domainID][DOMAIN_PROPERTY02].equals("NOAA")) {
      if ((DATA_allLayers[layerID] == LAYER_solardownshort) ||
          (DATA_allLayers[layerID] == LAYER_solardownlong) ||
          (DATA_allLayers[layerID] == LAYER_surfsensibleheat) ||
          (DATA_allLayers[layerID] == LAYER_surflatentheat) ||
          (DATA_allLayers[layerID] == LAYER_solaruplong) ||
          (DATA_allLayers[layerID] == LAYER_solarupshort)) {
        return true;
      }
    }

    return false;

  }

  int gridTypeOfProjection = 0;

  int gridNx = 0;
  int gridNy = 0;

  float gridLa1 = -90;
  float gridLo1 = -180;
  float gridLa2 = 90;
  float gridLo2 = 180;

  float gridLaD = 0;
  float gridLoV = 0;
  float gridDx = 1;
  float gridDy = 1;

  float gridFirstLatIn = 0;
  float gridSecondLatIn = 0;
  float gridSouthLat = 0;
  float gridSouthLon = 0;
  float gridRotation = 0;

  int gridPCF = 0;

  // Section 3 "Resolution and component flags" byte for the most recently decoded
  // message. Bit 5 (0-indexed from the left, i.e. Flag_BitNumbers.substring(4,5))
  // tells us whether the decoded u/v wind components are already earth-relative
  // ("0": relative to easterly/northerly directions) or still grid-relative
  // ("1": relative to the grid's own x/y axes, which only line up with true
  // east/north when TypeOfProjection == 0, plain lat-lon). We read this per
  // message rather than assuming it from the domain name, since the empirical
  // GEPS/HRDPS checks showed the domain name is not a reliable predictor.
  int gridResolutionAndComponentFlags = 0;

  int gridScanX = 0;
  int gridScanY = 0;

  // Raw Section 3 "Scanning mode" byte (before it's reduced to the derived
  // gridScanX/gridScanY 0/1 bits) and the Section 5 "Data representation
  // template number" (0/2/3 = simple/complex packing, 40 = JPEG2000,
  // 41 = PNG, 42 = CCSDS) for the most recently decoded message. Logged
  // alongside the wind diagnostic because the x-axis scan-direction
  // row-reversal that normalizes decoded values onto a canonical
  // west-to-east ix ordering (see the ScanningMode handling right before
  // DataValues gets populated) only runs inside the simple/complex-packing
  // (0/2/3) branch - the JPEG2000/PNG/CCSDS branches (40/41/42) never
  // apply it. If a domain uses one of those templates with a non-default
  // scan mode, its decoded grid could be mirrored or row-order-flipped
  // relative to what getLonLat (and the La1/Lo1/La2/Lo2 interpolation for
  // plain lat-lon grids) assumes, without ever being caught by the
  // u/v-rotation fix, which only corrects wind-vector frame, not grid
  // indexing. Read per message, never assumed from the domain name.
  int gridScanningModeRaw = 0;
  int gridDataRepresentationTemplateNumber = 0;

  int[][][][] gridYear = new int[DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];
  int[][][][] gridMonth = new int[DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];
  int[][][][] gridDay = new int[DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];
  int[][][][] gridHour = new int[DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];
  int[][][][] gridMinute = new int[DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];
  int[][][][] gridSecond = new int[DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];

  float[][][][] gridForecastConvertedTime = new float[DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];

  String[][][][] allDataTitles = new String [DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];

  // Real ensemble member id, read out of each GRIB2 message's own Section 4
  // Template 4.1 "Perturbation number" octet (see GRIB2CLASS.PerturbationNumber
  // / readGrib2Members). -1 means it wasn't parsed (not an ensemble template,
  // or the message was read from a non-GRIB2 source such as a cached .txt
  // grid) - the XML export falls back to the member loop index in that case.
  int[][][][] allDataMembers = new int [DATA_numTimes][DATA_numLayers][DATA_numLevels][DATA_numMembers];

  String[][] allParameterNamesAndUnits = new String [DATA_numLayers][DATA_numLevels];

  // Raw GRIB2 identity codes behind each layer/level slot's decoded
  // values, retained for the XML point-sample export (not otherwise
  // read anywhere - allParameterNamesAndUnits above is the existing,
  // human-readable sibling of these). Composite "param" id for a
  // slot is "discipline|category|paramNumber|surfaceType".
  int[][] allParameterDiscipline   = new int [DATA_numLayers][DATA_numLevels];
  int[][] allParameterCategory     = new int [DATA_numLayers][DATA_numLevels];
  int[][] allParameterNumber       = new int [DATA_numLayers][DATA_numLevels];
  int[][] allParameterSurfaceType  = new int [DATA_numLayers][DATA_numLevels];

  // Consecutive forecast-hour fetch failures for each (layer, level)
  // pair, used only for optional ("layers+=?name") layers - once a
  // pair hits DATA_OptionalGiveup in a row, DOWNLOAD_DATA_GRID stops
  // attempting it for the rest of this run (search
  // DATA_consecutiveFailures in DOWNLOAD_DATA_GRID). Reset to 0 for
  // every slot each time this object is (re)built, i.e. once per
  // domain run, same lifetime as allParameterNamesAndUnits above.
  // Added 2026-12-06.
  int[][] DATA_consecutiveFailures = new int [DATA_numLayers][DATA_numLevels];


  String[][] CalendarMONTH = {
      {"January", "janvier"},
      {"February", "février"},
      {"March", "mars"},
      {"April", "avril"},
      {"May", "mai"},
      {"June", "juin"},
      {"July", "juillet"},
      {"August", "août"},
      {"September", "septembre"},
      {"October", "octobre"},
      {"November", "novembre"},
      {"December", "décembre"}
  };

  int CalendarLength[] = {
    31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31
  };

  int Convert2Date (int _MONTH, int _DAY) {
    int k = 0;
    for (int i = 0; i < (_MONTH - 1); i += 1) {
      for (int j = 0; j < CalendarLength[i]; j += 1) {
        k += 1;
        if (k == 365) k = 0;
      }
    }
    k += _DAY - 1;

    k = k % 365;
    return k;
  }

  static int debug = 0;

  static void _print() {
    if (debug > 0) print();
  }

  static void _print(byte what) {
    if (debug > 0) print(what);
  }

  static void _print(boolean what) {
    if (debug > 0) print(what);
  }

  static void _print(int what) {
    if (debug > 0) print(what);
  }

  static void _print(long what) {
    if (debug > 0) print(what);
  }

  static void _print(float what) {
    if (debug > 0) print(what);
  }

  static void _print(double what) {
    if (debug > 0) print(what);
  }

  static void _print(String what) {
    if (debug > 0) print(what);
  }

  static void _print(Object... variables) {
    if (debug > 0) print(variables);
  }


  static void _println() {
    if (debug > 0) println();
  }

  static void _println(byte what) {
    if (debug > 0) println(what);
  }

  static void _println(boolean what) {
    if (debug > 0) println(what);
  }

  static void _println(int what) {
    if (debug > 0) println(what);
  }

  static void _println(long what) {
    if (debug > 0) println(what);
  }

  static void _println(float what) {
    if (debug > 0) println(what);
  }

  static void _println(double what) {
    if (debug > 0) println(what);
  }

  static void _println(String what) {
    if (debug > 0) println(what);
  }

  static void _println(Object... variables) {
    if (debug > 0) println(variables);
  }

  // ============================================================
  // XML point-sample export (grib2_solarchvision/solarchvision_bim
  // multi-model export schema). Wired to auto=XML and the
  // xml-export.yml GitHub Actions job matrix.
  //
  // Root: <grib2_solarchvision name="..." latitude="..." longitude="...">
  //   one file per stationAndNearbyPoints+= location (see exportRunSamplesXML) - the
  //   root's own name/latitude/longitude are that location's.
  //   <head>
  //     <parameter id="discipline|category|paramNumber|surfaceType"
  //                name="..." unit="..."/> (one per distinct
  //                layer/level actually present; id is assumed unique
  //                per parameter - see the seenParamIds check below)
  //     <model id="..." center_id="..." center="..."/> (one per
  //            model_id/domain referenced by a <sample> below -
  //            center_id/center are the GRIB2-decoded originating
  //            centre id/name, see buildModelLegendXML)
  //   </head>
  //   <body>
  //     <sample param="..." forecast_hour="..." valid_time="..."
  //             lon="..." lat="..." dist_km="..." dist_ring="..."
  //             [dist_angle="..."] [snapped="true"]
  //             model_id="..." run_time="..." [member="..."]>value</sample>
  //   </body>
  //
  // snapped appears only on a dist_ring="0" sample, only when the
  // requested station landed within GRID_SNAP_EPSILON_KM of an actual
  // grid vertex. Otherwise that sample's value is the bilinear
  // interpolation of the 4 surrounding vertices (ordinary fields); for a
  // categorical field, whichever of those 4 is closest, since a code
  // number has no in-between to interpolate (see
  // isCategoricalParameter/buildNearestRing0SampleXML); or for a
  // circular/angular field like wind direction, the circular mean of
  // those 4 rather than their arithmetic mean, since 0 and 360 are the
  // same heading (see isCircularDirectionParameter/
  // Grib2Geodesy.bilinearCircularMeanDeg). See exportRunSamplesXML.
  //
  // dist_angle is present only on dist_ring="1"/"2" samples (never
  // ring0, whose distance is ~0). It's the TRUE compass bearing (0-360,
  // clockwise from north) from the requested station to where that
  // sample's grid vertex actually landed, computed purely from lon/lat
  // so it's correct regardless of the source grid's own projection. See
  // bearingBetween.
  //
  // windspd/winddir (param category 2, numbers 1/0) are always
  // earth-relative by construction - this decoder rotates grid-relative
  // windU/windV into earth-relative components itself (see
  // windVectorsAreGridRelative, gridRelativeToEarthRelativeWind) before
  // computing windspd/winddir, based per-message on Section 3's own
  // "resolution and component flags" bit, never assumed from the
  // model/domain name.
  // ============================================================

  float Sample_StationLon = 0;
  float Sample_StationLat = 0;

  // XML - see Grib2XmlUtil, a separate, dependency-free file that
  // actually implements this now.
  String xmlEscape (String s) {
    return Grib2XmlUtil.xmlEscape(s);
  }

  // DATE/TIME FORMATTING - see Grib2TimeFormat, a separate, dependency-free
  // file that actually implements this now. Kept as same-named/
  // same-signature instance methods here so every existing call site is
  // unchanged - see AppDelegatesToCodecTest.
  String formatYYYYMMDDHH (int y, int mo, int d, int h) {
    return Grib2TimeFormat.formatYYYYMMDDHH(y, mo, d, h);
  }

  String runTimeString () {
    return Grib2TimeFormat.formatYYYYMMDDHH(DATA_ModelYear, DATA_ModelMonth, DATA_ModelDay, DATA_ModelRun);
  }

  int forecastHourForTimeID (int timeID) {
    return DATA_ModelBegin + timeID * DATA_ModelStep;
  }

  String validTimeString (int forecastHour) {
    return Grib2TimeFormat.validTimeString(DATA_ModelYear, DATA_ModelMonth, DATA_ModelDay, DATA_ModelRun, forecastHour);
  }

  // Composite "param" id shared by the header legend entry and every
  // sample that references it.
  String parameterCompositeId (int layerID, int levelID) {
    return allParameterDiscipline[layerID][levelID] + "|" +
           allParameterCategory[layerID][levelID] + "|" +
           allParameterNumber[layerID][levelID] + "|" +
           allParameterSurfaceType[layerID][levelID];
  }

  // Builds one <parameter> legend line. allParameterNamesAndUnits
  // slots follow the existing on-screen "Name(unit)" convention
  // (e.g. "Temperature(C)"); split that back into name/unit here.
  String buildParameterLegendXML (int layerID, int levelID) {
    String nameAndUnit = allParameterNamesAndUnits[layerID][levelID];
    String[] nameUnit = Grib2XmlUtil.splitNameAndUnit(nameAndUnit);

    return "    <parameter id=\"" + parameterCompositeId(layerID, levelID) +
           "\" name=\"" + xmlEscape(nameUnit[0]) +
           "\" unit=\"" + xmlEscape(nameUnit[1]) + "\"/>";
  }

  // WMO Table C-1's own text for GRIB2 Section 1's originating centre
  // id 54 is just "Montreal (RSMC)" - a city and a role designation,
  // not the organization's name - unlike every other centre id
  // actually used by this export (7, 98), which already read as
  // "Organization Name (ABBREVIATION)". This keeps that one id's
  // legend entry consistent with the rest rather than leaving the
  // table's own gap exposed in the XML export.
  String xmlCentreName (int centreId, String wmoTableName) {
    if (centreId == 54) return "Canadian Meteorological Centre (CMC)";
    return wmoTableName;
  }

  // Builds the one <model> legend line for the domain currently being
  // exported (one call to exportRunSamplesXML always covers exactly
  // one domain). dataCentreID/dataCentre are populated during decode,
  // straight from GRIB2 Section 1's "Identification of originating/
  // generating centre" octet (see GRIB2CLASS.IdentificationOfCentre),
  // not the friendlier CMC/NOAA/ECMWF strings used for the on-screen
  // attribution text elsewhere, which are keyed off each domain's own
  // DOMAIN_PROPERTY02 config label rather than anything decoded from
  // the file itself.
  String buildModelLegendXML () {
    return "    <model id=\"" + xmlEscape(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01]) +
           "\" center_id=\"" + dataCentreID +
           "\" center=\"" + xmlEscape(xmlCentreName(dataCentreID, dataCentre)) + "\"/>";
  }

  // Great-circle destination point: given a start lon/lat, a bearing
  // (degrees clockwise from north) and a distance in km, returns the
  // [lon, lat] reached. Used for ring2's 8 circle points, which are
  // placed at the actual requested km distance - independent of grid
  // spacing or projection, unlike ring1 (grid-index neighbors).
  float[] destinationPoint (float lon1, float lat1, float bearingDeg, float distanceKm) {
    return Grib2Geodesy.destinationPointF32(lon1, lat1, bearingDeg, distanceKm);
  }

  // Forward azimuth (compass bearing, 0-360 clockwise from true north)
  // from one lon/lat to another - the geometric inverse of
  // destinationPoint. Used for the XML "dist_angle" attribute: the
  // TRUE bearing from the requested station to where a ring1/ring2
  // sample's grid vertex actually landed (not the bearing it may have
  // been originally constructed at - ring2's vertex is snapped to its
  // nearest grid cell after destinationPoint picks the exact-km point,
  // ring1 has no "requested" bearing at all), consistent with dist_km
  // already reporting the true distance to that same landed vertex.
  // Never computed for ring0 - see buildSampleXML/buildInterpolatedSampleXML.
  float bearingBetween (float lon1, float lat1, float lon2, float lat2) {
    return Grib2Geodesy.bearingBetweenF32(lon1, lat1, lon2, lat2);
  }

  // Samples one grid point's already-decoded, already-unit-converted
  // value and formats it as one self-contained <sample> element.
  // Returns null if the point falls outside the grid or the value is
  // undefined there (e.g. a bitmap-masked land/sea point), so the
  // caller just skips it. snapped is only ever true for a ring0 point
  // that landed within GRID_SNAP_EPSILON_KM of the requested station -
  // see exportRunSamplesXML.
  // The XML "member" attribute itself is always the file-order loop
  // index (memberID) now, at both call sites below - not this value.
  // Some centers don't reliably encode Section 4 Template 4.1/4.11's own
  // "Perturbation number" octet, a layer whose ensemble template this
  // decoder doesn't parse that octet for (e.g. the chemical-constituent/
  // aerosol templates 4.41/4.43/4.45/4.47 - see the comment above where
  // PerturbationNumber is parsed), and a layer that's derived in
  // post-processing rather than decoded from its own GRIB2 message
  // (e.g. windspd/winddir - see DOWNLOAD_DATA_GRID) never gets this
  // slot populated at all, so it silently reads back as Java's int
  // default of 0 - indistinguishable from a genuinely parsed member
  // 0 - rather than a clear "unset". Loop order is what's actually
  // exported, but this is kept and logged under DEBUG=1 (see
  // GRIB2CLASS.PerturbationNumber / allDataMembers) so a mismatch
  // between the two is still visible when investigating, instead of
  // silently discarding the decoded value.
  int decodedMemberNumber (int timeID, int layerID, int levelID, int memberID) {
    int parsed = allDataMembers[timeID][layerID][levelID][memberID];
    int decoded = (parsed >= 0) ? parsed : memberID;
    if (decoded != memberID) {
      _println("decodedMemberNumber: loop member " + memberID + " vs decoded " + decoded +
        " (timeID=" + timeID + ", layerID=" + layerID + ", levelID=" + levelID + ")");
    }
    return decoded;
  }

  String buildSampleXML (
    int timeID, int layerID, int levelID, int memberID,
    int ix, int iy, int distRing, boolean isEnsemble, boolean snapped
  ) {
    if ((ix < 0) || (ix >= gridNx) || (iy < 0) || (iy >= gridNy)) return null;

    int q = iy * gridNx + ix;
    float value = allDataValues[timeID][layerID][levelID][memberID][q];
    if (is_undefined_FLOAT(value)) return null;

    float[] gridLonLat = getLonLat((float) ix, (float) iy);
    float gridLon = gridLonLat[0];
    float gridLat = gridLonLat[1];

    float distKm = dist_lon_lat(Sample_StationLon, Sample_StationLat, gridLon, gridLat);

    int forecastHour = forecastHourForTimeID(timeID);

    StringBuilder s = new StringBuilder();
    s.append("    <sample");
    s.append(" param=\"").append(parameterCompositeId(layerID, levelID)).append("\"");
    s.append(" forecast_hour=\"").append(forecastHour).append("\"");
    s.append(" valid_time=\"").append(validTimeString(forecastHour)).append("\"");
    s.append(" lon=\"").append(String.format("%.7f", gridLon)).append("\"");
    s.append(" lat=\"").append(String.format("%.7f", gridLat)).append("\"");
    s.append(" dist_km=\"").append(String.format("%.3f", distKm)).append("\"");
    s.append(" dist_ring=\"").append(distRing).append("\"");
    if (distRing > 0) { // ring0's distance is ~0 - no meaningful bearing to report there
      float distAngle = bearingBetween(Sample_StationLon, Sample_StationLat, gridLon, gridLat);
      s.append(" dist_angle=\"").append(String.format("%.1f", distAngle)).append("\"");
    }
    if (snapped) {
      s.append(" snapped=\"true\"");
    }
    // data_center_id moved to the <model> legend line in <head> - see
    // buildModelLegendXML - since it's a function of model_id alone,
    // not of the individual sample; model_id below is still what a
    // consumer looks it up by.
    s.append(" model_id=\"").append(xmlEscape(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01])).append("\"");
    s.append(" run_time=\"").append(runTimeString()).append("\"");
    if (isEnsemble) {
      decodedMemberNumber(timeID, layerID, levelID, memberID); // DEBUG=1 only - see decodedMemberNumber's own comment
      s.append(" member=\"").append(memberID).append("\"");
    }
    s.append(">").append(String.format("%.2f", value)).append("</sample>");

    return s.toString();
  }

  // Bilinearly interpolates the 4 grid vertices surrounding a
  // requested station point and returns one <sample> representing the
  // value AT that exact point (lon/lat on the sample are the
  // requested station's own coordinates, not a grid vertex; dist_km is
  // always 0 by construction). Returns null if any of the 4 corners
  // falls outside the grid or is undefined there - interpolating
  // across a mask boundary (e.g. a land/sea edge) isn't attempted,
  // same policy as a single undefined point elsewhere in this file.
  // Only called when the station did NOT land within
  // GRID_SNAP_EPSILON_KM of a grid vertex - see exportRunSamplesXML.
  // circular selects the interpolation formula, not just a label on the
  // output: a circular field (wind/wave/current direction - see
  // isCircularDirectionParameter) is blended by Grib2Geodesy's
  // circular-mean formula (converts each corner to a unit vector first),
  // because 0 and 360 are the same heading and the ordinary bilinear
  // blend below would get the wraparound case backwards (see that
  // method's own comment for the worked example). Every other field
  // (temperature, pressure, ...) uses the ordinary blend, unchanged from
  // before circular existed as a parameter.
  String buildInterpolatedSampleXML (
    int timeID, int layerID, int levelID, int memberID,
    int ix0, int iy0, float fracX, float fracY,
    float stationLon, float stationLat, boolean isEnsemble, boolean circular
  ) {
    int ix1 = ix0 + 1;
    int iy1 = iy0 + 1;

    if ((ix0 < 0) || (ix1 >= gridNx) || (iy0 < 0) || (iy1 >= gridNy)) return null;

    float[] values = allDataValues[timeID][layerID][levelID][memberID];
    float v00 = values[iy0 * gridNx + ix0];
    float v10 = values[iy0 * gridNx + ix1];
    float v01 = values[iy1 * gridNx + ix0];
    float v11 = values[iy1 * gridNx + ix1];

    if (is_undefined_FLOAT(v00) || is_undefined_FLOAT(v10) ||
        is_undefined_FLOAT(v01) || is_undefined_FLOAT(v11)) return null;

    float value = circular ?
      Grib2Geodesy.bilinearCircularMeanDegF32(v00, v10, v01, v11, fracX, fracY) :
      (v00 * (1 - fracX) * (1 - fracY) +
       v10 * fracX       * (1 - fracY) +
       v01 * (1 - fracX) * fracY +
       v11 * fracX       * fracY);

    int forecastHour = forecastHourForTimeID(timeID);

    StringBuilder s = new StringBuilder();
    s.append("    <sample");
    s.append(" param=\"").append(parameterCompositeId(layerID, levelID)).append("\"");
    s.append(" forecast_hour=\"").append(forecastHour).append("\"");
    s.append(" valid_time=\"").append(validTimeString(forecastHour)).append("\"");
    s.append(" lon=\"").append(String.format("%.7f", stationLon)).append("\"");
    s.append(" lat=\"").append(String.format("%.7f", stationLat)).append("\"");
    s.append(" dist_km=\"").append(String.format("%.3f", 0.0)).append("\"");
    s.append(" dist_ring=\"0\"");
    // data_center_id moved to the <model> legend line in <head> - see
    // buildModelLegendXML - since it's a function of model_id alone,
    // not of the individual sample; model_id below is still what a
    // consumer looks it up by.
    s.append(" model_id=\"").append(xmlEscape(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01])).append("\"");
    s.append(" run_time=\"").append(runTimeString()).append("\"");
    if (isEnsemble) {
      decodedMemberNumber(timeID, layerID, levelID, memberID); // DEBUG=1 only - see decodedMemberNumber's own comment
      s.append(" member=\"").append(memberID).append("\"");
    }
    s.append(">").append(String.format("%.2f", value)).append("</sample>");

    return s.toString();
  }

  // Is this layer/level a categorical field (a GRIB2 code-table-numbered
  // parameter with no physical "in-between", e.g. a precipitation-type
  // flag) rather than an ordinary physical one? See
  // Grib2XmlUtil.isCategoricalUnit, which does the actual check (and is
  // where it's unit-tested - this is just wired to this class's own
  // allParameterNamesAndUnits/splitNameAndUnit).
  boolean isCategoricalParameter (int layerID, int levelID) {
    String nameAndUnit = allParameterNamesAndUnits[layerID][levelID];
    if (nameAndUnit == null) return false;
    String unit = Grib2XmlUtil.splitNameAndUnit(nameAndUnit)[1];
    return Grib2XmlUtil.isCategoricalUnit(unit);
  }

  // Is this layer/level a circular/angular field (wind direction, wave
  // direction, current direction, ...) whose dist_ring="0" sample must be
  // interpolated by circular mean (Grib2Geodesy.bilinearCircularMeanDeg)
  // rather than by buildInterpolatedSampleXML's ordinary bilinear blend?
  // allDataValues for WindDir_layerID specifically is populated the same
  // way as any other (physical) layer's own grid - see the "Post-
  // processing wind data" block above, which writes WIND_DIR = the
  // meteorological "blowing FROM" angle, 0-360 - so without this,
  // exportRunSamplesXML's ring0 would otherwise bilinearly blend it
  // exactly like temperature or pressure, silently getting the 0/360
  // wraparound backwards. See Grib2XmlUtil.isCircularDirectionNameAndUnit,
  // which does the actual check (and is where it's unit-tested).
  boolean isCircularDirectionParameter (int layerID, int levelID) {
    String nameAndUnit = allParameterNamesAndUnits[layerID][levelID];
    if (nameAndUnit == null) return false;
    return Grib2XmlUtil.isCircularDirectionNameAndUnit(nameAndUnit);
  }

  // Like buildInterpolatedSampleXML, but for a categorical field (see
  // isCategoricalParameter above): instead of bilinearly blending the 4
  // corners surrounding the requested station, this reads off whichever
  // single one of those same 4 corners is actually closest to it -
  // nearestIx/nearestIy, the same rounded grid index exportRunSamplesXML
  // already computes to test for an exact-vertex snap - exactly the
  // nearest-neighbor policy grib2class's own demo now applies to its
  // globe hover for these fields. Still reported at the station's own
  // requested lon/lat with dist_km=0, same as buildInterpolatedSampleXML
  // - this is still "the value AT that exact point", just picked by
  // nearest-neighbor instead of interpolated - and deliberately NOT
  // marked snapped="true": that attribute specifically means the
  // station itself landed within GRID_SNAP_EPSILON_KM of a vertex (see
  // exportRunSamplesXML's own stationSnapped check), which has nothing
  // to do with why a single vertex was picked here. Returns null if that
  // nearest vertex falls outside the grid or is undefined there - same
  // policy as every other sample builder in this file.
  String buildNearestRing0SampleXML (
    int timeID, int layerID, int levelID, int memberID,
    int nearestIx, int nearestIy, float stationLon, float stationLat, boolean isEnsemble
  ) {
    if ((nearestIx < 0) || (nearestIx >= gridNx) || (nearestIy < 0) || (nearestIy >= gridNy)) return null;

    float value = allDataValues[timeID][layerID][levelID][memberID][nearestIy * gridNx + nearestIx];
    if (is_undefined_FLOAT(value)) return null;

    int forecastHour = forecastHourForTimeID(timeID);

    StringBuilder s = new StringBuilder();
    s.append("    <sample");
    s.append(" param=\"").append(parameterCompositeId(layerID, levelID)).append("\"");
    s.append(" forecast_hour=\"").append(forecastHour).append("\"");
    s.append(" valid_time=\"").append(validTimeString(forecastHour)).append("\"");
    s.append(" lon=\"").append(String.format("%.7f", stationLon)).append("\"");
    s.append(" lat=\"").append(String.format("%.7f", stationLat)).append("\"");
    s.append(" dist_km=\"").append(String.format("%.3f", 0.0)).append("\"");
    s.append(" dist_ring=\"0\"");
    // data_center_id moved to the <model> legend line in <head> - see
    // buildModelLegendXML - since it's a function of model_id alone,
    // not of the individual sample; model_id below is still what a
    // consumer looks it up by.
    s.append(" model_id=\"").append(xmlEscape(DATA_allDomains[Current_domainID][DOMAIN_PROPERTY01])).append("\"");
    s.append(" run_time=\"").append(runTimeString()).append("\"");
    if (isEnsemble) {
      decodedMemberNumber(timeID, layerID, levelID, memberID); // DEBUG=1 only - see decodedMemberNumber's own comment
      s.append(" member=\"").append(memberID).append("\"");
    }
    s.append(">").append(String.format("%.2f", value)).append("</sample>");

    return s.toString();
  }

  // Bearings for ring2's 8 circle points (degrees clockwise from
  // north): N, NE, E, SE, S, SW, W, NW.
  float[] CIRCLE_BEARINGS = { 0, 45, 90, 135, 180, 225, 270, 315 };

  // How close (in real km, not grid-index units) a requested station
  // has to land to an actual grid vertex to use that vertex's raw
  // value directly instead of bilinearly interpolating. Deliberately
  // tiny (1m) and expressed as a physical distance rather than a
  // fraction of a grid cell, so it behaves the same way regardless of
  // a domain's resolution - a fixed index-fraction epsilon would
  // effectively almost always "snap" on a coarse ensemble grid and
  // almost never on a fine one, which isn't what this is for: it's
  // meant to catch a station that's deliberately grid-aligned (e.g. a
  // test coordinate copied from the grid itself), not to change
  // behavior based on which domain happens to be running.
  float GRID_SNAP_EPSILON_KM = 0.001f;

  // Exports one requested station's samples - across every time/layer/
  // level/member currently loaded for this domain/run - into its own
  // self-contained XML file (one file per model-run *per location*; see
  // the AUTO_XML caller, which loops this once per
  // stationAndNearbyPoints+= entry). The station's own name/lat/lon
  // become the XML root's name/latitude/longitude attributes.
  //
  // Point count is fixed and small regardless of the requested km:
  // ring0 (1 point) always - either a grid vertex's raw value, if the
  // station landed within GRID_SNAP_EPSILON_KM of one, or the bilinear
  // interpolation of the 4 vertices surrounding it otherwise. ring1
  // (4 points: that vertex's cardinal neighbors in the snapped case,
  // or the same 4 corners ring0 interpolated from otherwise) is added
  // whenever km > 0 OR km == -1 (see stationAndNearbyPoints+= parsing
  // comment for the -1 sentinel). ring2 (8 true-circle points at the
  // requested km) is added only when km > 0 - never for km == -1, and
  // never for an ensemble domain regardless of km, since each point
  // there already costs ~DATA_numMembers samples and stays capped at
  // ring0+ring1 (5 points).
  //
  // The three decisions below live in Grib2RingSelection - a separate,
  // dependency-free file - specifically so they're unit-testable without
  // needing App's/Processing's own dependency graph. These are
  // same-named/same-signature wrappers so exportRunSamplesXML's call
  // site is unchanged - see AppDelegatesToCodecTest, which spot-checks
  // that these agree with Grib2RingSelection directly.
  boolean wantsRing1 (float stationKm) {
    return Grib2RingSelection.wantsRing1(stationKm);
  }

  boolean wantsRing2 (float stationKm, boolean isEnsemble) {
    return Grib2RingSelection.wantsRing2(stationKm, isEnsemble);
  }

  int ringPointCount (float stationKm, boolean isEnsemble) {
    return Grib2RingSelection.ringPointCount(stationKm, isEnsemble);
  }

  void exportRunSamplesXML (
    float stationKm, float stationLat, float stationLon, String stationName, String outFile
  ) {
    boolean isEnsemble = (DATA_numMembers > 1);

    java.util.LinkedHashSet<String> legendLines = new java.util.LinkedHashSet<String>();
    java.util.LinkedHashSet<String> modelLines = new java.util.LinkedHashSet<String>();

    // A LinkedHashSet, not a StringBuilder: re-running the exact same
    // domain/day/forecast-hour window twice (e.g. retrying after a
    // crash, or testing) re-reads outFile below and would otherwise
    // re-append every sample line a second time verbatim, doubling the
    // file with no error. Two genuinely different windows (the CI
    // workflow's 6-12 then 15-21 passes) still merge fine, since their
    // lines differ (different forecast_hour/valid_time) and both are
    // kept.
    java.util.LinkedHashSet<String> body = new java.util.LinkedHashSet<String>();

    // The XML schema assumes a "param" id (discipline|category|number|
    // surfaceType) uniquely identifies one parameter within a file -
    // there's no level_value (or similar) field to disambiguate two
    // different levels that happen to share all four of those codes
    // (e.g. two different AGL heights of the same variable both using
    // surfaceType 103). That's never happened with the single
    // "surface" level this export currently ever requests, but if a
    // future levels+= expansion ever did collide like that, it would
    // silently merge two distinct levels under one id with no warning
    // anywhere. This catches that the moment it would occur, in the
    // logs, rather than in someone's downstream parsing of the file.
    java.util.HashMap<String, int[]> seenParamIds = new java.util.HashMap<String, int[]>();

    // If outFile already exists - e.g. an earlier invocation already
    // exported a different forecast-hour window (begin/end) for this
    // same domain/day/location - fold its legend and samples in
    // first, so a second invocation merges into the same file instead
    // of overwriting it. Reading it back through loadStrings (the
    // same API family saveStrings below writes with) keeps path
    // resolution symmetric with the write, rather than asking a
    // separate process to guess where this landed on disk. The root's
    // own name/latitude/longitude aren't read back here - every call
    // against the same outFile is for the same stationName/stationLat/
    // stationLon by construction (the caller builds outFile from
    // stationName), so they're written fresh from this call's own
    // parameters below regardless.
    String[] existingLines = loadStrings(outFile);
    if (existingLines != null) {
      for (String existingLine : existingLines) {
        String existingStripped = existingLine.trim();
        if (existingStripped.startsWith("<parameter")) {
          legendLines.add(existingLine);
        }
        else if (existingStripped.startsWith("<model")) {
          modelLines.add(existingLine);
        }
        else if (existingStripped.startsWith("<sample")) {
          body.add(existingLine);
        }
        // <?xml ...?>, the root open/close tags and <head>/</head>/
        // <body>/</body> are skipped here - they're rewritten fresh,
        // once, below.
      }
    }

    modelLines.add(buildModelLegendXML());

    Sample_StationLon = stationLon;
    Sample_StationLat = stationLat;

    float[] P = getIxIy(stationLon, stationLat);
    float fx = P[0];
    float fy = P[1];

    // Does the requested station land within GRID_SNAP_EPSILON_KM of
    // an actual grid vertex? If so, ring0 is that vertex's raw
    // value (no interpolation) and ring1 is its 4 cardinal
    // neighbors. Otherwise ring0 is one of: the bilinear interpolation of
    // the 4 grid vertices surrounding the request (an ordinary physical
    // field); for a categorical field, whichever single one of those same
    // 4 vertices is actually closest (see
    // isCategoricalParameter/buildNearestRing0SampleXML below); or for a
    // circular/angular field, their circular mean rather than their raw
    // bilinear blend (see isCircularDirectionParameter below) - and ring1
    // is those same 4 corner vertices as their own raw samples in every
    // case - so a consumer can see exactly what ring0 was built from.
    int nearestIx = PApplet.round(fx);
    int nearestIy = PApplet.round(fy);
    float[] nearestLonLat = getLonLat((float) nearestIx, (float) nearestIy);
    float snapDistKm = dist_lon_lat(stationLon, stationLat, nearestLonLat[0], nearestLonLat[1]);
    boolean stationSnapped = (snapDistKm < GRID_SNAP_EPSILON_KM);

    int cornerIx0 = PApplet.floor(fx);
    int cornerIy0 = PApplet.floor(fy);
    float fracX = fx - cornerIx0;
    float fracY = fy - cornerIy0;

    // ring1 + ring2 grid points only - ring0 isn't a single (ix,iy)
    // lookup in the unsnapped case, so it's built directly in the
    // sample loop below instead of going through this list.
    // Each entry is {ix, iy, ring}.
    java.util.ArrayList<int[]> points = new java.util.ArrayList<int[]>();

    // km == -1 is the "ring1, never ring2" sentinel (see
    // stationAndNearbyPoints+= parsing comment) - ring1 only needs the
    // grid's own adjacency, not the requested km itself, so it's
    // included on the same condition as the km > 0 case. ring2 below
    // stays gated on km > 0 specifically, so -1 never reaches it. See
    // wantsRing1/wantsRing2 just above exportRunSamplesXML.
    boolean wantsRing1 = wantsRing1(stationKm);
    boolean wantsRing2 = wantsRing2(stationKm, isEnsemble);

    if (wantsRing1) {
      if (stationSnapped) {
        points.add(new int[] { nearestIx,     nearestIy + 1, 1 });
        points.add(new int[] { nearestIx + 1, nearestIy,     1 });
        points.add(new int[] { nearestIx,     nearestIy - 1, 1 });
        points.add(new int[] { nearestIx - 1, nearestIy,     1 });
      }
      else {
        points.add(new int[] { cornerIx0,     cornerIy0,     1 });
        points.add(new int[] { cornerIx0 + 1, cornerIy0,     1 });
        points.add(new int[] { cornerIx0,     cornerIy0 + 1, 1 });
        points.add(new int[] { cornerIx0 + 1, cornerIy0 + 1, 1 });
      }
    }

    if (wantsRing2) {
      for (float bearing : CIRCLE_BEARINGS) {
        float[] dest = destinationPoint(stationLon, stationLat, bearing, stationKm);
        float[] Pd = getIxIy(dest[0], dest[1]);
        points.add(new int[] { PApplet.round(Pd[0]), PApplet.round(Pd[1]), 2 });
      }
    }

    for (int layerID = 0; layerID < DATA_numLayers; layerID++) {
      if (!DATA_recLayers[layerID]) continue; // layers+= only - layers:= are input-only (e.g. windU/windV feeding a derived layer) and never reach the XML

      for (int levelID = 0; levelID < DATA_numLevels; levelID++) {
        if (allParameterNamesAndUnits[layerID][levelID] == null) continue; // not loaded this run

        String paramId = parameterCompositeId(layerID, levelID);
        int[] owner = seenParamIds.get(paramId);
        if (owner == null) {
          seenParamIds.put(paramId, new int[] { layerID, levelID });
        }
        else if ((owner[0] != layerID) || (owner[1] != levelID)) {
          println("WARNING: XML export param id " + paramId + " is ambiguous - " +
            "layer/level (" + layerID + "," + levelID + ") and (" + owner[0] + "," +
            owner[1] + ") share the same id with no field to tell their samples " +
            "apart. Add a disambiguating attribute before mixing these levels " +
            "in one export.");
        }

        // Legend line is only added once at least one real sample is
        // found below, not unconditionally up front - added
        // 2026-12-06. allParameterNamesAndUnits[layerID][levelID] is
        // pre-filled with "" for every configured layer/level by
        // setup(), before any fetch ever runs, so it is NEVER null by
        // the time this function runs (the "== null" check just above
        // can't actually trigger) - it says nothing about whether this
        // layer ever produced real data this run. An optional layer
        // ("layers+=?name") that gave up on every forecast hour would
        // otherwise still get a <parameter> legend entry in <head>
        // (blank, or "N/A" from the skip-fill code in
        // DOWNLOAD_DATA_GRID) despite having zero <sample> lines in
        // <body> - this flag defers the legend until we actually know.
        boolean anySampleThisLayerLevel = false;

        // Same for every timeID/memberID below (it's purely a property
        // of which parameter this layer/level is) - computed once here
        // rather than inside that loop. See isCategoricalParameter/
        // isCircularDirectionParameter. Mutually exclusive in practice -
        // nothing in this project is both code-table-categorical and a
        // continuous circular angle - but even if some future parameter
        // were, categorical (nearest-neighbor) takes priority below,
        // which is the only one of the two that's still meaningful for a
        // field with no continuous value to average in the first place.
        boolean categorical = isCategoricalParameter(layerID, levelID);
        boolean circularDirection = isCircularDirectionParameter(layerID, levelID);

        for (int timeID = 0; timeID < DATA_numTimes; timeID++) {
          for (int memberID = 0; memberID < DATA_numMembers; memberID++) {
            String ring0Sample;
            if (stationSnapped) {
              ring0Sample = buildSampleXML(timeID, layerID, levelID, memberID, nearestIx, nearestIy, 0, isEnsemble, true);
            }
            else if (categorical) {
              ring0Sample = buildNearestRing0SampleXML(timeID, layerID, levelID, memberID,
                nearestIx, nearestIy, stationLon, stationLat, isEnsemble);
            }
            else {
              ring0Sample = buildInterpolatedSampleXML(timeID, layerID, levelID, memberID,
                cornerIx0, cornerIy0, fracX, fracY, stationLon, stationLat, isEnsemble, circularDirection);
            }
            if (ring0Sample != null) {
              body.add(ring0Sample);
              anySampleThisLayerLevel = true;
            }

            for (int[] pt : points) {
              String sample = buildSampleXML(timeID, layerID, levelID, memberID, pt[0], pt[1], pt[2], isEnsemble, false);
              if (sample != null) {
                body.add(sample);
                anySampleThisLayerLevel = true;
              }
            }
          }
        }

        if (anySampleThisLayerLevel) {
          legendLines.add(buildParameterLegendXML(layerID, levelID));
        }
      }
    }

    StringBuilder xml = new StringBuilder();
    xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
    xml.append("<grib2_solarchvision");
    xml.append(" name=\"").append(xmlEscape(stationName)).append("\"");
    xml.append(" latitude=\"").append(String.format("%.4f", stationLat)).append("\"");
    xml.append(" longitude=\"").append(String.format("%.4f", stationLon)).append("\">\n");
    xml.append("  <head>\n");
    for (String legend : legendLines) {
      xml.append(legend).append("\n");
    }
    // Self-describes dist_angle/dist_ring's own convention, same way
    // <parameter>'s own name/unit self-describes each parameter -
    // written fresh every call rather than folded into the
    // legendLines/modelLines read-back-and-merge above: these are
    // constants, not per-run data, so there's nothing to deduplicate
    // across a re-run of this same outFile.
    xml.append("    <field name=\"dist_angle\" unit=\"degrees\" description=\"N=0 E=90 S=180 W=270, bearing from the requested point to this sample.\"/>\n");
    xml.append("    <field name=\"dist_ring\" description=\"0=nearest/interpolated point, 1=grid-adjacent, 2=circle around center at requested radius.\"/>\n");
    for (String model : modelLines) {
      xml.append(model).append("\n");
    }
    xml.append("  </head>\n");
    xml.append("  <body>\n");
    for (String sample : body) {
      xml.append(sample).append("\n");
    }
    xml.append("  </body>\n");
    xml.append("</grib2_solarchvision>\n");

    saveStrings(outFile, new String[] { xml.toString() });

    println("XML export written to: " + outFile);
  }
}
