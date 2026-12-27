#!/usr/bin/env bash
# 17.0.0. Download both complete v15 and v16 AAR sets. All 15
# artifacts per version are checked, including native-only modules. Reuse only files matching the public releases.
set -euo pipefail
dest="${1:?supply an isolated directory}"
# CI only uses these mirrors for pinned files. Never trust a cache or a
# mirror response without verifying it against the checked-in release digest.
mirrors=(
  https://maven-central.storage-download.googleapis.com/maven2
  https://repo.maven.apache.org/maven2
  https://maven.aliyun.com/repository/central
  https://repo1.maven.org/maven2
)
while read -r digest path; do
  file="$dest/com/shuyu/$path"
  mkdir -p "$(dirname "$file")"
  valid() { [[ -s "$file" ]] && [[ "$(shasum -a 256 "$file" | cut -d ' ' -f 1)" == "$digest" ]]; }
  valid && continue
  for mirror in "${mirrors[@]}"; do
    if curl -fsL --retry 1 --connect-timeout 15 --retry-max-time 30 --max-time 360 "$mirror/io/github/carguo/$path" -o "$file" && valid; then
      break
    fi
  done
  valid || { echo "Missing or corrupt release $path" >&2; exit 1; }
done < "$(dirname "$0")/api-baseline.sha256"
