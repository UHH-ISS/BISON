#!/usr/bin/env bash
set -euo pipefail

BENCH_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BISON_DIR="$(cd "$BENCH_DIR/.." && pwd)"
ITERATIONS="${ITERATIONS:-100000}"
OUTPUT_DIR="${OUTPUT_DIR:-$BENCH_DIR/results/docker-$(date -u +%Y%m%dT%H%M%SZ)}"
IMAGE="${BISON_DOCKER_IMAGE:-bison-sso-benchmarks:local}"

if ! command -v docker >/dev/null 2>&1; then
    echo "Docker is required for run_benchmarks_docker.sh; use run_benchmarks.sh for native runs" >&2
    exit 1
fi
mkdir -p "$OUTPUT_DIR"
OUTPUT_DIR="$(cd "$OUTPUT_DIR" && pwd)"

docker build --file "$BENCH_DIR/Dockerfile" --tag "$IMAGE" "$BISON_DIR"

environment=(--env "ITERATIONS=$ITERATIONS" --env OUTPUT_DIR=/out --env BISON_EXECUTION=docker)
if [[ -n "${WARMUP:-}" ]]; then
    environment+=(--env "WARMUP=$WARMUP")
fi

exec docker run --rm "${environment[@]}" --volume "$OUTPUT_DIR:/out" "$IMAGE"
