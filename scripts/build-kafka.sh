#!/usr/bin/env bash
# Provisioning only. Build an OCI archive locally, without a registry push.
set -euo pipefail
cd "$(dirname "$0")/.."
output=${1:?Specify an absolute path for the new OCI tar file}
[[ "$output" = /* && ! -e "$output" ]] || { echo 'Use a fresh absolute output path' >&2; exit 1; }
work=$(mktemp -d)
builder="eg-kafka-$(openssl rand -hex 10)"
trap 'rm -rf "$work"' EXIT
cp packaging/kafka/{Dockerfile,LICENSE.brotli} "$work/"
apk=brotli-libs-1.2.1-r0.apk
curl -fsSL --retry 2 "https://dl-cdn.alpinelinux.org/alpine/v3.24/main/aarch64/$apk" -o "$work/$apk"
docker buildx create --name "$builder" --driver docker-container \
  --driver-opt image=moby/buildkit@sha256:806a47f64ca083ba5729962932a9a5221cce2caf09948e20e671161835091f0c
trap 'docker buildx rm "$builder" >/dev/null 2>&1 || true; rm -rf "$work"' EXIT
docker buildx build --builder "$builder" --network none --platform linux/arm64 \
  --no-cache --provenance=false --build-arg SOURCE_DATE_EPOCH=0 \
  --output "type=oci,dest=$output,rewrite-timestamp=true" \
  -t eventguard-local/kafka:4.4.0-brotli1 "$work"
digest=$(tar -xOf "$output" index.json | jq -er '.manifests | select(length == 1) | .[0].digest')
echo "Built $digest"
test "eventguard-local/kafka@$digest" = "$(awk '$1=="kafka"{print $2}' docs/alpha/images.txt)"
