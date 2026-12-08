# Tar Delivery Conventions (for Claude-produced change tars)

> Rewritten 2026-12-07 for standalone use. This doc used to describe
> `solarchvision_bim`'s conventions (`grib2_solarchvision` was vendored
> there as a plain copy at the time). `vendor/grib2_solarchvision` is
> now a git submodule pointed at *this* repo, so tar delivery happens
> here directly instead.

When Claude delivers changes to this repo as `.tar.gz` files (instead
of committing directly), they're meant to be consumed by
`quick-commit-downloded-tars.sh` (at this repo's own root; also called
`apply-tars.sh` elsewhere), run from inside a `grib2_solarchvision`
checkout. This doc exists so the convention survives even when the
session that established it doesn't.

## What the script actually does

- Reads every `*.tar.gz` in `~/Downloads`, oldest-saved first.
- For each one: extracts with
  `tar -xzf "$tar_path" -C "$REPO_ROOT" --overwrite` (**no**
  `--strip-components`), runs `git add -A`, then commits using the
  tar's own filename — minus `.tar.gz` — as the commit message.
  On success, the tar is deleted from `~/Downloads`.
- Refuses to start at all if the working tree isn't already clean,
  specifically so `git add -A` can't sweep in anything other than
  that tar's own contents.

Three things follow directly from that, and all three are easy to get
wrong:

1. **No wrapper folder, ever.** Because there's no
   `--strip-components`, every path inside the tar is extracted
   exactly as given, relative to this repo's root. A tar containing
   `grib2_solarchvision/app/src/main/java/grib2_solarchvision/Foo.java`
   extracts to
   `app/src/main/java/grib2_solarchvision/grib2_solarchvision/app/...`
   — wrong. It must contain
   `app/src/main/java/grib2_solarchvision/Foo.java` directly at the
   tar's own top level.
2. **The tar's filename is a real commit message**, not a label. Name
   it accordingly (e.g. `fix-lambert-conformal-getixiy-wraparound.tar.gz`,
   not `changes.tar.gz` or `update.tar.gz`).
3. **`git add -A` stages the whole tree**, not just what the tar
   added. The script's clean-tree check protects against stray
   uncommitted work, but it does *not* stop two unrelated changes
   from landing in one commit if they're bundled in the same tar on
   purpose or by accident — split tars when a change has more than one
   independently-reviewable concern.

## This repo's relationship to solarchvision_bim's vendor copy

`solarchvision_bim` (a sibling project) pins `vendor/grib2_solarchvision`
as a git submodule at one commit of *this* repo — it no longer tracks
this repo's files directly, and hasn't since the submodule conversion.
A commit landed here via this script does **not** automatically show
up there. Picking it up on that side is a separate, explicit
pointer-bump commit, not a tar:

```sh
# from solarchvision_bim's own repo root
cd vendor/grib2_solarchvision
git fetch origin
git checkout <new-commit-sha>   # or: git checkout origin/master
cd ../..
git add vendor/grib2_solarchvision
git commit -m "bump-vendor-grib2_solarchvision-to-<short-sha>"
```

## Checklist before sending a tar

- [ ] No wrapper folder — every path starts directly at this repo's
      own root (`app/...`, `doc/...`, `test/...`,
      `.github/...`, etc.)
- [ ] The filename itself reads as a real commit message
- [ ] `tar -tzf` the result and check the listed paths before sending,
      not just the command that built it
