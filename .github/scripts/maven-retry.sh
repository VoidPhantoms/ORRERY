#!/usr/bin/env bash
set -euo pipefail

# Retry only transient Maven Central/network failures. On retries, force Maven
# to re-check negative-cached lookups so an earlier HTTP 429 does not poison
# the remainder of the job.
max_attempts="${MAVEN_RETRY_ATTEMPTS:-4}"
if ! [[ "$max_attempts" =~ ^[1-9][0-9]*$ ]]; then
  echo "MAVEN_RETRY_ATTEMPTS must be a positive integer." >&2
  exit 2
fi

for ((attempt = 1; attempt <= max_attempts; attempt++)); do
  log_file="$(mktemp)"
  command_args=("$@")
  if (( attempt > 1 )) && [[ "${command_args[0]##*/}" == "mvn" ]]; then
    command_args=("${command_args[0]}" -U "${command_args[@]:1}")
  fi

  echo "::group::Maven verification attempt $attempt of $max_attempts"
  if "${command_args[@]}" 2>&1 | tee "$log_file"; then
    echo "::endgroup::"
    rm -f "$log_file"
    exit 0
  else
    status=$?
  fi
  echo "::endgroup::"

  if ! grep -Eiq 'HTTP Status: 429|status 429|Too Many Requests|HTTP Status: 5[0-9][0-9]|Connection timed out|Connection reset|UnknownHostException' "$log_file"; then
    rm -f "$log_file"
    echo "Maven failed for a non-transient reason; not retrying." >&2
    exit "$status"
  fi
  rm -f "$log_file"

  if (( attempt == max_attempts )); then
    echo "::error::Maven verification remained rate-limited/unavailable after $max_attempts attempts."
    exit "$status"
  fi

  delay=$((30 * (2 ** (attempt - 1))))
  echo "Maven Central is temporarily throttling/unavailable. Retrying in $delay seconds."
  sleep "$delay"
done

exit 1
