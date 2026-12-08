# XML Export: Domain Ranges and Export Command

This is the `grib2_solarchvision`-side counterpart to
`solarchvision_bim`'s own `docs/xml-export-ci-strategy.md`, which
covers the CI orchestration (matrix jobs, reconcile/repair, the
`!cancelled()` gotcha) that drives this tool from the consuming
repo's `.github/workflows/xml-export.yml`. This doc covers only this
tool's own side: which domain/range/step values are correct for the
daily 00Z export and how they were verified, and the shape of the
export command itself.

## Domain forecast-hour reach

Each domain's `begin`/`end`/`step` (as used by `xml-export.yml`'s
matrix and listed in `App.java`'s `DATA_allDomains` table) reflects
what's actually live for its 00Z run — confirmed directly against the
MSC Datamart (CMC domains), NOAA's NOMADS directory (GFS/HRRR/RRFS),
or ECMWF's own open-data index (IFS), not assumed from the table's
own constants. Two were found stale and corrected (see `App.java`'s
own comments at each entry):

| Domain | Old reach | Corrected reach | Verified against |
|---|---|---|---|
| RDPS | 54h | 84h | MSC Datamart — 00Z RDPS forecast-hour folders run 000–084 |
| HRRR | 15h | 48h | NOAA NOMADS — 00Z HRRR hourly files run f00–f48 |

HRRR's 48h reach is specific to the 00/06/12/18Z cycles; other cycles
are shorter, but the export pipeline always hardcodes `run=00Z` (see
`xml-export.yml`'s own header), so this doesn't vary in practice.

RRFS and IFS joined the matrix later than the table above and were
confirmed, not corrected (`App.java`'s table already had the right
reach for both before either was added to this export pipeline):

| Domain | Reach | Verified against |
|---|---|---|
| RRFS | 84h, hourly throughout | NOAA NOMADS — 00Z RRFS files run f000–f084, confirmed live 2026-12-07/08 |
| IFS | 360h | ECMWF open-data docs — 360h reach is specific to the 00Z/12Z cycles (06Z/18Z only reach 144h); the export pipeline always hardcodes `run=00Z`, so this doesn't vary in practice, same as HRRR's cycle-dependent reach above |

IFS's own matrix windows (step=3, 9-hour cadence) are GFS's windows
cloned verbatim wherever they fall within IFS's 360h reach, with the
one window that would otherwise straddle that boundary (GFS's own
begin=357/end=363) clipped down to end=360 instead — rather than
carrying GFS's own remaining 366h–384h windows over unchanged, which
would ask IFS for forecast hours it never reaches at 00Z and show up
as permanent, misleading "missing" noise in `reconcile`'s own daily
QA report. RRFS's own windows instead reuse HRRR/HRDPS's exact
template (3-hour windows at step=1, ending in a solo entry at the
domain's own reach) carried out to RRFS's own longer 84h reach.

REFS (RRFS's ensemble companion — four separate regional domains,
CONUS/AK/HI/PR) is deliberately not in this export matrix yet: at
RRFS's own hourly density it would roughly double the matrix's job
count on its own, so it's being held back as a follow-up rather than
folded in alongside RRFS/IFS. See `App.java`'s own REFS-\* entries in
`DATA_allDomains` for its confirmed field mapping and reach (60h) —
those are already correct and live for the per-cycle PNG/JPG/etc.
pipeline; only the XML-export matrix doesn't use them yet.

If a domain's export starts failing consistently (not the occasional
timeout `reconcile`/`repair-domains` already handle, but every chunk
near the end of its range), check whether the producer has changed
that domain's forecast reach again before assuming a code or
infrastructure problem.

## Export command shape

Each matrix entry's export is one `./gradlew run` invocation:

```
xvfb-run --auto-servernum ./gradlew --offline \
  run --args="domain=<DOMAIN> run=00Z \
  begin=<BEGIN> end=<END> step=<STEP> auto=XML [day=<DAY>] \
  <contents of test/grid/XML_config.txt>"
```

- `xvfb-run` — the app renders via Processing/OpenGL even in
  `auto=XML` mode, so it needs a virtual display on a headless CI
  runner.
- `--offline` — the CI job pre-warms the Gradle cache in a separate
  `build` job; `--offline` here turns a cache miss into a fast, clear
  failure instead of a flaky, unfixable-by-retry Maven Central 403
  under matrix-job load.
- `day=<DAY>` — only set for a manual test run pinning the cycle to an
  already-published day; omitted (and therefore defaulting to today)
  for the scheduled run.
- `test/grid/XML_config.txt` — shared config flags appended verbatim
  to every export, same for every domain/range.

`auto=XML` is what makes this a one-shot, non-interactive export
rather than opening the app's own interactive viewport — see
`App.java`'s own handling of that flag for what it changes.
