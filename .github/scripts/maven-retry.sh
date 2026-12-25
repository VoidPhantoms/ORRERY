#!/usr/bin/env bash
set -euo pipefail

# Retry transient Maven Central throttling and short-lived repository failures.
# The Maven command itself retains its normal exit code after the final attempt.
max_attempts="${MAVEN_RETRY_ATTEMPTS:-3}"
if ! [[ "$max_attempts" =~ ^[1-9][0-9]*$ ]]; then
  echo "MAVEN_RETRY_ATTEMPTS must be a positive integer." >&2
  exit 2
fi

for ((attempt = 1; attempt <= max_attempts; attempt++)); do
  echo "::group::Maven verification attempt $attempt of $max_attempts"
  if "$@"; then
    echo "::endgroup::"
    exit 0
  else
    status=$?
  fi
  echo "::endgroup::"
  if (( attempt == max_attempts )); then
    echo "Maven verification failed after $max_attempts attempts." >&2
    exit "$status"
  fi
  delay=$((attempt * 20))
  echo "Maven verification failed (exit $status); retrying in $delay seconds."
  sleep "$delay"
done

exit 1
