#!/usr/bin/env bash
set -euo pipefail
dest="$(realpath -m "${1:?output path}")"
expected="d3ef575e3e4979678dc01bf1dcce51021493b4d11fb7f1be8ad982877c16a1c0"
cache="${XDG_CACHE_HOME:-$HOME/.cache}/gg2-build-deps/slf4j-api-1.7.36.jar"
mkdir -p "$(dirname "$dest")" "$(dirname "$cache")"
verify() { [[ -f "$1" ]] && printf '%s  %s\n' "$expected" "$1" | sha256sum --check --status; }
if verify "$cache"; then
    cp "$cache" "$dest"
    echo "Using checksum-verified cached SLF4J 1.7.36"
    exit 0
fi
rm -f "$cache"
tmp="$(mktemp "$(dirname "$cache")/.slf4j.XXXXXX")"
trap 'rm -f "$tmp"' EXIT
relative=org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar
# Alternate Central mirrors first: GitHub-hosted runner IPs can be throttled by Central.
for base in \
    https://maven-central.storage-download.googleapis.com/maven2 \
    https://maven.minecraftforge.net \
    https://repo1.maven.org/maven2 \
    https://repo.maven.apache.org/maven2; do
    echo "Fetching pinned dependency from $base"
    if curl --fail --location --silent --show-error --connect-timeout 10 --max-time 45 --retry 1 --retry-delay 2 -o "$tmp" "$base/$relative"; then
        if verify "$tmp"; then
            mv "$tmp" "$cache"
            cp "$cache" "$dest"
            echo "Verified SLF4J SHA-256: $expected"
            exit 0
        fi
        echo "Checksum mismatch from $base; refusing this copy" >&2
    fi
done
echo "No mirror supplied the checksum-pinned SLF4J dependency" >&2
exit 1
