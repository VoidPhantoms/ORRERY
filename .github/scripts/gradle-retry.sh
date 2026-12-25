#!/usr/bin/env bash
set -euo pipefail
for attempt in 1 2 3; do
  log_file="$(mktemp)"
  if ./gradlew --no-daemon --stacktrace "$@" 2>&1 | tee "$log_file"; then
    rm -f "$log_file"
    exit 0
  fi
  if ! grep -Eiq 'HTTP 429|Too Many Requests' "$log_file" || [[ "$attempt" -eq 3 ]]; then
    rm -f "$log_file"
    exit 1
  fi
  echo "Maven Central rate-limited Gradle; retrying in $((attempt * 20)) seconds."
  rm -f "$log_file"
  sleep $((attempt * 20))
done
