#!/usr/bin/env bash
#
# Downloads one real sample GRIB2 (or GRIB2 message) per domain, for
# grib2_solarchvision's test fixtures. URLs/byte-ranges are reconstructed
# by hand from App.java's own DATA_allDomains table and
# getGrib2Link()/getGrib2Filename() logic (see
# app/src/main/java/grib2_solarchvision/App.java), for:
#
#   run   = 00Z, 2026-12-13
#   hour  = forecast hour 6 (drybulb @ surface, combined wave height @ surface)
#   past precipitation = valid 6 hours before the run (00Z - 6h = 18Z, 2026-12-12)
#
# NOTE: RDWPS was moved from the "drybulb" group into the wave-height group -
# test/grid/RDWPS.txt shows it has no drybulb layer at all (wave-only domain),
# so a drybulb URL for it would be nonsense/guaranteed 404.
#
# NOTE (2026-12-13): REFS's own product-name token changed on NOAA's
# side since this script was first written - "mean" (what App.java's own
# DATA_allDomains table still hardcodes as DOMAIN_PROPERTY04 for every
# REFS-* row, and what this script's REFS-* entries originally used) is
# GONE from the live refs.20261213/00/ensprod/ listing. Only "avrg" and
# "eas" product tokens are served now (e.g. refs.t00z.avrg.f06.hi.grib2),
# confirmed live by browsing that directory directly - not assumed from
# a changelog or guessed. All four REFS-* entries below (AK/CONUS/HI/PR)
# are updated to "avrg" and to the current date (20261213) accordingly.
# This is a real, separate bug worth fixing in App.java itself
# (DOMAIN_PROPERTY04 for every REFS-* row, around its DATA_allDomains
# table) - every REFS fetch through the app's own live path, not just
# this test script, is affected and would currently 404. Flagged here
# rather than silently worked around with no record of it; not fixed in
# this script's own scope.
#
# NOTE (2026-12-13): the rename above is not the only REFS change -
# confirmed by pasting a real refs.t00z.avrg.f06.hi.grib2.idx: the
# "avrg" product at f06 carries only two messages, both APCP/surface
# (precipitation accumulation; the "5-6 hour"/"3-6 hour acc fcst" text
# that follows VAR/LEVEL in the .idx is not part of what
# rrfsMatchLayerInIndex()/fetch_ncep_idx() match on, so the first one
# wins) - no TMP/"2 m above ground" message exists in it at all, unlike
# the old "mean" product. So all four REFS-* entries below are matched
# on "APCP"/"surface" instead of "TMP"/"2 m above ground". This doesn't
# weaken what this script needs the file for - Section 3 (the grid
# definition this project actually parses/tests) is identical across
# every message in a GRIB2 file regardless of which field is picked, so
# an APCP message decodes to the exact same Mercator grid a TMP message
# would have. It DOES mean App.java's own rrfsMatchLayerInIndex(), which
# this script's fetch_ncep_idx() deliberately mirrors, would currently
# fail to find temperature at all for REFS once/if DOMAIN_PROPERTY04 is
# fixed to "avrg" - a second, compounding App.java bug on top of the
# rename above, confirmed the same way (a real downloaded .idx), not
# guessed.
#
# NOTE (2026-12-13): every dated entry below (all of dd.weather.gc.ca's
# GDPS/RDPS/HRDPS/REPS/GEPS/GDWPS/RDWPS, GEFS, GFS, ECMWF IFS, HRRR, RAP,
# RRFS, GLWU, and the REFS-* group above) was bumped to the same 00Z,
# 2026-12-13 run (past precipitation to 18Z, 2026-12-12), replacing an
# earlier partial pass that only moved the handful of NOMADS products
# whose ~2-day retention window had already dropped 2026-12-11 (HRRR,
# RAP, RRFS, GLWU) and left everything else on 2026-12-11/2026-12-10.
# Every single URL below (not just those four) was individually checked
# live against its real directory listing at the new 2026-12-13 date
# before being changed - including every one of GDPS/RDPS/HRDPS/REPS/
# GEPS/GDWPS/all five RDWPS lake+national entries/GEFS/GFS/ECMWF IFS/
# RDPA/HRDPA, which the earlier pass had confirmed were still fine at
# 2026-12-11 and so left alone; this pass does not rely on that earlier
# finding still holding, each was re-confirmed fresh at 2026-12-13.
#
# NOTE: IFS, RRFS and REFS-* don't get a plain whole-file download like
# every other domain here - each one bundles every parameter and level
# for that step into one big multi-message file (ECMWF's open-data
# .grib2: confirmed multi-hundred-MB per step; RRFS: "314 records at
# f004" per its own domain-row comment; REFS, RRFS's ensemble companion,
# shares the exact same mechanism), so downloading the whole thing just
# to keep one field would be wasteful. Neither has a grib-filter CGI the
# way GFS/HRRR/RAP/GEFS do (no server-side field selection), so
# App.java's own real fetch path never downloads the whole file either -
# it fetches a small text index file first, finds the one entry for the
# field being requested, then does a single ranged GET for just that
# message's bytes:
#   - IFS:        getGrib2Link() + a ".index" JSON-lines sidecar (see the
#                 ECMWF branch around line 5897), matched on "param"/
#                 "levtype" ("2t"/"sfc" for 2m temperature @ surface).
#                 fetch_ifs() below.
#   - RRFS/REFS:  grib2Link + ".idx", NOAA's plain ":"-delimited text
#                 format (rrfsMatchLayerInIndex(), shared by both, around
#                 line 2954), matched on VAR/LEVEL ("TMP"/"2 m above
#                 ground" for the same field). fetch_ncep_idx() below.
# Both reproduce that exactly, not a shortcut around it.
#
# GLWU gets the same fetch_ncep_idx() treatment, but for a different
# reason - this one IS an actual bug in App.java, not just a size
# shortcut, found by inspecting a real download: GLWU's domain row
# points getGrib2Link() at "https://nomads.ncep.noaa.gov/cgi-bin/
# filter_glwu.pl" with the usual file=/var_=/lev_= query parameters, as
# if it were a GFS/HRRR-style one-shot grib-filter CGI - but
# filter_glwu.pl is actually NOAA's older interactive "g2sub"
# subdirectory-browser tool (confirmed live, 2026-12-12: it just lists
# "glwu.20261211"/"glwu.20261212" as clickable subdirectories, nothing
# resembling a direct subset response), so those query parameters are
# silently ignored and it falls back to serving the entire raw file -
# which is exactly the "huge compared to others" file this surfaced.
# The real raw file does exist, with a real per-hour ".idx" alongside
# it, at nomads.ncep.noaa.gov/pub/data/nccf/com/glwu/prod/
# glwu.YYYYMMDD/glwu.grlr_500m.tHHz.grib2(.idx) - confirmed live the
# same day - so this script fetches from there with fetch_ncep_idx()
# instead of trusting the CGI URL App.java currently builds. This is
# worth fixing in App.java itself (getGrib2Link()'s GLWU branch and
# dropOptionalLayersUnavailableForThisDomain()/the main fetch loop,
# which all currently go through the same broken CGI path for every
# GLWU layer, not just this one) - flagged here rather than silently
# worked around with no record of it.
#
# Run this from a machine with access to dd.weather.gc.ca, nomads.ncep.noaa.gov
# and data.ecmwf.int (none of these are reachable from the sandboxed coding
# session that built this script - see test/fallback-junit/README.md).
# fetch_ifs()/fetch_ncep_idx() need python3 (any recent 3.x) to parse
# their respective index files.
#
# Usage: ./download_grib2_samples.sh [output-dir]

