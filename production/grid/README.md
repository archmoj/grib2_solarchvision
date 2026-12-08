# production/grid/

These are the grid-arg files `.github/workflows/scheduled-job.yml`
actually runs daily. They are a **deliberate duplicate** of the
matching files under [`test/grid/`](../../test/grid/), not the same
files and not symlinks to them.

## Why a duplicate instead of sharing `test/grid/`

`test/grid/` is where new layers, levels and other parameters get
tried out and exercised by `ci-cd.yml`'s test jobs. The scheduled job
runs once a day and produces the real, user-facing output (videos
uploaded as artifacts) - it shouldn't pick up an experimental layer
the moment it's added to a `test/grid/` file for CI purposes, only
once that change has actually been reviewed and is wanted in
production.

## Keeping these in sync

There is no automation that copies `test/grid/` changes here - that's
the point. When a change to one of these domains' parameters (layers,
levels, forecast range, etc.) in `test/grid/` is confirmed good and
should go into the daily production run, copy the updated file over
the matching one in this directory yourself, e.g.:

```sh
cp test/grid/HRRR.txt production/grid/HRRR.txt
```

then commit both. Until that happens, `scheduled-job.yml` keeps using
whatever is currently in this directory, regardless of what changes in
`test/grid/`.

## Which files exist here

Only the domains `scheduled-job.yml` actually uses:
`HRRR`, `HRDPS`, `RDPS`, `GDPS`, `GDWPS`, `RDWPS`, `Lake-Erie`,
`Lake-Huron-Michigan`, `Lake-Ontario`, `Lake-Superior`. `test/grid/`
has several more domains (`GFS`, `RAP`, `CanSIPS`, etc.) that
`scheduled-job.yml` doesn't run at all - those have no counterpart
here and don't need one unless a new scheduled job is added for them.
