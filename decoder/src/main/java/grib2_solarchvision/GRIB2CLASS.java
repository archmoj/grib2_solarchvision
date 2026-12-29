package grib2_solarchvision;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Calendar;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import ucar.jpeg.jj2000.j2k.decoder.Grib2JpegDecoder;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

import static grib2_solarchvision.Grib2NumericCodec.*;
import static grib2_solarchvision.Grib2DebugTrace.*;
import static grib2_solarchvision.Grib2Format.*;

class GRIB2CLASS {
    String ParameterNameAndUnit;
    String[] DataTitles;
    double[][] DataValues = new double[0][0];
    boolean DataAllocated = false;

    int DisciplineOfProcessedData = 0;
    long LengthOfMessage = 0;
    int IdentificationOfCentre = 0;
    // The human-readable name for IdentificationOfCentre above, resolved
    // by the big switch in readGrib2Members() (WMO Table 0). Used to live
    // as a static field on App itself (set as a side effect of decoding,
    // read back later by App's own XML-export code) - moved onto this
    // instance instead, since it's really just more decoded message
    // metadata, same as IdentificationOfCentre itself. The caller reads
    // it off the GRIB2CLASS instance after decoding, the same way it
    // already reads IdentificationOfCentre.
    String dataCentre = "";

    // ---- Caller-configured I/O, set by the caller before
    // readGrib2Members() - see this class's own class-level comment.
    // Defaults match App's own former Jpeg2000Folder/PngFolder/
    // TempFolder defaults exactly, so a caller that never sets these
    // still gets working temp paths.
    String Jpeg2000Folder = System.getProperty("user.dir") + "/../temp/jp2/";
    String PngFolder = System.getProperty("user.dir") + "/../temp/png/";
    String CcsdsFolder = System.getProperty("user.dir") + "/../temp/ccsds/";

    // The filename this message's bytes came from (e.g. "HRDPS.grib2"),
    // used only to label DataTitles - set by the caller before
    // readGrib2Members(), same reasoning as Jpeg2000Folder/PngFolder
    // above. Used to be App's own SourceFilename instance field, read
    // directly through the (then-implicit) outer-class reference.
    String SourceFilename = "";

    // GRIB2's own sentinel for "this sample is missing" - must be a
    // positive value well outside any real decoded value's range. Used
    // to live as a mutable instance field on App (FLOAT_undefined,
    // same literal value); kept as the exact same name and value here
    // so every one of this class's own existing "= FLOAT_undefined"
    // assignments below needed no further change, just a home for the
    // identifier that doesn't require an enclosing App instance.
    // Still named FLOAT_undefined, not DOUBLE_undefined, to match App's
    // own same-named/same-valued constant at the one boundary that reads
    // this (App.java's glue code narrows DataValues back to float - see
    // its own comment there) - renaming here would just be a cosmetic
    // mismatch across that boundary for no real benefit, since 2 billion
    // is exactly representable in both float and double (divisible by
    // 128, well inside double's or even float's exact-integer range).
    static final double FLOAT_undefined = 2000000000d;
    int IdentificationOfSubCentre = 0;
    int MasterTablesVersionNumber = 0;
    int LocalTablesVersionNumber = 0;
    int SignificanceOfReferenceTime = 0;
    int Year;
    int Month;
    int Day;
    int Hour;
    int Minute;
    int Second;
    int ProductionStatusOfData = 0;
    int TypeOfData = 0;

    int TypeOfProjection = 0;

    int Np = 0;
    int Nx = 0;
    int Ny = 0;

    int ResolutionAndComponentFlags = 0;

    double La1 = -90;
    double Lo1 = -180;
    double La2 = 90;
    double Lo2 = 180;

    double LaD = 0;
    double LoV = 0;
    double Dx = 1;
    double Dy = 1;

    double Orientation = 0; // Mercator (Template 3.10) only - see its own parse branch

    double FirstLatIn = 0;
    double SecondLatIn = 0;
    double SouthLat = 0;
    double SouthLon = 0;
    double Rotation = 0;

    int PCF = 0;

    int ScanX = 0;
    int ScanY = 0;

    String Flag_BitNumbers = "00000000";
    int ScanningMode = 0;
    String Mode_BitNumbers = "00000000";

    int NumberOfCoordinateValuesAfterTemplate = 0;
    int ProductDefinitionTemplateNumber = 0;
    int CategoryOfParametersByProductDiscipline = 0;
    int ParameterNumberByProductDisciplineAndParameterCategory = 0;
    int IndicatorOfUnitOfTimeRange = 0;
    int ForecastTimeInDefinedUnits = 0;

    double ForecastConvertedTime;

    int TypeOfFirstFixedSurface = 0;
    int NumberOfDataPoints = 0;
    int DataRepresentationTemplateNumber = 0;

    // Real ensemble member identifier read straight out of GRIB2 Section 4,
    // Product Definition Template 4.1 ("Individual ensemble forecast, control
    // and perturbed"), which GEPS/REPS use. Per the WMO GRIB2 spec, Template
    // 4.1 is Template 4.0's fields (through the second fixed surface, ending
    // at the file's own octet 34) plus 3 extra octets: Type of ensemble
    // forecast (35), Perturbation number (36), Number of forecasts in the
    // ensemble (37). -1 means "not parsed" (not Template 4.1, or the section
    // was too short to contain those octets) so callers can fall back to the
    // file-order loop counter.
    int PerturbationNumber = -1;
    int[] DataPerturbationNumbers;

    double ReferenceValue;
    int BinaryScaleFactor;
    int DecimalScaleFactor;
    int NumberOfBitsUsedForEachPackedValue;
    int TypeOfOriginalFieldValues;

    int[] NullBitmapFlags;

    byte[] fileBytes;
    int nPointer;

    // Used to be App's own cout(int)/cout(byte), gated by App's own
    // `log` instance field (default false - i.e. a no-op in production,
    // same as here). This is a byte-level console trace, never anything
    // decoded output depends on; see Grib2DebugTrace for the sibling
    // _print/_println/hex helpers this class's own trace code also uses.
    private static void cout (int c) {
      // no-op by default - flip the body below to System.out-print the
      // byte (ASCII char if printable, '_' otherwise) when debugging
      // readGrib2Members() by hand, same as App's old cout() did.
    }

    // Replaces Processing's PApplet.saveBytes(path, bytes), which this
    // class's Template 5.40/5.41 decode paths rely on to write the
    // extracted JPEG2000/PNG codestream to a real file before handing
    // it to Grib2JpegDecoder/ImageIO (neither reads from a byte[]
    // directly). Processing's saveBytes creates the parent directory if
    // it doesn't exist yet; replicated explicitly here since plain
    // Files.write doesn't do that on its own.
    private static void saveBytesToFile (String path, byte[] bytes) {
      try {
        File file = new File(path);
        File parent = file.getParentFile();
        if (parent != null) {
          parent.mkdirs();
        }
        Files.write(Paths.get(path), bytes);
      }
      catch (IOException e) {
        throw new RuntimeException("Failed to write " + path, e);
      }
    }

    // Replaces Processing's PApplet.loadBytes(String), the read-back
    // half of the saveBytesToFile() round trip above - Processing's own
    // version returns null (rather than throwing) when the file can't
    // be read, which the Template 5.40 branch below specifically
    // depends on having already ruled out by this point (see its own
    // "previously nothing guarded against it here" comment) - preserved
    // here rather than tightened, to keep this a pure extraction.
    private static byte[] loadBytesFromFile (String path) {
      try {
        return Files.readAllBytes(Paths.get(path));
      }
      catch (IOException e) {
        return null;
      }
    }

    void printMore (int startN, int displayMORE) {
      for (int i = 0; i < displayMORE; i++) {
        cout(fileBytes[startN + i]);
      }
      _println();

      for (int i = 0; i < displayMORE; i++) {
        _print("(" + hex(fileBytes[startN + i], 2) + ")");
      }
      _println();

      for (int i = 0; i < displayMORE; i++) {
        _print("[" + fileBytes[startN + i] + "]");
      }
      _println();
    }

    int[] getGrib2Section (int SectionNumber) {
      _println("-----------------------------");

      _print("Section:\t");
      _println(SectionNumber);

      int nFirstBytes = 6;
      if (SectionNumber == 8) nFirstBytes = 4;

      int[] SectionNumbers = new int[nFirstBytes];
      SectionNumbers[0] = 0;

      for (int j = 1; j < nFirstBytes; j += 1) {
        int c = fileBytes[nPointer + j];
        if (c < 0) c += 256;

        SectionNumbers[j] = c;

        cout(c);
      }
      _println();

      int lengthOfSection = -1;
      if (SectionNumber == 0) lengthOfSection = 16;
      else if (SectionNumber == 8) lengthOfSection = 4;
      else lengthOfSection = U_NUMx4(SectionNumbers[1], SectionNumbers[2], SectionNumbers[3], SectionNumbers[4]);

      int new_SectionNumber = -1;
      if (SectionNumber == 0) new_SectionNumber = 0;
      else if (SectionNumber == 8) new_SectionNumber = 8;
      else new_SectionNumber = SectionNumbers[5];

      if (new_SectionNumber == SectionNumber) {
        SectionNumbers = new int[1 + lengthOfSection];
        SectionNumbers[0] = 0;

        for (int j = 1; j <= lengthOfSection; j += 1) {
          int c = fileBytes[nPointer + j];
          if (c < 0) c += 256;

          SectionNumbers[j] = c;

          cout(c);

        }
        _println();
      }
      else {
        _println();
        _println("Not available section", SectionNumber);

        lengthOfSection = 0;

        SectionNumbers = new int[1];
        SectionNumbers[0] = 0;
      }

      for (int j = 1; j < SectionNumbers.length; j += 1) {
        // _print("(" + SectionNumbers[j] +  ")");
        // _print("(" + hex(SectionNumbers[j], 2) +  ")");
      }
      // _println();

      _print("Length of section:\t");
      _println(lengthOfSection);

      nPointer += lengthOfSection;

      return SectionNumbers;
    }

    void readGrib2Members (int numberOfMembers) {
      final int GridDEF_NumberOfDataPoints = 7;
      final int GridDEF_NumberOfPointsAlongTheXaxis = 31;
      final int GridDEF_NumberOfPointsAlongTheYaxis = 35;

      final int GridDEF_LatLon_LatitudeOfFirstGridPoint = 47;
      final int GridDEF_LatLon_LongitudeOfFirstGridPoint = 51;
      final int GridDEF_LatLon_ResolutionAndComponentFlags = 55;
      final int GridDEF_LatLon_LatitudeOfLastGridPoint = 56;
      final int GridDEF_LatLon_LongitudeOfLastGridPoint = 60;
      // for Rotated latitude/longitude :
      final int GridDEF_LatLon_SouthPoleLatitude = 73;
      final int GridDEF_LatLon_SouthPoleLongitude = 77;
      final int GridDEF_LatLon_RotationOfProjection = 81;

      final int GridDEF_Polar_LatitudeOfFirstGridPoint = 39;
      final int GridDEF_Polar_LongitudeOfFirstGridPoint = 43;
      final int GridDEF_Polar_ResolutionAndComponentFlags = 47;
      final int GridDEF_Polar_DeclinationOfTheGrid = 48;
      final int GridDEF_Polar_OrientationOfTheGrid = 52;
      final int GridDEF_Polar_XDirectionGridLength = 56;
      final int GridDEF_Polar_YDirectionGridLength = 60;
      final int GridDEF_Polar_ProjectionCenterFlag = 64;

      final int GridDEF_Lambert_LatitudeOfFirstGridPoint = 39;
      final int GridDEF_Lambert_LongitudeOfFirstGridPoint = 43;
      final int GridDEF_Lambert_ResolutionAndComponentFlags = 47;
      final int GridDEF_Lambert_DeclinationOfTheGrid = 48;
      final int GridDEF_Lambert_OrientationOfTheGrid = 52;
      final int GridDEF_Lambert_XDirectionGridLength = 56;
      final int GridDEF_Lambert_YDirectionGridLength = 60;
      final int GridDEF_Lambert_ProjectionCenterFlag = 64;
      final int GridDEF_Lambert_1stLatitudeIn = 66;
      final int GridDEF_Lambert_2ndLatitudeIn = 70;
      final int GridDEF_Lambert_SouthPoleLatitude = 74;
      final int GridDEF_Lambert_SouthPoleLongitude = 78;

      // Grid Definition Template 3.10 (Mercator) - same offset convention
      // as the blocks above (offset === spec octet number), per the WMO
      // GRIB2 manual's own template table.
      final int GridDEF_Mercator_LatitudeOfFirstGridPoint = 39;
      final int GridDEF_Mercator_LongitudeOfFirstGridPoint = 43;
      final int GridDEF_Mercator_ResolutionAndComponentFlags = 47;
      final int GridDEF_Mercator_DeclinationOfTheGrid = 48; // LaD
      final int GridDEF_Mercator_LatitudeOfLastGridPoint = 52;
      final int GridDEF_Mercator_LongitudeOfLastGridPoint = 56;
      final int GridDEF_Mercator_OrientationOfTheGrid = 61;
      final int GridDEF_Mercator_XDirectionGridLength = 65;
      final int GridDEF_Mercator_YDirectionGridLength = 69;

      int GridDEF_ScanningMode = 72;

      int ComplexPacking_GroupSplittingMethodUsed = 0;
      int ComplexPacking_MissingValueManagementUsed = 0;
      double ComplexPacking_PrimaryMissingValueSubstitute = 0;
      double ComplexPacking_SecondaryMissingValueSubstitute = 0;
      int ComplexPacking_NumberOfGroupsOfDataValues = 0;
      int ComplexPacking_ReferenceForGroupWidths = 0;
      int ComplexPacking_NumberOfBitsUsedForGroupWidths = 0;
      int ComplexPacking_ReferenceForGroupLengths = 0;
      int ComplexPacking_LengthIncrementForTheGroupLengths = 0;
      int ComplexPacking_TrueLengthOfLastGroup = 0;
      int ComplexPacking_NumberOfBitsUsedForTheScaledGroupLengths = 0;
      int ComplexPacking_OrderOfSpatialDifferencing = 0;
      int ComplexPacking_NumberOfExtraOctetsRequiredInDataSection = 0;

      int Bitmap_Indicator = 0;
      int Bitmap_beginPointer = 0;
      int Bitmap_endPointer = 0;
      int Bitmap_FileLength = 0;
      String Bitmap_FileName = "";
      byte[] Ccsds_Bytes = null; // Template 42 only - see its own save/read sites below

      int JPEG2000_TypeOfCompression = 0;
      int JPEG2000_TargetCompressionRatio = 0;

      int CCSDS_CompressionOptionsMask = 0;
      int CCSDS_BlockSize = 0;
      int CCSDS_ReferenceSampleInterval = 0;

      nPointer = -1;

      for (int memberID = 0; memberID < numberOfMembers; memberID += 1) {
        int[] SectionNumbers = getGrib2Section(0); // Section 0: Indicator Section

        if (SectionNumbers.length > 1) {
          _print("Discipline of processed data:\t");
          this.DisciplineOfProcessedData = SectionNumbers[7];
          switch (this.DisciplineOfProcessedData) {
            case 0: _println("Meteorological products"); break;
            case 1: _println("Hydrological products"); break;
            case 2: _println("Land surface products"); break;
            case 3: _println("Space products"); break;
            case 4: _println("Space Weather Products "); break;
            case 10: _println("Oceanographic products"); break;
            case 255: _println("Missing"); break;
            default : _println(this.DisciplineOfProcessedData); break;
          }

          _print("Length of message:\t");
          this.LengthOfMessage = U_NUMx8(SectionNumbers[9], SectionNumbers[10], SectionNumbers[11], SectionNumbers[12], SectionNumbers[13], SectionNumbers[14], SectionNumbers[15], SectionNumbers[16]);
          _println(this.LengthOfMessage);
        }

        SectionNumbers = getGrib2Section(1); // Section 1: Identification Section

        if (SectionNumbers.length > 1) {
          _print("Identification of originating/generating centre: ");
          this.IdentificationOfCentre = U_NUMx2(SectionNumbers[6], SectionNumbers[7]);
          switch (this.IdentificationOfCentre) {
            case 0: dataCentre = "WMO Secretariat"; break;
            case 1: dataCentre = "Melbourne"; break;
            case 2: dataCentre = "Melbourne"; break;
            case 3: dataCentre = "Melbourne"; break;
            case 4: dataCentre = "Moscow"; break;
            case 5: dataCentre = "Moscow"; break;
            case 6: dataCentre = "Moscow"; break;
            case 7: dataCentre = "US National Weather Service - National Centres for Environmental Prediction (NCEP)"; break;
            case 8: dataCentre = "US National Weather Service Telecommunications Gateway (NWSTG)"; break;
            case 9: dataCentre = "US National Weather Service - Other"; break;
            case 10: dataCentre = "Cairo (RSMC)"; break;
            case 11: dataCentre = "Cairo (RSMC)"; break;
            case 12: dataCentre = "Dakar (RSMC)"; break;
            case 13: dataCentre = "Dakar (RSMC)"; break;
            case 14: dataCentre = "Nairobi (RSMC)"; break;
            case 15: dataCentre = "Nairobi (RSMC)"; break;
            case 16: dataCentre = "Casablanca (RSMC)"; break;
            case 17: dataCentre = "Tunis (RSMC)"; break;
            case 18: dataCentre = "Tunis-Casablanca (RSMC)"; break;
            case 19: dataCentre = "Tunis-Casablanca (RSMC)"; break;
            case 20: dataCentre = "Las Palmas"; break;
            case 21: dataCentre = "Algiers (RSMC)"; break;
            case 22: dataCentre = "ACMAD"; break;
            case 23: dataCentre = "Mozambique (NMC)"; break;
            case 24: dataCentre = "Pretoria (RSMC)"; break;
            case 25: dataCentre = "La Réunion (RSMC)"; break;
            case 26: dataCentre = "Khabarovsk (RSMC)"; break;
            case 27: dataCentre = "Khabarovsk (RSMC)"; break;
            case 28: dataCentre = "New Delhi (RSMC)"; break;
            case 29: dataCentre = "New Delhi (RSMC)"; break;
            case 30: dataCentre = "Novosibirsk (RSMC)"; break;
            case 31: dataCentre = "Novosibirsk (RSMC)"; break;
            case 32: dataCentre = "Tashkent (RSMC)"; break;
            case 33: dataCentre = "Jeddah (RSMC)"; break;
            case 34: dataCentre = "Tokyo (RSMC), Japan Meteorological Agency"; break;
            case 35: dataCentre = "Tokyo (RSMC), Japan Meteorological Agency"; break;
            case 36: dataCentre = "Bangkok"; break;
            case 37: dataCentre = "Ulaanbaatar"; break;
            case 38: dataCentre = "Beijing (RSMC)"; break;
            case 39: dataCentre = "Beijing (RSMC)"; break;
            case 40: dataCentre = "Seoul"; break;
            case 41: dataCentre = "Buenos Aires (RSMC)"; break;
            case 42: dataCentre = "Buenos Aires (RSMC)"; break;
            case 43: dataCentre = "Brasilia (RSMC)"; break;
            case 44: dataCentre = "Brasilia (RSMC)"; break;
            case 45: dataCentre = "Santiago"; break;
            case 46: dataCentre = "Brazilian Space Agency - INPE"; break;
            case 47: dataCentre = "Colombia (NMC)"; break;
            case 48: dataCentre = "Ecuador (NMC)"; break;
            case 49: dataCentre = "Peru (NMC)"; break;
            case 50: dataCentre = "Venezuela (Bolivarian Republic of) (NMC)"; break;
            case 51: dataCentre = "Miami (RSMC)"; break;
            case 52: dataCentre = "Miami (RSMC), National Hurricane Center"; break;
            case 53: dataCentre = "MSC Monitoring"; break;
            case 54: dataCentre = "Montreal (RSMC)"; break;
            case 55: dataCentre = "San Francisco"; break;
            case 56: dataCentre = "ARINC Center"; break;
            case 57: dataCentre = "US Air Force - Air Force Global Weather Center"; break;
            case 58: dataCentre = "Fleet Numerical Meteorology and Oceanography Center, Monterey, CA, United States"; break;
            case 59: dataCentre = "The NOAA Forecast Systems Laboratory, Boulder, CO, United States"; break;
            case 60: dataCentre = "United States National Center for Atmospheric Research (NCAR)"; break;
            case 61: dataCentre = "Service ARGOS - Landover"; break;
            case 62: dataCentre = "US Naval Oceanographic Office"; break;
            case 63: dataCentre = "International Research Institute for Climate and Society (IRI)"; break;
            case 64: dataCentre = "Honolulu (RSMC)"; break;
            case 65: dataCentre = "Darwin (RSMC)"; break;
            case 66: dataCentre = "Darwin (RSMC)"; break;
            case 67: dataCentre = "Melbourne (RSMC)"; break;
            case 69: dataCentre = "Wellington (RSMC)"; break;
            case 70: dataCentre = "Wellington (RSMC)"; break;
            case 71: dataCentre = "Nadi (RSMC)"; break;
            case 72: dataCentre = "Singapore"; break;
            case 73: dataCentre = "Malaysia (NMC)"; break;
            case 74: dataCentre = "UK Meteorological Office - Exeter (RSMC)"; break;
            case 75: dataCentre = "UK Meteorological Office - Exeter (RSMC)"; break;
            case 76: dataCentre = "Moscow (RSMC)"; break;
            case 78: dataCentre = "Offenbach (RSMC)"; break;
            case 79: dataCentre = "Offenbach (RSMC)"; break;
            case 80: dataCentre = "Rome (RSMC)"; break;
            case 81: dataCentre = "Rome (RSMC)"; break;
            case 82: dataCentre = "Norrköping"; break;
            case 83: dataCentre = "Norrköping"; break;
            case 84: dataCentre = "Toulouse (RSMC)"; break;
            case 85: dataCentre = "Toulouse (RSMC)"; break;
            case 86: dataCentre = "Helsinki"; break;
            case 87: dataCentre = "Belgrade"; break;
            case 88: dataCentre = "Oslo"; break;
            case 89: dataCentre = "Prague"; break;
            case 90: dataCentre = "Episkopi"; break;
            case 91: dataCentre = "Ankara"; break;
            case 92: dataCentre = "Frankfurt/Main"; break;
            case 93: dataCentre = "London (WAFC)"; break;
            case 94: dataCentre = "Copenhagen"; break;
            case 95: dataCentre = "Rota"; break;
            case 96: dataCentre = "Athens"; break;
            case 97: dataCentre = "European Space Agency (ESA)"; break;
            case 98: dataCentre = "European Center for Medium-Range Weather Forecasts (ECMWF) (RSMC)"; break;
            case 99: dataCentre = "De Bilt"; break;
            case 100: dataCentre = "Brazzaville"; break;
            case 101: dataCentre = "Abidjan"; break;
            case 102: dataCentre = "Libya (NMC)"; break;
            case 103: dataCentre = "Madagascar (NMC)"; break;
            case 104: dataCentre = "Mauritius (NMC)"; break;
            case 105: dataCentre = "Niger (NMC)"; break;
            case 106: dataCentre = "Seychelles (NMC)"; break;
            case 107: dataCentre = "Uganda (NMC)"; break;
            case 108: dataCentre = "United Republic of Tanzania (NMC)"; break;
            case 109: dataCentre = "Zimbabwe (NMC)"; break;
            case 110: dataCentre = "Hong Kong, China"; break;
            case 111: dataCentre = "Afghanistan (NMC)"; break;
            case 112: dataCentre = "Bahrain (NMC)"; break;
            case 113: dataCentre = "Bangladesh (NMC)"; break;
            case 114: dataCentre = "Bhutan (NMC)"; break;
            case 115: dataCentre = "Cambodia (NMC)"; break;
            case 116: dataCentre = "Democratic People's Republic of Korea (NMC)"; break;
            case 117: dataCentre = "Islamic Republic of Iran (NMC)"; break;
            case 118: dataCentre = "Iraq (NMC)"; break;
            case 119: dataCentre = "Kazakhstan (NMC)"; break;
            case 120: dataCentre = "Kuwait (NMC)"; break;
            case 121: dataCentre = "Kyrgyzstan (NMC)"; break;
            case 122: dataCentre = "Lao People's Democratic Republic (NMC)"; break;
            case 123: dataCentre = "Macao, China"; break;
            case 124: dataCentre = "Maldives (NMC)"; break;
            case 125: dataCentre = "Myanmar (NMC)"; break;
            case 126: dataCentre = "Nepal (NMC)"; break;
            case 127: dataCentre = "Oman (NMC)"; break;
            case 128: dataCentre = "Pakistan (NMC)"; break;
            case 129: dataCentre = "Qatar (NMC)"; break;
            case 130: dataCentre = "Yemen (NMC)"; break;
            case 131: dataCentre = "Sri Lanka (NMC)"; break;
            case 132: dataCentre = "Tajikistan (NMC)"; break;
            case 133: dataCentre = "Turkmenistan (NMC)"; break;
            case 134: dataCentre = "United Arab Emirates (NMC)"; break;
            case 135: dataCentre = "Uzbekistan (NMC)"; break;
            case 136: dataCentre = "Vietnam (NMC)"; break;
            case 140: dataCentre = "Bolivia (Plurinational State of) (NMC)"; break;
            case 141: dataCentre = "Guyana (NMC)"; break;
            case 142: dataCentre = "Paraguay (NMC)"; break;
            case 143: dataCentre = "Suriname (NMC)"; break;
            case 144: dataCentre = "Uruguay (NMC)"; break;
            case 145: dataCentre = "French Guiana"; break;
            case 146: dataCentre = "Brazilian Navy Hydrographic Center"; break;
            case 147: dataCentre = "National Commission on Space Activities (CONAE) - Argentina"; break;
            case 148: dataCentre = "Brazilian Department of Airspace Control - DECEA"; break;
            case 150: dataCentre = "Antigua and Barbuda (NMC)"; break;
            case 151: dataCentre = "Bahamas (NMC)"; break;
            case 152: dataCentre = "Barbados (NMC)"; break;
            case 153: dataCentre = "Belize (NMC)"; break;
            case 154: dataCentre = "British Caribbean Territories Center"; break;
            case 155: dataCentre = "San José"; break;
            case 156: dataCentre = "Cuba (NMC)"; break;
            case 157: dataCentre = "Dominica (NMC)"; break;
            case 158: dataCentre = "Dominican Republic (NMC)"; break;
            case 159: dataCentre = "El Salvador (NMC)"; break;
            case 160: dataCentre = "US NOAA/NESDIS"; break;
            case 161: dataCentre = "US NOAA Office of Oceanic and Atmospheric Research"; break;
            case 162: dataCentre = "Guatemala (NMC)"; break;
            case 163: dataCentre = "Haiti (NMC)"; break;
            case 164: dataCentre = "Honduras (NMC)"; break;
            case 165: dataCentre = "Jamaica (NMC)"; break;
            case 166: dataCentre = "Mexico City"; break;
            case 167: dataCentre = "Curaçao and Sint Maarten (NMC)"; break;
            case 168: dataCentre = "Nicaragua (NMC)"; break;
            case 169: dataCentre = "Panama (NMC)"; break;
            case 170: dataCentre = "Saint Lucia (NMC)"; break;
            case 171: dataCentre = "Trinidad and Tobago (NMC)"; break;
            case 172: dataCentre = "French Departments in RA IV"; break;
            case 173: dataCentre = "US National Aeronautics and Space Administration (NASA)"; break;
            case 174: dataCentre = "Integrated Science Data Management/Marine Environmental Data Service (ISDM/MEDS) - Canada"; break;
            case 175: dataCentre = "University Corporation for Atmospheric Research (UCAR) - United States"; break;
            case 176: dataCentre = "Cooperative Institute for Meteorological Satellite Studies (CIMSS) - United States"; break;
            case 177: dataCentre = "NOAA National Ocean Service - United States"; break;
            case 178: dataCentre = "Spire Global, Inc."; break;
            case 179: dataCentre = "GeoOptics, Inc."; break;
            case 180: dataCentre = "PlanetiQ"; break;
            case 181: dataCentre = "Atmospheric and Environmental Research (AER)"; break;
            case 182: dataCentre = "tomorrow.io"; break;
            case 183: dataCentre = "Scripps Institute of Oceanography (UC San Diego - United States)"; break;
            case 190: dataCentre = "Cook Islands (NMC)"; break;
            case 191: dataCentre = "French Polynesia (NMC)"; break;
            case 192: dataCentre = "Tonga (NMC)"; break;
            case 193: dataCentre = "Vanuatu (NMC)"; break;
            case 194: dataCentre = "Brunei Darussalam (NMC)"; break;
            case 195: dataCentre = "Indonesia (NMC)"; break;
            case 196: dataCentre = "Kiribati (NMC)"; break;
            case 197: dataCentre = "Federated States of Micronesia (NMC)"; break;
            case 198: dataCentre = "New Caledonia (NMC)"; break;
            case 199: dataCentre = "Niue"; break;
            case 200: dataCentre = "Papua New Guinea (NMC)"; break;
            case 201: dataCentre = "Philippines (NMC)"; break;
            case 202: dataCentre = "Samoa (NMC)"; break;
            case 203: dataCentre = "Solomon Islands (NMC)"; break;
            case 204: dataCentre = "National Institute of Water and Atmospheric Research (NIWA - New Zealand)"; break;
            case 205: dataCentre = "Tianmu"; break;
            case 210: dataCentre = "Frascati (ESA/ESRIN)"; break;
            case 211: dataCentre = "Lannion"; break;
            case 212: dataCentre = "Lisbon"; break;
            case 213: dataCentre = "Reykjavik"; break;
            case 214: dataCentre = "Madrid"; break;
            case 215: dataCentre = "Zurich"; break;
            case 216: dataCentre = "Service ARGOS - Toulouse"; break;
            case 217: dataCentre = "Bratislava"; break;
            case 218: dataCentre = "Budapest"; break;
            case 219: dataCentre = "Ljubljana"; break;
            case 220: dataCentre = "Warsaw"; break;
            case 221: dataCentre = "Zagreb"; break;
            case 222: dataCentre = "Albania (NMC)"; break;
            case 223: dataCentre = "Armenia (NMC)"; break;
            case 224: dataCentre = "Austria (NMC)"; break;
            case 225: dataCentre = "Azerbaijan (NMC)"; break;
            case 226: dataCentre = "Belarus (NMC)"; break;
            case 227: dataCentre = "Belgium (NMC)"; break;
            case 228: dataCentre = "Bosnia and Herzegovina (NMC)"; break;
            case 229: dataCentre = "Bulgaria (NMC)"; break;
            case 230: dataCentre = "Cyprus (NMC)"; break;
            case 231: dataCentre = "Estonia (NMC)"; break;
            case 232: dataCentre = "Georgia (NMC)"; break;
            case 233: dataCentre = "Dublin"; break;
            case 234: dataCentre = "Israel (NMC)"; break;
            case 235: dataCentre = "Jordan (NMC)"; break;
            case 236: dataCentre = "Latvia (NMC)"; break;
            case 237: dataCentre = "Lebanon (NMC)"; break;
            case 238: dataCentre = "Lithuania (NMC)"; break;
            case 239: dataCentre = "Luxembourg"; break;
            case 240: dataCentre = "Malta (NMC)"; break;
            case 241: dataCentre = "Monaco"; break;
            case 242: dataCentre = "Romania (NMC)"; break;
            case 243: dataCentre = "Syrian Arab Republic (NMC)"; break;
            case 244: dataCentre = "The former Yugoslav Republic of Macedonia (NMC)"; break;
            case 245: dataCentre = "Ukraine (NMC)"; break;
            case 246: dataCentre = "Republic of Moldova (NMC)"; break;
            case 247: dataCentre = "Operational Programme for the Exchange of weather RAdar information (OPERA) - EUMETNET"; break;
            case 248: dataCentre = "Montenegro (NMC)"; break;
            case 249: dataCentre = "Barcelona Dust Forecast Center"; break;
            case 250: dataCentre = "COnsortium for Small scale MOdelling (COSMO)"; break;
            case 251: dataCentre = "Meteorological Cooperation on Operational NWP (MetCoOp)"; break;
            case 252: dataCentre = "Max Planck Institute for Meteorology (MPI-M)"; break;
            case 253: dataCentre = "Alfred Wegener Institute"; break;
            case 254: dataCentre = "EUMETSAT Operation Center"; break;
            case 255: dataCentre = "Not to be Used"; break;
            case 256: dataCentre = "Angola (NMC)"; break;
            case 257: dataCentre = "Benin (NMC)"; break;
            case 258: dataCentre = "Botswana (NMC)"; break;
            case 259: dataCentre = "Burkina Faso (NMC)"; break;
            case 260: dataCentre = "Burundi (NMC)"; break;
            case 261: dataCentre = "Cameroon (NMC)"; break;
            case 262: dataCentre = "Cabo Verde (NMC)"; break;
            case 263: dataCentre = "Central African Republic (NMC)"; break;
            case 264: dataCentre = "Chad (NMC)"; break;
            case 265: dataCentre = "Comoros (NMC)"; break;
            case 266: dataCentre = "Democratic Republic of the Congo (NMC)"; break;
            case 267: dataCentre = "Djibouti (NMC)"; break;
            case 268: dataCentre = "Eritrea (NMC)"; break;
            case 269: dataCentre = "Ethiopia (NMC)"; break;
            case 270: dataCentre = "Gabon (NMC)"; break;
            case 271: dataCentre = "The Gambia (NMC)"; break;
            case 272: dataCentre = "Ghana (NMC)"; break;
            case 273: dataCentre = "Guinea (NMC)"; break;
            case 274: dataCentre = "Guinea-Bissau (NMC)"; break;
            case 275: dataCentre = "Lesotho (NMC)"; break;
            case 276: dataCentre = "Liberia (NMC)"; break;
            case 277: dataCentre = "Malawi (NMC)"; break;
            case 278: dataCentre = "Mali (NMC)"; break;
            case 279: dataCentre = "Mauritania (NMC)"; break;
            case 280: dataCentre = "Namibia (NMC)"; break;
            case 281: dataCentre = "Nigeria (NMC)"; break;
            case 282: dataCentre = "Rwanda (NMC)"; break;
            case 283: dataCentre = "São Tomé and Príncipe (NMC)"; break;
            case 284: dataCentre = "Sierra Leone (NMC)"; break;
            case 285: dataCentre = "Somalia (NMC)"; break;
            case 286: dataCentre = "Sudan (NMC)"; break;
            case 287: dataCentre = "Eswatini (NMC)"; break;
            case 288: dataCentre = "Togo (NMC)"; break;
            case 289: dataCentre = "Zambia (NMC)"; break;
            case 290: dataCentre = "EUMETNET E-Profile"; break;
            case 291: dataCentre = "Institute of Atmospheric Physics (IAP) of the Chinese Academy of Sciences (CAS)"; break;
            case 292: dataCentre = "Helmholtz Centre for Environmental Research (UFZ)"; break;
            case 293: dataCentre = "University of Bremen"; break;
            case 294: dataCentre = "Netherlands Institute for Space Research (SRON)"; break;
            case 295: dataCentre = "Royal Belgian Institute for Space Aeronomy (BIRA-IASB)"; break;
            case 296: dataCentre = "French National Centre for Scientific Research (CNRS)"; break;
            case 297: dataCentre = "Nanjing Institute of Environmental Sciences (NIES)"; break;
            case 298: dataCentre = "Dynamic Meteorology Laboratory (LMD)"; break;
            case 299: dataCentre = "The Rutherford Appleton Laboratory (RAL)"; break;
            case 300: dataCentre = "Greek Atomic Energy Commission (Greece)"; break;
            case 301: dataCentre = "United States Environmental Protection Agency (USA)"; break;
            case 302: dataCentre = "Australian Radiation Protection and Nuclear Safety (Australia)"; break;
            case 303: dataCentre = "Authority for Nuclear Safety and Radiation Protection (Kingdom of the Netherlands)"; break;
            case 304: dataCentre = "Autorité de sûreté nucléaire (France)"; break;
            case 305: dataCentre = "Bundesamt für Strahlenschutz (Germany)"; break;
            case 306: dataCentre = "National Commission for Nuclear Activities Control (Romania)"; break;
            case 307: dataCentre = "Consejo de Seguridad Nuclear (Spain)"; break;
            case 308: dataCentre = "Danish Emergency Management Agency (Denmark)"; break;
            case 309: dataCentre = "Norwegian Radiation Protection Agency (Norway)"; break;
            case 310: dataCentre = "Federal Agency for Nuclear Control (Belgium)"; break;
            case 311: dataCentre = "Institute of Radiation Protection and Dosimetry (Brazil)"; break;
            case 312: dataCentre = "National Inspectorate for Nuclear Safety and Radiation Protection (Italy)"; break;
            case 313: dataCentre = "Nuclear Regulatory Authority (Turkey)"; break;
            case 314: dataCentre = "Nuclear Regulation Authority (Japan)"; break;
            case 315: dataCentre = "Nuclear Regulatory Authority (Bulgaria)"; break;
            case 316: dataCentre = "Ukrainian Radiation Protection Institute (Ukraine)"; break;
            case 317: dataCentre = "Health Canada Radio Protection Bureau (Canada)"; break;
            case 318: dataCentre = "Portuguese Society for Radiation Protection (Portugal)"; break;
            case 319: dataCentre = "Swedish Radiation Safety Authority (Sweden)"; break;
            case 320: dataCentre = "Radiation and Nuclear Safety Authority (Finland)"; break;
            case 321: dataCentre = "State Office for Nuclear Safety (Czech Republic)"; break;
            case 322: dataCentre = "Nuclear Regulation Authority (Slovakia)"; break;
            case 323: dataCentre = "Weather Prediction Model Intercomparison Project (WP-MIP)"; break;
            case 65535: dataCentre = "Missing Value"; break;
          }
          _println(dataCentre);

          _print("Sub-centre:\t");
          this.IdentificationOfSubCentre = U_NUMx2(SectionNumbers[8], SectionNumbers[9]);
          switch (this.IdentificationOfSubCentre) {
            case 255: _println("Missing"); break;
            default: _println(this.IdentificationOfSubCentre); break;
          }

          _print("Master Tables Version Number:\t");
          this.MasterTablesVersionNumber = SectionNumbers[10];
          switch (this.MasterTablesVersionNumber) {
            case 0: _println("Experimental"); break;
            case 1: _println("Version implemented on 7 November 2001"); break;
            case 2: _println("Version implemented on 4 November 2003"); break;
            case 3: _println("Version implemented on 2 November 2005"); break;
            case 4: _println("Version implemented on 7 November 2007"); break;
            case 5: _println("Version Implemented on 4 November 2009"); break;
            case 6: _println("Version Implemented on 15 September 2010"); break;
            case 7: _println("Version Implemented on 4 May 2011"); break;
            case 8: _println("Version Implemented on 8 November 2011"); break;
            case 9: _println("Version Implemented on 2 May 2012"); break;
            case 10: _println("Version Implemented on 7 November 2012 "); break;
            case 11: _println("Version Implemented on 8 May 2013"); break;
            case 12: _println("Version Implemented on 14 November 2013"); break;
            case 13: _println("Version Implemented on 7 May 2014"); break;
            case 14: _println("Version Implemented on 5 November 2014"); break;
            case 15: _println("Version Implemented on 6 May 2015"); break;
            case 16: _println("Pre-operational to be implemented by next amendment"); break;
            case 255: _println("Missing"); break;
            default: _println(this.MasterTablesVersionNumber); break;
          }

          _print("Local Tables Version Number:\t");
          this.LocalTablesVersionNumber = SectionNumbers[11];
          switch (this.LocalTablesVersionNumber) {
            case 0: _println("Local tables not used. Only table entries and templates from the current Master table are valid."); break;
            case 255: _println("Missing"); break;
            default: _println(this.LocalTablesVersionNumber); break;
          }

          _print("Significance of Reference Time:\t");
          this.SignificanceOfReferenceTime = SectionNumbers[12];
          switch (this.SignificanceOfReferenceTime) {
            case 0: _println("Analysis"); break;
            case 1: _println("Start of forecast"); break;
            case 2: _println("Verifying time of forecast"); break;
            case 3: _println("Observation time"); break;
            case 255: _println("Missing"); break;
            default: _println(this.SignificanceOfReferenceTime); break;
          }

          _print("Year:\t");
          this.Year = U_NUMx2(SectionNumbers[13], SectionNumbers[14]);
          _println(this.Year);

          _print("Month:\t");
          this.Month = SectionNumbers[15];
          _println(this.Month);

          _print("Day:\t");
          this.Day = SectionNumbers[16];
          _println(this.Day);

          _print("Hour:\t");
          this.Hour = SectionNumbers[17];
          _println(this.Hour);

          _print("Minute:\t");
          this.Minute = SectionNumbers[18];
          _println(this.Minute);

          _print("Second:\t");
          this.Second = SectionNumbers[19];
          _println(this.Second);

          _print("Production status of data:\t");
          this.ProductionStatusOfData = SectionNumbers[20];
          switch (this.ProductionStatusOfData) {
            case 0: _println("Operational products"); break;
            case 1: _println("Operational test products"); break;
            case 2: _println("Research products"); break;
            case 3: _println("Re-analysis products"); break;
            case 255: _println("Missing"); break;
            default:  _println(this.ProductionStatusOfData); break;
          }

          _print("Type of data:\t");
          this.TypeOfData = SectionNumbers[21];
          switch (this.TypeOfData) {
            case 0: _println("Analysis products"); break;
            case 1: _println("Forecast products"); break;
            case 2: _println("Analysis and forecast products"); break;
            case 3: _println("Control forecast products"); break;
            case 4: _println("Perturbed forecast products"); break;
            case 5: _println("Control and perturbed forecast products"); break;
            case 6: _println("Processed satellite observations"); break;
            case 7: _println("Processed radar observations"); break;
            case 255: _println("Missing"); break;
            default: _println(this.TypeOfData); break;
          }
        }

        SectionNumbers = getGrib2Section(2); // Section 2: Local Use Section (optional)
        if (SectionNumbers.length > 1) {
        }

        SectionNumbers = getGrib2Section(3); // Section 3: Grid Definition Section

        if (SectionNumbers.length > 1) {
          _print("Grid Definition Template Number:\t");
          this.TypeOfProjection = U_NUMx2(SectionNumbers[13], SectionNumbers[14]);
          switch (this.TypeOfProjection) {
            case 0: GridDEF_ScanningMode = 72; _println("Latitude/longitude (equidistant cylindrical)"); break;
            case 1: GridDEF_ScanningMode = 72; _println("Rotated latitude/longitude"); break;
            case 2: GridDEF_ScanningMode = 72; _println("Stretched latitude/longitude"); break;
            case 3: GridDEF_ScanningMode = 72; _println("Stretched and rotated latitude/longitude"); break;
            case 4: GridDEF_ScanningMode = 48; _println("Variable resolution latitude/longitude"); break;
            case 5: GridDEF_ScanningMode = 48; _println("Variable resolution rotated latitude/longitude"); break;
            case 10: GridDEF_ScanningMode = 60; _println("Mercator"); break;
            case 12: GridDEF_ScanningMode = 60; _println("Transverse Mercator"); break;
            case 20: GridDEF_ScanningMode = 65; _println("Polar Stereographic Projection (can be north or south)"); GridDEF_ScanningMode = 65; break;
            case 30: GridDEF_ScanningMode = 65; _println("Lambert conformal (can be secant, tangent, conical, or bipolar)"); break;
            case 31: GridDEF_ScanningMode = 65; _println("Albers equal area"); break;
            case 40: GridDEF_ScanningMode = 72; _println("Gaussian latitude/longitude"); break;
            case 41: GridDEF_ScanningMode = 72; _println("Rotated Gaussian latitude/longitude"); break;
            case 42: GridDEF_ScanningMode = 72; _println("Stretched Gaussian latitude/longitude"); break;
            case 43:GridDEF_ScanningMode = 72;  _println("Stretched and rotated Gaussian latitude/longitude"); break;
            case 50: _println("Spherical harmonic coefficients"); break;
            case 51: _println("Rotated spherical harmonic coefficients"); break;
            case 52: _println("Stretched spherical harmonic coefficients"); break;
            case 53: _println("Stretched and rotated spherical harmonic coefficients"); break;
            case 90: GridDEF_ScanningMode = 64; _println("Space view perspective orthographic"); break;
            case 100: GridDEF_ScanningMode = 34; _println("Triangular grid based on an icosahedron"); break;
            case 110: GridDEF_ScanningMode = 57; _println("Equatorial azimuthal equidistant projection"); break;
            case 120: GridDEF_ScanningMode = 39; _println("Azimuth-range projection"); break;
            case 140: GridDEF_ScanningMode = 64; _println("Lambert azimuthal equal area projection"); break;
            case 204: GridDEF_ScanningMode = 72; _println("Curvilinear orthogonal grids"); break;
            case 1000: _println("Cross-section grid, with points equally spaced on the horizontal"); break;
            case 1100: GridDEF_ScanningMode = 51; _println("Hovmöller diagram grid, with points equally spaced on the horizontal"); break;
            case 1200: _println("Time section grid"); break;
            case 32768: GridDEF_ScanningMode = 72; _println("Rotated latitude/longitude (arakawa staggered E-grid)"); break;
            case 32769: GridDEF_ScanningMode = 72; _println("Rotated latitude/longitude (arakawa non-E staggered grid)"); break;
            case 65535: _println("Missing"); break;
            default : _println(this.TypeOfProjection); break;
          }

          _print("Number of data points (Nx * Ny):\t");
          this.Np = U_NUMx4(SectionNumbers[GridDEF_NumberOfDataPoints], SectionNumbers[GridDEF_NumberOfDataPoints + 1], SectionNumbers[GridDEF_NumberOfDataPoints + 2], SectionNumbers[GridDEF_NumberOfDataPoints + 3]);
          _println(this.Np);

          _print("Number of points along the X-axis:\t");
          this.Nx = U_NUMx4(SectionNumbers[GridDEF_NumberOfPointsAlongTheXaxis], SectionNumbers[GridDEF_NumberOfPointsAlongTheXaxis + 1], SectionNumbers[GridDEF_NumberOfPointsAlongTheXaxis + 2], SectionNumbers[GridDEF_NumberOfPointsAlongTheXaxis + 3]);
          _println(this.Nx);

          _print("Number of points along the Y-axis:\t");
          this.Ny = U_NUMx4(SectionNumbers[GridDEF_NumberOfPointsAlongTheYaxis], SectionNumbers[GridDEF_NumberOfPointsAlongTheYaxis + 1], SectionNumbers[GridDEF_NumberOfPointsAlongTheYaxis + 2], SectionNumbers[GridDEF_NumberOfPointsAlongTheYaxis + 3]);
          _println(this.Ny);

          if (this.TypeOfProjection == 0) { // Latitude/longitude

            this.ResolutionAndComponentFlags = SectionNumbers[GridDEF_LatLon_ResolutionAndComponentFlags];
            _println("Resolution and component flags:\t" + this.ResolutionAndComponentFlags);

            this.La1 = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_LatLon_LatitudeOfFirstGridPoint], SectionNumbers[GridDEF_LatLon_LatitudeOfFirstGridPoint + 1], SectionNumbers[GridDEF_LatLon_LatitudeOfFirstGridPoint + 2], SectionNumbers[GridDEF_LatLon_LatitudeOfFirstGridPoint + 3]);
            _println("Latitude of first grid point:\t" + this.La1);

            this.Lo1 = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_LatLon_LongitudeOfFirstGridPoint], SectionNumbers[GridDEF_LatLon_LongitudeOfFirstGridPoint + 1], SectionNumbers[GridDEF_LatLon_LongitudeOfFirstGridPoint + 2], SectionNumbers[GridDEF_LatLon_LongitudeOfFirstGridPoint + 3]);
            if (this.Lo1 == 180) this.Lo1 = -180;
            _println("Longitude of first grid point:\t" + this.Lo1);

