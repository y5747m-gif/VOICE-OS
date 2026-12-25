#!/usr/bin/env bash
# Posts the interesting parts of a failed Gradle build as a PR comment.
#
# The raw Actions job log is served from blob storage, which CI-adjacent tooling often cannot
# read. A PR comment goes through the normal REST API, so a failure can be diagnosed without
# downloading anything.
#
# Usage: tools/ci_post_failure.sh <pr-number>
set -uo pipefail

PR="${1:-}"
REPORT=/tmp/fares-ci-report.md

{
  echo "### FARES BLUR — CI failure report"
  echo
  echo 'Compiler/resource errors, extracted automatically. Latest run only.'
  echo
  for log in build-test.log build-assemble.log build-bundle.log; do
    [[ -f "$log" ]] || continue
    echo "#### \`$log\`"
    echo '```text'
    grep -nE "e: file://|error:|Error:|ERROR|Caused by:|FAILURE:|Execution failed for task|Unresolved reference|Unresolved|Cannot access|not found|> Task .* FAILED" "$log" \
      | head -120
    echo ''
    echo '--- tail ---'
    tail -50 "$log"
    echo '```'
    echo
  done
} >"$REPORT" 2>&1

# Keep under the comment size limit.
head -c 60000 "$REPORT" >"$REPORT.trim" && mv "$REPORT.trim" "$REPORT"

if [[ -z "$PR" ]]; then
  echo "no PR number; report left at $REPORT"
  exit 0
fi

gh pr comment "$PR" --body-file "$REPORT" && echo "posted failure report to PR #$PR"