set -uo pipefail  # not -e: keep going even if one domain 404s

OUTDIR="${1:-grib2_samples}"
mkdir -p "$OUTDIR"
cd "$OUTDIR"

CURL="curl -L --fail --retry 2 --retry-delay 3 -A Mozilla/5.0"

fetch () {
  local label="$1" url="$2" out="$3"
  echo "== $label =="
  echo "   $url"
  if $CURL -o "$out" "$url"; then
    echo "   -> saved $out ($(du -h "$out" | cut -f1))"
  else
    echo "   !! FAILED (see note above if this domain is known-flaky)"
  fi
  echo
}

# Same idx+ranged-GET approach App.java's own ECMWF branch uses (see the
# header comment above) - fetches only the one GRIB2 message for $param/
# $levtype out of the full multi-field file, never the whole thing.
fetch_ifs () {
  local label="$1" grib2_url="$2" param="$3" levtype="$4" out="$5"
  local index_url="${grib2_url%.grib2}.index"

  echo "== $label =="
  echo "   index: $index_url"

  local index_file
  index_file="$(mktemp)"
  if ! $CURL -o "$index_file" "$index_url"; then
    echo "   !! FAILED to fetch the .index file"
    rm -f "$index_file"
    echo
    return
  fi

  # Each line of a real ECMWF .index file is already a standalone JSON
  # object (no trailing comma, no wrapping array) - one per field/level
  # combination in the matching .grib2 file. Find the one whose "param"
  # and "levtype" match what was asked for and print its byte range.
  local range
  range="$(python3 -c '
import json, sys
path, want_param, want_levtype = sys.argv[1], sys.argv[2], sys.argv[3]
with open(path) as f:
    for line in f:
        line = line.strip()
        if not line:
            continue
        try:
            obj = json.loads(line)
        except json.JSONDecodeError:
            continue
        if obj.get("param") == want_param and obj.get("levtype") == want_levtype:
            offset = obj["_offset"]
            length = obj["_length"]
            print(f"{offset} {offset + length}")
            break
' "$index_file" "$param" "$levtype")"
  rm -f "$index_file"

  if [ -z "$range" ]; then
    echo "   !! no index entry for param=$param levtype=$levtype"
    echo
    return
  fi

  local start_byte end_byte
  read -r start_byte end_byte <<< "$range"
  echo "   grib2: $grib2_url"
  echo "   range: bytes=$start_byte-$end_byte"

  if $CURL -H "Range: bytes=$start_byte-$end_byte" -o "$out" "$grib2_url"; then
    echo "   -> saved $out ($(du -h "$out" | cut -f1))"
  else
    echo "   !! FAILED (ranged GET)"
  fi
  echo
}