            this.La2 = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_LatLon_LatitudeOfLastGridPoint], SectionNumbers[GridDEF_LatLon_LatitudeOfLastGridPoint + 1], SectionNumbers[GridDEF_LatLon_LatitudeOfLastGridPoint + 2], SectionNumbers[GridDEF_LatLon_LatitudeOfLastGridPoint + 3]);
            _println("Latitude of last grid point:\t" + this.La2);

            this.Lo2 = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_LatLon_LongitudeOfLastGridPoint], SectionNumbers[GridDEF_LatLon_LongitudeOfLastGridPoint + 1], SectionNumbers[GridDEF_LatLon_LongitudeOfLastGridPoint + 2], SectionNumbers[GridDEF_LatLon_LongitudeOfLastGridPoint + 3]);
            if (this.Lo2 < this.Lo1) this.Lo2 += 360;
            _println("Longitude of last grid point:\t" + this.Lo2);

          }
          else if (this.TypeOfProjection == 1) { // Rotated latitude/longitude

            this.ResolutionAndComponentFlags = SectionNumbers[GridDEF_LatLon_ResolutionAndComponentFlags];
            _println("Resolution and component flags:\t" + this.ResolutionAndComponentFlags);

            this.La1 = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_LatLon_LatitudeOfFirstGridPoint], SectionNumbers[GridDEF_LatLon_LatitudeOfFirstGridPoint + 1], SectionNumbers[GridDEF_LatLon_LatitudeOfFirstGridPoint + 2], SectionNumbers[GridDEF_LatLon_LatitudeOfFirstGridPoint + 3]);
            _println("Latitude of first grid point:\t" + this.La1);

            this.Lo1 = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_LatLon_LongitudeOfFirstGridPoint], SectionNumbers[GridDEF_LatLon_LongitudeOfFirstGridPoint + 1], SectionNumbers[GridDEF_LatLon_LongitudeOfFirstGridPoint + 2], SectionNumbers[GridDEF_LatLon_LongitudeOfFirstGridPoint + 3]);
            if (this.Lo1 == 180) this.Lo1 = -180;
            _println("Longitude of first grid point:\t" + this.Lo1);

            this.La2 = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_LatLon_LatitudeOfLastGridPoint], SectionNumbers[GridDEF_LatLon_LatitudeOfLastGridPoint + 1], SectionNumbers[GridDEF_LatLon_LatitudeOfLastGridPoint + 2], SectionNumbers[GridDEF_LatLon_LatitudeOfLastGridPoint + 3]);
            _println("Latitude of last grid point:\t" + this.La2);

            this.Lo2 = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_LatLon_LongitudeOfLastGridPoint], SectionNumbers[GridDEF_LatLon_LongitudeOfLastGridPoint + 1], SectionNumbers[GridDEF_LatLon_LongitudeOfLastGridPoint + 2], SectionNumbers[GridDEF_LatLon_LongitudeOfLastGridPoint + 3]);
            if (this.Lo2 < this.Lo1) this.Lo2 += 360;
            _println("Longitude of last grid point:\t" + this.Lo2);

            this.SouthLat = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_LatLon_SouthPoleLatitude], SectionNumbers[GridDEF_LatLon_SouthPoleLatitude + 1], SectionNumbers[GridDEF_LatLon_SouthPoleLatitude + 2], SectionNumbers[GridDEF_LatLon_SouthPoleLatitude + 3]);
            _println("Latitude of the southern pole of projection:\t" + this.SouthLat);

            this.SouthLon = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_LatLon_SouthPoleLongitude], SectionNumbers[GridDEF_LatLon_SouthPoleLongitude + 1], SectionNumbers[GridDEF_LatLon_SouthPoleLongitude + 2], SectionNumbers[GridDEF_LatLon_SouthPoleLongitude + 3]);
            _println("Longitude of the southern pole of projection:\t" + this.SouthLon);

            this.Rotation = S_NUMx4(SectionNumbers[GridDEF_LatLon_RotationOfProjection], SectionNumbers[GridDEF_LatLon_RotationOfProjection + 1], SectionNumbers[GridDEF_LatLon_RotationOfProjection + 2], SectionNumbers[GridDEF_LatLon_RotationOfProjection + 3]);
            _println("Angle of rotation of projection:\t" + this.Rotation);

          }
          else if (this.TypeOfProjection == 20) { // Polar Stereographic Projection

            this.ResolutionAndComponentFlags = SectionNumbers[GridDEF_Polar_ResolutionAndComponentFlags];
            _println("Resolution and component flags:\t" + this.ResolutionAndComponentFlags);

            this.La1 = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_Polar_LatitudeOfFirstGridPoint], SectionNumbers[GridDEF_Polar_LatitudeOfFirstGridPoint + 1], SectionNumbers[GridDEF_Polar_LatitudeOfFirstGridPoint + 2], SectionNumbers[GridDEF_Polar_LatitudeOfFirstGridPoint + 3]);
            _println("Latitude of first grid point:\t" + this.La1);

            this.Lo1 = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Polar_LongitudeOfFirstGridPoint], SectionNumbers[GridDEF_Polar_LongitudeOfFirstGridPoint + 1], SectionNumbers[GridDEF_Polar_LongitudeOfFirstGridPoint + 2], SectionNumbers[GridDEF_Polar_LongitudeOfFirstGridPoint + 3]);
            _println("Longitude of first grid point:\t" + this.Lo1);

            this.LaD = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_Polar_DeclinationOfTheGrid], SectionNumbers[GridDEF_Polar_DeclinationOfTheGrid + 1], SectionNumbers[GridDEF_Polar_DeclinationOfTheGrid + 2], SectionNumbers[GridDEF_Polar_DeclinationOfTheGrid + 3]);
            _println("Latitude where Dx and Dy are specified:\t" + this.LaD);

            this.LoV = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Polar_OrientationOfTheGrid], SectionNumbers[GridDEF_Polar_OrientationOfTheGrid + 1], SectionNumbers[GridDEF_Polar_OrientationOfTheGrid + 2], SectionNumbers[GridDEF_Polar_OrientationOfTheGrid + 3]);
            _println("Orientation of the grid:\t" + this.LoV);

            this.Dx = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Polar_XDirectionGridLength], SectionNumbers[GridDEF_Polar_XDirectionGridLength + 1], SectionNumbers[GridDEF_Polar_XDirectionGridLength + 2], SectionNumbers[GridDEF_Polar_XDirectionGridLength + 3]);
            _println("X-direction grid length (km):\t" + this.Dx);

            this.Dy = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Polar_YDirectionGridLength], SectionNumbers[GridDEF_Polar_YDirectionGridLength + 1], SectionNumbers[GridDEF_Polar_YDirectionGridLength + 2], SectionNumbers[GridDEF_Polar_YDirectionGridLength + 3]);
            _println("Y-direction grid length (km):\t" + this.Dy);

            this.PCF = SectionNumbers[GridDEF_Polar_ProjectionCenterFlag];
            _println("Projection center flag:\t" + this.PCF);

          }
          else if (this.TypeOfProjection == 30) { // Lambert Conformal Projection

            this.ResolutionAndComponentFlags = SectionNumbers[GridDEF_Lambert_ResolutionAndComponentFlags];
            _println("Resolution and component flags:\t" + this.ResolutionAndComponentFlags);

            this.La1 = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_Lambert_LatitudeOfFirstGridPoint], SectionNumbers[GridDEF_Lambert_LatitudeOfFirstGridPoint + 1], SectionNumbers[GridDEF_Lambert_LatitudeOfFirstGridPoint + 2], SectionNumbers[GridDEF_Lambert_LatitudeOfFirstGridPoint + 3]);
            _println("Latitude of first grid point:\t" + this.La1);

            this.Lo1 = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Lambert_LongitudeOfFirstGridPoint], SectionNumbers[GridDEF_Lambert_LongitudeOfFirstGridPoint + 1], SectionNumbers[GridDEF_Lambert_LongitudeOfFirstGridPoint + 2], SectionNumbers[GridDEF_Lambert_LongitudeOfFirstGridPoint + 3]);
            _println("Longitude of first grid point:\t" + this.Lo1);

            this.LaD = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_Lambert_DeclinationOfTheGrid], SectionNumbers[GridDEF_Lambert_DeclinationOfTheGrid + 1], SectionNumbers[GridDEF_Lambert_DeclinationOfTheGrid + 2], SectionNumbers[GridDEF_Lambert_DeclinationOfTheGrid + 3]);
            _println("Latitude where Dx and Dy are specified:\t" + this.LaD);

            this.LoV = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Lambert_OrientationOfTheGrid], SectionNumbers[GridDEF_Lambert_OrientationOfTheGrid + 1], SectionNumbers[GridDEF_Lambert_OrientationOfTheGrid + 2], SectionNumbers[GridDEF_Lambert_OrientationOfTheGrid + 3]);
            _println("Orientation of the grid:\t" + this.LoV);

            this.Dx = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Lambert_XDirectionGridLength], SectionNumbers[GridDEF_Lambert_XDirectionGridLength + 1], SectionNumbers[GridDEF_Lambert_XDirectionGridLength + 2], SectionNumbers[GridDEF_Lambert_XDirectionGridLength + 3]);
            _println("X-direction grid length (km):\t" + this.Dx);

            this.Dy = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Lambert_YDirectionGridLength], SectionNumbers[GridDEF_Lambert_YDirectionGridLength + 1], SectionNumbers[GridDEF_Lambert_YDirectionGridLength + 2], SectionNumbers[GridDEF_Lambert_YDirectionGridLength + 3]);
            _println("Y-direction grid length (km):\t" + this.Dy);

            this.PCF = SectionNumbers[GridDEF_Lambert_ProjectionCenterFlag];
            _println("Projection center flag:\t" + this.PCF);

            this.FirstLatIn = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_Lambert_1stLatitudeIn], SectionNumbers[GridDEF_Lambert_1stLatitudeIn + 1], SectionNumbers[GridDEF_Lambert_1stLatitudeIn + 2], SectionNumbers[GridDEF_Lambert_1stLatitudeIn + 3]);
            _println("First latitude from the pole at which the secant cone cuts the sphere:\t" + this.FirstLatIn);

            this.SecondLatIn = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_Lambert_2ndLatitudeIn], SectionNumbers[GridDEF_Lambert_2ndLatitudeIn + 1], SectionNumbers[GridDEF_Lambert_2ndLatitudeIn + 2], SectionNumbers[GridDEF_Lambert_2ndLatitudeIn + 3]);
            _println("Second latitude from the pole at which the secant cone cuts the sphere:\t" + this.SecondLatIn);

            this.SouthLat = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_Lambert_2ndLatitudeIn], SectionNumbers[GridDEF_Lambert_2ndLatitudeIn + 1], SectionNumbers[GridDEF_Lambert_2ndLatitudeIn + 2], SectionNumbers[GridDEF_Lambert_2ndLatitudeIn + 3]);
            _println("Latitude of the southern pole of projection:\t" + this.SouthLat);

            this.SouthLon = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Lambert_SouthPoleLongitude], SectionNumbers[GridDEF_Lambert_SouthPoleLongitude + 1], SectionNumbers[GridDEF_Lambert_SouthPoleLongitude + 2], SectionNumbers[GridDEF_Lambert_SouthPoleLongitude + 3]);
            _println("Longitude of the southern pole of projection:\t" + this.SouthLon);

          }
          else if (this.TypeOfProjection == 10) { // Mercator Projection

            this.ResolutionAndComponentFlags = SectionNumbers[GridDEF_Mercator_ResolutionAndComponentFlags];
            _println("Resolution and component flags:\t" + this.ResolutionAndComponentFlags);

            this.La1 = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_Mercator_LatitudeOfFirstGridPoint], SectionNumbers[GridDEF_Mercator_LatitudeOfFirstGridPoint + 1], SectionNumbers[GridDEF_Mercator_LatitudeOfFirstGridPoint + 2], SectionNumbers[GridDEF_Mercator_LatitudeOfFirstGridPoint + 3]);
            _println("Latitude of first grid point:\t" + this.La1);

            this.Lo1 = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Mercator_LongitudeOfFirstGridPoint], SectionNumbers[GridDEF_Mercator_LongitudeOfFirstGridPoint + 1], SectionNumbers[GridDEF_Mercator_LongitudeOfFirstGridPoint + 2], SectionNumbers[GridDEF_Mercator_LongitudeOfFirstGridPoint + 3]);
            _println("Longitude of first grid point:\t" + this.Lo1);

            this.LaD = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_Mercator_DeclinationOfTheGrid], SectionNumbers[GridDEF_Mercator_DeclinationOfTheGrid + 1], SectionNumbers[GridDEF_Mercator_DeclinationOfTheGrid + 2], SectionNumbers[GridDEF_Mercator_DeclinationOfTheGrid + 3]);
            _println("Latitude at which Di and Dj are specified:\t" + this.LaD);

            this.La2 = 0.000001f * S_NUMx4(SectionNumbers[GridDEF_Mercator_LatitudeOfLastGridPoint], SectionNumbers[GridDEF_Mercator_LatitudeOfLastGridPoint + 1], SectionNumbers[GridDEF_Mercator_LatitudeOfLastGridPoint + 2], SectionNumbers[GridDEF_Mercator_LatitudeOfLastGridPoint + 3]);
            _println("Latitude of last grid point:\t" + this.La2);

            this.Lo2 = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Mercator_LongitudeOfLastGridPoint], SectionNumbers[GridDEF_Mercator_LongitudeOfLastGridPoint + 1], SectionNumbers[GridDEF_Mercator_LongitudeOfLastGridPoint + 2], SectionNumbers[GridDEF_Mercator_LongitudeOfLastGridPoint + 3]);
            // Same wraparound fix the Latitude/longitude branch above
            // applies to its own Lo2 - Grib2Projection's MERCATOR branch
            // derives its x step directly from Lo2-Lo1, so Lo2 must come
            // out east of Lo1 (as GRIB2 scanning normally runs) for that
            // step to have the right sign.
            if (this.Lo2 < this.Lo1) this.Lo2 += 360;
            _println("Longitude of last grid point:\t" + this.Lo2);

            // Decoded for completeness, but the forward/inverse math
            // below (ported from grib2class.js's own _toMercator /
            // _fromMercator, itself verified against eccodes-synthesized
            // grids) only supports the common Orientation = 0 case (grid
            // i axis running due east-west) - see Grib2Projection's
            // MERCATOR branch and grib2class.js's README note for why.
            this.Orientation = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Mercator_OrientationOfTheGrid], SectionNumbers[GridDEF_Mercator_OrientationOfTheGrid + 1], SectionNumbers[GridDEF_Mercator_OrientationOfTheGrid + 2], SectionNumbers[GridDEF_Mercator_OrientationOfTheGrid + 3]);
            _println("Orientation of the grid:\t" + this.Orientation);

            this.Dx = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Mercator_XDirectionGridLength], SectionNumbers[GridDEF_Mercator_XDirectionGridLength + 1], SectionNumbers[GridDEF_Mercator_XDirectionGridLength + 2], SectionNumbers[GridDEF_Mercator_XDirectionGridLength + 3]);
            _println("X-direction (longitudinal) grid length (km):\t" + this.Dx);

            this.Dy = 0.000001f * U_NUMx4(SectionNumbers[GridDEF_Mercator_YDirectionGridLength], SectionNumbers[GridDEF_Mercator_YDirectionGridLength + 1], SectionNumbers[GridDEF_Mercator_YDirectionGridLength + 2], SectionNumbers[GridDEF_Mercator_YDirectionGridLength + 3]);
            _println("Y-direction (latitudinal) grid length (km):\t" + this.Dy);

          }

          _print("Flag bit numbers:\n");
          this.Flag_BitNumbers = binary(this.ResolutionAndComponentFlags, 8);
          {
            if (this.Flag_BitNumbers.substring(2, 3).equals("0")) {
              _println("\ti direction increments not given");
            }
            else {
              _println("\ti direction increments given");
            }

            if (this.Flag_BitNumbers.substring(3, 4).equals("0")) {
              _println("\tj direction increments not given");
            }
            else {
              _println("\tj direction increments given");
            }

            if (this.Flag_BitNumbers.substring(4, 5).equals("0")) {
              _println("\tResolved u- and v- components of vector quantities relative to easterly and northerly directions");
            }
            else {
              _println("\tResolved u- and v- components of vector quantities relative to the defined grid in the direction of increasing x and y (or i and j) coordinates respectively");
            }
          }

          _print("Scanning mode:\t");
          this.ScanningMode = SectionNumbers[GridDEF_ScanningMode];
          _println(this.ScanningMode);

          this.ScanX = 1;
          this.ScanY = 1;

          _print("Mode bit numbers:\n");
          this.Mode_BitNumbers = binary(this.ScanningMode, 8);
          {
            if (this.Mode_BitNumbers.substring(0, 1).equals("0")) {
              _println("\tPoints of first row or column scan in the +i (+x) direction");
            }
            else {
              _println("\tPoints of first row or column scan in the -i (-x) direction");
              this.ScanX = 0;
            }

            if (this.Mode_BitNumbers.substring(1, 2).equals("0")) {
              _println("\tPoints of first row or column scan in the -j (-y) direction");
            }
            else {
              _println("\tPoints of first row or column scan in the +j (+y) direction");
              this.ScanY = 0;
            }

            if (this.Mode_BitNumbers.substring(2, 3).equals("0")) {
              _println("\tAdjacent points in i (x) direction are consecutive");
            }
            else {
              _println("\tAdjacent points in j (y) direction is consecutive");
            }

            if (this.Mode_BitNumbers.substring(3, 4).equals("0")) {
              _println("\tAll rows scan in the same direction");
            }
            else {
              _println("\tAdjacent rows scan in opposite directions");
            }
          }
        }

        SectionNumbers = getGrib2Section(4); // Section 4: Product Definition Section

        if (SectionNumbers.length > 1) {
          _print("Number of coordinate values after Template:\t");
          this.NumberOfCoordinateValuesAfterTemplate = U_NUMx2(SectionNumbers[6], SectionNumbers[7]);
          _println(this.NumberOfCoordinateValuesAfterTemplate);

          _print("Number of coordinate values after Template:\t");
          this.ProductDefinitionTemplateNumber = U_NUMx2(SectionNumbers[8], SectionNumbers[9]);
          switch (this.ProductDefinitionTemplateNumber) {
            case 0: _println("Analysis or forecast at a horizontal level or in a horizontal layer at a point in time. (see Template 4.0)"); break;
            case 1: _println("Individual ensemble forecast, control and perturbed, at a horizontal level or in a horizontal layer at a point in time. (see Template 4.1)"); break;
            case 2: _println("Derived forecasts based on all ensemble members at a horizontal level or in a horizontal layer at a point in time. (see Template 4.2)"); break;
            case 3: _println("Derived forecasts based on a cluster of ensemble members over a rectangular area at a horizontal level or in a horizontal layer at a point in time. (see Template 4.3)"); break;
            case 4: _println("Derived forecasts based on a cluster of ensemble members over a circular area at a horizontal level or in a horizontal layer at a point in time. (see Template 4.4)"); break;
            case 5: _println("Probability forecasts at a horizontal level or in a horizontal layer at a point in time. (see Template 4.5)"); break;
            case 6: _println("Percentile forecasts at a horizontal level or in a horizontal layer at a point in time. (see Template 4.6)"); break;
            case 7: _println("Analysis or forecast error at a horizontal level or in a horizontal layer at a point in time. (see Template 4.7)"); break;
            case 8: _println("Average, accumulation, extreme values or other statistically processed values at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval. (see Template 4.8)"); break;
            case 9: _println("Probability forecasts at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval. (see Template 4.9)"); break;
            case 10: _println("Percentile forecasts at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval. (see Template 4.10)"); break;
            case 11: _println("Individual ensemble forecast, control and perturbed, at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval. (see Template 4.11)"); break;
            case 12: _println("Derived forecasts based on all ensemble members at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval. (see Template 4.12)"); break;
            case 13: _println("Derived forecasts based on a cluster of ensemble members over a rectangular area at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval. (see Template 4.13)"); break;
            case 14: _println("Derived forecasts based on a cluster of ensemble members over a circular area at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval. (see Template 4.14)"); break;
            case 15: _println("Average, accumulation, extreme values or other statistically-processed values over a spatial area at a horizontal level or in a horizontal layer at a point in time. (see Template 4.15)"); break;
            case 20: _println("Radar product (see Template 4.20)"); break;
            case 30: _println("Satellite product (see Template 4.30) NOTE:This template is deprecated. Template 4.31 should be used instead."); break;
            case 31: _println("Satellite product (see Template 4.31)"); break;
            case 32: _println("Analysis or forecast at a horizontal level or in a horizontal layer at a point in time for simulate (synthetic) staellite data (see Template 4.32)"); break;
            case 40: _println("Analysis or forecast at a horizontal level or in a horizontal layer at a point in time for atmospheric chemical constituents. (see Template 4.40)"); break;
            case 41: _println("Individual ensemble forecast, control and perturbed, at a horizontal level or in a horizontal layer at a point in time for atmospheric chemical constituents. (see Template 4.41)"); break;
            case 42: _println("Average, accumulation, and/or extreme values or other statistically processed values at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval for atmospheric chemical constituents. (see Template 4.42)"); break;
            case 43: _println("Individual ensemble forecast, control and perturbed, at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval for atmospheric chemical constituents. (see Template 4.43)"); break;
            case 44: _println("Analysis or forecast at a horizontal level or in a horizontal layer at a point in time for aerosol. (see Template 4.44)"); break;
            case 45: _println("Individual ensemble forecast, control and perturbed, at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval for aerosol. (see Template 4.45)"); break;
            case 46: _println("Average, accumulation, and/or extreme values or other statistically processed values at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval for aerosol. (see Template 4.46)"); break;
            case 47: _println("Individual ensemble forecast, control and perturbed, at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval for aerosol. (see Template 4.47)"); break;
            case 48: _println("Analysis or forecast at a horizontal level or in a horizontal layer at a point in time for aerosol. (see Template 4.48)"); break;
            case 51: _println("Categorical forecast at a horizontal level or in a horizontal layer at a point in time. (see Template 4.51)"); break;
            case 91: _println("Categorical forecast at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval. (see Template 4.91)"); break;
            case 254: _println("CCITT IA5 character string (see Template 4.254)"); break;
            case 1000: _println("Cross-section of analysis and forecast at a point in time. (see Template 4.1000)"); break;
            case 1001: _println("Cross-section of averaged or otherwise statistically processed analysis or forecast over a range of time. (see Template 4.1001)"); break;
            case 1002: _println("Cross-section of analysis and forecast, averaged or otherwise statistically-processed over latitude or longitude. (see Template 4.1002)"); break;
            case 1100: _println("Hovmoller-type grid with no averaging or other statistical processing (see Template 4.1100)"); break;
            case 1101: _println("Hovmoller-type grid with averaging or other statistical processing (see Template 4.1101)"); break;
            case 65535: _println("Missing"); break;
            default : _println(this.ProductDefinitionTemplateNumber); break;
          }

          _print("Category of parameters by product discipline:\t");
          this.CategoryOfParametersByProductDiscipline = SectionNumbers[10];
          if (this.DisciplineOfProcessedData == 0) { // Meteorological
            switch (this.CategoryOfParametersByProductDiscipline) {
              case 0: _println("Temperature"); break;
              case 1: _println("Moisture"); break;
              case 2: _println("Momentum"); break;
              case 3: _println("Mass"); break;
              case 4: _println("Short-wave Radiation"); break;
              case 5: _println("Long-wave Radiation"); break;
              case 6: _println("Cloud"); break;
              case 7: _println("Thermodynamic Stability indices"); break;
              case 8: _println("Kinematic Stability indices"); break;
              case 9: _println("Temperature Probabilities"); break;
              case 10: _println("Moisture Probabilities"); break;
              case 11: _println("Momentum Probabilities"); break;
              case 12: _println("Mass Probabilities"); break;
              case 13: _println("Aerosols"); break;
              case 14: _println("Trace gases (e.g., ozone, CO2)"); break;
              case 15: _println("Radar"); break;
              case 16: _println("Forecast Radar Imagery"); break;
              case 17: _println("Electro-dynamics"); break;
              case 18: _println("Nuclear/radiology"); break;
              case 19: _println("Physical atmospheric properties"); break;
              case 190: _println("CCITT IA5 string"); break;
              case 191: _println("Miscellaneous"); break;
              case 255: _println("Missing"); break;
              default : _println(this.CategoryOfParametersByProductDiscipline); break;
            }
          }
          else {
            _println(this.CategoryOfParametersByProductDiscipline);
          }

          _print("Parameter number by product discipline and parameter category:\t");
          this.ParameterNumberByProductDisciplineAndParameterCategory = SectionNumbers[11];

          if (this.DisciplineOfProcessedData == 0) { // Meteorological
            if (this.CategoryOfParametersByProductDiscipline == 0) { // Temperature
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Temperature(K)"; break;
                case 1: this.ParameterNameAndUnit = "Virtual Temperature(K)"; break;
                case 2: this.ParameterNameAndUnit = "Potential Temperature(K)"; break;
                case 3: this.ParameterNameAndUnit = "Pseudo-Adiabatic Potential Temperature (or Equivalent Potential Temperature)(K)"; break;
                case 4: this.ParameterNameAndUnit = "Maximum Temperature*(K)"; break;
                case 5: this.ParameterNameAndUnit = "Minimum Temperature*(K)"; break;
                case 6: this.ParameterNameAndUnit = "Dew Point Temperature(K)"; break;
                case 7: this.ParameterNameAndUnit = "Dew Point Depression (or Deficit)(K)"; break;
                case 8: this.ParameterNameAndUnit = "Lapse Rate(K m-1)"; break;
                case 9: this.ParameterNameAndUnit = "Temperature Anomaly(K)"; break;
                case 10: this.ParameterNameAndUnit = "Latent Heat Net Flux(W m-2)"; break;
                case 11: this.ParameterNameAndUnit = "Sensible Heat Net Flux(W m-2)"; break;
                case 12: this.ParameterNameAndUnit = "Heat Index(K)"; break;
                case 13: this.ParameterNameAndUnit = "Wind Chill Factor(K)"; break;
                case 14: this.ParameterNameAndUnit = "Minimum Dew Point Depression*(K)"; break;
                case 15: this.ParameterNameAndUnit = "Virtual Potential Temperature(K)"; break;
                case 16: this.ParameterNameAndUnit = "Snow Phase Change Heat Flux(W m-2)"; break;
                case 17: this.ParameterNameAndUnit = "Skin Temperature(K)"; break;
                case 18: this.ParameterNameAndUnit = "Snow Temperature (top of snow)(K)"; break;
                case 19: this.ParameterNameAndUnit = "Turbulent Transfer Coefficient for Heat(Numeric)"; break;
                case 20: this.ParameterNameAndUnit = "Turbulent Diffusion Coefficient for Heat(m2s-1)"; break;
                case 21: this.ParameterNameAndUnit = "Apparent Temperature(K)"; break;
                case 22: this.ParameterNameAndUnit = "Temperature Tendency due to Shortwave Radiation(K s-1)"; break;
                case 23: this.ParameterNameAndUnit = "Temperature Tendency due to Longwave Radiation(K s-1)"; break;
                case 24: this.ParameterNameAndUnit = "Temperature Tendency due to Shortwave Radiation, Clear Sky(K s-1)"; break;
                case 25: this.ParameterNameAndUnit = "Temperature Tendency due to Longwave Radiation, Clear Sky(K s-1)"; break;
                case 26: this.ParameterNameAndUnit = "Temperature Tendency due to parameterizations(K s-1)"; break;
                case 27: this.ParameterNameAndUnit = "Wet-Bulb Temperature(K)"; break;
                case 28: this.ParameterNameAndUnit = "Unbalanced Component of Temperature(K)"; break;
                case 29: this.ParameterNameAndUnit = "Temperature Advection(K s-1)"; break;
                case 30: this.ParameterNameAndUnit = "Latent Heat Net Flux Due to Evaporation(W m-2)"; break;
                case 31: this.ParameterNameAndUnit = "Latent Heat Net Flux Due to Sublimation(W m-2)"; break;
                case 32: this.ParameterNameAndUnit = "Wet-Bulb Potential Temperature(K)"; break;
                case 192: this.ParameterNameAndUnit = "Snow Phase Change Heat Flux(W m-2)"; break;
                case 193: this.ParameterNameAndUnit = "Temperature Tendency by All Radiation(K s-1)"; break;
                case 194: this.ParameterNameAndUnit = "Relative Error Variance()"; break;
                case 195: this.ParameterNameAndUnit = "Large Scale Condensate Heating Rate(K/s)"; break;
                case 196: this.ParameterNameAndUnit = "Deep Convective Heating Rate(K/s)"; break;
                case 197: this.ParameterNameAndUnit = "Total Downward Heat Flux at Surface(W m-2)"; break;
                case 198: this.ParameterNameAndUnit = "Temperature Tendency by All Physics(K s-1)"; break;
                case 199: this.ParameterNameAndUnit = "Temperature Tendency by Non-radiation Physics(K s-1)"; break;
                case 200: this.ParameterNameAndUnit = "Standard Dev. of IR Temp. over 1x1 deg. area(K)"; break;
                case 201: this.ParameterNameAndUnit = "Shallow Convective Heating Rate(K/s)"; break;
                case 202: this.ParameterNameAndUnit = "Vertical Diffusion Heating rate(K/s)"; break;
                case 203: this.ParameterNameAndUnit = "Potential Temperature at Top of Viscous Sublayer(K)"; break;
                case 204: this.ParameterNameAndUnit = "Tropical Cyclone Heat Potential(J/m2K)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 1) { // Moisture
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Specific Humidity(kg kg-1)"; break;
                case 1: this.ParameterNameAndUnit = "Relative Humidity(%)"; break;
                case 2: this.ParameterNameAndUnit = "Humidity Mixing Ratio(kg kg-1)"; break;
                case 3: this.ParameterNameAndUnit = "Precipitable Water(kg m-2)"; break;
                case 4: this.ParameterNameAndUnit = "Vapour Pressure(Pa)"; break;
                case 5: this.ParameterNameAndUnit = "Saturation Deficit(Pa)"; break;
                case 6: this.ParameterNameAndUnit = "Evaporation(kg m-2)"; break;
                case 7: this.ParameterNameAndUnit = "Precipitation Rate *(kg m-2 s-1)"; break;
                case 8: this.ParameterNameAndUnit = "Total Precipitation ***(kg m-2)"; break;
                case 9: this.ParameterNameAndUnit = "Large-Scale Precipitation (non-convective) ***(kg m-2)"; break;
                case 10: this.ParameterNameAndUnit = "Convective Precipitation ***(kg m-2)"; break;
                case 11: this.ParameterNameAndUnit = "Snow Depth(m)"; break;
                case 12: this.ParameterNameAndUnit = "Snowfall Rate Water Equivalent *(kg m-2 s-1)"; break;
                case 13: this.ParameterNameAndUnit = "Water Equivalent of Accumulated Snow Depth ***(kg m-2)"; break;
                case 14: this.ParameterNameAndUnit = "Convective Snow ***(kg m-2)"; break;
                case 15: this.ParameterNameAndUnit = "Large-Scale Snow ***(kg m-2)"; break;
                case 16: this.ParameterNameAndUnit = "Snow Melt(kg m-2)"; break;
                case 17: this.ParameterNameAndUnit = "Snow Age(day)"; break;
                case 18: this.ParameterNameAndUnit = "Absolute Humidity(kg m-3)"; break;
                case 19: this.ParameterNameAndUnit = "Precipitation Type(See Table 4.201)"; break;
                case 20: this.ParameterNameAndUnit = "Integrated Liquid Water(kg m-2)"; break;
                case 21: this.ParameterNameAndUnit = "Condensate(kg kg-1)"; break;
                case 22: this.ParameterNameAndUnit = "Cloud Mixing Ratio(kg kg-1)"; break;
                case 23: this.ParameterNameAndUnit = "Ice Water Mixing Ratio(kg kg-1)"; break;
                case 24: this.ParameterNameAndUnit = "Rain Mixing Ratio(kg kg-1)"; break;
                case 25: this.ParameterNameAndUnit = "Snow Mixing Ratio(kg kg-1)"; break;
                case 26: this.ParameterNameAndUnit = "Horizontal Moisture Convergence(kg kg-1 s-1)"; break;
                case 27: this.ParameterNameAndUnit = "Maximum Relative Humidity *(%)"; break;
                case 28: this.ParameterNameAndUnit = "Maximum Absolute Humidity *(kg m-3)"; break;
                case 29: this.ParameterNameAndUnit = "Total Snowfall ***(m)"; break;
                case 30: this.ParameterNameAndUnit = "Precipitable Water Category(See Table 4.202)"; break;
                case 31: this.ParameterNameAndUnit = "Hail(m)"; break;
                case 32: this.ParameterNameAndUnit = "Graupel(kg kg-1)"; break;
                case 33: this.ParameterNameAndUnit = "Categorical Rain(Code table 4.222)"; break;
                case 34: this.ParameterNameAndUnit = "Categorical Freezing Rain(Code table 4.222)"; break;
                case 35: this.ParameterNameAndUnit = "Categorical Ice Pellets(Code table 4.222)"; break;
                case 36: this.ParameterNameAndUnit = "Categorical Snow(Code table 4.222)"; break;
                case 37: this.ParameterNameAndUnit = "Convective Precipitation Rate(kg m-2 s-1)"; break;
                case 38: this.ParameterNameAndUnit = "Horizontal Moisture Divergence(kg kg-1 s-1)"; break;
                case 39: this.ParameterNameAndUnit = "Percent frozen precipitation(%)"; break;
                case 40: this.ParameterNameAndUnit = "Potential Evaporation(kg m-2)"; break;
                case 41: this.ParameterNameAndUnit = "Potential Evaporation Rate(W m-2)"; break;
                case 42: this.ParameterNameAndUnit = "Snow Cover(%)"; break;
                case 43: this.ParameterNameAndUnit = "Rain Fraction of Total Cloud Water(Proportion)"; break;
                case 44: this.ParameterNameAndUnit = "Rime Factor(Numeric)"; break;
                case 45: this.ParameterNameAndUnit = "Total Column Integrated Rain(kg m-2)"; break;
                case 46: this.ParameterNameAndUnit = "Total Column Integrated Snow(kg m-2)"; break;
                case 47: this.ParameterNameAndUnit = "Large Scale Water Precipitation (Non-Convective) ***(kg m-2)"; break;
                case 48: this.ParameterNameAndUnit = "Convective Water Precipitation ***(kg m-2)"; break;
                case 49: this.ParameterNameAndUnit = "Total Water Precipitation ***(kg m-2)"; break;
                case 50: this.ParameterNameAndUnit = "Total Snow Precipitation ***(kg m-2)"; break;
                case 51: this.ParameterNameAndUnit = "Total Column Water (Vertically integrated total water (vapour+cloud water/ice)(kg m-2)"; break;
                case 52: this.ParameterNameAndUnit = "Total Precipitation Rate **(kg m-2 s-1)"; break;
                case 53: this.ParameterNameAndUnit = "Total Snowfall Rate Water Equivalent **(kg m-2 s-1)"; break;
                case 54: this.ParameterNameAndUnit = "Large Scale Precipitation Rate(kg m-2 s-1)"; break;
                case 55: this.ParameterNameAndUnit = "Convective Snowfall Rate Water Equivalent(kg m-2 s-1)"; break;
                case 56: this.ParameterNameAndUnit = "Large Scale Snowfall Rate Water Equivalent(kg m-2 s-1)"; break;
                case 57: this.ParameterNameAndUnit = "Total Snowfall Rate(m s-1)"; break;
                case 58: this.ParameterNameAndUnit = "Convective Snowfall Rate(m s-1)"; break;
                case 59: this.ParameterNameAndUnit = "Large Scale Snowfall Rate(m s-1)"; break;
                case 60: this.ParameterNameAndUnit = "Snow Depth Water Equivalent(kg m-2)"; break;
                case 61: this.ParameterNameAndUnit = "Snow Density(kg m-3)"; break;
                case 62: this.ParameterNameAndUnit = "Snow Evaporation(kg m-2)"; break;
                case 64: this.ParameterNameAndUnit = "Total Column Integrated Water Vapour(kg m-2)"; break;
                case 65: this.ParameterNameAndUnit = "Rain Precipitation Rate(kg m-2 s-1)"; break;
                case 66: this.ParameterNameAndUnit = "Snow Precipitation Rate(kg m-2 s-1)"; break;
                case 67: this.ParameterNameAndUnit = "Freezing Rain Precipitation Rate(kg m-2 s-1)"; break;
                case 68: this.ParameterNameAndUnit = "Ice Pellets Precipitation Rate(kg m-2 s-1)"; break;
                case 69: this.ParameterNameAndUnit = "Total Column Integrate Cloud Water(kg m-2)"; break;
                case 70: this.ParameterNameAndUnit = "Total Column Integrate Cloud Ice(kg m-2)"; break;
                case 71: this.ParameterNameAndUnit = "Hail Mixing Ratio(kg kg-1)"; break;
                case 72: this.ParameterNameAndUnit = "Total Column Integrate Hail(kg m-2)"; break;
                case 73: this.ParameterNameAndUnit = "Hail Prepitation Rate(kg m-2 s-1)"; break;
                case 74: this.ParameterNameAndUnit = "Total Column Integrate Graupel(kg m-2)"; break;
                case 75: this.ParameterNameAndUnit = "Graupel (Snow Pellets) Prepitation Rate(kg m-2 s-1)"; break;
                case 76: this.ParameterNameAndUnit = "Convective Rain Rate(kg m-2 s-1)"; break;
                case 77: this.ParameterNameAndUnit = "Large Scale Rain Rate(kg m-2 s-1)"; break;
                case 78: this.ParameterNameAndUnit = "Total Column Integrate Water (All components including precipitation)(kg m-2)"; break;
                case 79: this.ParameterNameAndUnit = "Evaporation Rate(kg m-2 s-1)"; break;
                case 80: this.ParameterNameAndUnit = "Total Condensatea(kg kg-1)"; break;
                case 81: this.ParameterNameAndUnit = "Total Column-Integrate Condensate(kg m-2)"; break;
                case 82: this.ParameterNameAndUnit = "Cloud Ice Mixing Ratio(kg kg-1)"; break;
                case 83: this.ParameterNameAndUnit = "Specific Cloud Liquid Water Content(kg kg-1)"; break;
                case 84: this.ParameterNameAndUnit = "Specific Cloud Ice Water Content(kg kg-1)"; break;
                case 85: this.ParameterNameAndUnit = "Specific Rain Water Content(kg kg-1)"; break;
                case 86: this.ParameterNameAndUnit = "Specific Snow Water Content(kg kg-1)"; break;
                case 90: this.ParameterNameAndUnit = "Total Kinematic Moisture Flux(kg kg-1 m s-1)"; break;
                case 91: this.ParameterNameAndUnit = "U-component (zonal) Kinematic Moisture Flux(kg kg-1 m s-1)"; break;
                case 92: this.ParameterNameAndUnit = "V-component (meridional) Kinematic Moisture Flux(kg kg-1 m s-1)"; break;
                case 93: this.ParameterNameAndUnit = "Relative Humidity With Respect to Water(%)"; break;
                case 94: this.ParameterNameAndUnit = "Relative Humidity With Respect to Ice(%)"; break;
                case 95: this.ParameterNameAndUnit = "Freezing or Frozen Precipitation Rate(kg m-2 s-1)"; break;
                case 96: this.ParameterNameAndUnit = "Mass Density of Rain(kg m-3)"; break;
                case 97: this.ParameterNameAndUnit = "Mass Density of Snow(kg m-3)"; break;
                case 98: this.ParameterNameAndUnit = "Mass Density of Graupel(kg m-3)"; break;
                case 99: this.ParameterNameAndUnit = "Mass Density of Hail(kg m-3)"; break;
                case 100: this.ParameterNameAndUnit = "Specific Number Concentration of Rain(kg-1)"; break;
                case 101: this.ParameterNameAndUnit = "Specific Number Concentration of Snow(kg-1)"; break;
                case 102: this.ParameterNameAndUnit = "Specific Number Concentration of Graupel(kg-1)"; break;
                case 103: this.ParameterNameAndUnit = "Specific Number Concentration of Hail(kg-1)"; break;
                case 104: this.ParameterNameAndUnit = "Number Density of Rain(m-3)"; break;
                case 105: this.ParameterNameAndUnit = "Number Density of Snow(m-3)"; break;
                case 106: this.ParameterNameAndUnit = "Number Density of Graupel(m-3)"; break;
                case 107: this.ParameterNameAndUnit = "Number Density of Hail(m-3)"; break;
                case 108: this.ParameterNameAndUnit = "Specific Humidity Tendency due to Parameterizations(kg kg-1 s-1)"; break;
                case 109: this.ParameterNameAndUnit = "Mass Density of Liquid Water Coating on Hail Expressed as Mass of Liquid Water per Unit Volume of Air(kg m-3)"; break;
                case 110: this.ParameterNameAndUnit = "Specific Mass of Liquid Water Coating on Hail Expressed as Mass of Liquid Water per Unit Mass of Moist Air(kg kg-1)"; break;
                case 111: this.ParameterNameAndUnit = "Mass Mixing Ratio of Liquid Water Coating on Hail Expressed as Mass of Liquid Water per Unit Mass of Dry Air(kg kg-1)"; break;
                case 112: this.ParameterNameAndUnit = "Mass Density of Liquid Water Coating on Graupel Expressed as Mass of Liquid Water per Unit Volume of Air(kg m-3)"; break;
                case 113: this.ParameterNameAndUnit = "Specific Mass of Liquid Water Coating on Graupel Expressed as Mass of Liquid Water per Unit Mass of Moist Air(kg kg-1)"; break;
                case 114: this.ParameterNameAndUnit = "Mass Mixing Ratio of Liquid Water Coating on Graupel Expressed as Mass of Liquid Water per Unit Mass of Dry Air(kg kg-1)"; break;
                case 115: this.ParameterNameAndUnit = "Mass Density of Liquid Water Coating on Snow Expressed as Mass of Liquid Water per Unit Volume of Air(kg m-3)"; break;
                case 116: this.ParameterNameAndUnit = "Specific Mass of Liquid Water Coating on Snow Expressed as Mass of Liquid Water per Unit Mass of Moist Air(kg kg-1)"; break;
                case 117: this.ParameterNameAndUnit = "Mass Mixing Ratio of Liquid Water Coating on Snow Expressed as Mass of Liquid Water per Unit Mass of Dry Air(kg kg-1)"; break;
                case 118: this.ParameterNameAndUnit = "Unbalanced Component of Specific Humidity(kg kg-1)"; break;
                case 119: this.ParameterNameAndUnit = "Unbalanced Component of Specific Cloud Liquid Water content(kg kg-1)"; break;
                case 120: this.ParameterNameAndUnit = "Unbalanced Component of Specific Cloud Ice Water content(kg kg-1)"; break;
                case 121: this.ParameterNameAndUnit = "Fraction of Snow Cover(Proportion)"; break;
                case 122: this.ParameterNameAndUnit = "Precipitation intensity index(See Table 4.247)"; break;
                case 123: this.ParameterNameAndUnit = "Dominant precipitation type(See Table 4.201)"; break;
                case 124: this.ParameterNameAndUnit = "Presence of showers(See Table 4.222)"; break;
                case 125: this.ParameterNameAndUnit = "Presence of blowing snow(See Table 4.222)"; break;
                case 126: this.ParameterNameAndUnit = "Presence of blizzard(See Table 4.222)"; break;
                case 127: this.ParameterNameAndUnit = "Ice pellets (non-water equivalent) precipitation rate(m s-1)"; break;
                case 128: this.ParameterNameAndUnit = "Total solid precipitation rate(kg m-2 s-1)"; break;
                case 129: this.ParameterNameAndUnit = "Effective Radius of Cloud Water(m)"; break;
                case 130: this.ParameterNameAndUnit = "Effective Radius of Rain(m)"; break;
                case 131: this.ParameterNameAndUnit = "Effective Radius of Cloud Ice(m)"; break;
                case 132: this.ParameterNameAndUnit = "Effective Radius of Snow(m)"; break;
                case 133: this.ParameterNameAndUnit = "Effective Radius of Graupel(m)"; break;
                case 134: this.ParameterNameAndUnit = "Effective Radius of Hail(m)"; break;
                case 135: this.ParameterNameAndUnit = "Effective Radius of Subgrid Liquid Clouds(m)"; break;
                case 136: this.ParameterNameAndUnit = "Effective Radius of Subgrid Ice Clouds(m)"; break;
                case 137: this.ParameterNameAndUnit = "Effective Aspect Ratio of Rain)"; break;
                case 138: this.ParameterNameAndUnit = "Effective Aspect Ratio of Cloud Ice)"; break;
                case 139: this.ParameterNameAndUnit = "Effective Aspect Ratio of Snow)"; break;
                case 140: this.ParameterNameAndUnit = "Effective Aspect Ratio of Graupel)"; break;
                case 141: this.ParameterNameAndUnit = "Effective Aspect Ratio of Hail)"; break;
                case 142: this.ParameterNameAndUnit = "Effective Aspect Ratio of Subgrid Ice Clouds)"; break;
                case 143: this.ParameterNameAndUnit = "Potential evaporation rate(kg m-2 s-1)"; break;
                case 144: this.ParameterNameAndUnit = "Specific rain water content (convective)(kg kg-1)"; break;
                case 145: this.ParameterNameAndUnit = "Specific snow water content (convective)(kg kg-1)"; break;
                case 146: this.ParameterNameAndUnit = "Cloud ice precipitation rate(kg m-2 s-1)"; break;
                case 147: this.ParameterNameAndUnit = "Character of precipitation(See Table 4.249)"; break;
                case 148: this.ParameterNameAndUnit = "Snow evaporation rate(kg m-2 s-1)"; break;
                case 149: this.ParameterNameAndUnit = "Cloud water mixing ratio(kg kg-1)"; break;
                case 150: this.ParameterNameAndUnit = "Column integrated eastward water vapor mass flux(kg m-1s-1)"; break;
                case 151: this.ParameterNameAndUnit = "Column integrated northward water vapor mass flux(kg m-1s-1)"; break;
                case 152: this.ParameterNameAndUnit = "Column integrated eastward cloud liquid water mass flux(kg m-1s-1)"; break;
                case 153: this.ParameterNameAndUnit = "Column integrated northward cloud liquid water mass flux(kg m-1s-1)"; break;
                case 154: this.ParameterNameAndUnit = "Column integrated eastward cloud ice mass flux(kg m-1s-1)"; break;
                case 155: this.ParameterNameAndUnit = "Column integrated northward cloud ice mass flux(kg m-1s-1)"; break;
                case 156: this.ParameterNameAndUnit = "Column integrated eastward rain mass flux(kg m-1s-1)"; break;
                case 157: this.ParameterNameAndUnit = "Column integrated northward rain mass flux(kg m-1s-1)"; break;
                case 158: this.ParameterNameAndUnit = "Column integrated eastward snow mass flux(kg m-1s-1)"; break;
                case 159: this.ParameterNameAndUnit = "Column integrated northward snow mass flux(kg m-1s-1)"; break;
                case 160: this.ParameterNameAndUnit = "Column integrated divergence of water vapor mass flux(kg m-1s-1)"; break;
                case 161: this.ParameterNameAndUnit = "Column integrated divergence of cloud liquid water mass flux(kg m-1s-1)"; break;
                case 162: this.ParameterNameAndUnit = "Column integrated divergence of cloud ice mass flux(kg m-1s-1)"; break;
                case 163: this.ParameterNameAndUnit = "Column integrated divergence of rain mass flux(kg m-1s-1)"; break;
                case 164: this.ParameterNameAndUnit = "Column integrated divergence of snow mass flux(kg m-1s-1)"; break;
                case 165: this.ParameterNameAndUnit = "Column integrated divergence of total water mass flux(kg m-1s-1)"; break;
                case 166: this.ParameterNameAndUnit = "Column integrated water vapor flux(kg m-1s-1)"; break;
                case 167: this.ParameterNameAndUnit = "Total column supercooled liquid water(kg m-2)"; break;
                case 168: this.ParameterNameAndUnit = "Saturation specific humidity with respect to water(kg m-3)"; break;
                case 169: this.ParameterNameAndUnit = "Total column integrated saturation specific humidity with respect to water(kg m-2)"; break;
                case 170: this.ParameterNameAndUnit = "Mean Mass Diameter of Hail(m)"; break;
                case 171: this.ParameterNameAndUnit = "Estimated Maximum Diameter of Hail(m)"; break;
                case 192: this.ParameterNameAndUnit = "Categorical Rain(Code table 4.222)"; break;
                case 193: this.ParameterNameAndUnit = "Categorical Freezing Rain(Code table 4.222)"; break;
                case 194: this.ParameterNameAndUnit = "Categorical Ice Pellets(Code table 4.222)"; break;
                case 195: this.ParameterNameAndUnit = "Categorical Snow(Code table 4.222)"; break;
                case 196: this.ParameterNameAndUnit = "Convective Precipitation Rate(kg m-2 s-1)"; break;
                case 197: this.ParameterNameAndUnit = "Horizontal Moisture Divergence(kg kg-1 s-1)"; break;
                case 198: this.ParameterNameAndUnit = "Minimum Relative Humidity(%)"; break;
                case 199: this.ParameterNameAndUnit = "Potential Evaporation(kg m-2)"; break;
                case 200: this.ParameterNameAndUnit = "Potential Evaporation Rate(W m-2)"; break;
                case 201: this.ParameterNameAndUnit = "Snow Cover(%)"; break;
                case 202: this.ParameterNameAndUnit = "Rain Fraction of Total Liquid Water(non-dim)"; break;
                case 203: this.ParameterNameAndUnit = "Rime Factor(non-dim)"; break;
                case 204: this.ParameterNameAndUnit = "Total Column Integrated Rain(kg m-2)"; break;
                case 205: this.ParameterNameAndUnit = "Total Column Integrated Snow(kg m-2)"; break;
                case 206: this.ParameterNameAndUnit = "Total Icing Potential Diagnostic(non-dim)"; break;
                case 207: this.ParameterNameAndUnit = "Number concentration for ice particles(non-dim)"; break;
                case 208: this.ParameterNameAndUnit = "Snow temperature(K)"; break;
                case 209: this.ParameterNameAndUnit = "Total column-integrated supercooled liquid water(kg m-2)"; break;
                case 210: this.ParameterNameAndUnit = "Total column-integrated melting ice(kg m-2)"; break;
                case 211: this.ParameterNameAndUnit = "Evaporation - Precipitation(cm/day)"; break;
                case 212: this.ParameterNameAndUnit = "Sublimation (evaporation from snow)(W m-2)"; break;
                case 213: this.ParameterNameAndUnit = "Deep Convective Moistening Rate(kg kg-1 s-1)"; break;
                case 214: this.ParameterNameAndUnit = "Shallow Convective Moistening Rate(kg kg-1 s-1)"; break;
                case 215: this.ParameterNameAndUnit = "Vertical Diffusion Moistening Rate(kg kg-1 s-1)"; break;
                case 216: this.ParameterNameAndUnit = "Condensation Pressure of Parcali Lifted From Indicate Surface(Pa)"; break;
                case 217: this.ParameterNameAndUnit = "Large scale moistening rate(kg kg-1 s-1)"; break;
                case 218: this.ParameterNameAndUnit = "Specific humidity at top of viscous sublayer(kg kg-1)"; break;
                case 219: this.ParameterNameAndUnit = "Maximum specific humidity at 2m(kg kg-1)"; break;
                case 220: this.ParameterNameAndUnit = "Minimum specific humidity at 2m(kg kg-1)"; break;
                case 221: this.ParameterNameAndUnit = "Liquid precipitation (Rainfall)(kg m-2)"; break;
                case 222: this.ParameterNameAndUnit = "Snow temperature, depth-avg(K)"; break;
                case 223: this.ParameterNameAndUnit = "Total precipitation (nearest grid point)(kg m-2)"; break;
                case 224: this.ParameterNameAndUnit = "Convective precipitation (nearest grid point)(kg m-2)"; break;
                case 225: this.ParameterNameAndUnit = "Freezing Rain(kg m-2)"; break;
                case 226: this.ParameterNameAndUnit = "Predominant Weather(Numeric)"; break;
                case 227: this.ParameterNameAndUnit = "Frozen Rain(kg m-2)"; break;
                case 228: this.ParameterNameAndUnit = "Flat Ice Accumulation (FRAM)(kg m-2)"; break;
                case 229: this.ParameterNameAndUnit = "Line Ice Accumulation (FRAM)(kg m-2)"; break;
                case 230: this.ParameterNameAndUnit = "Sleet Accumulation(kg m-2)"; break;
                case 231: this.ParameterNameAndUnit = "Precipitation Potential Index(%)"; break;
                case 232: this.ParameterNameAndUnit = "Probability Cloud Ice Present(%)"; break;
                case 233: this.ParameterNameAndUnit = "Snow Liquid Ratio(kg kg-1)"; break;
                case 234: this.ParameterNameAndUnit = "Precipitation Duration(hour)"; break;
                case 235: this.ParameterNameAndUnit = "Cloud Liquid Mixing Ratio(kg kg-1)"; break;
                case 236: this.ParameterNameAndUnit = "Hail Accumulation(m)"; break;
                case 237: this.ParameterNameAndUnit = "Total Column Integrated Precipitation(kg m-2)"; break;
                case 238: this.ParameterNameAndUnit = "Hourly Maximum of 1-minute Average Precipitation Rate(kg m-2 s-1)"; break;
                case 239: this.ParameterNameAndUnit = "Hourly Maximum of 5-minute Average Precipitation Rate(kg m-2 s-1)"; break;
                case 240: this.ParameterNameAndUnit = "Hourly Maximum of 10-minute Average Precipitation Rate(kg m-2 s-1)"; break;
                case 241: this.ParameterNameAndUnit = "Total Snow(kg m-2)"; break;
                case 242: this.ParameterNameAndUnit = "Relative Humidity with Respect to Precipitable Water(%)"; break;
                case 245: this.ParameterNameAndUnit = "Hourly Maximum of Column Vertical Integrated Graupel on Entire Atmosphere(kg m-2)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 2) { // Momentum
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Wind Direction (from which blowing)(true)"; break;
                case 1: this.ParameterNameAndUnit = "Wind Speed(m s-1)"; break;
                case 2: this.ParameterNameAndUnit = "U-Component of Wind(m s-1)"; break;
                case 3: this.ParameterNameAndUnit = "V-Component of Wind(m s-1)"; break;
                case 4: this.ParameterNameAndUnit = "Stream Function(m2 s-1)"; break;
                case 5: this.ParameterNameAndUnit = "Velocity Potential(m2 s-1)"; break;
                case 6: this.ParameterNameAndUnit = "Montgomery Stream Function(m2 s-2)"; break;
                case 7: this.ParameterNameAndUnit = "Sigma Coordinate Vertical Velocity(s-1)"; break;
                case 8: this.ParameterNameAndUnit = "Vertical Velocity (Pressure)(Pa s-1)"; break;
                case 9: this.ParameterNameAndUnit = "Vertical Velocity (Geometric)(m s-1)"; break;
                case 10: this.ParameterNameAndUnit = "Absolute Vorticity(s-1)"; break;
                case 11: this.ParameterNameAndUnit = "Absolute Divergence(s-1)"; break;
                case 12: this.ParameterNameAndUnit = "Relative Vorticity(s-1)"; break;
                case 13: this.ParameterNameAndUnit = "Relative Divergence(s-1)"; break;
                case 14: this.ParameterNameAndUnit = "Potential Vorticity(K m2 kg-1 s-1)"; break;
                case 15: this.ParameterNameAndUnit = "Vertical U-Component Shear(s-1)"; break;
                case 16: this.ParameterNameAndUnit = "Vertical V-Component Shear(s-1)"; break;
                case 17: this.ParameterNameAndUnit = "Momentum Flux, U-Component(N m-2)"; break;
                case 18: this.ParameterNameAndUnit = "Momentum Flux, V-Component(N m-2)"; break;
                case 19: this.ParameterNameAndUnit = "Wind Mixing Energy(J)"; break;
                case 20: this.ParameterNameAndUnit = "Boundary Layer Dissipation(W m-2)"; break;
                case 21: this.ParameterNameAndUnit = "Maximum Wind Speed *(m s-1)"; break;
                case 22: this.ParameterNameAndUnit = "Wind Speed (Gust)(m s-1)"; break;
                case 23: this.ParameterNameAndUnit = "U-Component of Wind (Gust)(m s-1)"; break;
                case 24: this.ParameterNameAndUnit = "V-Component of Wind (Gust)(m s-1)"; break;
                case 25: this.ParameterNameAndUnit = "Vertical Speed Shear(s-1)"; break;
                case 26: this.ParameterNameAndUnit = "Horizontal Momentum Flux(N m-2)"; break;
                case 27: this.ParameterNameAndUnit = "U-Component Storm Motion(m s-1)"; break;
                case 28: this.ParameterNameAndUnit = "V-Component Storm Motion(m s-1)"; break;
                case 29: this.ParameterNameAndUnit = "Drag Coefficient(Numeric)"; break;
                case 30: this.ParameterNameAndUnit = "Frictional Velocity(m s-1)"; break;
                case 31: this.ParameterNameAndUnit = "Turbulent Diffusion Coefficient for Momentum(m2 s-1)"; break;
                case 32: this.ParameterNameAndUnit = "Eta Coordinate Vertical Velocity(s-1)"; break;
                case 33: this.ParameterNameAndUnit = "Wind Fetch(m)"; break;
                case 34: this.ParameterNameAndUnit = "Normal Wind Component **(m s-1)"; break;
                case 35: this.ParameterNameAndUnit = "Tangential Wind Component **(m s-1)"; break;
                case 36: this.ParameterNameAndUnit = "Amplitude Function for Rossby Wave Envelope for Meridional Wind(m s-1)"; break;
                case 37: this.ParameterNameAndUnit = "Northward Turbulent Surface Stress(N m-2 s)"; break;
                case 38: this.ParameterNameAndUnit = "Eastward Turbulent Surface Stress(N m-2 s)"; break;
                case 39: this.ParameterNameAndUnit = "Eastward Wind Tendency Due to Parameterizations(m s-2)"; break;
                case 40: this.ParameterNameAndUnit = "Northward Wind Tendency Due to Parameterizations(m s-2)"; break;
                case 41: this.ParameterNameAndUnit = "U-Component of Geostrophic Wind(m s-1)"; break;
                case 42: this.ParameterNameAndUnit = "V-Component of Geostrophic Wind(m s-1)"; break;
                case 43: this.ParameterNameAndUnit = "Geostrophic Wind Direction(°)"; break;
                case 44: this.ParameterNameAndUnit = "Geostrophic Wind Speed(m s-1)"; break;
                case 45: this.ParameterNameAndUnit = "Unbalanced Component of Divergence(s-1)"; break;
                case 46: this.ParameterNameAndUnit = "Vorticity Advection(s-2)"; break;
                case 47: this.ParameterNameAndUnit = "Surface roughness for heat(m)"; break;
                case 48: this.ParameterNameAndUnit = "Surface roughness for moisture(m)"; break;
                case 49: this.ParameterNameAndUnit = "Wind stress(N m-2)"; break;
                case 50: this.ParameterNameAndUnit = "Eastward wind stress(N m-2)"; break;
                case 51: this.ParameterNameAndUnit = "Northward wind stress(N m-2)"; break;
                case 52: this.ParameterNameAndUnit = "U-component of wind stress(N m-2)"; break;
                case 53: this.ParameterNameAndUnit = "V-component of wind stress(N m-2)"; break;
                case 54: this.ParameterNameAndUnit = "Natural logarithm of surface roughness length for heat(m)"; break;
                case 55: this.ParameterNameAndUnit = "Natural logarithm of surface roughness length for moisture(m)"; break;
                case 56: this.ParameterNameAndUnit = "U-component of neutral wind(m s-1)"; break;
                case 57: this.ParameterNameAndUnit = "V-component of neutral wind(m s-1)"; break;
                case 58: this.ParameterNameAndUnit = "Magnitude of turbulent surface stress(N m-2)"; break;
                case 59: this.ParameterNameAndUnit = "Vertical divergence(s-1)"; break;
                case 60: this.ParameterNameAndUnit = "Drag thermal coefficient(Numeric)"; break;
                case 61: this.ParameterNameAndUnit = "Drag evaporation coefficient(Numeric)"; break;
                case 62: this.ParameterNameAndUnit = "Eastward turbulent surface stress(N m-2)"; break;
                case 63: this.ParameterNameAndUnit = "Northward turbulent surface stress(N m-2)"; break;
                case 64: this.ParameterNameAndUnit = "Eastward turbulent surface stress due to orographic form drag(N m-2)"; break;
                case 65: this.ParameterNameAndUnit = "Northward turbulent surface stress due to orographic form drag(N m-2)"; break;
                case 66: this.ParameterNameAndUnit = "Eastward turbulent surface stress due to surface roughness(N m-2)"; break;
                case 67: this.ParameterNameAndUnit = "Northward turbulent surface stress due to surface roughness(N m-2)"; break;
                case 68: this.ParameterNameAndUnit = "Convective Gust(m s-1)"; break;
                case 69: this.ParameterNameAndUnit = "Turbulent Gust(m s-1)"; break;
                case 70: this.ParameterNameAndUnit = "Wind Speed Threshold for Wind Erosion(m)"; break;
                case 192: this.ParameterNameAndUnit = "Vertical Speed Shear(s-1)"; break;
                case 193: this.ParameterNameAndUnit = "Horizontal Momentum Flux(N m-2)"; break;
                case 194: this.ParameterNameAndUnit = "U-Component Storm Motion(m s-1)"; break;
                case 195: this.ParameterNameAndUnit = "V-Component Storm Motion(m s-1)"; break;
                case 196: this.ParameterNameAndUnit = "Drag Coefficient(non-dim)"; break;
                case 197: this.ParameterNameAndUnit = "Frictional Velocity(m s-1)"; break;
                case 198: this.ParameterNameAndUnit = "Latitude of U Wind Component of Velocity(deg)"; break;
                case 199: this.ParameterNameAndUnit = "Longitude of U Wind Component of Velocity(deg)"; break;
                case 200: this.ParameterNameAndUnit = "Latitude of V Wind Component of Velocity(deg)"; break;
                case 201: this.ParameterNameAndUnit = "Longitude of V Wind Component of Velocity(deg)"; break;
                case 202: this.ParameterNameAndUnit = "Latitude of Presure Point(deg)"; break;
                case 203: this.ParameterNameAndUnit = "Longitude of Presure Point(deg)"; break;
                case 204: this.ParameterNameAndUnit = "Vertical Eddy Diffusivity Heat exchange(m2 s-1)"; break;
                case 205: this.ParameterNameAndUnit = "Covariance between Meridional and Zonal Components of the wind.(m2 s-2)"; break;
                case 206: this.ParameterNameAndUnit = "Covariance between Temperature and Zonal Components of the wind.(K*m s-1)"; break;
                case 207: this.ParameterNameAndUnit = "Covariance between Temperature and Meridional Components of the wind.(K*m s-1)"; break;
                case 208: this.ParameterNameAndUnit = "Vertical Diffusion Zonal Acceleration(m s-2)"; break;
                case 209: this.ParameterNameAndUnit = "Vertical Diffusion Meridional Acceleration(m s-2)"; break;
                case 210: this.ParameterNameAndUnit = "Gravity wave drag zonal acceleration(m s-2)"; break;
                case 211: this.ParameterNameAndUnit = "Gravity wave drag meridional acceleration(m s-2)"; break;
                case 212: this.ParameterNameAndUnit = "Convective zonal momentum mixing acceleration(m s-2)"; break;
                case 213: this.ParameterNameAndUnit = "Convective meridional momentum mixing acceleration(m s-2)"; break;
                case 214: this.ParameterNameAndUnit = "Tendency of vertical velocity(m s-2)"; break;
                case 215: this.ParameterNameAndUnit = "Omega (Dp/Dt) divide by density(K)"; break;
                case 216: this.ParameterNameAndUnit = "Convective Gravity wave drag zonal acceleration(m s-2)"; break;
                case 217: this.ParameterNameAndUnit = "Convective Gravity wave drag meridional acceleration(m s-2)"; break;
                case 218: this.ParameterNameAndUnit = "Velocity Point Model Surface()"; break;
                case 219: this.ParameterNameAndUnit = "Potential Vorticity (Mass-Weighted)(1/s/m)"; break;
                case 220: this.ParameterNameAndUnit = "Hourly Maximum of Upward Vertical Velocity in the lowest 400hPa(m s-1)"; break;
                case 221: this.ParameterNameAndUnit = "Hourly Maximum of Downward Vertical Velocity in the lowest 400hPa(m s-1)"; break;
                case 222: this.ParameterNameAndUnit = "U Component of Hourly Maximum 10m Wind Speed(m s-1)"; break;
                case 223: this.ParameterNameAndUnit = "V Component of Hourly Maximum 10m Wind Speed(m s-1)"; break;
                case 224: this.ParameterNameAndUnit = "Ventilation Rate(m2 s-1)"; break;
                case 225: this.ParameterNameAndUnit = "Transport Wind Speed(m s-1)"; break;
                case 226: this.ParameterNameAndUnit = "Transport Wind Direction(Deg)"; break;
                case 227: this.ParameterNameAndUnit = "Earliest Reasonable Arrival Time (10% exceedance)(s)"; break;
                case 228: this.ParameterNameAndUnit = "Most Likely Arrival Time (50% exceedance)(s)"; break;
                case 229: this.ParameterNameAndUnit = "Most Likely Departure Time (50% exceedance)(s)"; break;
                case 230: this.ParameterNameAndUnit = "Latest Reasonable Departure Time (90% exceedance)(s)"; break;
                case 231: this.ParameterNameAndUnit = "Tropical Wind Direction(°)"; break;
                case 232: this.ParameterNameAndUnit = "Tropical Wind Speed(m s-1)"; break;
                case 233: this.ParameterNameAndUnit = "Effective Layer Bulk Shear Magnitude (Inflow Base to 50% of EL)(kt)"; break;
                case 234: this.ParameterNameAndUnit = "U Component Effective Layer Bulk Shear (Inflow Base to 50% of EL)(kt)"; break;
                case 235: this.ParameterNameAndUnit = "V Component Effective Layer Bulk Shear (Inflow Base to 50% of EL)(kt)"; break;
                case 236: this.ParameterNameAndUnit = "U Component Bunkers Effective Right Motion(kt)"; break;
                case 237: this.ParameterNameAndUnit = "V Component Bunkers Effective Right Motion(kt)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 3) { // Mass
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Pressure(Pa)"; break;
                case 1: this.ParameterNameAndUnit = "Pressure Reduced to MSL(Pa)"; break;
                case 2: this.ParameterNameAndUnit = "Pressure Tendency(Pa s-1)"; break;
                case 3: this.ParameterNameAndUnit = "ICAO Standard Atmosphere Reference Height(m)"; break;
                case 4: this.ParameterNameAndUnit = "Geopotential(m2 s-2)"; break;
                case 5: this.ParameterNameAndUnit = "Geopotential Height(gpm)"; break;
                case 6: this.ParameterNameAndUnit = "Geometric Height(m)"; break;
                case 7: this.ParameterNameAndUnit = "Standard Deviation of Height(m)"; break;
                case 8: this.ParameterNameAndUnit = "Pressure Anomaly(Pa)"; break;
                case 9: this.ParameterNameAndUnit = "Geopotential Height Anomaly(gpm)"; break;
                case 10: this.ParameterNameAndUnit = "Density(kg m-3)"; break;
                case 11: this.ParameterNameAndUnit = "Altimeter Setting(Pa)"; break;
                case 12: this.ParameterNameAndUnit = "Thickness(m)"; break;
                case 13: this.ParameterNameAndUnit = "Pressure Altitude(m)"; break;
                case 14: this.ParameterNameAndUnit = "Density Altitude(m)"; break;
                case 15: this.ParameterNameAndUnit = "5-Wave Geopotential Height(gpm)"; break;
                case 16: this.ParameterNameAndUnit = "Zonal Flux of Gravity Wave Stress(N m-2)"; break;
                case 17: this.ParameterNameAndUnit = "Meridional Flux of Gravity Wave Stress(N m-2)"; break;
                case 18: this.ParameterNameAndUnit = "Planetary Boundary Layer Height(m)"; break;
                case 19: this.ParameterNameAndUnit = "5-Wave Geopotential Height Anomaly(gpm)"; break;
                case 20: this.ParameterNameAndUnit = "Standard Deviation of Sub-Grid Scale Orography(m)"; break;
                case 21: this.ParameterNameAndUnit = "Angle of Sub-Grid Scale Orography(rad)"; break;
                case 22: this.ParameterNameAndUnit = "Slope of Sub-Grid Scale Orography(Numeric)"; break;
                case 23: this.ParameterNameAndUnit = "Gravity Wave Dissipation(W m-2)"; break;
                case 24: this.ParameterNameAndUnit = "Anisotropy of Sub-Grid Scale Orography(Numeric)"; break;
                case 25: this.ParameterNameAndUnit = "Natural Logarithm of Pressure in Pa(Numeric)"; break;
                case 26: this.ParameterNameAndUnit = "Exner Pressure(Numeric)"; break;
                case 27: this.ParameterNameAndUnit = "Updraught Mass Flux(kg m-2 s-1)"; break;
                case 28: this.ParameterNameAndUnit = "Downdraught Mass Flux(kg m-2 s-1)"; break;
                case 29: this.ParameterNameAndUnit = "Updraught Detrainment Rate(kg m-3 s-1)"; break;
                case 30: this.ParameterNameAndUnit = "Downdraught Detrainment Rate(kg m-3 s-1)"; break;
                case 31: this.ParameterNameAndUnit = "Unbalanced Component of Logarithm of Surface Pressure(-)"; break;
                case 32: this.ParameterNameAndUnit = "Saturation water vapour pressure(Pa)"; break;
                case 33: this.ParameterNameAndUnit = "Geometric altitude above mean sea level(m)"; break;
                case 34: this.ParameterNameAndUnit = "Geometric height above ground level(m)"; break;
                case 35: this.ParameterNameAndUnit = "Column integrated divergence of total mass flux(kg m-2 s-1)"; break;
                case 36: this.ParameterNameAndUnit = "Column integrated eastward total mass flux(kg m-2 s-1)"; break;
                case 37: this.ParameterNameAndUnit = "Column integrated northward total mass flux(kg m-2 s-1)"; break;
                case 38: this.ParameterNameAndUnit = "Standard deviation of filtered subgrid orography(m)"; break;
                case 39: this.ParameterNameAndUnit = "Column integrated mass of atmosphere(kg m-2 s-1)"; break;
                case 40: this.ParameterNameAndUnit = "Column integrated eastward geopotential flux(W m-1)"; break;
                case 41: this.ParameterNameAndUnit = "Column integrated northward geopotential flux(W m-1)"; break;
                case 42: this.ParameterNameAndUnit = "Column integrated divergence of water geopotential flux(W m-2)"; break;
                case 43: this.ParameterNameAndUnit = "Column integrated divergence of geopotential flux(W m-2)"; break;
                case 44: this.ParameterNameAndUnit = "Height of zero-degree wet-bulb temperature(m)"; break;
                case 45: this.ParameterNameAndUnit = "Height of one-degree wet-bulb temperature(m)"; break;
                case 46: this.ParameterNameAndUnit = "Pressure departure from hydrostatic state(Pa)"; break;
                case 192: this.ParameterNameAndUnit = "MSLP (Eta model reduction)(Pa)"; break;
                case 193: this.ParameterNameAndUnit = "5-Wave Geopotential Height(gpm)"; break;
                case 194: this.ParameterNameAndUnit = "Zonal Flux of Gravity Wave Stress(N m-2)"; break;
                case 195: this.ParameterNameAndUnit = "Meridional Flux of Gravity Wave Stress(N m-2)"; break;
                case 196: this.ParameterNameAndUnit = "Planetary Boundary Layer Height(m)"; break;
                case 197: this.ParameterNameAndUnit = "5-Wave Geopotential Height Anomaly(gpm)"; break;
                case 198: this.ParameterNameAndUnit = "MSLP (MAPS System Reduction)(Pa)"; break;
                case 199: this.ParameterNameAndUnit = "3-hr pressure tendency (Std. Atmos. Reduction)(Pa s-1)"; break;
                case 200: this.ParameterNameAndUnit = "Pressure of level from which parcel was lifted(Pa)"; break;
                case 201: this.ParameterNameAndUnit = "X-gradient of Log Pressure(m-1)"; break;
                case 202: this.ParameterNameAndUnit = "Y-gradient of Log Pressure(m-1)"; break;
                case 203: this.ParameterNameAndUnit = "X-gradient of Height(m-1)"; break;
                case 204: this.ParameterNameAndUnit = "Y-gradient of Height(m-1)"; break;
                case 205: this.ParameterNameAndUnit = "Layer Thickness(m)"; break;
                case 206: this.ParameterNameAndUnit = "Natural Log of Surface Pressure(ln (kPa))"; break;
                case 207: this.ParameterNameAndUnit = "Convective updraft mass flux(kg m-2 s-1)"; break;
                case 208: this.ParameterNameAndUnit = "Convective downdraft mass flux(kg m-2 s-1)"; break;
                case 209: this.ParameterNameAndUnit = "Convective detrainment mass flux(kg m-2 s-1)"; break;
                case 210: this.ParameterNameAndUnit = "Mass Point Model Surface()"; break;
                case 211: this.ParameterNameAndUnit = "Geopotential Height (nearest grid point)(gpm)"; break;
                case 212: this.ParameterNameAndUnit = "Pressure (nearest grid point)(Pa)"; break;
                case 213: this.ParameterNameAndUnit = "Orographic Convexity"; break;
                case 214: this.ParameterNameAndUnit = "Orographic Asymmetry, W Component"; break;
                case 215: this.ParameterNameAndUnit = "Orographic Asymmetry, S Component"; break;
                case 216: this.ParameterNameAndUnit = "Orographic Asymmetry, SW Component"; break;
                case 217: this.ParameterNameAndUnit = "Orographic Asymmetry, NW Component"; break;
                case 218: this.ParameterNameAndUnit = "Orographic Length Scale, W Component"; break;
                case 219: this.ParameterNameAndUnit = "Orographic Length Scale, S Component"; break;
                case 220: this.ParameterNameAndUnit = "Orographic Length Scale, SW Component"; break;
                case 221: this.ParameterNameAndUnit = "Orographic Length Scale, NW Component"; break;
                case 222: this.ParameterNameAndUnit = "Effective Surface Height(m)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 4) { // Short wave radiation
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Net Short-Wave Radiation Flux (Surface)*(W m-2)"; break;
                case 1: this.ParameterNameAndUnit = "Net Short-Wave Radiation Flux (Top of Atmosphere)*(W m-2)"; break;
                case 2: this.ParameterNameAndUnit = "Short-Wave Radiation Flux*(W m-2)"; break;
                case 3: this.ParameterNameAndUnit = "Global Radiation Flux(W m-2)"; break;
                case 4: this.ParameterNameAndUnit = "Brightness Temperature(K)"; break;
                case 5: this.ParameterNameAndUnit = "Radiance (with respect to wave number)(W m-1 sr-1)"; break;
                case 6: this.ParameterNameAndUnit = "Radiance (with respect to wavelength)(W m-3 sr-1)"; break;
                case 7: this.ParameterNameAndUnit = "Downward Short-Wave Radiation Flux(W m-2)"; break;
                case 8: this.ParameterNameAndUnit = "Upward Short-Wave Radiation Flux(W m-2)"; break;
                case 9: this.ParameterNameAndUnit = "Net Short Wave Radiation Flux(W m-2)"; break;
                case 10: this.ParameterNameAndUnit = "Photosynthetically Active Radiation(W m-2)"; break;
                case 11: this.ParameterNameAndUnit = "Net Short-Wave Radiation Flux, Clear Sky(W m-2)"; break;
                case 12: this.ParameterNameAndUnit = "Downward UV Radiation(W m-2)"; break;
                case 13: this.ParameterNameAndUnit = "Direct Shortwave Radiation Flux(W m-2)"; break;
                case 14: this.ParameterNameAndUnit = "Diffuse Shortwave Radiation Flux(W m-2)"; break;
                case 15: this.ParameterNameAndUnit = "Upward UV radiation emitted/reflected from the Earth's surface(W m-2)"; break;
                case 50: this.ParameterNameAndUnit = "UV Index (Under Clear Sky)**(Numeric)"; break;
                case 51: this.ParameterNameAndUnit = "UV Index**(W m-2)"; break;
                case 52: this.ParameterNameAndUnit = "Downward Shortwave Radiation Flux, Clear Sky(W m-2)"; break;
                case 53: this.ParameterNameAndUnit = "Upward Shortwave Radiation Flux, Clear Sky(W m-2)"; break;
                case 54: this.ParameterNameAndUnit = "Direct normal shortwave radiation flux(W m-2)"; break;
                case 55: this.ParameterNameAndUnit = "UV visible albedo for diffuse radiation(%)"; break;
                case 56: this.ParameterNameAndUnit = "UV visible albedo for direct radiation(%)"; break;
                case 57: this.ParameterNameAndUnit = "UV visible albedo for direct radiation, geometric component(%)"; break;
                case 58: this.ParameterNameAndUnit = "UV visible albedo for direct radiation, isotropic component(%)"; break;
                case 59: this.ParameterNameAndUnit = "UV visible albedo for direct radiation, volumetric component(%)"; break;
                case 60: this.ParameterNameAndUnit = "Photosynthetically active radiation flux, clear sky(W m-2)"; break;
                case 61: this.ParameterNameAndUnit = "Direct shortwave radiation flux, clear sky(W m-2)"; break;
                case 62: this.ParameterNameAndUnit = "Direct Normal Shortwave Radiation Flux, Clear Sky(W m-2)"; break;
                case 63: this.ParameterNameAndUnit = "Diffuse Shortwave Radiation Flux, Clear Sky(W m-2)"; break;
                case 192: this.ParameterNameAndUnit = "Downward Short-Wave Radiation Flux(W m-2)"; break;
                case 193: this.ParameterNameAndUnit = "Upward Short-Wave Radiation Flux(W m-2)"; break;
                case 194: this.ParameterNameAndUnit = "UV-B Downward Solar Flux(W m-2)"; break;
                case 195: this.ParameterNameAndUnit = "Clear sky UV-B Downward Solar Flux(W m-2)"; break;
                case 196: this.ParameterNameAndUnit = "Clear Sky Downward Solar Flux(W m-2)"; break;
                case 197: this.ParameterNameAndUnit = "Solar Radiative Heating Rate(K s-1)"; break;
                case 198: this.ParameterNameAndUnit = "Clear Sky Upward Solar Flux(W m-2)"; break;
                case 199: this.ParameterNameAndUnit = "Cloud Forcing Net Solar Flux(W m-2)"; break;
                case 200: this.ParameterNameAndUnit = "Visible Beam Downward Solar Flux(W m-2)"; break;
                case 201: this.ParameterNameAndUnit = "Visible Diffuse Downward Solar Flux(W m-2)"; break;
                case 202: this.ParameterNameAndUnit = "Near IR Beam Downward Solar Flux(W m-2)"; break;
                case 203: this.ParameterNameAndUnit = "Near IR Diffuse Downward Solar Flux(W m-2)"; break;
                case 204: this.ParameterNameAndUnit = "Downward Total Radiation Flux(W m-2)"; break;
                case 205: this.ParameterNameAndUnit = "Upward Total Radiation Flux(W m-2)"; break;
                case 206: this.ParameterNameAndUnit = "Diffuse Shortwave Radiation Flux, Clear Sky(W m-2)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 5) { // Long wave radiation
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Net Long-Wave Radiation Flux (Surface)*(W m-2)"; break;
                case 1: this.ParameterNameAndUnit = "Net Long-Wave Radiation Flux (Top of Atmosphere)*(W m-2)"; break;
                case 2: this.ParameterNameAndUnit = "Long-Wave Radiation Flux*(W m-2)"; break;
                case 3: this.ParameterNameAndUnit = "Downward Long-Wave Rad. Flux(W m-2)"; break;
                case 4: this.ParameterNameAndUnit = "Upward Long-Wave Rad. Flux(W m-2)"; break;
                case 5: this.ParameterNameAndUnit = "Net Long-Wave Radiation Flux(W m-2)"; break;
                case 6: this.ParameterNameAndUnit = "Net Long-Wave Radiation Flux, Clear Sky(W m-2)"; break;
                case 7: this.ParameterNameAndUnit = "Brightness Temperature(K)"; break;
                case 8: this.ParameterNameAndUnit = "Downward Longwave Radiation Flux, Clear Sky(W m-2)"; break;
                case 9: this.ParameterNameAndUnit = "Near IR albedo for diffuse radiation(%)"; break;
                case 10: this.ParameterNameAndUnit = "Near IR albedo for direct radiation(%)"; break;
                case 11: this.ParameterNameAndUnit = "Near IR albedo for direct radiation, geometric component(%)"; break;
                case 12: this.ParameterNameAndUnit = "Near IR albedo for direct radiation, isotropic component(%)"; break;
                case 13: this.ParameterNameAndUnit = "Near IR albedo for direct radiation, volumetric component(%)"; break;
                case 192: this.ParameterNameAndUnit = "Downward Long-Wave Rad. Flux(W m-2)"; break;
                case 193: this.ParameterNameAndUnit = "Upward Long-Wave Rad. Flux(W m-2)"; break;
                case 194: this.ParameterNameAndUnit = "Long-Wave Radiative Heating Rate(K s-1)"; break;
                case 195: this.ParameterNameAndUnit = "Clear Sky Upward Long Wave Flux(W m-2)"; break;
                case 196: this.ParameterNameAndUnit = "Clear Sky Downward Long Wave Flux(W m-2)"; break;
                case 197: this.ParameterNameAndUnit = "Cloud Forcing Net Long Wave Flux(W m-2)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 6) { // Cloud
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Cloud Ice(kg m-2)"; break;
                case 1: this.ParameterNameAndUnit = "Total Cloud Cover(%)"; break;
                case 2: this.ParameterNameAndUnit = "Convective Cloud Cover(%)"; break;
                case 3: this.ParameterNameAndUnit = "Low Cloud Cover(%)"; break;
                case 4: this.ParameterNameAndUnit = "Medium Cloud Cover(%)"; break;
                case 5: this.ParameterNameAndUnit = "High Cloud Cover(%)"; break;
                case 6: this.ParameterNameAndUnit = "Cloud Water(kg m-2)"; break;
                case 7: this.ParameterNameAndUnit = "Cloud Amount(%)"; break;
                case 8: this.ParameterNameAndUnit = "Cloud Type(See Table 4.203)"; break;
                case 9: this.ParameterNameAndUnit = "Thunderstorm Maximum Tops(m)"; break;
                case 10: this.ParameterNameAndUnit = "Thunderstorm Coverage(See Table 4.204)"; break;
                case 11: this.ParameterNameAndUnit = "Cloud Base(m)"; break;
                case 12: this.ParameterNameAndUnit = "Cloud Top(m)"; break;
                case 13: this.ParameterNameAndUnit = "Ceiling(m)"; break;
                case 14: this.ParameterNameAndUnit = "Non-Convective Cloud Cover(%)"; break;
                case 15: this.ParameterNameAndUnit = "Cloud Work Function(J kg-1)"; break;
                case 16: this.ParameterNameAndUnit = "Convective Cloud Efficiency(Proportion)"; break;
                case 17: this.ParameterNameAndUnit = "Total Condensate *(kg kg-1)"; break;
                case 18: this.ParameterNameAndUnit = "Total Column-Integrated Cloud Water *(kg m-2)"; break;
                case 19: this.ParameterNameAndUnit = "Total Column-Integrated Cloud Ice *(kg m-2)"; break;
                case 20: this.ParameterNameAndUnit = "Total Column-Integrated Condensate *(kg m-2)"; break;
                case 21: this.ParameterNameAndUnit = "Ice fraction of total condensate(Proportion)"; break;
                case 22: this.ParameterNameAndUnit = "Cloud Cover(%)"; break;
                case 23: this.ParameterNameAndUnit = "Cloud Ice Mixing Ratio *(kg kg-1)"; break;
                case 24: this.ParameterNameAndUnit = "Sunshine(Numeric)"; break;
                case 25: this.ParameterNameAndUnit = "Horizontal Extent of Cumulonimbus (CB)(%)"; break;
                case 26: this.ParameterNameAndUnit = "Height of Convective Cloud Base(m)"; break;
                case 27: this.ParameterNameAndUnit = "Height of Convective Cloud Top(m)"; break;
                case 28: this.ParameterNameAndUnit = "Number Concentration of Cloud Droplets(kg-1)"; break;
                case 29: this.ParameterNameAndUnit = "Number Concentration of Cloud Ice(kg-1)"; break;
                case 30: this.ParameterNameAndUnit = "Number Density of Cloud Droplets(m-3)"; break;
                case 31: this.ParameterNameAndUnit = "Number Density of Cloud Ice(m-3)"; break;
                case 32: this.ParameterNameAndUnit = "Fraction of Cloud Cover(Numeric)"; break;
                case 33: this.ParameterNameAndUnit = "Sunshine Duration(s)"; break;
                case 34: this.ParameterNameAndUnit = "Surface Long Wave Effective Total Cloudiness(Numeric)"; break;
                case 35: this.ParameterNameAndUnit = "Surface Short Wave Effective Total Cloudiness(Numeric)"; break;
                case 36: this.ParameterNameAndUnit = "Fraction of Stratiform Precipitation Cover(Proportion)"; break;
                case 37: this.ParameterNameAndUnit = "Fraction of Convective Precipitation Cover(Proportion)"; break;
                case 38: this.ParameterNameAndUnit = "Mass Density of Cloud Droplets(kg m-3)"; break;
                case 39: this.ParameterNameAndUnit = "Mass Density of Cloud Ice(kg m-3)"; break;
                case 40: this.ParameterNameAndUnit = "Mass Density of Convective Cloud Water Droplets(kg m-3)"; break;
                case 47: this.ParameterNameAndUnit = "Volume Fraction of Cloud Water Droplets(Numeric)"; break;
                case 48: this.ParameterNameAndUnit = "Volume Fraction of Cloud Ice Particles(Numeric)"; break;
                case 49: this.ParameterNameAndUnit = "Volume Fraction of Cloud (Ice and/or Water)(Numeric)"; break;
                case 50: this.ParameterNameAndUnit = "Fog(%)"; break;
                case 51: this.ParameterNameAndUnit = "Sunshine Duration Fraction(Proportion)"; break;
                case 192: this.ParameterNameAndUnit = "Non-Convective Cloud Cover(%)"; break;
                case 193: this.ParameterNameAndUnit = "Cloud Work Function(J kg-1)"; break;
                case 194: this.ParameterNameAndUnit = "Convective Cloud Efficiency(non-dim)"; break;
                case 195: this.ParameterNameAndUnit = "Total Condensate(kg kg-1)"; break;
                case 196: this.ParameterNameAndUnit = "Total Column-Integrated Cloud Water(kg m-2)"; break;
                case 197: this.ParameterNameAndUnit = "Total Column-Integrated Cloud Ice(kg m-2)"; break;
                case 198: this.ParameterNameAndUnit = "Total Column-Integrated Condensate(kg m-2)"; break;
                case 199: this.ParameterNameAndUnit = "Ice fraction of total condensate(non-dim)"; break;
                case 200: this.ParameterNameAndUnit = "Convective Cloud Mass Flux(Pa s-1)"; break;
                case 201: this.ParameterNameAndUnit = "Sunshine Duration(s)"; break;
                case 202: this.ParameterNameAndUnit = "Fog (LWC)(g kg-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 7) { // Thermodynamic stability indices
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Parcel Lifted Index (to 500 hPa)(K)"; break;
                case 1: this.ParameterNameAndUnit = "Best Lifted Index (to 500 hPa)(K)"; break;
                case 2: this.ParameterNameAndUnit = "K Index(K)"; break;
                case 3: this.ParameterNameAndUnit = "KO Index(K)"; break;
                case 4: this.ParameterNameAndUnit = "Total Totals Index(K)"; break;
                case 5: this.ParameterNameAndUnit = "Sweat Index(Numeric)"; break;
                case 6: this.ParameterNameAndUnit = "Convective Available Potential Energy(J kg-1)"; break;
                case 7: this.ParameterNameAndUnit = "Convective Inhibition(J kg-1)"; break;
                case 8: this.ParameterNameAndUnit = "Storm Relative Helicity(m2 s-2)"; break;
                case 9: this.ParameterNameAndUnit = "Energy Helicity Index(Numeric)"; break;
                case 10: this.ParameterNameAndUnit = "Surface Lifted Index(K)"; break;
                case 11: this.ParameterNameAndUnit = "Best (4 layer) Lifted Index(K)"; break;
                case 12: this.ParameterNameAndUnit = "Richardson Number(Numeric)"; break;
                case 13: this.ParameterNameAndUnit = "Showalter Index(K)"; break;
                case 15: this.ParameterNameAndUnit = "Updraft Helicity(m2 s-2)"; break;
                case 16: this.ParameterNameAndUnit = "Bulk Richardson Number(Numeric)"; break;
                case 17: this.ParameterNameAndUnit = "Gradient Richardson Number(Numeric)"; break;
                case 18: this.ParameterNameAndUnit = "Flux Richardson Number(Numeric)"; break;
                case 19: this.ParameterNameAndUnit = "Convective Available Potential Energy - Shear(m2 s-2)"; break;
                case 20: this.ParameterNameAndUnit = "Thunderstorm Intensity Index(See Table 4.246"; break;
                case 21: this.ParameterNameAndUnit = "Storm Severity Index(Numeric(SSI)"; break;
                case 22: this.ParameterNameAndUnit = "Reciprocal Obukhov Length(m-1)"; break;
                case 23: this.ParameterNameAndUnit = "Storm Relative Helicity - Right Moving Storm(J kg-1)"; break;
                case 24: this.ParameterNameAndUnit = "Storm Relative Helicity - Left Moving Storm(J kg-1)"; break;
                case 25: this.ParameterNameAndUnit = "Effective Storm Relative Helicity - Mean Flow(J kg-1)"; break;
                case 26: this.ParameterNameAndUnit = "Effective Storm Relative Helicity - Right Moving Storm(J kg-1)"; break;
                case 27: this.ParameterNameAndUnit = "Effective Storm Relative Helicity - Left Moving Storm(J kg-1)"; break;
                case 192: this.ParameterNameAndUnit = "Surface Lifted Index(K)"; break;
                case 193: this.ParameterNameAndUnit = "Best (4 layer) Lifted Index(K)"; break;
                case 194: this.ParameterNameAndUnit = "Richardson Number(Numeric)"; break;
                case 195: this.ParameterNameAndUnit = "Convective Weather Detection Index()"; break;
                case 196: this.ParameterNameAndUnit = "Ultra Violet Index(W m-2)"; break;
                case 197: this.ParameterNameAndUnit = "Updraft Helicity(m2 s-2)"; break;
                case 198: this.ParameterNameAndUnit = "Leaf Area Index()"; break;
                case 199: this.ParameterNameAndUnit = "Hourly Maximum of Updraft Helicity over Layer 2km to 5 km AGL(m2 s-2)"; break;
                case 200: this.ParameterNameAndUnit = "Hourly Minimum of Updraft Helicity(m2 s-2)"; break;
                case 201: this.ParameterNameAndUnit = "Bourgoiun Negative Energy Layer (surface to freezing level)(J kg-1)"; break;
                case 202: this.ParameterNameAndUnit = "Bourgoiun Positive Energy Layer (2k ft AGL to 400 hPa)(J kg-1)"; break;
                case 203: this.ParameterNameAndUnit = "Downdraft CAPE(J kg-1)"; break;
                case 204: this.ParameterNameAndUnit = "Effective Storm Relative Helicity(m2 s-2)"; break;
                case 205: this.ParameterNameAndUnit = "Enhanced Stretching Potential(Numeric)"; break;
                case 206: this.ParameterNameAndUnit = "Critical Angle(Degree)"; break;
                case 207: this.ParameterNameAndUnit = "Effective Surface Helicity(m2 s-2)"; break;
                case 208: this.ParameterNameAndUnit = "Significant Tornado Parameter with CIN - Effective Layer(numeric)"; break;
                case 209: this.ParameterNameAndUnit = "Significant Hail Parameter(numeric)"; break;
                case 210: this.ParameterNameAndUnit = "Supercell Composite Parameter - Effective Layer(numeric)"; break;
                case 211: this.ParameterNameAndUnit = "Significant Tornado Parameter - Fixed Layer(numeric)"; break;
                case 212: this.ParameterNameAndUnit = "Mixed Layer (100 mb) Virtual LFC(numeric)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 13) { // Aerosols
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Aerosol Type(See Table 4.205)"; break;
                case 192: this.ParameterNameAndUnit = "Particulate matter (coarse)(g m-3)"; break;
                case 193: this.ParameterNameAndUnit = "Particulate matter (fine)(g m-3)"; break;
                case 194: this.ParameterNameAndUnit = "Particulate matter (fine)(log10 (g m-3))"; break;
                case 195: this.ParameterNameAndUnit = "Integrated column particulate matter (fine)(log10 (g m-3))"; break;

                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 14) { // Trace gases
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Total Ozone(DU)"; break;
                case 1: this.ParameterNameAndUnit = "Ozone Mixing Ratio(kg kg-1)"; break;
                case 2: this.ParameterNameAndUnit = "Total Column Integrated Ozone(DU)"; break;
                case 192: this.ParameterNameAndUnit = "Ozone Mixing Ratio(kg kg-1)"; break;
                case 193: this.ParameterNameAndUnit = "Ozone Concentration(ppb)"; break;
                case 194: this.ParameterNameAndUnit = "Categorical Ozone Concentration(Non-Dim)"; break;
                case 195: this.ParameterNameAndUnit = "Ozone Vertical Diffusion(kg kg-1 s-1)"; break;
                case 196: this.ParameterNameAndUnit = "Ozone Production(kg kg-1 s-1)"; break;
                case 197: this.ParameterNameAndUnit = "Ozone Tendency(kg kg-1 s-1)"; break;
                case 198: this.ParameterNameAndUnit = "Ozone Production from Temperature Term(kg kg-1 s-1)"; break;
                case 199: this.ParameterNameAndUnit = "Ozone Production from Column Ozone Term(kg kg-1 s-1)"; break;
                case 200: this.ParameterNameAndUnit = "Ozone Daily Max from 1-hour Average(ppbV)"; break;
                case 201: this.ParameterNameAndUnit = "Ozone Daily Max from 8-hour Average(ppbV)"; break;
                case 202: this.ParameterNameAndUnit = "PM 2.5 Daily Max from 1-hour Average(g m-3)"; break;
                case 203: this.ParameterNameAndUnit = "PM 2.5 Daily Max from 24-hour Average(g m-3)"; break;
                case 204: this.ParameterNameAndUnit = "Acetaldehyde & Higher Aldehydes(ppbV)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 15) { // Radar
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Base Spectrum Width(m s-1)"; break;
                case 1: this.ParameterNameAndUnit = "Base Reflectivity(dB)"; break;
                case 2: this.ParameterNameAndUnit = "Base Radial Velocity(m s-1)"; break;
                case 3: this.ParameterNameAndUnit = "Vertically-Integrated Liquid Water(kg m-2)"; break;
                case 4: this.ParameterNameAndUnit = "Layer Maximum Base Reflectivity(dB)"; break;
                case 5: this.ParameterNameAndUnit = "Precipitation(kg m-2)"; break;
                case 6: this.ParameterNameAndUnit = "Radar Spectra (1)()"; break;
                case 7: this.ParameterNameAndUnit = "Radar Spectra (2)()"; break;
                case 8: this.ParameterNameAndUnit = "Radar Spectra (3)()"; break;
                case 9: this.ParameterNameAndUnit = "Reflectivity of Cloud Droplets(dB)"; break;
                case 10: this.ParameterNameAndUnit = "Reflectivity of Cloud Ice(dB)"; break;
                case 11: this.ParameterNameAndUnit = "Reflectivity of Snow(dB)"; break;
                case 12: this.ParameterNameAndUnit = "Reflectivity of Rain(dB)"; break;
                case 13: this.ParameterNameAndUnit = "Reflectivity of Graupel(dB)"; break;
                case 14: this.ParameterNameAndUnit = "Reflectivity of Hail(dB)"; break;
                case 15: this.ParameterNameAndUnit = "Hybrid Scan Reflectivity(dB)"; break;
                case 16: this.ParameterNameAndUnit = "Hybrid Scan Reflectivity Height(m)"; break;
                case 17: this.ParameterNameAndUnit = "Precipitation Rate(kg m-2 s-1)"; break;
                case 18: this.ParameterNameAndUnit = "Radar Data Quality Index(Proportion)"; break;
                case 19: this.ParameterNameAndUnit = "Radar Data Quality Flag(See Table 4.106)"; break;
                case 20: this.ParameterNameAndUnit = "Layer Maximum Precipitation Rate(kg m-2 s-1)"; break;
                case 192: this.ParameterNameAndUnit = "Vertically-Integrated Liquid Water(kg m-2)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 16) { // Forecast Radar Imagery
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Equivalent radar reflectivity factor for rain(m m6 m-3)"; break;
                case 1: this.ParameterNameAndUnit = "Equivalent radar reflectivity factor for snow(m m6 m-3)"; break;
                case 2: this.ParameterNameAndUnit = "Equivalent radar reflectivity factor for parameterized convection(m m6 m-3)"; break;
                case 3: this.ParameterNameAndUnit = "Echo Top(m)"; break;
                case 4: this.ParameterNameAndUnit = "Reflectivity(dB)"; break;
                case 5: this.ParameterNameAndUnit = "Composite reflectivity(dB)"; break;
                case 6: this.ParameterNameAndUnit = "Precipitation Rate(kg m-2 s-1)"; break;
                case 7: this.ParameterNameAndUnit = "Layer Maximum Precipitation Rate(kg m-2 s-1)"; break;
                case 8: this.ParameterNameAndUnit = "Layer Maximum Reflectivity(dB)"; break;
                case 192: this.ParameterNameAndUnit = "Equivalent radar reflectivity factor for rain(m m6 m-3)"; break;
                case 193: this.ParameterNameAndUnit = "Equivalent radar reflectivity factor for snow(m m6 m-3)"; break;
                case 194: this.ParameterNameAndUnit = "Equivalent radar reflectivity factor for parameterized convection(m m6 m-3)"; break;
                case 195: this.ParameterNameAndUnit = "Reflectivity(dB)"; break;
                case 196: this.ParameterNameAndUnit = "Composite reflectivity(dB)"; break;
                case 197: this.ParameterNameAndUnit = "Echo Top(m)"; break;
                case 198: this.ParameterNameAndUnit = "Hourly Maximum of Simulated Reflectivity at 1 km AGL(dB)"; break;
                case 199: this.ParameterNameAndUnit = "Hourly Maximum of Composite Reflectivity(dB)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }

            else if (this.CategoryOfParametersByProductDiscipline == 17) { // Electrodynamics
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Lightning Strike Density(m-2 s-1)"; break;
                case 1: this.ParameterNameAndUnit = "Lightning Potential Index (LPI)(J kg-1)"; break;
                case 2: this.ParameterNameAndUnit = "Cloud-to-Ground Lightning Flash Density(km-2 day-1)"; break;
                case 3: this.ParameterNameAndUnit = "Cloud-to-Cloud Lightning Flash Density(km-2 day-1)"; break;
                case 4: this.ParameterNameAndUnit = "Total Lightning Flash Density(km-2 day-1)"; break;
                case 5: this.ParameterNameAndUnit = "Subgrid-scale Lightning Potential Index(J kg-1)"; break;
                case 192: this.ParameterNameAndUnit = "Lightning(non-dim)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 18) { // Nuclear/radiology
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Air Concentration of Caesium 137(Bq m-3)"; break;
                case 1: this.ParameterNameAndUnit = "Air Concentration of Iodine 131(Bq m-3)"; break;
                case 2: this.ParameterNameAndUnit = "Air Concentration of Radioactive Pollutant(Bq m-3)"; break;
                case 3: this.ParameterNameAndUnit = "Ground Deposition of Caesium 137(Bq m-2)"; break;
                case 4: this.ParameterNameAndUnit = "Ground Deposition of Iodine 131(Bq m-2)"; break;
                case 5: this.ParameterNameAndUnit = "Ground Deposition of Radioactive Pollutant(Bq m-2)"; break;
                case 6: this.ParameterNameAndUnit = "Time Integrated Air Concentration of Cesium Pollutant(Bq s m-3)"; break;
                case 7: this.ParameterNameAndUnit = "Time Integrated Air Concentration of Iodine Pollutant(Bq s m-3)"; break;
                case 8: this.ParameterNameAndUnit = "Time Integrated Air Concentration of Radioactive Pollutant(Bq s m-3)"; break;
                case 10: this.ParameterNameAndUnit = "Air Concentration(Bq m-3)"; break;
                case 11: this.ParameterNameAndUnit = "Wet Deposition(Bq m-2)"; break;
                case 12: this.ParameterNameAndUnit = "Dry Deposition(Bq m-2)"; break;
                case 13: this.ParameterNameAndUnit = "Total Deposition (Wet + Dry)(Bq m-2)"; break;
                case 14: this.ParameterNameAndUnit = "Specific Activity Concentration(Bq kg-1)"; break;
                case 15: this.ParameterNameAndUnit = "Maximum of Air Concentration in Layer(Bq m-3)"; break;
                case 16: this.ParameterNameAndUnit = "Height of Maximum of Air Concentration(m)"; break;
                case 17: this.ParameterNameAndUnit = "Column Integrated Air Concentration(Bq m-2)"; break;
                case 18: this.ParameterNameAndUnit = "Column Averaged Air Concentration in Layer(Bq m-3)"; break;
                case 19: this.ParameterNameAndUnit = "Deposition activity arrival(s)"; break;
                case 20: this.ParameterNameAndUnit = "Deposition activity ended(s)"; break;
                case 21: this.ParameterNameAndUnit = "Cloud activity arrival(s)"; break;
                case 22: this.ParameterNameAndUnit = "Cloud activity ended(s)"; break;
                case 23: this.ParameterNameAndUnit = "Effective dose rate(nSv h-1)"; break;
                case 24: this.ParameterNameAndUnit = "Thyroid dose rate (adult)(nSv h-1)"; break;
                case 25: this.ParameterNameAndUnit = "Gamma dose rate (adult)(nSv h-1)"; break;
                case 26: this.ParameterNameAndUnit = "Activity emission(Bq s-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 19) { // Physical atmospheric Properties
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Visibility(m)"; break;
                case 1: this.ParameterNameAndUnit = "Albedo(%)"; break;
                case 2: this.ParameterNameAndUnit = "Thunderstorm Probability(%)"; break;
                case 3: this.ParameterNameAndUnit = "Mixed Layer Depth(m)"; break;
                case 4: this.ParameterNameAndUnit = "Volcanic Ash(See Table 4.206)"; break;
                case 5: this.ParameterNameAndUnit = "Icing Top(m)"; break;
                case 6: this.ParameterNameAndUnit = "Icing Base(m)"; break;
                case 7: this.ParameterNameAndUnit = "Icing(See Table 4.207)"; break;
                case 8: this.ParameterNameAndUnit = "Turbulence Top(m)"; break;
                case 9: this.ParameterNameAndUnit = "Turbulence Base(m)"; break;
                case 10: this.ParameterNameAndUnit = "Turbulence(See Table 4.208)"; break;
                case 11: this.ParameterNameAndUnit = "Turbulent Kinetic Energy(J kg-1)"; break;
                case 12: this.ParameterNameAndUnit = "Planetary Boundary Layer Regime(See Table 4.209)"; break;
                case 13: this.ParameterNameAndUnit = "Contrail Intensity(See Table 4.210)"; break;
                case 14: this.ParameterNameAndUnit = "Contrail Engine Type(See Table 4.211)"; break;
                case 15: this.ParameterNameAndUnit = "Contrail Top(m)"; break;
                case 16: this.ParameterNameAndUnit = "Contrail Base(m)"; break;
                case 17: this.ParameterNameAndUnit = "Maximum Snow Albedo(%)"; break;
                case 18: this.ParameterNameAndUnit = "Snow-Free Albedo(%)"; break;
                case 19: this.ParameterNameAndUnit = "Snow Albedo(%)"; break;
                case 20: this.ParameterNameAndUnit = "Icing(%)"; break;
                case 21: this.ParameterNameAndUnit = "In-Cloud Turbulence(%)"; break;
                case 22: this.ParameterNameAndUnit = "Clear Air Turbulence (CAT)(%)"; break;
                case 23: this.ParameterNameAndUnit = "Supercooled Large Droplet Probability(%)"; break;
                case 24: this.ParameterNameAndUnit = "Convective Turbulent Kinetic Energy(J kg-1)"; break;
                case 25: this.ParameterNameAndUnit = "Weather(See Table 4.225)"; break;
                case 26: this.ParameterNameAndUnit = "Convective Outlook(See Table 4.224)"; break;
                case 27: this.ParameterNameAndUnit = "Icing Scenario(See Table 4.227)"; break;
                case 28: this.ParameterNameAndUnit = "Mountain Wave Turbulence (Eddy Dissipation Rate)(m2/3 s-1)"; break;
                case 29: this.ParameterNameAndUnit = "Clear Air Turbulence (CAT) (Eddy Dissipation Rate)(m2/3 s-1)"; break;
                case 30: this.ParameterNameAndUnit = "Eddy Dissipation Parameter(m2/3 s-1)"; break;
                case 31: this.ParameterNameAndUnit = "Maximum of Eddy Dissipation Parameter in Layer(m2/3 s-1)"; break;
                case 32: this.ParameterNameAndUnit = "Highest Freezing Level(m)"; break;
                case 33: this.ParameterNameAndUnit = "Visibility Through Liquid Fog(m)"; break;
                case 34: this.ParameterNameAndUnit = "Visibility Through Ice Fog(m)"; break;
                case 35: this.ParameterNameAndUnit = "Visibility Through Blowing Snow(m)"; break;
                case 36: this.ParameterNameAndUnit = "Presence of Snow Squalls(See Table 4.222)"; break;
                case 37: this.ParameterNameAndUnit = "Icing Severity(See Table 4.228)"; break;
                case 38: this.ParameterNameAndUnit = "Sky transparency index(See Table 4.214)"; break;
                case 39: this.ParameterNameAndUnit = "Seeing index(See Table 4.214)"; break;
                case 40: this.ParameterNameAndUnit = "Snow level(m)"; break;
                case 41: this.ParameterNameAndUnit = "Duct base height(m)"; break;
                case 42: this.ParameterNameAndUnit = "Trapping layer base height(m)"; break;
                case 43: this.ParameterNameAndUnit = "Trapping layer top height(m)"; break;
                case 44: this.ParameterNameAndUnit = "Mean vertical gradient of refractivity inside trapping layer(m-1)"; break;
                case 45: this.ParameterNameAndUnit = "Minimum vertical gradient of refractivity inside trapping layer(m-1)"; break;
                case 46: this.ParameterNameAndUnit = "Net radiation flux(W m-2)"; break;
                case 47: this.ParameterNameAndUnit = "Global irradiance on tilted surfaces(W m-2)"; break;
                case 48: this.ParameterNameAndUnit = "Top of persistent contrails(m)"; break;
                case 49: this.ParameterNameAndUnit = "Base of persistent contrails(m)"; break;
                case 50: this.ParameterNameAndUnit = "Convectively-induced turbulence (CIT) (eddy dissipation rate)(m2/3 s-1)"; break;
                case 51: this.ParameterNameAndUnit = "Visibility Through Precipitation(m)"; break;
                case 52: this.ParameterNameAndUnit = "Hail Kinetic Energy Flux(J m-2 s-1)"; break;
                case 192: this.ParameterNameAndUnit = "Maximum Snow Albedo(%)"; break;
                case 193: this.ParameterNameAndUnit = "Snow-Free Albedo(%)"; break;
                case 194: this.ParameterNameAndUnit = "Slight risk convective outlook(categorical)"; break;
                case 195: this.ParameterNameAndUnit = "Moderate risk convective outlook(categorical)"; break;
                case 196: this.ParameterNameAndUnit = "High risk convective outlook(categorical)"; break;
                case 197: this.ParameterNameAndUnit = "Tornado probability(%)"; break;
                case 198: this.ParameterNameAndUnit = "Hail probability(%)"; break;
                case 199: this.ParameterNameAndUnit = "Wind probability(%)"; break;
                case 200: this.ParameterNameAndUnit = "Significant Tornado probability(%)"; break;
                case 201: this.ParameterNameAndUnit = "Significant Hail probability(%)"; break;
                case 202: this.ParameterNameAndUnit = "Significant Wind probability(%)"; break;
                case 203: this.ParameterNameAndUnit = "Categorical Thunderstorm(Code table 4.222)"; break;
                case 204: this.ParameterNameAndUnit = "Number of mixed layers next to surface(integer)"; break;
                case 205: this.ParameterNameAndUnit = "Flight Category()"; break;
                case 206: this.ParameterNameAndUnit = "Confidence - Ceiling()"; break;
                case 207: this.ParameterNameAndUnit = "Confidence - Visibility()"; break;
                case 208: this.ParameterNameAndUnit = "Confidence - Flight Category()"; break;
                case 209: this.ParameterNameAndUnit = "Low-Level aviation interest()"; break;
                case 210: this.ParameterNameAndUnit = "High-Level aviation interest()"; break;
                case 211: this.ParameterNameAndUnit = "Visible, Black Sky Albedo(%)"; break;
                case 212: this.ParameterNameAndUnit = "Visible, White Sky Albedo(%)"; break;
                case 213: this.ParameterNameAndUnit = "Near IR, Black Sky Albedo(%)"; break;
                case 214: this.ParameterNameAndUnit = "Near IR, White Sky Albedo(%)"; break;
                case 215: this.ParameterNameAndUnit = "Total Probability of Severe Thunderstorms (Days 2,3)(%)"; break;
                case 216: this.ParameterNameAndUnit = "Total Probability of Extreme Severe Thunderstorms (Days 2,3)(%)"; break;
                case 217: this.ParameterNameAndUnit = "Supercooled Large Droplet (SLD) Icing(See Table 4.207)"; break;
                case 218: this.ParameterNameAndUnit = "Radiative emissivity()"; break;
                case 219: this.ParameterNameAndUnit = "Turbulence Potential Forecast Index()"; break;
                case 220: this.ParameterNameAndUnit = "Categorical Severe Thunderstorm(Code table 4.222)"; break;
                case 221: this.ParameterNameAndUnit = "Probability of Convection(%)"; break;
                case 222: this.ParameterNameAndUnit = "Convection Potential(Code table 4.222)"; break;
                case 223: this.ParameterNameAndUnit = "Tornado Conditional Intensity Groups(Numeric)"; break;
                case 224: this.ParameterNameAndUnit = "Hail Conditional Intensity Groups(Numeric)"; break;
                case 225: this.ParameterNameAndUnit = "Wind Conditional Intensity Groups(Numeric)"; break;
                case 226: this.ParameterNameAndUnit = "Total Severe Conditional Intensity Groups(Numeric)"; break;
                case 232: this.ParameterNameAndUnit = "Volcanic Ash Forecast Transport and Dispersion(log10 (kg m-3))"; break;
                case 233: this.ParameterNameAndUnit = "Icing probability(non-dim)"; break;
                case 234: this.ParameterNameAndUnit = "Icing severity(non-dim)"; break;
                case 235: this.ParameterNameAndUnit = "Joint Fire Weather Probability(%)"; break;
                case 236: this.ParameterNameAndUnit = "Snow Level(m)"; break;
                case 237: this.ParameterNameAndUnit = "Dry Thunderstorm Probability(%)"; break;
                case 238: this.ParameterNameAndUnit = "Ellrod Index"; break;
                case 239: this.ParameterNameAndUnit = "Craven-Wiedenfeld Aggregate Severe Parameter(Numeric)"; break;
                case 240: this.ParameterNameAndUnit = "Continuous Icing Severity(non-dim)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 20) { // Atmospheric Chemical Constituents
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Mass Density (Concentration)(kg m-3)"; break;
                case 1: this.ParameterNameAndUnit = "Column-Integrated Mass Density(kg m-2)"; break;
                case 2: this.ParameterNameAndUnit = "Mass Mixing Ratio (Mass Fraction in Air)(kg kg-1)"; break;
                case 3: this.ParameterNameAndUnit = "Atmosphere Emission Mass Flux(kg m-2s-1)"; break;
                case 4: this.ParameterNameAndUnit = "Atmosphere Net Production Mass Flux(kg m-2s-1)"; break;
                case 5: this.ParameterNameAndUnit = "Atmosphere Net Production And Emision Mass Flux(kg m-2s-1)"; break;
                case 6: this.ParameterNameAndUnit = "Surface Dry Deposition Mass Flux(kg m-2s-1)"; break;
                case 7: this.ParameterNameAndUnit = "Surface Wet Deposition Mass Flux(kg m-2s-1)"; break;
                case 8: this.ParameterNameAndUnit = "Atmosphere Re-Emission Mass Flux(kg m-2s-1)"; break;
                case 9: this.ParameterNameAndUnit = "Wet Deposition by Large-Scale Precipitation Mass Flux(kg m-2s-1)"; break;
                case 10: this.ParameterNameAndUnit = "Wet Deposition by Convective Precipitation Mass Flux(kg m-2s-1)"; break;
                case 11: this.ParameterNameAndUnit = "Sedimentation Mass Flux(kg m-2s-1)"; break;
                case 12: this.ParameterNameAndUnit = "Dry Deposition Mass Flux(kg m-2s-1)"; break;
                case 13: this.ParameterNameAndUnit = "Transfer From Hydrophobic to Hydrophilic(kg kg-1s-1)"; break;
                case 14: this.ParameterNameAndUnit = "Transfer From SO2 (Sulphur Dioxide) to SO4 (Sulphate)(kg kg-1s-1)"; break;
                case 15: this.ParameterNameAndUnit = "Dry deposition velocity(m s-1)"; break;
                case 16: this.ParameterNameAndUnit = "Mass mixing ratio with respect to dry air(kg kg-1)"; break;
                case 17: this.ParameterNameAndUnit = "Mass mixing ratio with respect to wet air(kg kg-1)"; break;
                case 18: this.ParameterNameAndUnit = "Potential of hydrogen (pH)(pH)"; break;
                case 19: this.ParameterNameAndUnit = "Loss Rate Due to Reaction with Hydroxyl Radical (OH)(kg kg-1 s-1)"; break;
                case 20: this.ParameterNameAndUnit = "Photolysis Rate(s-1)"; break;
                case 21: this.ParameterNameAndUnit = "Emission Potential(kg m-2 s-1)"; break;
                case 50: this.ParameterNameAndUnit = "Amount in Atmosphere(mol)"; break;
                case 51: this.ParameterNameAndUnit = "Concentration In Air(mol m-3)"; break;
                case 52: this.ParameterNameAndUnit = "Volume Mixing Ratio (Fraction in Air)(mol mol-1)"; break;
                case 53: this.ParameterNameAndUnit = "Chemical Gross Production Rate of Concentration(mol m-3s-1)"; break;
                case 54: this.ParameterNameAndUnit = "Chemical Gross Destruction Rate of Concentration(mol m-3s-1)"; break;
                case 55: this.ParameterNameAndUnit = "Surface Flux(mol m-2s-1)"; break;
                case 56: this.ParameterNameAndUnit = "Changes Of Amount in Atmosphere(mol s-1)"; break;
                case 57: this.ParameterNameAndUnit = "Total Yearly Average Burden of The Atmosphere>(mol)"; break;
                case 58: this.ParameterNameAndUnit = "Total Yearly Average Atmospheric Loss(mol s-1)"; break;
                case 59: this.ParameterNameAndUnit = "Aerosol Number Concentration(m-3)"; break;
                case 60: this.ParameterNameAndUnit = "Aerosol Specific Number Concentration(kg-1)"; break;
                case 61: this.ParameterNameAndUnit = "Maximum of Mass Density(kg m-3)"; break;
                case 62: this.ParameterNameAndUnit = "Height of Mass Density(m)"; break;
                case 63: this.ParameterNameAndUnit = "Column-Averaged Mass Density in Layer(kg m-3)"; break;
                case 64: this.ParameterNameAndUnit = "Mole fraction with respect to dry air(mol mol-1)"; break;
                case 65: this.ParameterNameAndUnit = "Mole fraction with respect to wet air(mol mol-1)"; break;
                case 66: this.ParameterNameAndUnit = "Column-integrated in-cloud scavenging rate by precipitation(kg m-2 s-1)"; break;
                case 67: this.ParameterNameAndUnit = "Column-integrated below-cloud scavenging rate by precipitation(kg m-2 s-1)"; break;
                case 68: this.ParameterNameAndUnit = "Column-integrated release rate from evaporating precipitation(kg m-2 s-1)"; break;
                case 69: this.ParameterNameAndUnit = "Column-integrated in-cloud scavenging rate by large-scale precipitation(kg m-2 s-1)"; break;
                case 70: this.ParameterNameAndUnit = "Column-integrated below-cloud scavenging rate by large-scale precipitation(kg m-2 s-1)"; break;
                case 71: this.ParameterNameAndUnit = "Column-integrated release rate from evaporating large-scale precipitation(kg m-2 s-1)"; break;
                case 72: this.ParameterNameAndUnit = "Column-integrated in-cloud scavenging rate by convective precipitation(kg m-2 s-1)"; break;
                case 73: this.ParameterNameAndUnit = "Column-integrated below-cloud scavenging rate by convective precipitation(kg m-2 s-1)"; break;
                case 74: this.ParameterNameAndUnit = "Column-integrated release rate from evaporating convective precipitation(kg m-2 s-1)"; break;
                case 75: this.ParameterNameAndUnit = "Wildfire flux(kg m-2 s-1)"; break;
                case 76: this.ParameterNameAndUnit = "Emission Rate(kg kg-1 s-1)"; break;
                case 77: this.ParameterNameAndUnit = "Surface Emission flux(kg m-2 s-1)"; break;
                case 78: this.ParameterNameAndUnit = "Column integrated eastward mass flux(kg m-2 s-1)"; break;
                case 79: this.ParameterNameAndUnit = "Column integrated northward mass flux(kg m-2 s-1)"; break;
                case 80: this.ParameterNameAndUnit = "Column integrated divergence of mass flux(kg m-2 s-1)"; break;
                case 81: this.ParameterNameAndUnit = "Column integrated net source(kg m-2 s-1)"; break;
                case 82: this.ParameterNameAndUnit = "Sink mass flux(kg m-2 s-1)"; break;
                case 83: this.ParameterNameAndUnit = "Source mass flux(kg m-2 s-1)"; break;
                case 84: this.ParameterNameAndUnit = "Volume-mean total column mixing ratio(mol mol-1)"; break;
                case 100: this.ParameterNameAndUnit = "Surface Area Density (Aerosol)(m-1)"; break;
                case 101: this.ParameterNameAndUnit = "Vertical Visual Range(m)"; break;
                case 102: this.ParameterNameAndUnit = "Aerosol Optical Thickness(Numeric)"; break;
                case 103: this.ParameterNameAndUnit = "Single Scattering Albedo(Numeric)"; break;
                case 104: this.ParameterNameAndUnit = "Asymmetry Factor(Numeric)"; break;
                case 105: this.ParameterNameAndUnit = "Aerosol Extinction Coefficient(m-1)"; break;
                case 106: this.ParameterNameAndUnit = "Aerosol Absorption Coefficient(m-1)"; break;
                case 107: this.ParameterNameAndUnit = "Aerosol Lidar Backscatter from Satellite(m-1sr-1)"; break;
                case 108: this.ParameterNameAndUnit = "Aerosol Lidar Backscatter from the Ground(m-1sr-1)"; break;
                case 109: this.ParameterNameAndUnit = "Aerosol Lidar Extinction from Satellite(m-1)"; break;
                case 110: this.ParameterNameAndUnit = "Aerosol Lidar Extinction from the Ground(m-1)"; break;
                case 112: this.ParameterNameAndUnit = "Absorption Aerosol Optical Thickness(Numeric)"; break;
                case 113: this.ParameterNameAndUnit = "Aerosol Backscatter Coefficient(m-1 sr-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 21) { // Thermodynamic Properties
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Column Integrated Potential + Internal Energy(J m-2)"; break;
                case 1: this.ParameterNameAndUnit = "Column Integrated Kinetic Energy(J m-2)"; break;
                case 2: this.ParameterNameAndUnit = "Column Integrated Total Energy(J m-2)"; break;
                case 3: this.ParameterNameAndUnit = "Column Integrated Enthalpy(J m-2)"; break;
                case 4: this.ParameterNameAndUnit = "Column Integrated Water Enthalpy(J m-2)"; break;
                case 5: this.ParameterNameAndUnit = "Column Integrated Eastward Enthalpy Flux(W m-1)"; break;
                case 6: this.ParameterNameAndUnit = "Column Integrated Northward Enthalpy Flux(W m-1)"; break;
                case 7: this.ParameterNameAndUnit = "Column Integrated Eastward Potential Energy Flux(W m-1)"; break;
                case 8: this.ParameterNameAndUnit = "Column Integrated Northward Potential Energy Flux(W m-1)"; break;
                case 9: this.ParameterNameAndUnit = "Column Integrated Eastward Kinetic Energy Flux(W m-1)"; break;
                case 10: this.ParameterNameAndUnit = "Column Integrated Northward Kinetic Energy Flux(W m-1)"; break;
                case 11: this.ParameterNameAndUnit = "Column Integrated Eastward Total Energy Flux(W m-1)"; break;
                case 12: this.ParameterNameAndUnit = "Column Integrated Northward Total Energy Flux(W m-1)"; break;
                case 13: this.ParameterNameAndUnit = "Divergence of Column Integrated Enthalpy Flux(W m-1)"; break;
                case 14: this.ParameterNameAndUnit = "Divergence of Column Integrated Potential Energy Flux(W m-1)"; break;
                case 15: this.ParameterNameAndUnit = "Divergence of Column Integrated Water Potential Energy Flux(W m-1)"; break;
                case 16: this.ParameterNameAndUnit = "Divergence of Column Integrated Kinetic Energy Flux(W m-1)"; break;
                case 17: this.ParameterNameAndUnit = "Divergence of Column Integrated Total Energy Flux(W m-1)"; break;
                case 18: this.ParameterNameAndUnit = "Divergence of Column Integrated Water Enthalpy Flux(W m-1)"; break;
                case 19: this.ParameterNameAndUnit = "Column Integrated Eastward Heat Flux(W m-1)"; break;
                case 20: this.ParameterNameAndUnit = "Column Integrated Northward Heat Flux(W m-1)"; break;
                case 21: this.ParameterNameAndUnit = "Column Integrated Potential+Internal+Latent Energy(J m-2)"; break;
                case 22: this.ParameterNameAndUnit = "Eady Growth Rate(day-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 22) { // Drought Indicies
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Standard Precipitation Index (SPI)(dimensionless)"; break;
                case 1: this.ParameterNameAndUnit = "Standardized Precipitation Evapotranspiration Index (SPEI)(dimensionless)"; break;
                case 2: this.ParameterNameAndUnit = "Standardized Streamflow Index (SSFI)(dimensionless)"; break;
                case 3: this.ParameterNameAndUnit = "Standardized Reservoir Supply Index (SRSI)(dimensionless)"; break;
                case 4: this.ParameterNameAndUnit = "Standardized Water-level Index (SWI)(dimensionless)"; break;
                case 5: this.ParameterNameAndUnit = "Standardized Snowmelt and Rain Index (SMRI)(dimensionless)"; break;
                case 6: this.ParameterNameAndUnit = "Streamflow Drought Index (SDI)(dimensionless)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 190) { // CCITT IA5 string
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Arbitrary Text String(CCITTIA5)"; break;

                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 191) { // Miscellaneous
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Seconds prior to initial reference time (defined in Section 1)(s)"; break;
                case 1: this.ParameterNameAndUnit = "Geographical Latitude(N)"; break;
                case 2: this.ParameterNameAndUnit = "Geographical Longitude(E)"; break;
                case 3: this.ParameterNameAndUnit = "Days Since Last Observation(d)"; break;
                case 4: this.ParameterNameAndUnit = "Tropical cyclone density track(Numeric)"; break;
                case 5: this.ParameterNameAndUnit = "Hurricane track in spatiotemporal vicinity(boolean)"; break;
                case 6: this.ParameterNameAndUnit = "Tropical storm track in spatiotemporal vicinity(boolean)"; break;
                case 7: this.ParameterNameAndUnit = "Tropical depression track in spatiotemporal vicinity(boolean)"; break;
                case 192: this.ParameterNameAndUnit = "Latitude (-90 to 90)()"; break;
                case 193: this.ParameterNameAndUnit = "East Longitude (0 to 360)()"; break;
                case 194: this.ParameterNameAndUnit = "Seconds prior to initial reference time(s)"; break;
                case 195: this.ParameterNameAndUnit = "Model Layer number (From bottom up)()"; break;
                case 196: this.ParameterNameAndUnit = "Latitude (nearest neighbor) (-90 to 90)()"; break;
                case 197: this.ParameterNameAndUnit = "East Longitude (nearest neighbor) (0 to 360)()"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 192) { // Covariance
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 1: this.ParameterNameAndUnit = "Covariance between zonal and meridional components of the wind. Defined as [uv]-[u][v], where [] indicates the mean over the indicated time span.(m2/s2)"; break;
                case 2: this.ParameterNameAndUnit = "Covariance between zonal component of the wind and temperature. Defined as [uT]-[u][T], where [] indicates the mean over the indicated time span.(K*m/s)"; break;
                case 3: this.ParameterNameAndUnit = "Covariance between meridional component of the wind and temperature. Defined as [vT]-[v][T], where [] indicates the mean over the indicated time span.(K*m/s)"; break;
                case 4: this.ParameterNameAndUnit = "Covariance between temperature and vertical component of the wind. Defined as [wT]-[w][T], where [] indicates the mean over the indicated time span.(K*m/s)"; break;
                case 5: this.ParameterNameAndUnit = "Covariance between zonal and zonal components of the wind. Defined as [uu]-[u][u], where [] indicates the mean over the indicated time span.(m2/s2)"; break;
                case 6: this.ParameterNameAndUnit = "Covariance between meridional and meridional components of the wind. Defined as [vv]-[v][v], where [] indicates the mean over the indicated time span.(m2/s2)"; break;
                case 7: this.ParameterNameAndUnit = "Covariance between specific humidity and zonal components of the wind. Defined as [uq]-[u][q], where [] indicates the mean over the indicated time span.(kg/kg*m/s)"; break;
                case 8: this.ParameterNameAndUnit = "Covariance between specific humidity and meridional components of the wind. Defined as [vq]-[v][q], where [] indicates the mean over the indicated time span.(kg/kg*m/s)"; break;
                case 9: this.ParameterNameAndUnit = "Covariance between temperature and vertical components of the wind. Defined as [T]-[][T], where [] indicates the mean over the indicated time span.(K*Pa/s)"; break;
                case 10: this.ParameterNameAndUnit = "Covariance between specific humidity and vertical components of the wind. Defined as [q]-[][q], where [] indicates the mean over the indicated time span.(kg/kg*Pa/s)"; break;
                case 11: this.ParameterNameAndUnit = "Covariance between surface pressure and surface pressure. Defined as [Psfc]-[Psfc][Psfc], where [] indicates the mean over the indicated time span.(Pa*Pa)"; break;
                case 12: this.ParameterNameAndUnit = "Covariance between specific humidity and specific humidy. Defined as [qq]-[q][q], where [] indicates the mean over the indicated time span.(kg/kg*kg/kg)"; break;
                case 13: this.ParameterNameAndUnit = "Covariance between vertical and vertical components of the wind. Defined as []-[][], where [] indicates the mean over the indicated time span.(Pa2/s2)"; break;
                case 14: this.ParameterNameAndUnit = "Covariance between temperature and temperature. Defined as [TT]-[T][T], where [] indicates the mean over the indicated time span.(K*K)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
          }
          else if (this.DisciplineOfProcessedData == 1) { // Hydrological
            if (this.CategoryOfParametersByProductDiscipline == 0) { // Hydrology Basic
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Flash Flood Guidance (Encoded as an accumulation over a floating subinterval of time between the reference time and valid time)(kg m-2)"; break;
                case 1: this.ParameterNameAndUnit = "Flash Flood Runoff (Encoded as an accumulation over a floating subinterval of time)(kg m-2)"; break;
                case 2: this.ParameterNameAndUnit = "Remotely Sensed Snow Cover(See Table 4.215)"; break;
                case 3: this.ParameterNameAndUnit = "Elevation of Snow Covered Terrain(See Table 4.216)"; break;
                case 4: this.ParameterNameAndUnit = "Snow Water Equivalent Percent of Normal(%)"; break;
                case 5: this.ParameterNameAndUnit = "Baseflow-Groundwater Runoff(kg m-2)"; break;
                case 6: this.ParameterNameAndUnit = "Storm Surface Runoff(kg m-2)"; break;
                case 7: this.ParameterNameAndUnit = "Discharge from Rivers or Streams(m3 s-1)"; break;
                case 8: this.ParameterNameAndUnit = "Group Water Upper Storage(kg m-2)"; break;
                case 9: this.ParameterNameAndUnit = "Group Water Lower Storage(kg m-2)"; break;
                case 10: this.ParameterNameAndUnit = "Side Flow into River Channel(m3 s-1 m-1)"; break;
                case 11: this.ParameterNameAndUnit = "River Storage of Water(m3)"; break;
                case 12: this.ParameterNameAndUnit = "Flood Plain Storage of Water(m3)"; break;
                case 13: this.ParameterNameAndUnit = "Depth of Water on Soil Surface(kg m-2)"; break;
                case 14: this.ParameterNameAndUnit = "Upstream Accumulated Precipitation(kg m-2)"; break;
                case 15: this.ParameterNameAndUnit = "Upstream Accumulated Snow Melt(kg m-2)"; break;
                case 16: this.ParameterNameAndUnit = "Percolation Rate(kg m-2 s-1)"; break;
                case 17: this.ParameterNameAndUnit = "River outflow of water(m3 s-1)"; break;
                case 18: this.ParameterNameAndUnit = "Floodplain outflow of water(m3 s-1)"; break;
                case 19: this.ParameterNameAndUnit = "Floodpath outflow of water(m3 s-1)"; break;
                case 20: this.ParameterNameAndUnit = "Water on surface(kg m-2)"; break;
                case 21: this.ParameterNameAndUnit = "Water Surface Elevation(m)"; break;
                case 22: this.ParameterNameAndUnit = "Groundwater Return Flow Rate(m3 s-1)"; break;
                case 23: this.ParameterNameAndUnit = "River and Floodplain Storage(m3)"; break;
                case 24: this.ParameterNameAndUnit = "Depth Averaged River Velocity(m s-1)"; break;
                case 192: this.ParameterNameAndUnit = "Baseflow-Groundwater Runoff(kg m-2)"; break;
                case 193: this.ParameterNameAndUnit = "Storm Surface Runoff(kg m-2)"; break;
                case 194: this.ParameterNameAndUnit = "Flood Hazard Outlook"; break;
                case 196: this.ParameterNameAndUnit = "Area Hydrologic Discussion"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 1) { // Hydrology Probabilities
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Conditional percent precipitation amount fractile for an overall period (encoded as an accumulation)(kg m-2)"; break;
                case 1: this.ParameterNameAndUnit = "Percent Precipitation in a sub-period of an overall period (encoded as a percent accumulation over the sub-period)(%)"; break;
                case 2: this.ParameterNameAndUnit = "Probability of 0.01 inch of precipitation (POP)(%)"; break;
                case 192: this.ParameterNameAndUnit = "Probability of Freezing Precipitation(%)"; break;
                case 193: this.ParameterNameAndUnit = "Probability of Frozen Precipitation(%)"; break;
                case 194: this.ParameterNameAndUnit = "Probability of precipitation exceeding flash flood guidance values(%)"; break;
                case 195: this.ParameterNameAndUnit = "Probability of Wetting Rain, exceeding in 0.10 in a given time period(%)"; break;
                case 196: this.ParameterNameAndUnit = "Binary Probability of Precipitation Exceeding Average Recurrence Intervals (ARI)(see Code table 4.222)"; break;
                case 197: this.ParameterNameAndUnit = "Binary Probability of Precipitation Exceeding Flash Flood Guidance Values(see Code table 4.222)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 2) { // Inland Water and Sediment Properties
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Water Depth(m)"; break;
                case 1: this.ParameterNameAndUnit = "Water Temperature(K)"; break;
                case 2: this.ParameterNameAndUnit = "Water Fraction(Proportion)"; break;
                case 3: this.ParameterNameAndUnit = "Sediment Thickness(m)"; break;
                case 4: this.ParameterNameAndUnit = "Sediment Temperature(K)"; break;
                case 5: this.ParameterNameAndUnit = "Ice Thickness(m)"; break;
                case 6: this.ParameterNameAndUnit = "Ice Temperature(K)"; break;
                case 7: this.ParameterNameAndUnit = "Ice Cover(Proportion)"; break;
                case 8: this.ParameterNameAndUnit = "Land Cover (0=water, 1=land)(Proportion)"; break;
                case 9: this.ParameterNameAndUnit = "Shape Factor with Respect to Salinity Profile()"; break;
                case 10: this.ParameterNameAndUnit = "Shape Factor with Respect to Temperature Profile in Thermocline()"; break;
                case 11: this.ParameterNameAndUnit = "Attenuation Coefficient of Water with Respect to Solar Attenuation Coefficient of Water with Respect to Solar Radiation(m-1)"; break;
                case 12: this.ParameterNameAndUnit = "Salinity(kg kg-1)"; break;
                case 13: this.ParameterNameAndUnit = "Cross Sectional Area of Flow in Channel(m2)"; break;
                case 14: this.ParameterNameAndUnit = "Snow Temperature(K)"; break;
                case 15: this.ParameterNameAndUnit = "Lake Depth(m)"; break;
                case 16: this.ParameterNameAndUnit = "River Depth(m)"; break;
                case 17: this.ParameterNameAndUnit = "Floodplain Depth(m)"; break;
                case 18: this.ParameterNameAndUnit = "Floodplain Flooded Fraction(Proportion)"; break;
                case 19: this.ParameterNameAndUnit = "Floodplain Flooded Area(m2)"; break;
                case 20: this.ParameterNameAndUnit = "River Fraction(Proportion)"; break;
                case 21: this.ParameterNameAndUnit = "River Area(m2)"; break;
                case 22: this.ParameterNameAndUnit = "Fraction of river coverage plus river related flooding(Proportion)"; break;
                case 23: this.ParameterNameAndUnit = "Area of river coverage plus river related flooding(m2)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
          }
          else if (this.DisciplineOfProcessedData == 2) { // Land surface
            if (this.CategoryOfParametersByProductDiscipline == 0) { // Vegetation/Biomass
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Land Cover (0=sea, 1=land)(Proportion)"; break;
                case 1: this.ParameterNameAndUnit = "Surface Roughness(m)"; break;
                case 2: this.ParameterNameAndUnit = "Soil Temperature ***(K)"; break;
                case 3: this.ParameterNameAndUnit = "Soil Moisture Content*(kg m-2)"; break;
                case 4: this.ParameterNameAndUnit = "Vegetation(%)"; break;
                case 5: this.ParameterNameAndUnit = "Water Runoff(kg m-2)"; break;
                case 6: this.ParameterNameAndUnit = "Evapotranspiration(kg-2 s-1)"; break;
                case 7: this.ParameterNameAndUnit = "Model Terrain Height(m)"; break;
                case 8: this.ParameterNameAndUnit = "Land Use(See Table 4.212)"; break;
                case 9: this.ParameterNameAndUnit = "Volumetric Soil Moisture Content**(Proportion)"; break;
                case 10: this.ParameterNameAndUnit = "Ground Heat Flux*(W m-2)"; break;
                case 11: this.ParameterNameAndUnit = "Moisture Availability(%)"; break;
                case 12: this.ParameterNameAndUnit = "Exchange Coefficient(kg m-2 s-1)"; break;
                case 13: this.ParameterNameAndUnit = "Plant Canopy Surface Water(kg m-2)"; break;
                case 14: this.ParameterNameAndUnit = "Blackadar's Mixing Length Scale(m)"; break;
                case 15: this.ParameterNameAndUnit = "Canopy Conductance(m s-1)"; break;
                case 16: this.ParameterNameAndUnit = "Minimal Stomatal Resistance(s m-1)"; break;
                case 17: this.ParameterNameAndUnit = "Wilting Point*(Proportion)"; break;
                case 18: this.ParameterNameAndUnit = "Solar parameter in canopy conductance(Proportion)"; break;
                case 19: this.ParameterNameAndUnit = "Temperature parameter in canopy(Proportion)"; break;
                case 20: this.ParameterNameAndUnit = "Humidity parameter in canopy conductance(Proportion)"; break;
                case 21: this.ParameterNameAndUnit = "Soil moisture parameter in canopy conductance(Proportion)"; break;
                case 22: this.ParameterNameAndUnit = "Soil Moisture ***(kg m-3)"; break;
                case 23: this.ParameterNameAndUnit = "Column-Integrated Soil Water ***(kg m-2)"; break;
                case 24: this.ParameterNameAndUnit = "Heat Flux(W m-2)"; break;
                case 25: this.ParameterNameAndUnit = "Volumetric Soil Moisture(m3 m-3)"; break;
                case 26: this.ParameterNameAndUnit = "Wilting Point(kg m-3)"; break;
                case 27: this.ParameterNameAndUnit = "Volumetric Wilting Point(m3 m-3)"; break;
                case 28: this.ParameterNameAndUnit = "Leaf Area Index(Numeric)"; break;
                case 29: this.ParameterNameAndUnit = "Evergreen Forest(Numeric)"; break;
                case 30: this.ParameterNameAndUnit = "Deciduous Forest(Numeric)"; break;
                case 31: this.ParameterNameAndUnit = "Normalized Differential Vegetation Index (NDVI)(Numeric)"; break;
                case 32: this.ParameterNameAndUnit = "Root Depth of Vegetation(m)"; break;
                case 33: this.ParameterNameAndUnit = "Water Runoff and Drainage(kg m-2)"; break;
                case 34: this.ParameterNameAndUnit = "Surface Water Runoff(kg m-2)"; break;
                case 35: this.ParameterNameAndUnit = "Tile Class(See Table 4.243)"; break;
                case 36: this.ParameterNameAndUnit = "Tile Fraction(Proportion)"; break;
                case 37: this.ParameterNameAndUnit = "Tile Percentage(%)"; break;
                case 38: this.ParameterNameAndUnit = "Soil Volumetric Ice Content (Water Equivalent)(m3 m-3)"; break;
                case 39: this.ParameterNameAndUnit = "Evapotranspiration Rate(kg m-2 s-1)"; break;
                case 40: this.ParameterNameAndUnit = "Potential Evapotranspiration Rate(kg m-2 s-1)"; break;
                case 41: this.ParameterNameAndUnit = "Snow Melt Rate(kg m-2 s-1)"; break;
                case 42: this.ParameterNameAndUnit = "Water Runoff and Drainage Rate(kg m-2 s-1)"; break;
                case 43: this.ParameterNameAndUnit = "Drainage Direction(See Table 4.250)"; break;
                case 44: this.ParameterNameAndUnit = "Upstream Area(m2)"; break;
                case 45: this.ParameterNameAndUnit = "Wetland Cover(Proportion)"; break;
                case 46: this.ParameterNameAndUnit = "Wetland Type(See Table 4.239)"; break;
                case 47: this.ParameterNameAndUnit = "Irrigation Cover(Proportion)"; break;
                case 48: this.ParameterNameAndUnit = "C4 Crop Cover(Proportion)"; break;
                case 49: this.ParameterNameAndUnit = "C4 Grass Cover(Proportion)"; break;
                case 50: this.ParameterNameAndUnit = "Skin Resovoir Content(kg m-2)"; break;
                case 51: this.ParameterNameAndUnit = "Surface Runoff Rate(kg m-2 s-1)"; break;
                case 52: this.ParameterNameAndUnit = "Subsurface Runoff Rate(kg m-2 s-1)"; break;
                case 53: this.ParameterNameAndUnit = "Low-Vegetation Cover(Proportion)"; break;
                case 54: this.ParameterNameAndUnit = "High-Vegetation Cover(Proportion)"; break;
                case 55: this.ParameterNameAndUnit = "Leaf Area Index (Low-Vegetation)(m2 m-2)"; break;
                case 56: this.ParameterNameAndUnit = "Leaf Area Index (High-Vegetation)(m2 m-2)"; break;
                case 57: this.ParameterNameAndUnit = "Type of Low-Vegetation(See Table 4.234)"; break;
                case 58: this.ParameterNameAndUnit = "Type of High-Vegetation(See Table 4.234)"; break;
                case 59: this.ParameterNameAndUnit = "Net Ecosystem Exchange Flux(kg-2 s-1)"; break;
                case 60: this.ParameterNameAndUnit = "Gross Primary Production Flux(kg-2 s-1)"; break;
                case 61: this.ParameterNameAndUnit = "Ecosystem Respiration Flux(kg-2 s-1)"; break;
                case 62: this.ParameterNameAndUnit = "Emissivity(Proportion)"; break;
                case 63: this.ParameterNameAndUnit = "Canopy air temperature(K)"; break;
                case 192: this.ParameterNameAndUnit = "Volumetric Soil Moisture Content(Fraction)"; break;
                case 193: this.ParameterNameAndUnit = "Ground Heat Flux(W m-2)"; break;
                case 194: this.ParameterNameAndUnit = "Moisture Availability(%)"; break;
                case 195: this.ParameterNameAndUnit = "Exchange Coefficient((kg m-3) (m s-1))"; break;
                case 196: this.ParameterNameAndUnit = "Plant Canopy Surface Water(kg m-2)"; break;
                case 197: this.ParameterNameAndUnit = "Blackadars Mixing Length Scale(m)"; break;
                case 198: this.ParameterNameAndUnit = "Vegetation Type(Integer (0-13))"; break;
                case 199: this.ParameterNameAndUnit = "Canopy Conductance(m s-1)"; break;
                case 200: this.ParameterNameAndUnit = "Minimal Stomatal Resistance(s m-1)"; break;
                case 201: this.ParameterNameAndUnit = "Wilting Point(Fraction)"; break;
                case 202: this.ParameterNameAndUnit = "Solar parameter in canopy conductance(Fraction)"; break;
                case 203: this.ParameterNameAndUnit = "Temperature parameter in canopy conductance(Fraction)"; break;
                case 204: this.ParameterNameAndUnit = "Humidity parameter in canopy conductance(Fraction)"; break;
                case 205: this.ParameterNameAndUnit = "Soil moisture parameter in canopy conductance(Fraction)"; break;
                case 206: this.ParameterNameAndUnit = "Rate of water dropping from canopy to ground()"; break;
                case 207: this.ParameterNameAndUnit = "Ice-free water surface(%)"; break;
                case 208: this.ParameterNameAndUnit = "Surface exchange coefficients for T and Q divided by delta z(m s-1)"; break;
                case 209: this.ParameterNameAndUnit = "Surface exchange coefficients for U and V divided by delta z(m s-1)"; break;
                case 210: this.ParameterNameAndUnit = "Vegetation canopy temperature(K)"; break;
                case 211: this.ParameterNameAndUnit = "Surface water storage(Kg m-2)"; break;
                case 212: this.ParameterNameAndUnit = "Liquid soil moisture content (non-frozen)(Kg m-2)"; break;
                case 213: this.ParameterNameAndUnit = "Open water evaporation (standing water)(W m-2)"; break;
                case 214: this.ParameterNameAndUnit = "Groundwater recharge(Kg m-2)"; break;
                case 215: this.ParameterNameAndUnit = "Flood plain recharge(Kg m-2)"; break;
                case 216: this.ParameterNameAndUnit = "Roughness length for heat(m)"; break;
                case 217: this.ParameterNameAndUnit = "Normalized Difference Vegetation Index()"; break;
                case 218: this.ParameterNameAndUnit = "Land-sea coverage (nearest neighbor) [land=1,sea=0]()"; break;
                case 219: this.ParameterNameAndUnit = "Asymptotic mixing length scale(m)"; break;
                case 220: this.ParameterNameAndUnit = "Water vapor added by precip assimilation(Kg m-2)"; break;
                case 221: this.ParameterNameAndUnit = "Water condensate added by precip assimilation(Kg m-2)"; break;
                case 222: this.ParameterNameAndUnit = "Water Vapor Flux Convergance (Vertical Int)(Kg m-2)"; break;
                case 223: this.ParameterNameAndUnit = "Water Condensate Flux Convergance (Vertical Int)(Kg m-2)"; break;
                case 224: this.ParameterNameAndUnit = "Water Vapor Zonal Flux (Vertical Int)(Kg m-2)"; break;
                case 225: this.ParameterNameAndUnit = "Water Vapor Meridional Flux (Vertical Int)(Kg m-2)"; break;
                case 226: this.ParameterNameAndUnit = "Water Condensate Zonal Flux (Vertical Int)(Kg m-2)"; break;
                case 227: this.ParameterNameAndUnit = "Water Condensate Meridional Flux (Vertical Int)(Kg m-2)"; break;
                case 228: this.ParameterNameAndUnit = "Aerodynamic conductance(m s-1)"; break;
                case 229: this.ParameterNameAndUnit = "Canopy water evaporation(W m-2)"; break;
                case 230: this.ParameterNameAndUnit = "Transpiration(W m-2)"; break;
                case 231: this.ParameterNameAndUnit = "Seasonally Minimum Green Vegetation Fraction (over 1-year period)(%)"; break;
                case 232: this.ParameterNameAndUnit = "Seasonally Maximum Green Vegetation Fraction (over 1-year period)(%)"; break;
                case 233: this.ParameterNameAndUnit = "Land Fraction(Fraction)"; break;
                case 234: this.ParameterNameAndUnit = "Lake Fraction(Fraction)"; break;
                case 235: this.ParameterNameAndUnit = "Precipitation Advected Heat Flux(W m-2)"; break;
                case 236: this.ParameterNameAndUnit = "Water Storage in Aquifer(kg m-2)"; break;
                case 237: this.ParameterNameAndUnit = "Evaporation of Intercepted Water(kg m-2)"; break;
                case 238: this.ParameterNameAndUnit = "Plant Transpiration(kg m-2)"; break;
                case 239: this.ParameterNameAndUnit = "Soil Surface Evaporation(kg m-2)"; break;
                case 240: this.ParameterNameAndUnit = "Mixing Length Scale(m)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 1) { // Agricultural/aquacultural special products
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 192: this.ParameterNameAndUnit = "Cold Advisory for Newborn Livestock()"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 3) { // Soil
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Soil Type(See Table 4.213)"; break;
                case 1: this.ParameterNameAndUnit = "Upper Layer Soil Temperature*(K)"; break;
                case 2: this.ParameterNameAndUnit = "Upper Layer Soil Moisture*(kg m-3)"; break;
                case 3: this.ParameterNameAndUnit = "Lower Layer Soil Moisture*(kg m-3)"; break;
                case 4: this.ParameterNameAndUnit = "Bottom Layer Soil Temperature*(K)"; break;
                case 5: this.ParameterNameAndUnit = "Liquid Volumetric Soil Moisture (non-frozen)**(Proportion)"; break;
                case 6: this.ParameterNameAndUnit = "Number of Soil Layers in Root Zone(Numeric)"; break;
                case 7: this.ParameterNameAndUnit = "Transpiration Stress-onset (soil moisture)**(Proportion)"; break;
                case 8: this.ParameterNameAndUnit = "Direct Evaporation Cease (soil moisture)**(Proportion)"; break;
                case 9: this.ParameterNameAndUnit = "Soil Porosity**(Proportion)"; break;
                case 10: this.ParameterNameAndUnit = "Liquid Volumetric Soil Moisture (Non-Frozen)(m3 m-3)"; break;
                case 11: this.ParameterNameAndUnit = "Volumetric Transpiration Stree-Onset(Soil Moisture)(m3 m-3)"; break;
                case 12: this.ParameterNameAndUnit = "Transpiration Stree-Onset(Soil Moisture)(kg m-3)"; break;
                case 13: this.ParameterNameAndUnit = "Volumetric Direct Evaporation Cease(Soil Moisture)(m3 m-3)"; break;
                case 14: this.ParameterNameAndUnit = "Direct Evaporation Cease(Soil Moisture)(kg m-3)"; break;
                case 15: this.ParameterNameAndUnit = "Soil Porosity(m3 m-3)"; break;
                case 16: this.ParameterNameAndUnit = "Volumetric Saturation Of Soil Moisture(m3 m-3)"; break;
                case 17: this.ParameterNameAndUnit = "Saturation Of Soil Moisture(kg m-3)"; break;
                case 18: this.ParameterNameAndUnit = "Soil Temperature(K)"; break;
                case 19: this.ParameterNameAndUnit = "Soil Moisture(kg m-3)"; break;
                case 20: this.ParameterNameAndUnit = "Column-Integrated Soil Moisture(kg m-2)"; break;
                case 21: this.ParameterNameAndUnit = "Soil Ice(kg m-3)"; break;
                case 22: this.ParameterNameAndUnit = "Column-Integrated Soil Ice(kg m-2)"; break;
                case 23: this.ParameterNameAndUnit = "Liquid Water in Snow Pack(kg m-2)"; break;
                case 24: this.ParameterNameAndUnit = "Frost Index(kg day-1)"; break;
                case 25: this.ParameterNameAndUnit = "Snow Depth at Elevation Bands(kg m-2)"; break;
                case 26: this.ParameterNameAndUnit = "Soil Heat Flux(W m-2)"; break;
                case 27: this.ParameterNameAndUnit = "Soil Depth(m)"; break;
                case 28: this.ParameterNameAndUnit = "Snow Temperature(K)"; break;
                case 29: this.ParameterNameAndUnit = "Ice Temperature(K)"; break;
                case 30: this.ParameterNameAndUnit = "Soil Wetness Index(Numeric)"; break;
                case 192: this.ParameterNameAndUnit = "Liquid Volumetric Soil Moisture (non Frozen)(Proportion)"; break;
                case 193: this.ParameterNameAndUnit = "Number of Soil Layers in Root Zone(non-dim)"; break;
                case 194: this.ParameterNameAndUnit = "Surface Slope Type(Index)"; break;
                case 195: this.ParameterNameAndUnit = "Transpiration Stress-onset (soil moisture)(Proportion)"; break;
                case 196: this.ParameterNameAndUnit = "Direct Evaporation Cease (soil moisture)(Proportion)"; break;
                case 197: this.ParameterNameAndUnit = "Soil Porosity(Proportion)"; break;
                case 198: this.ParameterNameAndUnit = "Direct Evaporation from Bare Soil(W m-2)"; break;
                case 199: this.ParameterNameAndUnit = "Land Surface Precipitation Accumulation(kg m-2)"; break;
                case 200: this.ParameterNameAndUnit = "Bare Soil Surface Skin temperature(K)"; break;
                case 201: this.ParameterNameAndUnit = "Average Surface Skin Temperature(K)"; break;
                case 202: this.ParameterNameAndUnit = "Effective Radiative Skin Temperature(K)"; break;
                case 203: this.ParameterNameAndUnit = "Field Capacity(Fraction)"; break;
                case 204: this.ParameterNameAndUnit = "Soil Moisture Availability In The Top Soil Layer(%)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 4) { // Fire Weather
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Fire Outlook(See Table 4.224)"; break;
                case 1: this.ParameterNameAndUnit = "Fire Outlook Due to Dry Thunderstorm(See Table 4.224)"; break;
                case 2: this.ParameterNameAndUnit = "Haines Index(Numeric)"; break;
                case 3: this.ParameterNameAndUnit = "Fire Burned Area(%)"; break;
                case 4: this.ParameterNameAndUnit = "Fosberg Index(Numeric)"; break;
                case 5: this.ParameterNameAndUnit = "Forest Fire Weather Index (as defined by the Canadian Forest Service)(Numeric)"; break;
                case 6: this.ParameterNameAndUnit = "Fine Fuel Moisture Code (as defined by the Canadian Forest Service)(Numeric)"; break;
                case 7: this.ParameterNameAndUnit = "Duff Moisture Code (as defined by the Canadian Forest Service)(Numeric)"; break;
                case 8: this.ParameterNameAndUnit = "Drought Code (as defined by the Canadian Forest Service)(Numeric)"; break;
                case 9: this.ParameterNameAndUnit = "Initial Fire Spread Index (as defined by the Canadian Forest Service)(Numeric)"; break;
                case 10: this.ParameterNameAndUnit = "Fire Buildup Index (as defined by the Canadian Forest Service)(Numeric)"; break;
                case 11: this.ParameterNameAndUnit = "Fire Daily Severity Rating (as defined by the Canadian Forest Service)(Numeric)"; break;
                case 12: this.ParameterNameAndUnit = "Keetch-Byram Drought Index(Numeric)"; break;
                case 13: this.ParameterNameAndUnit = "Drought Factor (as defined by the Australian Forest Service)(Numeric)"; break;
                case 14: this.ParameterNameAndUnit = "Rate of Spread (as defined by the Australian Forest Service)(m s-1)"; break;
                case 15: this.ParameterNameAndUnit = "Fire Danger index (as defined by the Australian Forest Service)(Numeric)"; break;
                case 16: this.ParameterNameAndUnit = "Spread Component (as defined by the US Forest Service National Fire Danger Rating System)(Numeric)"; break;
                case 17: this.ParameterNameAndUnit = "Burning Index (as defined by the US Forest Service National Fire Danger Rating System)(Numeric)"; break;
                case 18: this.ParameterNameAndUnit = "Ignition Component (as defined by the US Forest Service National Fire Danger Rating System)(%)"; break;
                case 19: this.ParameterNameAndUnit = "Energy Release Component (as defined by the US Forest Service National Fire Danger Rating System)(J m-2)"; break;
                case 20: this.ParameterNameAndUnit = "Burning Area(%)"; break;
                case 21: this.ParameterNameAndUnit = "Burnable Area(%)"; break;
                case 22: this.ParameterNameAndUnit = "Unburnable Area(%)"; break;
                case 23: this.ParameterNameAndUnit = "Fuel Load(kg m-2)"; break;
                case 24: this.ParameterNameAndUnit = "Combustion Completeness(%)"; break;
                case 25: this.ParameterNameAndUnit = "Fuel Moisture Content(kg kg-1)"; break;
                case 26: this.ParameterNameAndUnit = "Wildfire Potential (as defined by the US NOAA Global Systems Laboratory)(Numeric)"; break;
                case 27: this.ParameterNameAndUnit = "Live Leaf Fuel Load(kg m-2)"; break;
                case 28: this.ParameterNameAndUnit = "Live Wood Fuel Load(kg m-2)"; break;
                case 29: this.ParameterNameAndUnit = "Dead Leaf Fuel Load(kg m-2)"; break;
                case 30: this.ParameterNameAndUnit = "Dead Wood Fuel Load(kg m-2)"; break;
                case 31: this.ParameterNameAndUnit = "Live Fuel Moisture Content(kg kg-1)"; break;
                case 32: this.ParameterNameAndUnit = "Fine Dead Leaf Moisture Content(kg kg-1)"; break;
                case 33: this.ParameterNameAndUnit = "Dense Dead Leaf Moisture Content(kg kg-1)"; break;
                case 34: this.ParameterNameAndUnit = "Fine Dead Wood Moisture Content(kg kg-1)"; break;
                case 35: this.ParameterNameAndUnit = "Dense Dead Wood Moisture Content(kg kg-1)"; break;
                case 36: this.ParameterNameAndUnit = "Fire Radiative Power(W)"; break;
                case 37: this.ParameterNameAndUnit = "Live Fuel Moisture Content in Low Vegetation(kg kg-1)"; break;
                case 38: this.ParameterNameAndUnit = "Live Fuel Moisture Content in High Vegetation(kg kg-1)"; break;
                case 39: this.ParameterNameAndUnit = "Mean Height of Maximum Injection(m)"; break;
                case 40: this.ParameterNameAndUnit = "Injection Height(m)"; break;
                case 41: this.ParameterNameAndUnit = "Plume Bottom Height(m)"; break;
                case 42: this.ParameterNameAndUnit = "Plume Top Height(m)"; break;
                case 43: this.ParameterNameAndUnit = "Probability of Fire Detection(%)"; break;
                case 44: this.ParameterNameAndUnit = "Probability of Ignition from Lightning(%)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 5) { // Glaciers and Inland Ice
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Glacier Cover(Proportion)"; break;
                case 1: this.ParameterNameAndUnit = "Glacier Temperature(K)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 6) { // Urban Areas
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Urban Cover(Proportion)"; break;
                case 1: this.ParameterNameAndUnit = "Road Cover(Proportion)"; break;
                case 2: this.ParameterNameAndUnit = "Building Cover(Proportion)"; break;
                case 3: this.ParameterNameAndUnit = "Building Height(m)"; break;
                case 4: this.ParameterNameAndUnit = "Vertical-to-Horizontal Area Fraction(m2 m-2)"; break;
                case 5: this.ParameterNameAndUnit = "Standard Deviation of Building Height(m)"; break;
                case 6: this.ParameterNameAndUnit = "Distance Downward from Roof Surface(m)"; break;
                case 7: this.ParameterNameAndUnit = "Distance Inward from Outer Wall Surface(m)"; break;
                case 8: this.ParameterNameAndUnit = "Distance Downward from Road Surface(m)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 7) { // Thermodynamic Properties
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Heat Net Flux(W m-2)"; break;
                case 1: this.ParameterNameAndUnit = "Latent Heat Net Flux(W m-2)"; break;
                case 2: this.ParameterNameAndUnit = "Sensible Heat Net Flux(W m-2)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
          }
          else if (this.DisciplineOfProcessedData == 3) { // Satellite Remote Sensing Products (formerly "Space Products")
            if (this.CategoryOfParametersByProductDiscipline == 0) { // Image format
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Scaled Radiance(Numeric)"; break;
                case 1: this.ParameterNameAndUnit = "Scaled Albedo(Numeric)"; break;
                case 2: this.ParameterNameAndUnit = "Scaled Brightness Temperature(Numeric)"; break;
                case 3: this.ParameterNameAndUnit = "Scaled Precipitable Water(Numeric)"; break;
                case 4: this.ParameterNameAndUnit = "Scaled Lifted Index(Numeric)"; break;
                case 5: this.ParameterNameAndUnit = "Scaled Cloud Top Pressure(Numeric)"; break;
                case 6: this.ParameterNameAndUnit = "Scaled Skin Temperature(Numeric)"; break;
                case 7: this.ParameterNameAndUnit = "Cloud Mask(See Table 4.217)"; break;
                case 8: this.ParameterNameAndUnit = "Pixel scene type(See Table 4.218)"; break;
                case 9: this.ParameterNameAndUnit = "Fire Detection Indicator(See Table 4.223)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 1) { // Quantitative
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Estimated Precipitation(kg m-2)"; break;
                case 1: this.ParameterNameAndUnit = "Instantaneous Rain Rate(kg m-2 s-1)"; break;
                case 2: this.ParameterNameAndUnit = "Cloud Top Height(m)"; break;
                case 3: this.ParameterNameAndUnit = "Cloud Top Height Quality Indicator(Code table 4.219)"; break;
                case 4: this.ParameterNameAndUnit = "Estimated u-Component of Wind(m s-1)"; break;
                case 5: this.ParameterNameAndUnit = "Estimated v-Component of Wind(m s-1)"; break;
                case 6: this.ParameterNameAndUnit = "Number Of Pixels Used(Numeric)"; break;
                case 7: this.ParameterNameAndUnit = "Solar Zenith Angle()"; break;
                case 8: this.ParameterNameAndUnit = "Relative Azimuth Angle()"; break;
                case 9: this.ParameterNameAndUnit = "Reflectance in 0.6 Micron Channel(%)"; break;
                case 10: this.ParameterNameAndUnit = "Reflectance in 0.8 Micron Channel(%)"; break;
                case 11: this.ParameterNameAndUnit = "Reflectance in 1.6 Micron Channel(%)"; break;
                case 12: this.ParameterNameAndUnit = "Reflectance in 3.9 Micron Channel(%)"; break;
                case 13: this.ParameterNameAndUnit = "Atmospheric Divergence(s-1)"; break;
                case 14: this.ParameterNameAndUnit = "Cloudy Brightness Temperature(K)"; break;
                case 15: this.ParameterNameAndUnit = "Clear Sky Brightness Temperature(K)"; break;
                case 16: this.ParameterNameAndUnit = "Cloudy Radiance (with respect to wave number)(W m-1 sr-1)"; break;
                case 17: this.ParameterNameAndUnit = "Clear Sky Radiance (with respect to wave number)(W m-1 sr-1)"; break;
                case 19: this.ParameterNameAndUnit = "Wind Speed(m s-1)"; break;
                case 20: this.ParameterNameAndUnit = "Aerosol Optical Thickness at 0.635 m()"; break;
                case 21: this.ParameterNameAndUnit = "Aerosol Optical Thickness at 0.810 m()"; break;
                case 22: this.ParameterNameAndUnit = "Aerosol Optical Thickness at 1.640 m()"; break;
                case 23: this.ParameterNameAndUnit = "Angstrom Coefficient()"; break;
                case 24: this.ParameterNameAndUnit = "Cosine of the Solar Zenith Angle(Numeric)"; break;
                case 27: this.ParameterNameAndUnit = "Bidirectional Reflecance Factor(Numeric)"; break;
                case 28: this.ParameterNameAndUnit = "Brightness Temperature(K)"; break;
                case 29: this.ParameterNameAndUnit = "Scaled Radiance(Numeric)"; break;
                case 30: this.ParameterNameAndUnit = "Reflectance in 0.4 Micron Channel(%)"; break;
                case 31: this.ParameterNameAndUnit = "Cloudy reflectance(%)"; break;
                case 32: this.ParameterNameAndUnit = "Clear reflectance(%)"; break;
                case 98: this.ParameterNameAndUnit = "Correlation coefficient between MPE rain rates for the co-located IR data and the microwave data rain rates(Numeric)"; break;
                case 99: this.ParameterNameAndUnit = "Standard deviation between MPE rain rates for the co-located IR data and the microwave data rain rates(Numeric)"; break;
                case 192: this.ParameterNameAndUnit = "Scatterometer Estimated U Wind Component(m s-1)"; break;
                case 193: this.ParameterNameAndUnit = "Scatterometer Estimated V Wind Component(m s-1)"; break;
                case 194: this.ParameterNameAndUnit = "Scatterometer Wind Quality()"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 2) { // Cloud Properties
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Clear Sky Probability(%)"; break;
                case 1: this.ParameterNameAndUnit = "Cloud Top Temperature(K)"; break;
                case 2: this.ParameterNameAndUnit = "Cloud Top Pressure(Pa)"; break;
                case 3: this.ParameterNameAndUnit = "Cloud Type(See Table 4.218)"; break;
                case 4: this.ParameterNameAndUnit = "Cloud Phase(See Table 4.218)"; break;
                case 5: this.ParameterNameAndUnit = "Cloud Optical Depth(Numeric)"; break;
                case 6: this.ParameterNameAndUnit = "Cloud Particle Effective Radius(m)"; break;
                case 7: this.ParameterNameAndUnit = "Cloud Liquid Water Path(kg m-2)"; break;
                case 8: this.ParameterNameAndUnit = "Cloud Ice Water Path(kg m-2)"; break;
                case 9: this.ParameterNameAndUnit = "Cloud Albedo(Numeric)"; break;
                case 10: this.ParameterNameAndUnit = "Cloud Emissivity(Numeric)"; break;
                case 11: this.ParameterNameAndUnit = "Effective Absorption Optical Depth Ratio(Numeric)"; break;
                case 30: this.ParameterNameAndUnit = "Measurement cost(Numeric)"; break;
                case 31: this.ParameterNameAndUnit = "Upper layer cloud optical depth(Numeric)"; break;
                case 32: this.ParameterNameAndUnit = "Upper layer cloud top pressure(Pa)"; break;
                case 33: this.ParameterNameAndUnit = "Upper layer cloud effective radius(m)"; break;
                case 34: this.ParameterNameAndUnit = "Error in upper layer cloud optical depth(Numeric)"; break;
                case 35: this.ParameterNameAndUnit = "Error in upper layer cloud top pressure(Pa)"; break;
                case 36: this.ParameterNameAndUnit = "Error in upper layer cloud effective radius(m)"; break;
                case 37: this.ParameterNameAndUnit = "Lower layer cloud optical depth(Numeric)"; break;
                case 38: this.ParameterNameAndUnit = "Lower layer cloud top pressure(Pa)"; break;
                case 39: this.ParameterNameAndUnit = "Error in lower layer cloud optical depth(Numeric)"; break;
                case 40: this.ParameterNameAndUnit = "Error in lower layer cloud top pressure(Pa)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 3) { // Flight Rules Conditions
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Probability of Encountering Marginal Visual Flight Rules Conditions(%)"; break;
                case 1: this.ParameterNameAndUnit = "Probability of Encountering Low Instrument Flight Rules Conditions(%)"; break;
                case 2: this.ParameterNameAndUnit = "Probability of Encountering Instrument Flight Rules Conditions(%)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 4) { // Volcanic Ash
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Volcanic Ash Probability(%)"; break;
                case 1: this.ParameterNameAndUnit = "Volcanic Ash Cloud Top Temperature(K)"; break;
                case 2: this.ParameterNameAndUnit = "Volcanic Ash Cloud Top Pressure(Pa)"; break;
                case 3: this.ParameterNameAndUnit = "Volcanic Ash Cloud Top Height(m)"; break;
                case 4: this.ParameterNameAndUnit = "Volcanic Ash Cloud Emissity(Numeric)"; break;
                case 5: this.ParameterNameAndUnit = "Volcanic Ash Effective Absorption Depth Ratio(Numeric)"; break;
                case 6: this.ParameterNameAndUnit = "Volcanic Ash Cloud Optical Depth(Numeric)"; break;
                case 7: this.ParameterNameAndUnit = "Volcanic Ash Column Density(kg m-2)"; break;
                case 8: this.ParameterNameAndUnit = "Volcanic Ash Particle Effective Radius(m)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 5) { // Sea Surface Temperature
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Interface Sea Surface Temperature(K)"; break;
                case 1: this.ParameterNameAndUnit = "Skin Sea Surface Temperature(K)"; break;
                case 2: this.ParameterNameAndUnit = "Sub-Skin Sea Surface Temperature(K)"; break;
                case 3: this.ParameterNameAndUnit = "Foundation Sea Surface Temperature(K)"; break;
                case 4: this.ParameterNameAndUnit = "Estimated bias between Sea Surface Temperature and Standard(K)"; break;
                case 5: this.ParameterNameAndUnit = "Estimated bias Standard Deviation between Sea Surface Temperature and Standard(K)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 6) { // Solar Radiation
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Global Solar Irradiance(W m-2)"; break;
                case 1: this.ParameterNameAndUnit = "Global Solar Exposure(J m-2)"; break;
                case 2: this.ParameterNameAndUnit = "Direct Solar Irradiance(W m-2)"; break;
                case 3: this.ParameterNameAndUnit = "Direct Solar Exposure(J m-2)"; break;
                case 4: this.ParameterNameAndUnit = "Diffuse Solar Irradiance(W m-2)"; break;
                case 5: this.ParameterNameAndUnit = "Diffuse Solar Exposure(J m-2)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 192) { // Forecast Satellite Imagery
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Simulated Brightness Temperature for GOES 12, Channel 2(K)"; break;
                case 1: this.ParameterNameAndUnit = "Simulated Brightness Temperature for GOES 12, Channel 3(K)"; break;
                case 2: this.ParameterNameAndUnit = "Simulated Brightness Temperature for GOES 12, Channel 4(K)"; break;
                case 3: this.ParameterNameAndUnit = "Simulated Brightness Temperature for GOES 12, Channel 6(K)"; break;
                case 4: this.ParameterNameAndUnit = "Simulated Brightness Counts for GOES 12, Channel 3(Byte)"; break;
                case 5: this.ParameterNameAndUnit = "Simulated Brightness Counts for GOES 12, Channel 4(Byte)"; break;
                case 6: this.ParameterNameAndUnit = "Simulated Brightness Temperature for GOES 11, Channel 2(K)"; break;
                case 7: this.ParameterNameAndUnit = "Simulated Brightness Temperature for GOES 11, Channel 3(K)"; break;
                case 8: this.ParameterNameAndUnit = "Simulated Brightness Temperature for GOES 11, Channel 4(K)"; break;
                case 9: this.ParameterNameAndUnit = "Simulated Brightness Temperature for GOES 11, Channel 5(K)"; break;
                case 10: this.ParameterNameAndUnit = "Simulated Brightness Temperature for AMSRE on Aqua, Channel 9(K)"; break;
                case 11: this.ParameterNameAndUnit = "Simulated Brightness Temperature for AMSRE on Aqua, Channel 10(K)"; break;
                case 12: this.ParameterNameAndUnit = "Simulated Brightness Temperature for AMSRE on Aqua, Channel 11(K)"; break;
                case 13: this.ParameterNameAndUnit = "Simulated Brightness Temperature for AMSRE on Aqua, Channel 12(K)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
          }
          else if (this.DisciplineOfProcessedData == 4) { // Space Weather
            if (this.CategoryOfParametersByProductDiscipline == 0) { // Temperature
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Temperature(K)"; break;
                case 1: this.ParameterNameAndUnit = "Electron Temperature(K)"; break;
                case 2: this.ParameterNameAndUnit = "Proton Temperature(K)"; break;
                case 3: this.ParameterNameAndUnit = "Ion Temperature(K)"; break;
                case 4: this.ParameterNameAndUnit = "Parallel Temperature(K)"; break;
                case 5: this.ParameterNameAndUnit = "Perpendicular Temperature(K)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 1) { // Momentum
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Velocity Magnitude (Speed)(m s-1)"; break;
                case 1: this.ParameterNameAndUnit = "1st Vector Component of Velocity (Coordinate system dependent)(m s-1)"; break;
                case 2: this.ParameterNameAndUnit = "2nd Vector Component of Velocity (Coordinate system dependent)(m s-1)"; break;
                case 3: this.ParameterNameAndUnit = "3rd Vector Component of Velocity (Coordinate system dependent)(m s-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 2) { // Charged Particle Mass and Number
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Particle Number Density(m-3)"; break;
                case 1: this.ParameterNameAndUnit = "Electron Density(m-3)"; break;
                case 2: this.ParameterNameAndUnit = "Proton Density(m-3)"; break;
                case 3: this.ParameterNameAndUnit = "Ion Density(m-3)"; break;
                case 4: this.ParameterNameAndUnit = "Vertical Total Electron Content(TECU)"; break;
                case 5: this.ParameterNameAndUnit = "HF Absorption Frequency(Hz)"; break;
                case 6: this.ParameterNameAndUnit = "HF Absorption(dB)"; break;
                case 7: this.ParameterNameAndUnit = "Spread F(m)"; break;
                case 8: this.ParameterNameAndUnit = "h'F(m)"; break;
                case 9: this.ParameterNameAndUnit = "Critical Frequency(Hz)"; break;
                case 10: this.ParameterNameAndUnit = "Maximal Usable Frequency (MUF)(Hz)"; break;
                case 11: this.ParameterNameAndUnit = "Peak Height (hm)(m)"; break;
                case 12: this.ParameterNameAndUnit = "Peak Density(m-3)"; break;
                case 13: this.ParameterNameAndUnit = "Equivalent Slab Thickness (tau)(km)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 3) { // Electric and Magnetic Fields
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Magnetic Field Magnitude(T)"; break;
                case 1: this.ParameterNameAndUnit = "1st Vector Component of Magnetic Field(T)"; break;
                case 2: this.ParameterNameAndUnit = "2nd Vector Component of Magnetic Field(T)"; break;
                case 3: this.ParameterNameAndUnit = "3rd Vector Component of Magnetic Field(T)"; break;
                case 4: this.ParameterNameAndUnit = "Electric Field Magnitude(V m-1)"; break;
                case 5: this.ParameterNameAndUnit = "1st Vector Component of Electric Field(V m-1)"; break;
                case 6: this.ParameterNameAndUnit = "2nd Vector Component of Electric Field(V m-1)"; break;
                case 7: this.ParameterNameAndUnit = "3rd Vector Component of Electric Field(V m-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 4) { // Energetic Particles
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Proton Flux (Differential)((m2 s sr eV)-1)"; break;
                case 1: this.ParameterNameAndUnit = "Proton Flux (Integral)((m2 s sr)-1)"; break;
                case 2: this.ParameterNameAndUnit = "Electron Flux (Differential)((m2 s sr eV)-1)"; break;
                case 3: this.ParameterNameAndUnit = "Electron Flux (Integral)((m2 s sr)-1)"; break;
                case 4: this.ParameterNameAndUnit = "Heavy Ion Flux (Differential)((m2 s sr eV / nuc)-1)"; break;
                case 5: this.ParameterNameAndUnit = "Heavy Ion Flux (iIntegral)((m2 s sr)-1)"; break;
                case 6: this.ParameterNameAndUnit = "Cosmic Ray Neutron Flux(h-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }

            else if (this.CategoryOfParametersByProductDiscipline == 5) { // Waves
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Amplitude(dB)"; break;
                case 1: this.ParameterNameAndUnit = "Phase(rad)"; break;
                case 2: this.ParameterNameAndUnit = "Frequency(Hz)"; break;
                case 3: this.ParameterNameAndUnit = "Wavelength(m)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 6) { // Solar Electromagnetic Emissions
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Integrated Solar Irradiance(W m-2)"; break;
                case 1: this.ParameterNameAndUnit = "Solar X-ray Flux (XRS Long)(W m-2)"; break;
                case 2: this.ParameterNameAndUnit = "Solar X-ray Flux (XRS Short)(W m-2)"; break;
                case 3: this.ParameterNameAndUnit = "Solar EUV Irradiance(W m-2)"; break;
                case 4: this.ParameterNameAndUnit = "Solar Spectral Irradiance(W m-2 nm-1)"; break;
                case 5: this.ParameterNameAndUnit = "F10.7(W m-2 Hz-1)"; break;
                case 6: this.ParameterNameAndUnit = "Solar Radio Emissions(W m-2 Hz-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 7) { // Terrestrial Electromagnetic Emissions
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Limb Intensity(J m-2 s-1)"; break;
                case 1: this.ParameterNameAndUnit = "Disk Intensity(J m-2 s-1)"; break;
                case 2: this.ParameterNameAndUnit = "Disk Intensity Day(J m-2 s-1)"; break;
                case 3: this.ParameterNameAndUnit = "Disk Intensity Night(J m-2 s-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 8) { // Imagery
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "X-Ray Radiance(W sr-1 m-2)"; break;
                case 1: this.ParameterNameAndUnit = "EUV Radiance(W sr-1 m-2)"; break;
                case 2: this.ParameterNameAndUnit = "H-Alpha Radiance(W sr-1 m-2)"; break;
                case 3: this.ParameterNameAndUnit = "White Light Radiance(W sr-1 m-2)"; break;
                case 4: this.ParameterNameAndUnit = "CaII-K Radiance(W sr-1 m-2)"; break;
                case 5: this.ParameterNameAndUnit = "White Light Coronagraph Radiance(W sr-1 m-2)"; break;
                case 6: this.ParameterNameAndUnit = "Heliospheric Radiance(W sr-1 m-2)"; break;
                case 7: this.ParameterNameAndUnit = "Thematic Mask(Numeric)"; break;
                case 8: this.ParameterNameAndUnit = "Solar Induced Chlorophyll Fluorescence(W m-2 sr-1 m-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 9) { // Ion-Neutral Coupling
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Pedersen Conductivity(S m-1)"; break;
                case 1: this.ParameterNameAndUnit = "Hall Conductivity(S m-1)"; break;
                case 2: this.ParameterNameAndUnit = "Parallel Conductivity(S m-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 10) { // Space Weather Indices
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Scintillation Index (sigma phi)(rad)"; break;
                case 1: this.ParameterNameAndUnit = "Scintillation Index S4(Numeric)"; break;
                case 2: this.ParameterNameAndUnit = "Rate of Change of TEC Index (ROTI)(TECU/min)"; break;
                case 3: this.ParameterNameAndUnit = "Disturbance Ionosphere Index Spatial Gradient (DIXSG)(Numeric)"; break;
                case 4: this.ParameterNameAndUnit = "Along Arc TEC Rate (AATR)(TECU/min)"; break;
                case 5: this.ParameterNameAndUnit = "Kp(Numeric)"; break;
                case 6: this.ParameterNameAndUnit = "Equatorial Disturbance Storm Time Index (Dst)(nT)"; break;
                case 7: this.ParameterNameAndUnit = "Auroral Electrojet (AE)(nT)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
          }
          else if (this.DisciplineOfProcessedData == 10) { // Oceanographic
            if (this.CategoryOfParametersByProductDiscipline == 0) { // Waves
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Wave Spectra (1)(-)"; break;
                case 1: this.ParameterNameAndUnit = "Wave Spectra (2)(-)"; break;
                case 2: this.ParameterNameAndUnit = "Wave Spectra (3)(-)"; break;
                case 3: this.ParameterNameAndUnit = "Significant Height of Combined Wind Waves and Swell(m)"; break;
                case 4: this.ParameterNameAndUnit = "Direction of Wind Waves(degree true)"; break;
                case 5: this.ParameterNameAndUnit = "Significant Height of Wind Waves(m)"; break;
                case 6: this.ParameterNameAndUnit = "Mean Period of Wind Waves(s)"; break;
                case 7: this.ParameterNameAndUnit = "Direction of Swell Waves(degree true)"; break;
                case 8: this.ParameterNameAndUnit = "Significant Height of Swell Waves(m)"; break;
                case 9: this.ParameterNameAndUnit = "Mean Period of Swell Waves(s)"; break;
                case 10: this.ParameterNameAndUnit = "Primary Wave Direction(degree true)"; break;
                case 11: this.ParameterNameAndUnit = "Primary Wave Mean Period(s)"; break;
                case 12: this.ParameterNameAndUnit = "Secondary Wave Direction(degree true)"; break;
                case 13: this.ParameterNameAndUnit = "Secondary Wave Mean Period(s)"; break;
                case 14: this.ParameterNameAndUnit = "Direction of Combined Wind Waves and Swell(degree true)"; break;
                case 15: this.ParameterNameAndUnit = "Mean Period of Combined Wind Waves and Swell(s)"; break;
                case 16: this.ParameterNameAndUnit = "Coefficient of Drag With Waves(-)"; break;
                case 17: this.ParameterNameAndUnit = "Friction Velocity(m s-1)"; break;
                case 18: this.ParameterNameAndUnit = "Wave Stress(N m-2)"; break;
                case 19: this.ParameterNameAndUnit = "Normalised Waves Stress(-)"; break;
                case 20: this.ParameterNameAndUnit = "Mean Square Slope of Waves(-)"; break;
                case 21: this.ParameterNameAndUnit = "U-component Surface Stokes Drift(m s-1)"; break;
                case 22: this.ParameterNameAndUnit = "V-component Surface Stokes Drift(m s-1)"; break;
                case 23: this.ParameterNameAndUnit = "Period of Maximum Individual Wave Height(s)"; break;
                case 24: this.ParameterNameAndUnit = "Maximum Individual Wave Height(m)"; break;
                case 25: this.ParameterNameAndUnit = "Inverse Mean Wave Frequency(s)"; break;
                case 26: this.ParameterNameAndUnit = "Inverse Mean Frequency of The Wind Waves(s)"; break;
                case 27: this.ParameterNameAndUnit = "Inverse Mean Frequency of The Total Swell(s)"; break;
                case 28: this.ParameterNameAndUnit = "Mean Zero-Crossing Wave Period(s)"; break;
                case 29: this.ParameterNameAndUnit = "Mean Zero-Crossing Period of The Wind Waves(s)"; break;
                case 30: this.ParameterNameAndUnit = "Mean Zero-Crossing Period of The Total Swell(s)"; break;
                case 31: this.ParameterNameAndUnit = "Wave Directional Width(-)"; break;
                case 32: this.ParameterNameAndUnit = "Directional Width of The Wind Waves(-)"; break;
                case 33: this.ParameterNameAndUnit = "Directional Width of The Total Swell(-)"; break;
                case 34: this.ParameterNameAndUnit = "Peak Wave Period(s)"; break;
                case 35: this.ParameterNameAndUnit = "Peak Period of The Wind Waves(s)"; break;
                case 36: this.ParameterNameAndUnit = "Peak Period of The Total Swell(s)"; break;
                case 37: this.ParameterNameAndUnit = "Altimeter Wave Height(m)"; break;
                case 38: this.ParameterNameAndUnit = "Altimeter Corrected Wave Height(m)"; break;
                case 39: this.ParameterNameAndUnit = "Altimeter Range Relative Correction(-)"; break;
                case 40: this.ParameterNameAndUnit = "10 Metre Neutral Wind Speed Over Waves(m s-1)"; break;
                case 41: this.ParameterNameAndUnit = "10 Metre Wind Direction Over Waves(degree true)"; break;
                case 42: this.ParameterNameAndUnit = "Wave Engery Spectrum(m-2 s rad-1)"; break;
                case 43: this.ParameterNameAndUnit = "Kurtosis of The Sea Surface Elevation Due to Waves(-)"; break;
                case 44: this.ParameterNameAndUnit = "Benjamin-Feir Index(-)"; break;
                case 45: this.ParameterNameAndUnit = "Spectral Peakedness Factor(s-1)"; break;
                case 46: this.ParameterNameAndUnit = "Peak wave direction(°)"; break;
                case 47: this.ParameterNameAndUnit = "Significant wave height of first swell partition(m)"; break;
                case 48: this.ParameterNameAndUnit = "Significant wave height of second swell partition(m)"; break;
                case 49: this.ParameterNameAndUnit = "Significant wave height of third swell partition(m)"; break;
                case 50: this.ParameterNameAndUnit = "Mean wave period of first swell partition(s)"; break;
                case 51: this.ParameterNameAndUnit = "Mean wave period of second swell partition(s)"; break;
                case 52: this.ParameterNameAndUnit = "Mean wave period of third swell partition(s)"; break;
                case 53: this.ParameterNameAndUnit = "Mean wave direction of first swell partition(°)"; break;
                case 54: this.ParameterNameAndUnit = "Mean wave direction of second swell partition(°)"; break;
                case 55: this.ParameterNameAndUnit = "Mean wave direction of third swell partition(°)"; break;
                case 56: this.ParameterNameAndUnit = "Wave directional width of first swell partition(-)"; break;
                case 57: this.ParameterNameAndUnit = "Wave directional width of second swell partition(-)"; break;
                case 58: this.ParameterNameAndUnit = "Wave directional width of third swell partition(-)"; break;
                case 59: this.ParameterNameAndUnit = "Wave frequency width of first swell partition(-)"; break;
                case 60: this.ParameterNameAndUnit = "Wave frequency width of second swell partition(-)"; break;
                case 61: this.ParameterNameAndUnit = "Wave frequency width of third swell partition(-)"; break;
                case 62: this.ParameterNameAndUnit = "Wave frequency width(-)"; break;
                case 63: this.ParameterNameAndUnit = "Frequency width of wind waves(-)"; break;
                case 64: this.ParameterNameAndUnit = "Frequency width of total swell(-)"; break;
                case 65: this.ParameterNameAndUnit = "Peak Wave Period of First Swell Partition(s)"; break;
                case 66: this.ParameterNameAndUnit = "Peak Wave Period of Second Swell Partition(s)"; break;
                case 67: this.ParameterNameAndUnit = "Peak Wave Period of Third Swell Partition(s)"; break;
                case 68: this.ParameterNameAndUnit = "Peak Wave Direction of First Swell Partition(degree true)"; break;
                case 69: this.ParameterNameAndUnit = "Peak Wave Direction of Second Swell Partition(degree true)"; break;
                case 70: this.ParameterNameAndUnit = "Peak Wave Direction of Third Swell Partition(degree true"; break;
                case 71: this.ParameterNameAndUnit = "Peak Direction of Wind Waves(degree true)"; break;
                case 72: this.ParameterNameAndUnit = "Peak Direction of Total Swell(degree true)"; break;
                case 73: this.ParameterNameAndUnit = "Whitecap Fraction(fraction)"; break;
                case 74: this.ParameterNameAndUnit = "Mean Direction of Total Swell(degree)"; break;
                case 75: this.ParameterNameAndUnit = "Mean Direction of Wind Waves(degree)"; break;
                case 76: this.ParameterNameAndUnit = "Charnock(Numeric)"; break;
                case 77: this.ParameterNameAndUnit = "Wave Spectral Skewness(Numeric)"; break;
                case 78: this.ParameterNameAndUnit = "Wave Energy Flux Magnitude(W m-1)"; break;
                case 79: this.ParameterNameAndUnit = "Wave Energy Flux Mean Direction(degree true)"; break;
                case 80: this.ParameterNameAndUnit = "Ratio of Wave Angular and Frequency Width(Numeric)"; break;
                case 81: this.ParameterNameAndUnit = "Free Convective Velocity over the Oceans(m s-1)"; break;
                case 82: this.ParameterNameAndUnit = "Air Density over the Oceans(kg m-3)"; break;
                case 83: this.ParameterNameAndUnit = "Normalized Energy Flux into Waves(Numeric)"; break;
                case 84: this.ParameterNameAndUnit = "Normalized Stress into Ocean(Numeric)"; break;
                case 85: this.ParameterNameAndUnit = "Normalized Energy Flux into Ocean(Numeric)"; break;
                case 86: this.ParameterNameAndUnit = "Surface Elevation Variance due to Waves(m2 s rad-1)"; break;
                case 87: this.ParameterNameAndUnit = "Wave Induced Mean Sea Level Correction(m)"; break;
                case 88: this.ParameterNameAndUnit = "Spectral Width Index(Numeric)"; break;
                case 89: this.ParameterNameAndUnit = "Number of Events in Freak Wave Statistics(Numeric)"; break;
                case 90: this.ParameterNameAndUnit = "U-Component of Surface Momentum Flux into Ocean(N m-2)"; break;
                case 91: this.ParameterNameAndUnit = "U-Component of Surface Momentum Flux into Ocean(N m-2)"; break;
                case 92: this.ParameterNameAndUnit = "Wave Turbulent Energy Flux into Ocean(W m-2)"; break;
                case 93: this.ParameterNameAndUnit = "Envelop maximum individual wave height(m)"; break;
                case 94: this.ParameterNameAndUnit = "Time domain maximum individual crest height(m)"; break;
                case 95: this.ParameterNameAndUnit = "Time domain maximum individual wave height(m)"; break;
                case 96: this.ParameterNameAndUnit = "Space time maximum individual crest height(m)"; break;
                case 97: this.ParameterNameAndUnit = "Space time maximum individual wave height(m)"; break;
                case 98: this.ParameterNameAndUnit = "Goda peakedness factor(Numeric)"; break;
                case 99: this.ParameterNameAndUnit = "Benjamin-Feir Index 2D (BFI2D)(Numeric)"; break;
                case 100: this.ParameterNameAndUnit = "Crest-Trough Correlation(Numeric)"; break;
                case 101: this.ParameterNameAndUnit = "X-Component of the Wave Radiative Stress to Sea Ice(N m-2)"; break;
                case 102: this.ParameterNameAndUnit = "Y-Component of the Wave Radiative Stress to Sea Ice(N m-2)"; break;
                case 103: this.ParameterNameAndUnit = "U-Component of Atmospheric Surface Momentum Flux(N m-2)"; break;
                case 104: this.ParameterNameAndUnit = "V-Component of Atmospheric Surface Momentum Flux(N m-2)"; break;
                case 192: this.ParameterNameAndUnit = "Wave Steepness(proportion)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }

            else if (this.CategoryOfParametersByProductDiscipline == 1) { // Currents
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Current Direction(degree True)"; break;
                case 1: this.ParameterNameAndUnit = "Current Speed(m s-1)"; break;
                case 2: this.ParameterNameAndUnit = "U-Component of Current(m s-1)"; break;
                case 3: this.ParameterNameAndUnit = "V-Component of Current(m s-1)"; break;
                case 4: this.ParameterNameAndUnit = "Rip Current Occurrence Probability(%)"; break;
                case 5: this.ParameterNameAndUnit = "Eastward Current(m s-1)"; break;
                case 6: this.ParameterNameAndUnit = "Northward Current(m s-1)"; break;
                case 192: this.ParameterNameAndUnit = "Ocean Mixed Layer U Velocity(m s-1)"; break;
                case 193: this.ParameterNameAndUnit = "Ocean Mixed Layer V Velocity(m s-1)"; break;
                case 194: this.ParameterNameAndUnit = "Barotropic U velocity(m s-1)"; break;
                case 195: this.ParameterNameAndUnit = "Barotropic V velocity(m s-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }

            else if (this.CategoryOfParametersByProductDiscipline == 2) { // Ice
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Ice Cover(Proportion)"; break;
                case 1: this.ParameterNameAndUnit = "Ice Thickness(m)"; break;
                case 2: this.ParameterNameAndUnit = "Direction of Ice Drift(degree True)"; break;
                case 3: this.ParameterNameAndUnit = "Speed of Ice Drift(m s-1)"; break;
                case 4: this.ParameterNameAndUnit = "U-Component of Ice Drift(m s-1)"; break;
                case 5: this.ParameterNameAndUnit = "V-Component of Ice Drift(m s-1)"; break;
                case 6: this.ParameterNameAndUnit = "Ice Growth Rate(m s-1)"; break;
                case 7: this.ParameterNameAndUnit = "Ice Divergence(s-1)"; break;
                case 8: this.ParameterNameAndUnit = "Ice Temperature(K)"; break;
                case 9: this.ParameterNameAndUnit = "Ice Internal Pressure(Pa m)"; break;
                case 10: this.ParameterNameAndUnit = "Zonal Vector Component of Vertically Integrated Ice Internal Pressure(Pa m)"; break;
                case 11: this.ParameterNameAndUnit = "Meridional Vector Component of Vertically Integrated Ice Internal Pressure(Pa m)"; break;
                case 12: this.ParameterNameAndUnit = "Compressive Ice Strength(N m-1)"; break;
                case 13: this.ParameterNameAndUnit = "Snow Temperature (over sea ice)(K)"; break;
                case 14: this.ParameterNameAndUnit = "Albedo(Numeric)"; break;
                case 15: this.ParameterNameAndUnit = "Sea Ice Volume per Unit Area(m3m-2)"; break;
                case 16: this.ParameterNameAndUnit = "Snow Volume Over Sea Ice per Unit Area(m3m-2)"; break;
                case 17: this.ParameterNameAndUnit = "Sea Ice Heat Content(J m-2)"; break;
                case 18: this.ParameterNameAndUnit = "Snow over Sea Ice Heat Content(J m-2)"; break;
                case 19: this.ParameterNameAndUnit = "Ice Freeboard Thickness(m)"; break;
                case 20: this.ParameterNameAndUnit = "Ice Melt Pond Fraction(fraction)"; break;
                case 21: this.ParameterNameAndUnit = "Ice Melt Pond Depth(m)"; break;
                case 22: this.ParameterNameAndUnit = "Ice Melt Pond Volume per Unit Area(m3m-2)"; break;
                case 23: this.ParameterNameAndUnit = "Sea Ice Fraction Tendency due to Parameterization(s-1)"; break;
                case 24: this.ParameterNameAndUnit = "X-Component of Ice Drift(m s-1)"; break;
                case 25: this.ParameterNameAndUnit = "Y-Component of Ice Drift(m s-1)"; break;
                case 26: this.ParameterNameAndUnit = "Sea Ice Salinity(g kg-1)"; break;
                case 27: this.ParameterNameAndUnit = "Freezing/Melting Potential(W m-2)"; break;
                case 28: this.ParameterNameAndUnit = "Melt Onset Date(Numeric)"; break;
                case 29: this.ParameterNameAndUnit = "Freeze Onset Date(Numeric)"; break;
                case 30: this.ParameterNameAndUnit = "Sea Ice Breakup Memory(Numeric)"; break;
                case 31: this.ParameterNameAndUnit = "Downward Shortwave Radiation Flux(W m-2)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 3) { // Surface Properties
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Water Temperature(K)"; break;
                case 1: this.ParameterNameAndUnit = "Deviation of Sea Level from Mean(m)"; break;
                case 2: this.ParameterNameAndUnit = "Heat Exchange Coefficient()"; break;
                case 3: this.ParameterNameAndUnit = "Practical Salinity(Numeric)"; break;
                case 4: this.ParameterNameAndUnit = "Downward Heat Flux(W m-2)"; break;
                case 5: this.ParameterNameAndUnit = "Eastward Surface Stress(N m-2)"; break;
                case 6: this.ParameterNameAndUnit = "Northward surface stress(N m-2)"; break;
                case 7: this.ParameterNameAndUnit = "X-Component Surface Stress(N m-2)"; break;
                case 8: this.ParameterNameAndUnit = "Y-Component Surface Stress(N m-2)"; break;
                case 9: this.ParameterNameAndUnit = "Thermosteric Change in Sea Surface Height(m)"; break;
                case 10: this.ParameterNameAndUnit = "Halosteric Change in Sea Surface Height(m)"; break;
                case 11: this.ParameterNameAndUnit = "Steric Change in Sea Surface Height(m)"; break;
                case 12: this.ParameterNameAndUnit = "Sea Salt Flux(kg m-2s-1)"; break;
                case 13: this.ParameterNameAndUnit = "Net upward water flux(kg m-2s-1)"; break;
                case 14: this.ParameterNameAndUnit = "Eastward surface water velocity(m s-1)"; break;
                case 15: this.ParameterNameAndUnit = "Northward surface water velocity(m s-1)"; break;
                case 16: this.ParameterNameAndUnit = "x-component of surface water velocity(m s-1)"; break;
                case 17: this.ParameterNameAndUnit = "y-component of surface water velocity(m s-1)"; break;
                case 18: this.ParameterNameAndUnit = "Heat flux correction(W m-2)"; break;
                case 19: this.ParameterNameAndUnit = "Sea surface height tendency due to parameterization(m s-1)"; break;
                case 20: this.ParameterNameAndUnit = "Deviation of sea level from mean with inverse barometer correction(m)"; break;
                case 21: this.ParameterNameAndUnit = "Salinity(kg kg-1)"; break;
                case 22: this.ParameterNameAndUnit = "Downward Shortwave Radiation Flux(W m-2)"; break;
                case 192: this.ParameterNameAndUnit = "Hurricane Storm Surge(m)"; break;
                case 193: this.ParameterNameAndUnit = "Extra Tropical Storm Surge(m)"; break;
                case 194: this.ParameterNameAndUnit = "Ocean Surface Elevation Relative to Geoid(m)"; break;
                case 195: this.ParameterNameAndUnit = "Sea Surface Height Relative to Geoid(m)"; break;
                case 196: this.ParameterNameAndUnit = "Ocean Mixed Layer Potential Density (Reference 2000m)(kg m-3)"; break;
                case 197: this.ParameterNameAndUnit = "Net Air-Ocean Heat Flux(W m-2)"; break;
                case 198: this.ParameterNameAndUnit = "Assimilative Heat Flux(W m-2)"; break;
                case 199: this.ParameterNameAndUnit = "Surface Temperature Trend(degree per day)"; break;
                case 200: this.ParameterNameAndUnit = "Surface Salinity Trend(psu per day)"; break;
                case 201: this.ParameterNameAndUnit = "Kinetic Energy(J kg-1)"; break;
                case 202: this.ParameterNameAndUnit = "Salt Flux(kg m-2s-1)"; break;
                case 203: this.ParameterNameAndUnit = "Heat Exchange Coefficient()"; break;
                case 204: this.ParameterNameAndUnit = "Freezing Spray()"; break;
                case 205: this.ParameterNameAndUnit = "Total Water Level Accounting for Tide, Wind and Waves(m)"; break;
                case 206: this.ParameterNameAndUnit = "Total Water Level Increase due to Waves(m)"; break;
                case 207: this.ParameterNameAndUnit = "Mean Increase in Water Level due to Waves(m)"; break;
                case 208: this.ParameterNameAndUnit = "Time-varying Increase in Water Level due to Waves(m)"; break;
                case 209: this.ParameterNameAndUnit = "Total Water Level Above Dune Toe(m)"; break;
                case 210: this.ParameterNameAndUnit = "Total Water Level Above Dune Crest(m)"; break;
                case 242: this.ParameterNameAndUnit = "20% Tropical Cyclone Storm Surge Exceedance(m)"; break;
                case 243: this.ParameterNameAndUnit = "30% Tropical Cyclone Storm Surge Exceedance(m)"; break;
                case 244: this.ParameterNameAndUnit = "40% Tropical Cyclone Storm Surge Exceedance(m)"; break;
                case 245: this.ParameterNameAndUnit = "50% Tropical Cyclone Storm Surge Exceedance(m)"; break;
                case 246: this.ParameterNameAndUnit = "60% Tropical Cyclone Storm Surge Exceedance(m)"; break;
                case 247: this.ParameterNameAndUnit = "70% Tropical Cyclone Storm Surge Exceedance(m)"; break;
                case 248: this.ParameterNameAndUnit = "80% Tropical Cyclone Storm Surge Exceedance(m)"; break;
                case 249: this.ParameterNameAndUnit = "90% Tropical Cyclone Storm Surge Exceedance(m)"; break;
                case 250: this.ParameterNameAndUnit = "Extra Tropical Storm Surge Combined Surge and Tide(m)"; break;
                case 251: this.ParameterNameAndUnit = "Tide(m)"; break;
                case 252: this.ParameterNameAndUnit = "Erosion Occurrence Probability(%)"; break;
                case 253: this.ParameterNameAndUnit = "Overwash Occurrence Probability(%)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 4) { // Sub-surface Properties
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Main Thermocline Depth(m)"; break;
                case 1: this.ParameterNameAndUnit = "Main Thermocline Anomaly(m)"; break;
                case 2: this.ParameterNameAndUnit = "Transient Thermocline Depth(m)"; break;
                case 3: this.ParameterNameAndUnit = "Salinity(kg kg-1)"; break;
                case 4: this.ParameterNameAndUnit = "Ocean Vertical Heat Diffusivity(m2 s-1)"; break;
                case 5: this.ParameterNameAndUnit = "Ocean Vertical Salt Diffusivity(m2 s-1)"; break;
                case 6: this.ParameterNameAndUnit = "Ocean Vertical Momentum Diffusivity(m2 s-1)"; break;
                case 7: this.ParameterNameAndUnit = "Bathymetry(m)"; break;
                case 11: this.ParameterNameAndUnit = "Shape Factor With Respect To Salinity Profile()"; break;
                case 12: this.ParameterNameAndUnit = "Shape Factor With Respect To Temperature Profile In Thermocline()"; break;
                case 13: this.ParameterNameAndUnit = "Attenuation Coefficient Of Water With Respect to Solar Radiation(m-1)"; break;
                case 14: this.ParameterNameAndUnit = "Water Depth(m)"; break;
                case 15: this.ParameterNameAndUnit = "Water Temperature(K)"; break;
                case 16: this.ParameterNameAndUnit = "Water Density (rho)(kg m-3)"; break;
                case 17: this.ParameterNameAndUnit = "Water Density Anomaly (sigma)(kg m-3)"; break;
                case 18: this.ParameterNameAndUnit = "Water Potential Temperature (theta)(K)"; break;
                case 19: this.ParameterNameAndUnit = "Water Potential Density (rho theta)(kg m-3)"; break;
                case 20: this.ParameterNameAndUnit = "Water Potential Density Anomaly (sigma theta)(kg m-3)"; break;
                case 21: this.ParameterNameAndUnit = "Practical Salinity(psu (numeric))"; break;
                case 22: this.ParameterNameAndUnit = "Water Column-integrated Heat Content(J m-2)"; break;
                case 23: this.ParameterNameAndUnit = "Eastward Water Velocity(m s-1)"; break;
                case 24: this.ParameterNameAndUnit = "Northward Water Velocity(m s-1)"; break;
                case 25: this.ParameterNameAndUnit = "X-Component Water Velocity(m s-1)"; break;
                case 26: this.ParameterNameAndUnit = "Y-Component Water Velocity(m s-1)"; break;
                case 27: this.ParameterNameAndUnit = "Upward Water Velocity(m s-1)"; break;
                case 28: this.ParameterNameAndUnit = "Vertical Eddy Diffusivity(m2 s-1)"; break;
                case 29: this.ParameterNameAndUnit = "Bottom Pressure Equivalent Height(m)"; break;
                case 30: this.ParameterNameAndUnit = "Fresh Water Flux into Sea Water from Rivers(kg m-2s-1)"; break;
                case 31: this.ParameterNameAndUnit = "Fresh Water Flux Correction(kg m-2s-1)"; break;
                case 32: this.ParameterNameAndUnit = "Virtual Salt Flux into Sea Water(g kg-1 m-2s-1)"; break;
                case 33: this.ParameterNameAndUnit = "Virtual Salt Flux Correction(g kg-1 m-2s-1)"; break;
                case 34: this.ParameterNameAndUnit = "Sea Water Temperature Tendency due to Newtonian Relaxation(K s-1)"; break;
                case 35: this.ParameterNameAndUnit = "Sea Water Salinity Tendency due to Newtonian Relaxation(g kg-1s-1)"; break;
                case 36: this.ParameterNameAndUnit = "Sea Water Temperature Tendency due to Parameterization(K s-1)"; break;
                case 37: this.ParameterNameAndUnit = "Sea Water Salinity Tendency due to Parameterization(g kg-1s-1)"; break;
                case 38: this.ParameterNameAndUnit = "Eastward Sea Water Velocity Tendency Due To Parameterization(m s-2)"; break;
                case 39: this.ParameterNameAndUnit = "Northward Sea Water Velocity Tendency Due To Parameterization(m s-2)"; break;
                case 40: this.ParameterNameAndUnit = "Sea Water Temperature Tendency Due to Direct Bias Correction(K s-1)"; break;
                case 41: this.ParameterNameAndUnit = "Sea Water Salinity Tendency due to Direct Bias Correction(g kg-1s-1)"; break;
                case 42: this.ParameterNameAndUnit = "Sea water meridional volume transport(m3 m-2 s-1)"; break;
                case 43: this.ParameterNameAndUnit = "Sea water zonal volume transport(m3 m-2 s-1)"; break;
                case 44: this.ParameterNameAndUnit = "Sea water column integrated meridional volume transport(m3 m-2 s-1)"; break;
                case 45: this.ParameterNameAndUnit = "Sea water column integrated zonal volume transport(m3 m-2 s-1)"; break;
                case 46: this.ParameterNameAndUnit = "Sea water meridional mass transport(kg m-2 s-1)"; break;
                case 47: this.ParameterNameAndUnit = "Sea water zonal mass transport(kg m-2 s-1)"; break;
                case 48: this.ParameterNameAndUnit = "Sea water column integrated meridional mass transport(kg m-2 s-1)"; break;
                case 49: this.ParameterNameAndUnit = "Sea water column integrated zonal mass transport(kg m-2 s-1)"; break;
                case 50: this.ParameterNameAndUnit = "Sea water column integrated practical salinity(g kg-1 m)"; break;
                case 51: this.ParameterNameAndUnit = "Sea water column integrated salinity(kg kg-1 m)"; break;
                case 52: this.ParameterNameAndUnit = "Mixed Layer Depth(m)"; break;
                case 53: this.ParameterNameAndUnit = "Normal Component of Water Velocity(m s-1)"; break;
                case 54: this.ParameterNameAndUnit = "Tangential Component of Water Velocity(m s-1)"; break;
                case 55: this.ParameterNameAndUnit = "Sea Water Upward Volume Transport(m3 m-2 s-1)"; break;
                case 56: this.ParameterNameAndUnit = "Sea Water Upward Mass Transport(kg m-2 s-1)"; break;
                case 57: this.ParameterNameAndUnit = "Sea Water Age Since Surface Contact(s)"; break;
                case 58: this.ParameterNameAndUnit = "Sea Water Downward Shortwave Radiation Flux(W m-2)"; break;
                case 192: this.ParameterNameAndUnit = "3-D Temperature(c)"; break;
                case 193: this.ParameterNameAndUnit = "3-D Salinity(psu)"; break;
                case 194: this.ParameterNameAndUnit = "Barotropic Kinectic Energy(J kg-1)"; break;
                case 195: this.ParameterNameAndUnit = "Geometric Depth Below Sea Surface(m)"; break;
                case 196: this.ParameterNameAndUnit = "Interface Depths(m)"; break;
                case 197: this.ParameterNameAndUnit = "Ocean Heat Content(J m-2)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
            else if (this.CategoryOfParametersByProductDiscipline == 191) { // Miscellaneous
              switch (this.ParameterNumberByProductDisciplineAndParameterCategory) {
                case 0: this.ParameterNameAndUnit = "Seconds Prior To Initial Reference Time (Defined In Section 1)(s)"; break;
                case 1: this.ParameterNameAndUnit = "Meridional Overturning Stream Function(m3 s-1)"; break;
                case 3:	this.ParameterNameAndUnit = "Days Since Last Observation(d)"; break;
                case 4:	this.ParameterNameAndUnit = "Barotropic Stream Function(m3 s-1)"; break;
                case 255: this.ParameterNameAndUnit = "Missing"; break;
                default : this.ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0); break;
              }
            }
          }
          else {
            ParameterNameAndUnit = nf(this.ParameterNumberByProductDisciplineAndParameterCategory, 0);
          }
          _println(ParameterNameAndUnit);

          double DayPortion = 0;

          _print("Indicator of unit of time range:\t");
          this.IndicatorOfUnitOfTimeRange = SectionNumbers[18];
          switch (this.IndicatorOfUnitOfTimeRange) {
            case 0: _println("Minute"); DayPortion = 1.0 / 60.0; break;
            case 1: _println("Hour"); DayPortion = 1; break;
            case 2: _println("Day"); DayPortion = 24; break;
            case 3: _println("Month"); DayPortion = 30.5 * 24; break;
            case 4: _println("Year"); DayPortion = 365 * 24; break;
            case 5: _println("Decade (10 years)"); DayPortion = 10 * 365 * 24; break;
            case 6: _println("Normal (30 years)"); DayPortion = 30 * 365 * 24;break;
            case 7: _println("Century (100 years)"); DayPortion = 100 * 365 * 24;break;
            case 10: _println("3 hours"); DayPortion = 3; break;
            case 11: _println("6 hours"); DayPortion = 6; break;
            case 12: _println("12 hours"); DayPortion = 12; break;
            case 13: _println("Second"); DayPortion = 1.0 / 3600.0; break;
            case 255: _println("Missing"); DayPortion = 0; break;
            default: _println(this.IndicatorOfUnitOfTimeRange); break;
          }

          _print("Forecast time in defined units:\t");
          this.ForecastTimeInDefinedUnits = U_NUMx4(SectionNumbers[19], SectionNumbers[20], SectionNumbers[21], SectionNumbers[22]);

          if (this.ProductDefinitionTemplateNumber == 8) { // Average, accumulation, extreme values or other statistically processed values at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval. (see Template 4.8)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[50], SectionNumbers[51], SectionNumbers[52], SectionNumbers[53]);
          }
          else if (this.ProductDefinitionTemplateNumber == 9) { // Probability forecasts at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval. (see Template 4.9)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[63], SectionNumbers[64], SectionNumbers[65], SectionNumbers[66]);
          }
          else if (this.ProductDefinitionTemplateNumber == 10) { // Percentile forecasts at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval. (see Template 4.10)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[51], SectionNumbers[52], SectionNumbers[53], SectionNumbers[54]);
          }
          else if (this.ProductDefinitionTemplateNumber == 11) { // Individual ensemble forecast, control and perturbed, at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval. (see Template 4.11)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[53], SectionNumbers[54], SectionNumbers[55], SectionNumbers[56]);
          }
          else if (this.ProductDefinitionTemplateNumber == 12) { // Derived forecasts based on all ensemble members at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval. (see Template 4.12)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[52], SectionNumbers[53], SectionNumbers[54], SectionNumbers[55]);
          }
          else if (this.ProductDefinitionTemplateNumber == 13) { // Derived forecasts based on a cluster of ensemble members over a rectangular area at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval. (see Template 4.13)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[84], SectionNumbers[85], SectionNumbers[86], SectionNumbers[87]);
          }
          else if (this.ProductDefinitionTemplateNumber == 14) { // Derived forecasts based on a cluster of ensemble members over a circular area at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval. (see Template 4.14)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[80], SectionNumbers[81], SectionNumbers[82], SectionNumbers[83]);
          }
          else if (this.ProductDefinitionTemplateNumber == 42) { // Average, accumulation, and/or extreme values or other statistically processed values at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval for atmospheric chemical constituents. (see Template 4.42)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[52], SectionNumbers[53], SectionNumbers[54], SectionNumbers[55]);
          }
          else if (this.ProductDefinitionTemplateNumber == 43) { // Individual ensemble forecast, control and perturbed, at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval for atmospheric chemical constituents. (see Template 4.43)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[55], SectionNumbers[56], SectionNumbers[57], SectionNumbers[58]);
          }
          else if (this.ProductDefinitionTemplateNumber == 46) { // Average, accumulation, and/or extreme values or other statistically processed values at a horizontal level or in a horizontal layer in a continuous or non-continuous time interval for aerosol. (see Template 4.46)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[63], SectionNumbers[64], SectionNumbers[65], SectionNumbers[66]);
          }
          else if (this.ProductDefinitionTemplateNumber == 47) { // Individual ensemble forecast, control and perturbed, at a horizontal level or in a horizontal layer, in a continuous or non-continuous time interval for aerosol. (see Template 4.47)
            this.ForecastTimeInDefinedUnits += U_NUMx4(SectionNumbers[66], SectionNumbers[67], SectionNumbers[68], SectionNumbers[69]);
          }
          _println(this.ForecastTimeInDefinedUnits);

          this.ForecastConvertedTime = this.ForecastTimeInDefinedUnits * DayPortion;

          _print("Type of first fixed surface:\t");
          this.TypeOfFirstFixedSurface = SectionNumbers[23];
          switch (this.TypeOfFirstFixedSurface) {
            case 1: _println("Ground or Water Surface"); break;
            case 2: _println("Cloud Base Level"); break;
            case 3: _println("Level of Cloud Tops"); break;
            case 4: _println("Level of 0o C Isotherm"); break;
            case 5: _println("Level of Adiabatic Condensation Lifted from the Surface"); break;
            case 6: _println("Maximum Wind Level"); break;
            case 7: _println("Tropopause"); break;
            case 8: _println("Nominal Top of the Atmosphere"); break;
            case 9: _println("Sea Bottom"); break;
            case 10: _println("Entire Atmosphere"); break;
            case 11: _println("Cumulonimbus Base (CB)"); break;
            case 12: _println("Cumulonimbus Top (CT)"); break;
            case 20: _println("Isothermal Level"); break;
            case 100: _println("Isobaric Surface"); break;
            case 101: _println("Mean Sea Level"); break;
            case 102: _println("Specific Altitude Above Mean Sea Level"); break;
            case 103: _println("Specified Height Level Above Ground"); break;
            case 104: _println("Sigma Level"); break;
            case 105: _println("Hybrid Level"); break;
            case 106: _println("Depth Below Land Surface"); break;
            case 107: _println("Isentropic (theta) Level"); break;
            case 108: _println("Level at Specified Pressure Difference from Ground to Level"); break;
            case 109: _println("Potential Vorticity Surface"); break;
            case 111: _println("Eta Level"); break;
            case 113: _println("Logarithmic Hybrid Level"); break;
            case 114: _println("Snow Level"); break;
            case 117: _println("Mixed Layer Depth"); break;
            case 118: _println("Hybrid Height Level"); break;
            case 119: _println("Hybrid Pressure Level"); break;
            case 150: _println("Generalized Vertical Height Coordinate"); break;
            case 160: _println("Depth Below Sea Level"); break;
            case 161: _println("Depth Below Water Surface"); break;
            case 162: _println("Lake or River Bottom"); break;
            case 163: _println("Bottom Of Sediment Layer"); break;
            case 164: _println("Bottom Of Thermally Active Sediment Layer"); break;
            case 165: _println("Bottom Of Sediment Layer Penetrated By Thermal Wave"); break;
            case 166: _println("Maxing Layer"); break;
            case 200: _println("Entire atmosphere (considered as a single layer)"); break;
            case 201: _println("Entire ocean (considered as a single layer)"); break;
            case 204: _println("Highest tropospheric freezing level"); break;
            case 206: _println("Grid scale cloud bottom level"); break;
            case 207: _println("Grid scale cloud top level"); break;
            case 209: _println("Boundary layer cloud bottom level"); break;
            case 210: _println("Boundary layer cloud top level"); break;
            case 211: _println("Boundary layer cloud layer"); break;
            case 212: _println("Low cloud bottom level"); break;
            case 213: _println("Low cloud top level"); break;
            case 214: _println("Low cloud layer"); break;
            case 215: _println("Cloud ceiling"); break;
            case 220: _println("Planetary Boundary Layer"); break;
            case 221: _println("Layer Between Two Hybrid Levels"); break;
            case 222: _println("Middle cloud bottom level"); break;
            case 223: _println("Middle cloud top level"); break;
            case 224: _println("Middle cloud layer"); break;
            case 232: _println("High cloud bottom level"); break;
            case 233: _println("High cloud top level"); break;
            case 234: _println("High cloud layer"); break;
            case 235: _println("Ocean Isotherm Level (1/10  C)"); break;
            case 236: _println("Layer between two depths below ocean surface"); break;
            case 237: _println("Bottom of Ocean Mixed Layer (m)"); break;
            case 238: _println("Bottom of Ocean Isothermal Layer (m)"); break;
            case 239: _println("Layer Ocean Surface and 26C Ocean Isothermal Level"); break;
            case 240: _println("Ocean Mixed Layer"); break;
            case 241: _println("Ordered Sequence of Data"); break;
            case 242: _println("Convective cloud bottom level"); break;
            case 243: _println("Convective cloud top level"); break;
            case 244: _println("Convective cloud layer"); break;
            case 245: _println("Lowest level of the wet bulb zero"); break;
            case 246: _println("Maximum equivalent potential temperature level"); break;
            case 247: _println("Equilibrium level"); break;
            case 248: _println("Shallow convective cloud bottom level"); break;
            case 249: _println("Shallow convective cloud top level"); break;
            case 251: _println("Deep convective cloud bottom level"); break;
            case 252: _println("Deep convective cloud top level"); break;
            case 253: _println("Lowest bottom level of supercooled liquid water layer"); break;
            case 254: _println("Highest top level of supercooled liquid water layer"); break;
            case 255: _println("Missing"); break;
            default: _println(this.TypeOfFirstFixedSurface); break;
          }

          // Template 4.1 ("Individual ensemble forecast, control and
          // perturbed") appends 3 octets after the common 4.0 fields that
          // end with the second fixed surface's scaled value (file octet
          // 34): Type of ensemble forecast (35), Perturbation number (36),
          // Number of forecasts in the ensemble (37). This is the real
          // per-message ensemble member id - GEPS/REPS use this template.
          //
          // Template 4.11 ("Individual ensemble forecast, control and
          // perturbed ... in a continuous or non-continuous time interval"
          // - used for accumulated fields like APCP) shares this exact
          // leading layout; it only appends time-interval octets after
          // octet 37, so the perturbation number is still at octet 36.
          // Templates 4.41/4.43/4.45/4.47 (the chemical-constituent/aerosol
          // ensemble variants) are deliberately NOT included here: those
          // insert extra "constituent/aerosol type" octets earlier in the
          // template, shifting every later offset, and this decoder doesn't
          // parse those inserted fields - reading a fixed octet 36 for them
          // would silently decode the wrong byte. None of this project's
          // domains (GEPS/REPS/GDPS/RDPS/HRDPS/GFS/HRRR) use those
          // templates today.
          this.PerturbationNumber = -1;
          if (((this.ProductDefinitionTemplateNumber == 1) || (this.ProductDefinitionTemplateNumber == 11)) &&
              (SectionNumbers.length > 36)) {
            this.PerturbationNumber = SectionNumbers[36];
            _print("Perturbation number (ensemble member, from Section 4 Template 4." + this.ProductDefinitionTemplateNumber + "):\t");
            _println(this.PerturbationNumber);
          }
        }

        SectionNumbers = getGrib2Section(5); // Section 5: Data Representation Section

        if (SectionNumbers.length > 1) {
          _print("Number of data points:\t");
          this.NumberOfDataPoints = U_NUMx4(SectionNumbers[6], SectionNumbers[7], SectionNumbers[8], SectionNumbers[9]);
          _println(this.NumberOfDataPoints);

          _print("Data Representation Template Number:\t");
          this.DataRepresentationTemplateNumber = U_NUMx2(SectionNumbers[10], SectionNumbers[11]);
          switch (this.DataRepresentationTemplateNumber) {
            case 0: _println("Grid point data - simple packing"); break;
            case 1: _println("Matrix value - simple packing"); break;
            case 2: _println("Grid point data - complex packing"); break;
            case 3: _println("Grid point data - complex packing and spatial differencing"); break;
            case 4: _println("Grid point data – IEEE floating point data"); break;
            case 40: _println("Grid point data – JPEG 2000 Code Stream Format"); break;
            case 41: _println("Grid point data – Portable Network Graphics (PNG)"); break;
            case 42: _println("Grid point data - CCSDS recommended lossless compression"); break;
            case 50: _println("Spectral data - simple packing"); break;
            case 51: _println("Spherical harmonics data - complex packing"); break;
            case 53: _println("Spectral data for limited area models - complex packing"); break;
            case 61: _println("Grid point data - simple packing with logarithm pre-processing"); break;
            case 200: _println("Run Length Packing With Level Values"); break;
            case 65535: _println("Missing"); break;
            default : _println(this.DataRepresentationTemplateNumber); break;
          }

          _print("Reference value (R):\t");
          this.ReferenceValue = IEEE32(IntToBinary32(U_NUMx4(SectionNumbers[12], SectionNumbers[13], SectionNumbers[14], SectionNumbers[15])));
          _println(this.ReferenceValue);

          _print("Binary Scale Factor (E):\t");
          this.BinaryScaleFactor = S_NUMx2(SectionNumbers[16], SectionNumbers[17]);
          _println(this.BinaryScaleFactor);

          _print("Decimal Scale Factor (D):\t");
          this.DecimalScaleFactor = S_NUMx2(SectionNumbers[18], SectionNumbers[19]);
          _println(this.DecimalScaleFactor);

          _print("Number of bits used for each packed value:\t");
          this.NumberOfBitsUsedForEachPackedValue = SectionNumbers[20];
          _println(this.NumberOfBitsUsedForEachPackedValue);

          _print("Type of original field values:\t");
          this.TypeOfOriginalFieldValues = SectionNumbers[21];
          switch (this.TypeOfOriginalFieldValues) {
            case 0: _println("Floating point"); break;
            case 1: _println("Integer"); break;
            case 255: _println("Missing"); break;
            default: _println(this.TypeOfOriginalFieldValues); break;
          }

          // parameters over 21 used based on packings
          JPEG2000_TypeOfCompression = -1;
          JPEG2000_TargetCompressionRatio = -1;
          CCSDS_CompressionOptionsMask = -1;
          CCSDS_BlockSize = -1;
          CCSDS_ReferenceSampleInterval = -1;
          if (this.DataRepresentationTemplateNumber == 40) { // Grid point data – JPEG 2000 Code Stream Format

            _print("JPEG-2000/Type of Compression:\t");
            JPEG2000_TypeOfCompression = SectionNumbers[22];
            switch (JPEG2000_TypeOfCompression) {
              case 0: _println("Lossless"); break;
              case 1: _println("Lossy"); break;
              case 255: _println("Missing"); break;
              default: _println(JPEG2000_TypeOfCompression); break;
            }

            _print("JPEG-2000/Target compression ratio (M):\t");
            JPEG2000_TargetCompressionRatio = SectionNumbers[23];
            _println(JPEG2000_TargetCompressionRatio);
            //The compression ratio M:1 (e.g. 20:1) specifies that the encoded stream should be less than ((1/M) x depth x number of data points) bits,
            //where depth is specified in octet 20 and number of data points is specified in octets 6-9 of the Data Representation Section.
          }
          else if (this.DataRepresentationTemplateNumber == 42) { // Grid point data - CCSDS recommended lossless compression
            _print("CCSDS compression options mask:\t");
            CCSDS_CompressionOptionsMask = SectionNumbers[22];
            _println(CCSDS_CompressionOptionsMask);

            _print("Block Size:\t");
            CCSDS_BlockSize = SectionNumbers[23];
            _println(CCSDS_BlockSize);

            _print("Reference sample interval:\t");
            CCSDS_ReferenceSampleInterval = U_NUMx2(SectionNumbers[24], SectionNumbers[25]);
            _println(CCSDS_ReferenceSampleInterval);
          }
          else if ((this.DataRepresentationTemplateNumber == 2) || // Grid point data - complex packing
                  (this.DataRepresentationTemplateNumber == 3)) { // Grid point data - complex packing and spatial differencing

            _print("ComplexPacking/Type of Compression:\t");
            ComplexPacking_GroupSplittingMethodUsed = SectionNumbers[22];
            switch (ComplexPacking_GroupSplittingMethodUsed) {
              case 0: _println("Row by row splitting"); break;
              case 1: _println("General group splitting"); break;
              case 255: _println("Missing"); break;
              default: _println(ComplexPacking_GroupSplittingMethodUsed); break;
            }

            _print("ComplexPacking/Missing value management used:\t");
            ComplexPacking_MissingValueManagementUsed = SectionNumbers[23];
            switch (ComplexPacking_MissingValueManagementUsed) {
              case 0: _println("No explicit missing values included within data values"); break;
              case 1: _println("Primary missing values included within data values"); break;
              case 2: _println("Primary and secondary missing values included within data values"); break;
              case 255: _println("Missing"); break;
              default: _println(ComplexPacking_MissingValueManagementUsed); break;
            }

            _print("ComplexPacking/Primary missing value substitute:\t");
            ComplexPacking_PrimaryMissingValueSubstitute = IEEE32(IntToBinary32(U_NUMx4(SectionNumbers[24], SectionNumbers[25], SectionNumbers[26], SectionNumbers[27])));
            _println(ComplexPacking_PrimaryMissingValueSubstitute);

            _print("ComplexPacking/Secondary missing value substitute:\t");
            ComplexPacking_SecondaryMissingValueSubstitute = IEEE32(IntToBinary32(U_NUMx4(SectionNumbers[28], SectionNumbers[29], SectionNumbers[30], SectionNumbers[31])));
            _println(ComplexPacking_SecondaryMissingValueSubstitute);

            _print("ComplexPacking/Number of groups of data values into which field is split:\t");
            ComplexPacking_NumberOfGroupsOfDataValues = U_NUMx4(SectionNumbers[32], SectionNumbers[33], SectionNumbers[34], SectionNumbers[35]);
            _println(ComplexPacking_NumberOfGroupsOfDataValues);

            _print("ComplexPacking/Reference for group widths:\t");
            ComplexPacking_ReferenceForGroupWidths = SectionNumbers[36];
            _println(ComplexPacking_ReferenceForGroupWidths);

            _print("ComplexPacking/Number of bits used for group widths:\t");
            ComplexPacking_NumberOfBitsUsedForGroupWidths = SectionNumbers[37];
            _println(ComplexPacking_NumberOfBitsUsedForGroupWidths);

            _print("ComplexPacking/Reference for group lengths:\t");
            ComplexPacking_ReferenceForGroupLengths = U_NUMx4(SectionNumbers[38], SectionNumbers[39], SectionNumbers[40], SectionNumbers[41]);
            _println(ComplexPacking_ReferenceForGroupLengths);

            _print("ComplexPacking/Length increment for the group lengths:\t");
            ComplexPacking_LengthIncrementForTheGroupLengths = SectionNumbers[42];
            _println(ComplexPacking_LengthIncrementForTheGroupLengths);

            _print("ComplexPacking/True length of last group:\t");
            ComplexPacking_TrueLengthOfLastGroup = U_NUMx4(SectionNumbers[43], SectionNumbers[44], SectionNumbers[45], SectionNumbers[46]);
            _println(ComplexPacking_TrueLengthOfLastGroup);

            _print("ComplexPacking/Number of bits used for the scaled group lengths:\t");
            ComplexPacking_NumberOfBitsUsedForTheScaledGroupLengths = SectionNumbers[47];
            _println(ComplexPacking_NumberOfBitsUsedForTheScaledGroupLengths);

            if (this.DataRepresentationTemplateNumber == 3) { // Grid point data - complex packing and spatial differencing

              _print("ComplexPacking/Order of Spatial Differencing:\t");
              ComplexPacking_OrderOfSpatialDifferencing = SectionNumbers[48];
              _println(ComplexPacking_OrderOfSpatialDifferencing);

              _print("ComplexPacking/Number of octets required in the Data Section to specify the extra descriptors:\t");
              ComplexPacking_NumberOfExtraOctetsRequiredInDataSection = SectionNumbers[49];
              _println(ComplexPacking_NumberOfExtraOctetsRequiredInDataSection);
            }
          }
        }

        //////////////////////////////////////////////////
        if (this.DataAllocated == false) {
          this.DataValues = new double[numberOfMembers][this.Nx * this.Ny];
          DataTitles = new String[numberOfMembers];
          DataPerturbationNumbers = new int[numberOfMembers];
          java.util.Arrays.fill(DataPerturbationNumbers, -1); // 0 is a real (control-member) value, so don't use it as "unset"

          this.DataAllocated = true;
        }
        //////////////////////////////////////////////////

        this.DataPerturbationNumbers[memberID] = this.PerturbationNumber;

        SectionNumbers = getGrib2Section(6); // Section 6: Bit-Map Section

        if (SectionNumbers.length > 1) {
          _print("Bit map indicator:\t");
          Bitmap_Indicator = SectionNumbers[6];
          switch (Bitmap_Indicator) {
            case 0: _println("A bit map applies to this product and is specified in this Section."); break;
            case 254: _println("A bit map defined previously in the same GRIB message applies to this product."); break;
            case 255: _println("A bit map does not apply to this product."); break;
            default : _println("A bit map pre-determined by the originating/generating Centre applies to this product and is not specified in this Section."); break;
          }

          if (Bitmap_Indicator == 0) { // A bit map applies to this product and is specified in this Section.

            this.NullBitmapFlags = new int[(SectionNumbers.length - 7) * 8];

            _println(">>>>> NullBitmapFlags.length", this.NullBitmapFlags.length);

            for (int i = 0; i < SectionNumbers.length - 7; i++) {
              String b = binary(SectionNumbers[7 + i], 8);

              for (int j = 0; j < 8; j++) {
                this.NullBitmapFlags[i * 8 + j] = Integer.parseInt(b.substring(j, j + 1));
              }
            }
          }
        }

        if (
          (this.DataRepresentationTemplateNumber == 40) || // Grid point data – JPEG 2000 Code Stream Format
          (this.DataRepresentationTemplateNumber == 41) || // Grid point data - Portable Network Graphics (PNG) Format
          (this.DataRepresentationTemplateNumber == 42)    // Grid point data - CCSDS recommended lossless compression
        ) {

          Bitmap_beginPointer = nPointer + 6;

          SectionNumbers = getGrib2Section(7); // Section 7: Data Section

          if (SectionNumbers.length > 100) { // ???????? to handle the case of no bitmap

            Bitmap_endPointer = nPointer;

            int n = Bitmap_beginPointer;

            byte[] imageBytes = new byte[1 + Bitmap_endPointer - Bitmap_beginPointer];
            for (int i = 0; i < imageBytes.length; i++) {
              imageBytes[i] = fileBytes[i + Bitmap_beginPointer];
            }
            this.DataTitles[memberID] = SourceFilename.replace(".grib2", "");
            if (numberOfMembers > 1) {
              this.DataTitles[memberID] += nf(memberID, 2);
            }


            if (this.DataRepresentationTemplateNumber == 40) {
              Bitmap_FileName = Jpeg2000Folder + this.DataTitles[memberID] + ".jp2";
              saveBytesToFile(Bitmap_FileName, imageBytes);
              _println("Bitmap section saved at:", Bitmap_FileName);
            } else if (this.DataRepresentationTemplateNumber == 41) {
              Bitmap_FileName = PngFolder + this.DataTitles[memberID] + ".png";
              saveBytesToFile(Bitmap_FileName, imageBytes);
              _println("Bitmap section saved at:", Bitmap_FileName);
            } else if (this.DataRepresentationTemplateNumber == 42) {
              // No save-to-temp-file/loadBytes() round trip needed here -
              // CcsdsDecoder.decode(...) is pure Java (see its own header
              // comment) and just wants this Section 7 byte[] directly, so
              // imageBytes is kept in memory instead. Templates 40/41
              // above still go through a real file because their own
              // decoders (Grib2JpegDecoder/ImageIO) read from disk, not
              // because Template 42 has any dependency on doing so.
              // Bitmap_FileName is still set, to a descriptive (never
              // written) label, purely so the shared "did we get any
              // bitmap bytes for this message" check further down
              // (Bitmap_FileName.equals("")) keeps working the same way
              // for all three templates.
              Bitmap_FileName = CcsdsFolder + this.DataTitles[memberID] + ".ccsds";
              Ccsds_Bytes = imageBytes;
              _println("CCSDS bitmap section decoded in memory (no temp file):", Bitmap_FileName);
            }

            Bitmap_FileLength = 1 + Bitmap_endPointer - Bitmap_beginPointer;
          }
          else {
            this.DataTitles[memberID] = SourceFilename.replace(".grib2", "");
            if (numberOfMembers > 1) {
              this.DataTitles[memberID] += nf(memberID, 2);
            }
            Bitmap_FileName = "";
            Bitmap_FileLength = 0;
          }
        }

        else if ((this.DataRepresentationTemplateNumber == 0) || // Grid point data - simple packing

                (this.DataRepresentationTemplateNumber == 2) || // Grid point data - complex packing
                (this.DataRepresentationTemplateNumber == 3)) { // Grid point data - complex packing and spatial differencing

          Bitmap_beginPointer = nPointer + 6;

          //s = getGrib2Section(7); // Section 7: Data Section

          //if (SectionNumbers.length > 1)
          { // ???????? to handle the case of no bitmap

            Bitmap_endPointer = nPointer;

            nPointer = Bitmap_beginPointer;
            int b = 0;

            double[] data = new double[0];

            if (this.DataRepresentationTemplateNumber == 0) { // Grid point data - simple packing

              data = new double[this.NumberOfDataPoints];

              for (int i = 0; i < this.NumberOfDataPoints; i++) {
                int[] m = new int[this.NumberOfBitsUsedForEachPackedValue];
                for (int j = 0; j < m.length; j++) {
                  m[j] = getNthBit(fileBytes[nPointer], b);
                  b += 1;
                  if (b == 8) {
                    b = 0;
                    nPointer += 1;
                  }
                }
                data[i] = U_NUMxI(m);
              }
            }

            if ((this.DataRepresentationTemplateNumber == 2) || // Grid point data - complex packing
                (this.DataRepresentationTemplateNumber == 3)) { // Grid point data - complex packing and spatial differencing

              _println();
              _println("First value(s) of original (undifferenced) scaled data values, followed by the overall minimum of the differences.");

              long FirstValues1 = 0;
              long FirstValues2 = 0;
              long OverallMinimumOfTheDifferences = 0;

              {
                int[] m = new int[8 * ComplexPacking_NumberOfExtraOctetsRequiredInDataSection];
                for (int j = 0; j < m.length; j++) {
                  m[j] = getNthBit(fileBytes[nPointer], b);

                  b += 1;
                  if (b == 8) {
                    b = 0;
                    nPointer += 1;
                  }
                }
                FirstValues1 = S_NUMxI(m);
                _println("FirstValues1 =", FirstValues1);
              }

              if (ComplexPacking_OrderOfSpatialDifferencing == 2) { //second order spatial differencing

                int[] m = new int[8 * ComplexPacking_NumberOfExtraOctetsRequiredInDataSection];
                for (int j = 0; j < m.length; j++) {
                  m[j] = getNthBit(fileBytes[nPointer], b);
                  b += 1;
                  if (b == 8) {
                    b = 0;
                    nPointer += 1;
                  }
                }
                FirstValues2 = S_NUMxI(m);
                _println("FirstValues2 =", FirstValues2);
              }

              {
                int[] m = new int[8 * ComplexPacking_NumberOfExtraOctetsRequiredInDataSection];
                for (int j = 0; j < m.length; j++) {
                  m[j] = getNthBit(fileBytes[nPointer], b);
                  b += 1;
                  if (b == 8) {
                    b = 0;
                    nPointer += 1;
                  }
                }

                OverallMinimumOfTheDifferences = S_NUMxI(m);
                _println("OverallMinimumOfTheDifferences =", OverallMinimumOfTheDifferences);
              }

              // read the group reference values
              // long[], not int[]: U_NUMxI now returns long (see
              // Grib2NumericCodec's own comment on that fix) and a group
              // reference is a genuine data value, not bounded metadata
              // like group_widths/group_lengths below - narrowing it
              // back to int here would reintroduce the same bug at the
              // call site instead of inside U_NUMxI.
              long[] group_refs = new long[ComplexPacking_NumberOfGroupsOfDataValues];

              for (int i = 0; i < ComplexPacking_NumberOfGroupsOfDataValues; i++) {
                int[] m = new int[this.NumberOfBitsUsedForEachPackedValue];
                for (int j = 0; j < m.length; j++) {
                  m[j] = getNthBit(fileBytes[nPointer], b);
                  b += 1;
                  if (b == 8) {
                    b = 0;
                    nPointer += 1;
                  }
                }
                group_refs[i] = U_NUMxI(m);
              }
              // _println(group_refs);

              //Bits set to zero shall be appended where necessary to ensure this sequence of numbers ends on an octet boundary.
              if (b != 0) {
                b = 0;
                nPointer += 1;
              }

              // read the group widths
              int[] group_widths = new int[ComplexPacking_NumberOfGroupsOfDataValues];

              for (int i = 0; i < ComplexPacking_NumberOfGroupsOfDataValues; i++) {
                int[] m = new int[ComplexPacking_NumberOfBitsUsedForGroupWidths];
                for (int j = 0; j < m.length; j++) {
                  m[j] = getNthBit(fileBytes[nPointer], b);
                  b += 1;
                  if (b == 8) {
                    b = 0;
                    nPointer += 1;
                  }
                }
                // (int) is safe and deliberate here, unlike group_refs
                // above: a group width is itself a bit-width value
                // (how many bits wide each packed value in this group
                // is), inherently bounded far under 2^31 for any real
                // or plausible file, and int[] m = new int[group_widths[i]]
                // below requires an int anyway - Java's array-size API
                // allows nothing wider.
                group_widths[i] = (int) U_NUMxI(m);

                group_widths[i] += ComplexPacking_ReferenceForGroupWidths;
              }
              // _println(group_widths);

              //Bits set to zero shall be appended where necessary to ensure this sequence of numbers ends on an octet boundary.
              if (b != 0) {
                b = 0;
                nPointer += 1;
              }

              // read the group lengths
              int[] group_lengths = new int[ComplexPacking_NumberOfGroupsOfDataValues];

              if (ComplexPacking_GroupSplittingMethodUsed == 1) {
                for (int i = 0; i < ComplexPacking_NumberOfGroupsOfDataValues; i++) {
                  int[] m = new int[ComplexPacking_NumberOfBitsUsedForTheScaledGroupLengths];
                  for (int j = 0; j < m.length; j++) {
                    m[j] = getNthBit(fileBytes[nPointer], b);
                    b += 1;
                    if (b == 8) {
                      b = 0;
                      nPointer += 1;
                    }
                  }
                  // (int) is safe and deliberate here, same reasoning as
                  // group_widths above: a group length is a point count
                  // within this grid, inherently bounded far under 2^31
                  // for any real or plausible grid, and group_lengths[i]
                  // is itself used below as an array-index loop bound
                  // (for (j < group_lengths[i])) and summed into `total`
                  // (an int, checked against this.NumberOfDataPoints) -
                  // all of which require int, not long.
                  group_lengths[i] = (int) U_NUMxI(m);

                  group_lengths[i] = group_lengths[i] * ComplexPacking_LengthIncrementForTheGroupLengths + ComplexPacking_ReferenceForGroupLengths;
                }
                group_lengths[ComplexPacking_NumberOfGroupsOfDataValues - 1] = ComplexPacking_TrueLengthOfLastGroup;
              }
              else {
                _println("Error: It does not support this splitting method:", ComplexPacking_GroupSplittingMethodUsed);
              }
              // _println(group_lengths);

              //Bits set to zero shall be appended where necessary to ensure this sequence of numbers ends on an octet boundary.
              if (b != 0) {
                b = 0;
                nPointer += 1;
              }

              // check
              int total = 0;
              for (int i = 0; i < ComplexPacking_NumberOfGroupsOfDataValues; i++) {
                total += group_lengths[i];
              }
              if (total != this.NumberOfDataPoints) {
              //if (total != this.Np) {
                _println("Error: Size mismatch!");
              }

              data = new double[total];

              int count = 0;

              for (int i = 0; i < ComplexPacking_NumberOfGroupsOfDataValues; i++) {
                if (group_widths[i] != 0) {
                  for (int j = 0; j < group_lengths[i]; j++) {
                    int[] m = new int[group_widths[i]];
                    for (int k = 0; k < m.length; k++) {
                      m[k] = getNthBit(fileBytes[nPointer], b);
                      b += 1;
                      if (b == 8) {
                        b = 0;
                        nPointer += 1;
                      }
                    }

                    data[count] = U_NUMxI(m) + group_refs[i];

                    count += 1;
                  }
                }
                else {
                  for (int j = 0; j < group_lengths[i]; j++) {
                    data[count] = group_refs[i];

                    count += 1;
                  }
                }
              }

              // not sure if this algorithm works fine for complex packing WITHOUT spatial differencing ?????
              if (this.DataRepresentationTemplateNumber == 3) { // Grid point data - complex packing and spatial differencing

                // spatial differencing
                if (ComplexPacking_OrderOfSpatialDifferencing == 1) { // case of first order
                  data[0] = FirstValues1;
                  for (int i = 1; i < total; i++) {
                    data[i] += OverallMinimumOfTheDifferences;
                    data[i] = data[i] + data[i - 1];
                  }
                }
                else if (ComplexPacking_OrderOfSpatialDifferencing == 2) { // case of second order
                  data[0] = FirstValues1;
                  data[1] = FirstValues2;
                  for (int i = 2; i < total; i++) {
                    data[i] += OverallMinimumOfTheDifferences;
                    data[i] = data[i] + (2 * data[i - 1]) - data[i - 2];
                  }
                }
              }
            }

            // Mode  0 +x, -y, adjacent x, adjacent rows same dir
            // Mode  64 +x, +y, adjacent x, adjacent rows same dir
            if ((this.ScanningMode == 0) || (this.ScanningMode == 64)) {
              // Mode  128 -x, -y, adjacent x, adjacent rows same dir
              // Mode  192 -x, +y, adjacent x, adjacent rows same dir
              // change -x to +x ie east to west -> west to east
            } else if ((this.ScanningMode == 128) || (this.ScanningMode == 192)) {
              double tmp;
              int mid = (int) this.Nx / 2;
              //System.out.println( "this.Nx =" +this.Nx +" mid ="+ mid );
              for (int index = 0; index < data.length; index += this.Nx) {
                for (int idx = 0; idx < mid; idx++) {
                  tmp = data[index + idx];
                  data[index + idx] = data[index + this.Nx - idx - 1];
                  data[index + this.Nx - idx - 1] = tmp;
                  //System.out.println( "switch " + (index + idx) + " " +
                  //(index + this.Nx -idx -1) );
                }
              }
            }
            else {
              // scanMode == 16, 80, 144, 208 adjacent rows scan opposite dir
              double tmp;
              int mid = (int) this.Nx / 2;
              //System.out.println( "this.Nx =" +this.Nx +" mid ="+ mid );
              for (int index = 0; index < data.length; index += this.Nx) {
                int row = (int) index / this.Nx;
                if (row % 2 == 1) {  // odd numbered row, calculate reverse index
                  for (int idx = 0; idx < mid; idx++) {
                    tmp = data[index + idx];
                    data[index + idx] = data[index + this.Nx - idx - 1];
                    data[index + this.Nx - idx - 1] = tmp;
                    //System.out.println( "switch " + (index + idx) + " " +
                    //(index + this.Nx -idx -1) );
                  }
                }
              }
            }

            //Bits set to zero shall be appended where necessary to ensure this sequence of numbers ends on an octet boundary.
            if (b != 0) {
              b = 0;
              nPointer += 1;
            }

            nPointer -= 1; // <<<<????

            _println("nPointer", nPointer);
            _println("fileBytes.length", fileBytes.length);

            _println("data.length", data.length);
            _println("Nx X Ny", this.Nx, this.Ny, this.Nx * this.Ny);

            double BB = Grib2DataDecode.binaryScale(this.BinaryScaleFactor);
            double DD = Grib2DataDecode.decimalScale(this.DecimalScaleFactor);
            double RR = this.ReferenceValue;

            if (Bitmap_Indicator == 0) { // A bit map applies to this product

              int i = -1;
              for (int q = 0; q < this.Nx * this.Ny; q++) {
                if (this.NullBitmapFlags[q] == 0) {
                  this.DataValues[memberID][q] = FLOAT_undefined;
                }
                else {
                  i += 1;

                  this.DataValues[memberID][q] = Grib2DataDecode.decodeValue(data[i], BB, DD, RR);
                }
              }
            }
            else {
              for (int q = 0; q < this.Nx * this.Ny; q++) {
                int i = q;

                this.DataValues[memberID][q] = Grib2DataDecode.decodeValue(data[i], BB, DD, RR);
              }
            }

            this.DataTitles[memberID] = SourceFilename.replace(".grib2", "");
            if (numberOfMembers > 1) {
              this.DataTitles[memberID] += nf(memberID, 2);
            }
            Bitmap_FileName = Jpeg2000Folder + this.DataTitles[memberID] + ".jp2"; // not a jp2 file!
            Bitmap_FileLength = 1 + Bitmap_endPointer - Bitmap_beginPointer;

          }
          /*
          else {
            this.DataTitles[memberID] = SourceFilename.replace(".grib2", "");
            if (numberOfMembers > 1) {
              this.DataTitles[memberID] += nf(memberID, 2);
            }
            Bitmap_FileName = "";
            Bitmap_FileLength = 0;
          }
          */

        }

        SectionNumbers = getGrib2Section(8); // Section 8: 7777


        try {
          if (Bitmap_FileName.equals("")) {
            // No compressed bitmap was ever saved for this message: Section 7
            // came back <= 100 bytes (see the "to handle the case of no
            // bitmap" branch above), which sets Bitmap_FileName = "" instead
            // of a real path. That's a genuinely degenerate/all-missing
            // field (e.g. a near-constant grid that JPEG2000-compresses down
            // to almost nothing), not a download error - but previously
            // nothing guarded against it here, so loadBytes("") returned
            // null and crashed the whole download thread with an uncaught
            // NullPointerException inside Grib2JpegDecoder.decode (confirmed
            // via a crash on HRDPS TCDC_Sfc/PRMSL_MSL at forecast hour 0).
            // Mark the whole grid undefined for this message rather than
            // crashing the batch or silently leaving Java's default 0.0f,
            // which downstream code would otherwise treat as a real reading.
            for (int q = 0; q < this.Nx * this.Ny; q++) {
              this.DataValues[memberID][q] = FLOAT_undefined;
            }
          }
          else if (this.DataRepresentationTemplateNumber == 40) { // Grid point data – JPEG 2000 Code Stream Format

            _println("Openning:", Bitmap_FileName);

            byte[] buf = loadBytesFromFile(Bitmap_FileName);

            String[] argv = new String[4];
            argv[0] = "-rate";
            argv[1] = nf(this.NumberOfBitsUsedForEachPackedValue, 0); // number of bits per pixel
            argv[2] = "-verbose";
            argv[3] = "off";

            Grib2JpegDecoder g2j = new Grib2JpegDecoder(argv);

            g2j.decode(buf);

            _println("g2j.data.length", g2j.data.length);
            _println("Nx X Ny", this.Nx, this.Ny, this.Nx * this.Ny);

            double BB = Grib2DataDecode.binaryScale(this.BinaryScaleFactor);
            double DD = Grib2DataDecode.decimalScale(this.DecimalScaleFactor);
            double RR = this.ReferenceValue;

            if (Bitmap_Indicator == 0) { // A bit map applies to this product

              int i = -1;
              for (int q = 0; q < this.Nx * this.Ny; q++) {
                if (this.NullBitmapFlags[q] == 0) {
                  this.DataValues[memberID][q] = FLOAT_undefined;
                }
                else {
                  i += 1;

                  this.DataValues[memberID][q] = Grib2DataDecode.decodeValue(g2j.data[i], BB, DD, RR);
                }
              }
            }
            else {
              for (int q = 0; q < this.Nx * this.Ny; q++) {
                int i = q;

                this.DataValues[memberID][q] = Grib2DataDecode.decodeValue(g2j.data[i], BB, DD, RR);
              }
            }
          }
          else if (this.DataRepresentationTemplateNumber == 41) { // Grid point data - Portable Network Graphics (PNG) Format
            _println("Openning:", Bitmap_FileName);

            File inputFile = new File(Bitmap_FileName);
            BufferedImage image = ImageIO.read(inputFile);

            byte[] data = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();

            double BB = Grib2DataDecode.binaryScale(this.BinaryScaleFactor);
            double DD = Grib2DataDecode.decimalScale(this.DecimalScaleFactor);
            double RR = this.ReferenceValue;

            for (int q = 0; q < this.Nx * this.Ny; q++) {
              int pos = q * 3; // RGB
              int val = ((data[pos + 2] & 0xFF) << 16) | ((data[pos + 1] & 0xFF) << 8) | (data[pos] & 0xFF);
              this.DataValues[memberID][q] = Grib2DataDecode.decodeValue(val, BB, DD, RR);
            }
          } else if (this.DataRepresentationTemplateNumber == 42) { // Grid point data - CCSDS recommended lossless compression
            _println("Decoding CCSDS bitmap section from memory:", Bitmap_FileName);

            // Pure-Java port (CcsdsDecoder.java) of grib2class's own
            // ccsdsDecoder.js, replacing the previous edu.ucar:libaec-jna
            // / edu.ucar.unidata:libaec-native (native libaec) decode -
            // see CcsdsDecoder.java's own header comment and
            // test/grib2_cross_decoder_agreement.md's "CCSDS decoder
            // ported to pure Java" entry for why. Returns raw samples
            // directly (long[], one per decoded point) rather than a
            // packed byte buffer this project then had to re-parse with
            // a ByteBuffer - there is no byte-serialization step to
            // round-trip through anymore. Decodes Ccsds_Bytes (the
            // Section 7 bytes, still in memory from the save site above)
            // directly - no saveBytes()/loadBytes() temp-file round trip,
            // unlike Templates 40/41 above, whose own decoders need a
            // real file/stream.
            long[] data = CcsdsDecoder.decode(
              Ccsds_Bytes,
              this.Np,
              this.NumberOfBitsUsedForEachPackedValue,
              CCSDS_BlockSize,
              CCSDS_ReferenceSampleInterval,
              CCSDS_CompressionOptionsMask
            );

            double BB = Grib2DataDecode.binaryScale(this.BinaryScaleFactor);
            double DD = Grib2DataDecode.decimalScale(this.DecimalScaleFactor);
            double RR = this.ReferenceValue;

            if (Bitmap_Indicator == 0) { // A bit map applies to this product

              int i = -1;
              for (int q = 0; q < this.Nx * this.Ny; q++) {
                if (this.NullBitmapFlags[q] == 0) {
                  this.DataValues[memberID][q] = FLOAT_undefined;
                }
                else {
                  i += 1;

                  this.DataValues[memberID][q] = Grib2DataDecode.decodeValue(data[i], BB, DD, RR);
                }
              }
            }
            else {
              for (int q = 0; q < this.Nx * this.Ny; q++) {
                int i = q;

                this.DataValues[memberID][q] = Grib2DataDecode.decodeValue(data[i], BB, DD, RR);
              }
            }
          }
        }
        catch (IOException e) {
          _println("error:", e);
        }
      }
    }
  }
