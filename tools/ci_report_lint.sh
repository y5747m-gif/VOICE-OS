#!/usr/bin/env bash
# Collects Android Lint findings from a captured build log and (optionally) posts them to a PR.
#
# Lint runs with textOutput = stdout, so the findings are in the log we already tee. Posting them
# as a comment keeps them visible without downloading the HTML report.
#
# Usage: tools/ci_report_lint.sh <pr-number|""> [log-file]
set -uo pipefail

PR="${1:-}"
LOG="${2:-build-lint.log}"
REPORT=/tmp/fares-lint-report.md

if [[ ! -f "$LOG" ]]; then
  echo "no lint log at $LOG"
  exit 0
fi

findings=$(grep -nE ":( Warning| Error): " "$LOG" | head -80 || true)
if [[ -z "$findings" ]]; then
  echo "lint: no findings"
  exit 0
fi

errors=$(grep -cE ": Error: " "$LOG" || true)
warnings=$(grep -cE ": Warning: " "$LOG" || true)

{
  echo "### Android Lint (advisory)"
  echo
  echo "**${errors:-0} error(s), ${warnings:-0} warning(s)** — first 80 shown. This never blocks the APK/AAB artifacts."
  echo
  echo '```text'
  echo "$findings"
  echo '```'
} >"$REPORT"

head -c 60000 "$REPORT" >"$REPORT.trim" && mv "$REPORT.trim" "$REPORT"

if [[ -n "$PR" ]]; then
  gh pr comment "$PR" --body-file "$REPORT" && echo "posted lint summary to PR #$PR"
else
  cat "$REPORT"
fi