# Same idx+ranged-GET approach App.java's rrfsMatchLayerInIndex() uses
# for RRFS and REFS (see the header comment above) - fetches only the
# one GRIB2 message for $var/$level out of the full multi-field file,
# never the whole thing.
fetch_ncep_idx () {
  local label="$1" grib2_url="$2" var="$3" level="$4" out="$5"
  local index_url="${grib2_url}.idx"

  echo "== $label =="
  echo "   index: $index_url"

  local index_file
  index_file="$(mktemp)"
  if ! $CURL -o "$index_file" "$index_url"; then
    echo "   !! FAILED to fetch the .idx file"
    rm -f "$index_file"
    echo
    return
  fi

  # NOAA's plain ":"-delimited .idx format, one line per GRIB2 message:
  #   N:OFFSET:dYYYYMMDDHH:VAR:LEVEL:FCST:
  # A message's byte range runs from its own OFFSET to the next
  # message's OFFSET - the index carries no file-size field, so the
  # last message in the file falls back to a generous sentinel length
  # (an HTTP range past the real end of file is still honored up to the
  # real end by every server this app ranges against, per
  # rrfsMatchLayerInIndex()'s own comment).
  local range
  range="$(python3 -c '
import sys
path, want_var, want_level = sys.argv[1], sys.argv[2], sys.argv[3]
offsets = []
with open(path) as f:
    for line in f:
        fields = line.rstrip("\n").split(":")
        if len(fields) < 5:
            continue
        try:
            offset = int(fields[1])
        except ValueError:
            continue
        offsets.append((offset, fields[3], fields[4]))
for i, (offset, var, level) in enumerate(offsets):
    if var == want_var and level == want_level:
        end = offsets[i + 1][0] if i + 1 < len(offsets) else offset + 20000000
        print(f"{offset} {end}")
        break
' "$index_file" "$var" "$level")"
  rm -f "$index_file"

  if [ -z "$range" ]; then
    echo "   !! no index entry for var=$var level=$level"
    echo
    return
  fi

  local start_byte end_byte
  read -r start_byte end_byte <<< "$range"
  echo "   grib2: $grib2_url"
  echo "   range: bytes=$start_byte-$end_byte"

  if $CURL -H "Range: bytes=$start_byte-$end_byte" -o "$out" "$grib2_url"; then
    echo "   -> saved $out ($(du -h "$out" | cut -f1))"
  else
    echo "   !! FAILED (ranged GET)"
  fi
  echo
}

