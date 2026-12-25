#!/usr/bin/env bash
# Validates a TensorFlow Lite model dropped into app/src/main/assets/models/ against the
# contract in docs/MODEL.md. It does NOT download anything: bundling third-party weights is a
# licensing decision that must be made deliberately.
#
# Usage:
#   tools/verify_model_assets.sh                       # check the in-tree assets
#   tools/verify_model_assets.sh path/to/model.tflite path/to/labels.txt
#
# Exit codes: 0 valid, 1 invalid, 2 nothing to check (no model bundled — that is fine, the app
# then runs its deterministic baseline engine).

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEFAULT_MODEL="$REPO_ROOT/app/src/main/assets/models/fares_vision_nsfw.tflite"
DEFAULT_LABELS="$REPO_ROOT/app/src/main/assets/models/labels.txt"

MODEL="${1:-$DEFAULT_MODEL}"
LABELS="${2:-$DEFAULT_LABELS}"

ALLOWED=("SAFE" "SUGGESTIVE" "PARTIAL_NUDITY" "EXPLICIT_NUDITY" "SEXUAL_CONTENT")

fail() { echo "FAIL  $*" >&2; exit 1; }
info() { echo "ok    $*"; }

if [[ ! -f "$MODEL" && ! -f "$LABELS" ]]; then
  echo "No model assets present."
  echo "The app will use the deterministic heuristic baseline (EngineKind.HEURISTIC_BASELINE)."
  echo "Drop a model in with the contract from docs/MODEL.md, then re-run this script."
  exit 2
fi

[[ -f "$MODEL" ]] || fail "model file missing: $MODEL (labels.txt exists without a model)"
[[ -f "$LABELS" ]] || fail "labels file missing: $LABELS (a model needs its label order)"

# --- flatbuffer sanity ----------------------------------------------------------------
SIZE=$(wc -c <"$MODEL" | tr -d ' ')
[[ "$SIZE" -gt 4096 ]] || fail "model is only ${SIZE} bytes — that cannot be a real converter output"

MAGIC=$(tail -c +5 "$MODEL" | head -c 4 || true)
[[ "$MAGIC" == "TFL3" ]] || fail "missing 'TFL3' flatbuffer identifier at offset 4 (not a .tflite file?)"
info "flatbuffer magic OK (${SIZE} bytes, $(awk "BEGIN{printf \"%.1f\", $SIZE/1048576}") MiB)"

# --- labels ---------------------------------------------------------------------------
mapfile -t LINES < <(sed -e 's/[[:space:]]*$//' -e '/^[[:space:]]*$/d' "$LABELS")
COUNT=${#LINES[@]}
[[ "$COUNT" -ge 1 ]] || fail "labels file is empty"

declare -A SEEN=()
for line in "${LINES[@]}"; do
  upper=$(echo "$line" | tr '[:lower:]' '[:upper:]' | tr ' -' '__')
  match=""
  for candidate in "${ALLOWED[@]}"; do
    [[ "$upper" == "$candidate" ]] && match="$candidate"
  done
  [[ -n "$match" ]] || fail "label '$line' is not one of: ${ALLOWED[*]}"
  [[ -z "${SEEN[$match]:-}" ]] || fail "label '$line' appears more than once"
  SEEN[$match]=1
done
info "labels parse ($COUNT): ${LINES[*]}"

if [[ "$COUNT" -eq 1 ]]; then
  info "single-head model: output [1,1] is treated as an NSFW probability"
elif [[ "$COUNT" -eq 5 ]]; then
  info "distribution model: output [1,5] must follow the label order above"
else
  fail "a TFLite model must expose 1 head or exactly ${#ALLOWED[@]} classes, got $COUNT"
fi

# --- honesty gates --------------------------------------------------------------------
echo
echo "Reminder: this script cannot measure accuracy."
echo "  * Label ORDER must match the model's output order — the app checks the count, not order."
echo "  * Record precision/recall on a licensed evaluation set before claiming any accuracy"
echo "    (docs/MODEL.md → Evaluation before shipping)."
echo "  * Run the in-app self-test (AI screen) on a device after drop-in."
exit 0
