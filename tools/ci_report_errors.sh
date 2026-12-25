#!/usr/bin/env bash
# Turns a Gradle/Kotlin build log into GitHub Actions annotations.
#
# Why this exists: compiler errors are otherwise only inside the raw job log, which is served
# from blob storage. Annotations are readable through the Checks API, so a failing CI run can be
# diagnosed (and fixed) without downloading the log.
#
# Usage: tools/ci_report_errors.sh build-test.log
set -uo pipefail

LOG="${1:-build.log}"

if [[ ! -f "$LOG" ]]; then
  echo "::error::no build log at $LOG"
  exit 0
fi

emit() { # file, line, message
  local file="$1" line="$2" message="$3"
  message="${message//$'\r'/}"
  echo "::error file=${file},line=${line}::${message:0:1800}"
}

count=0
# Kotlin: e: file:///path/Foo.kt:42:5 message
while IFS= read -r raw; do
  [[ -z "$raw" ]] && continue
  rest="${raw#e: file://}"
  path="${rest%%:*}"
  details="${rest#*:}"
  lineno="${details%%:*}"
  message="${details#*:}"
  file="${path#*VOICE-OS/}"
  [[ "$file" == "$path" ]] && file="$(basename "$path")"
  [[ "$lineno" =~ ^[0-9]+$ ]] || lineno=1
  emit "$file" "$lineno" "$message"
  count=$((count + 1))
  [[ "$count" -ge 80 ]] && break
done < <(grep -E "^e: file://" "$LOG")

# Java/javac style: /path/Foo.java:42: error: message
while IFS= read -r raw; do
  [[ -z "$raw" ]] && continue
  path="${raw%%:*}"
  rest="${raw#*:}"
  lineno="${rest%%:*}"
  message="${rest#*:}"
  file="${path#*VOICE-OS/}"
  [[ "$file" == "$path" ]] && file="$(basename "$path")"
  emit "$file" "$lineno" "$message"
  count=$((count + 1))
  [[ "$count" -ge 120 ]] && break
done < <(grep -E "^\S+\.(kt|java):[0-9]+: (error|e): " "$LOG")

# Resource/manifest failures (AAPT, XML, manifest merger) have no file:line prefix.
while IFS= read -r raw; do
  [[ -z "$raw" ]] && continue
  emit "build" "1" "$raw"
  count=$((count + 1))
  [[ "$count" -ge 140 ]] && break
done < <(grep -E "Execution failed for task|AAPT|ERROR:|error:|Caused by:|Unresolved reference|Cannot access" "$LOG" | head -20)

# Fallback: the tail of the log as a single annotation, so *something* is always visible.
tail_text=$(tail -60 "$LOG" | tr '\n' '|')
echo "::error title=gradle log tail::${tail_text:0:6000}"

echo "emitted $count annotation(s) from $LOG"