############################################
# drybulb @ surface, forecast hour 6
############################################

fetch "GDPS" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/model_gdps/15km/00/006/20261213T00Z_MSC_GDPS_AirTemp_AGL-2m_LatLon0.15_PT006H.grib2" \
  GDPS.grib2

fetch "GEFS" \
  "https://nomads.ncep.noaa.gov/cgi-bin/filter_gefs_atmos_0p25s.pl?file=gep01.t00z.pgrb2s.0p25.f006&var_TMP=on&lev_2_m_above_ground=on&leftlon=0&rightlon=360&toplat=90&bottomlat=-90&dir=%2Fgefs.20261213%2F00%2Fatmos%2Fpgrb2sp25" \
  GEFS.grib2

fetch "GEPS" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/ensemble/geps/grib2/raw/00/006/CMC_geps-raw_TMP_TGL_2m_latlon0p5x0p5_2026121300_P006_allmbrs.grib2" \
  GEPS.grib2

fetch "GFS" \
  "https://nomads.ncep.noaa.gov/cgi-bin/filter_gfs_0p25.pl?file=gfs.t00z.pgrb2.0p25.f006&var_TMP=on&lev_2_m_above_ground=on&leftlon=0&rightlon=360&toplat=90&bottomlat=-90&dir=%2Fgfs.20261213%2F00%2Fatmos" \
  GFS.grib2

fetch "HRDPS" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/model_hrdps/continental/2.5km/00/006/20261213T00Z_MSC_HRDPS_TMP_AGL-2m_RLatLon0.0225_PT006H.grib2" \
  HRDPS.grib2

fetch "HRRR" \
  "https://nomads.ncep.noaa.gov/cgi-bin/filter_hrrr_2d.pl?file=hrrr.t00z.wrfsfcf06.grib2&var_TMP=on&lev_2_m_above_ground=on&leftlon=0&rightlon=360&toplat=90&bottomlat=-90&dir=%2Fhrrr.20261213%2Fconus" \
  HRRR.grib2

fetch_ifs "IFS" \
  "https://data.ecmwf.int/forecasts/20261213/00z/ifs/0p25/oper/20261213000000-6h-oper-fc.grib2" \
  "2t" "sfc" \
  IFS.grib2

fetch "RAP" \
  "https://nomads.ncep.noaa.gov/cgi-bin/filter_rap.pl?file=rap.t00z.awp130pgrbf06.grib2&var_TMP=on&lev_2_m_above_ground=on&leftlon=0&rightlon=360&toplat=90&bottomlat=-90&dir=%2Frap.20261213" \
  RAP.grib2

fetch "RDPS" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/model_rdps/10km/00/006/20261213T00Z_MSC_RDPS_AirTemp_AGL-2m_RLatLon0.09_PT006H.grib2" \
  RDPS.grib2

fetch_ncep_idx "REFS-AK" \
  "https://nomads.ncep.noaa.gov/pub/data/nccf/com/refs/prod/refs.20261213/00/ensprod/refs.t00z.avrg.f06.ak.grib2" \
  "APCP" "surface" \
  REFS-AK.grib2

