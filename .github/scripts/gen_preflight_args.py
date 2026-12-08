#!/usr/bin/env python3
"""
gen_preflight_args.py <DOMAIN>

Prints, to stdout, a space-separated App.java args string that runs
auto=PREFLIGHT for <DOMAIN>: fixed begin=0/end=6/step=6 (so the
app's own 3-probe-hour scheme collapses to exactly hours 0 and 6,
per preflight-report.yml's scope), levels+=surface only, and one
layers+=?TOKEN for every layer this app actually fetches over the
network - every other layer, status and warning line goes to stderr
so stdout is always a clean, parseable args line and nothing else.

"Actually fetches" is derived from App.java itself at generation
time rather than a hand-maintained list, so it can't silently go
stale as layers are added or reclassified:

  1. every `static int LAYER_X = addLayer();` declaration, in the
     order declared - declaration order IS the ordinal addLayer()
     assigns, since Java runs static field initializers top to
     bottom.
  2. the `static int NumberOfRawDataLayers = LAYER_Y;` line: any
     LAYER_X declared at or before that ordinal is a real,
     network-fetched field; anything declared after it is computed
     in post-processing (POST_PROCESS_WIND_AND_SOLAR) from other
     fetched layers and never downloaded on its own - this is the
     exact same cutoff DOWNLOAD_DATA_GRID's own fetch loop uses
     (`DATA_allLayers[layerID] > NumberOfRawDataLayers`).
  3. LAYER_windspd/LAYER_winddir are that same fetch loop's one
     pre-cutoff exception (always derived from windU/windV) - this
     script mirrors that exact condition rather than re-deriving its
     own rule, so the two stay in lockstep with DOWNLOAD_DATA_GRID
     by construction, not by two people remembering to update both.
  4. the LAYERS+/LAYERS: parsing if/else chain, to map each LAYER_X
     back to the literal grid-file token text a person would type
     (e.g. LAYER_windU -> "windU").

If App.java's layer declarations or that if/else chain are ever
restructured enough that these two regexes stop matching, this
script does NOT silently fall back to an empty or wrong layer list -
it prints a warning to stderr and still does the most defensible
thing it can (treat everything as raw rather than drop everything,
or skip a layer with no known token rather than guess one), so a
regex drift shows up as a stderr warning in the CI log instead of a
quietly wrong preflight report.
"""
import re
import sys
import pathlib


def main():
    if len(sys.argv) != 2:
        print("usage: gen_preflight_args.py <DOMAIN>", file=sys.stderr)
        sys.exit(2)
    domain = sys.argv[1]

    repo_root = pathlib.Path(__file__).resolve().parents[2]
    app_java = repo_root / "app" / "src" / "main" / "java" / "grib2_solarchvision" / "App.java"
    src = app_java.read_text()

    # 1. declaration order (ordinal == position in this list)
    decl_re = re.compile(r'static int (LAYER_\w+)\s*=\s*addLayer\(\);')
    layer_order = decl_re.findall(src)
    if not layer_order:
        print("WARNING: no LAYER_* declarations matched in App.java - "
              "layer list will be empty, App.java's layer-declaration "
              "style may have changed", file=sys.stderr)

    # 2. the raw-vs-computed cutoff
    cutoff_re = re.compile(r'static int NumberOfRawDataLayers\s*=\s*(LAYER_\w+);')
    cutoff_match = cutoff_re.search(src)
    if cutoff_match and cutoff_match.group(1) in layer_order:
        cutoff_index = layer_order.index(cutoff_match.group(1))
    else:
        cutoff_index = len(layer_order) - 1
        print("WARNING: NumberOfRawDataLayers not found/not matched - "
              "treating every declared layer as raw/fetched, which is "
              "almost certainly wrong (it should exclude the solar/"
              "wind-vector/flowX derived layers)", file=sys.stderr)

    always_computed = {"LAYER_windspd", "LAYER_winddir"}

    raw_layer_names = [
        name for i, name in enumerate(layer_order)
        if i <= cutoff_index and name not in always_computed
    ]

    # 3. LAYER_X -> the literal grid-file token text
    token_re = re.compile(
        r'input_str\.equals\("([^"]+)"\.toUpperCase\(\)\)\)\s*\{\s*'
        r'newLayer\[0\]\s*=\s*(LAYER_\w+);'
    )
    token_pairs = token_re.findall(src)
    if not token_pairs:
        print("WARNING: no LAYERS+ name tokens matched in App.java - "
              "layer list will be empty, the parser's if/else style may "
              "have changed", file=sys.stderr)

    layer_to_token = {}
    for token, layer_name in token_pairs:
        layer_to_token.setdefault(layer_name, token)  # first match wins

    tokens = []
    for name in raw_layer_names:
        token = layer_to_token.get(name)
        if token is None:
            print(f"WARNING: {name} is raw/fetched but has no matching "
                  f"LAYERS+ token - skipped (it may only be reachable "
                  f"under a different name, or not exposed to grid "
                  f"files at all)", file=sys.stderr)
            continue
        tokens.append(token)

    args = [
        f"domain={domain}",
        "run=0",
        "begin=0",
        "end=6",
        "step=6",
        "auto=PREFLIGHT",
        "levels+=surface",
    ] + [f"layers+=?{t}" for t in tokens]

    print(" ".join(args))


if __name__ == "__main__":
    main()