fetch_ncep_idx "REFS-CONUS" \
  "https://nomads.ncep.noaa.gov/pub/data/nccf/com/refs/prod/refs.20261213/00/ensprod/refs.t00z.avrg.f06.conus.grib2" \
  "APCP" "surface" \
  REFS-CONUS.grib2

fetch_ncep_idx "REFS-HI" \
  "https://nomads.ncep.noaa.gov/pub/data/nccf/com/refs/prod/refs.20261213/00/ensprod/refs.t00z.avrg.f06.hi.grib2" \
  "APCP" "surface" \
  REFS-HI.grib2

fetch_ncep_idx "REFS-PR" \
  "https://nomads.ncep.noaa.gov/pub/data/nccf/com/refs/prod/refs.20261213/00/ensprod/refs.t00z.avrg.f06.pr.grib2" \
  "APCP" "surface" \
  REFS-PR.grib2

fetch "REPS" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/ensemble/reps/10km/grib2/00/006/20261213T00Z_MSC_REPS_TMP_AGL-2m_RLatLon0.09x0.09_PT006H.grib2" \
  REPS.grib2

fetch_ncep_idx "RRFS" \
  "https://nomads.ncep.noaa.gov/pub/data/nccf/com/rrfs/prod/rrfs.20261213/00/rrfs.t00z.2dfld.3km.f006.conus.grib2" \
  "TMP" "2 m above ground" \
  RRFS.grib2

############################################
# combined wave height @ surface, forecast hour 6
############################################

fetch "GDWPS" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/model_gdwps/25km/00/20261213T00Z_MSC_GDWPS_HTSGW_Sfc_LatLon0.25_PT006H.grib2" \
  GDWPS.grib2

fetch_ncep_idx "GLWU" \
  "https://nomads.ncep.noaa.gov/pub/data/nccf/com/glwu/prod/glwu.20261213/glwu.grlr_500m.t00z.grib2" \
  "HTSGW" "surface" \
  GLWU.grib2

fetch "Lake-Erie" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/model_rdwps/erie/1km/00/20261213T00Z_MSC_RDWPS-Lake-Erie_HTSGW_Sfc_LatLon0.009x0.012_PT006H.grib2" \
  Lake-Erie.grib2

fetch "Lake-Huron-Michigan" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/model_rdwps/huron-michigan/1km/00/20261213T00Z_MSC_RDWPS-Lake-Huron-Michigan_HTSGW_Sfc_LatLon0.009x0.012_PT006H.grib2" \
  Lake-Huron-Michigan.grib2

fetch "Lake-Ontario" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/model_rdwps/ontario/1km/00/20261213T00Z_MSC_RDWPS-Lake-Ontario_HTSGW_Sfc_LatLon0.009x0.012_PT006H.grib2" \
  Lake-Ontario.grib2

fetch "Lake-Superior" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/model_rdwps/superior/1km/00/20261213T00Z_MSC_RDWPS-Lake-Superior_HTSGW_Sfc_LatLon0.009x0.012_PT006H.grib2" \
  Lake-Superior.grib2

fetch "RDWPS" \
  "https://dd.weather.gc.ca/20261213/WXO-DD/model_rdwps/national/2.5km/00/20261213T00Z_MSC_RDWPS_HTSGW_Sfc_RLatLon0.0225_PT006H.grib2" \
  RDWPS.grib2

############################################
# past precipitation, 6-hour accumulation valid 2026-12-12 18Z
# (= 2026-12-13 00Z run minus 6 hours)
############################################

fetch "RDPA" \
  "https://dd.weather.gc.ca/20261212/WXO-DD/model_rdpa/10km/18/20261212T18Z_MSC_RDPA-Prelim_APCP-Accum6h_Sfc_RLatLon0.09_PT0H.grib2" \
  RDPA.grib2

fetch "HRDPA" \
  "https://dd.weather.gc.ca/20261212/WXO-DD/model_hrdpa/2.5km/18/20261212T18Z_MSC_HRDPA-Prelim_APCP-Accum6h_Sfc_RLatLon0.0225_PT0H.grib2" \
  HRDPA.grib2

echo "Done. Files saved under: $(pwd)"
