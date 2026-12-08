#!/usr/bin/env bash
set -euo pipefail

BENCH_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BISON_DIR="$(cd "$BENCH_DIR/.." && pwd)"
ITERATIONS="${ITERATIONS:-100000}"
EXECUTION="${BISON_EXECUTION:-native}"
OUTPUT_DIR="${OUTPUT_DIR:-$BENCH_DIR/results/${EXECUTION}-$(date -u +%Y%m%dT%H%M%SZ)}"
SKIP_BUILD="${BISON_SKIP_BUILD:-0}"

if [[ ! "$ITERATIONS" =~ ^[1-9][0-9]*$ ]]; then
    echo "ITERATIONS must be a positive integer" >&2
    exit 2
fi
if [[ -n "${WARMUP:-}" ]]; then
    if [[ ! "$WARMUP" =~ ^[0-9]+$ ]]; then
        echo "WARMUP must be a non-negative integer" >&2
        exit 2
    fi
    JVM_WARMUP="$WARMUP"
    NODE_WARMUP="$WARMUP"
else
    JVM_WARMUP=20000
    NODE_WARMUP=10000
fi

# Gradle 8.2 must run on a compatible JDK. Prefer an installed JDK 17 or 11
# on macOS even when the default JDK is newer; JAVA_HOME takes precedence.
if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME:-}/bin/java" ]]; then
    reported="$("$JAVA_HOME/bin/java" -version 2>&1 || true)"
    if [[ "$reported" != *'version "11.'* &&
          "$reported" != *'version "17.'* &&
          "$reported" != *'version "1.8.'* ]]; then
        unset JAVA_HOME
    fi
fi
if [[ -z "${JAVA_HOME:-}" || ! -x "${JAVA_HOME:-}/bin/java" ]]; then
    if command -v /usr/libexec/java_home >/dev/null 2>&1; then
        for version in 11 17 1.8; do
            if candidate="$(/usr/libexec/java_home -v "$version" 2>/dev/null)"; then
                reported="$("$candidate/bin/java" -version 2>&1 || true)"
                if [[ "$reported" == *'version "11.'* ||
                      "$reported" == *'version "17.'* ||
                      "$reported" == *'version "1.8.'* ]]; then
                    export JAVA_HOME="$candidate"
                    break
                fi
            fi
        done
    fi
fi
if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]]; then
    JAVA="$JAVA_HOME/bin/java"
elif command -v java >/dev/null 2>&1; then
    JAVA="$(command -v java)"
else
    echo "A JDK/JRE is required (JDK 11 or 17 is recommended)" >&2
    exit 1
fi

reported="$("$JAVA" -version 2>&1 || true)"
if [[ "$reported" != *'version "11.'* &&
      "$reported" != *'version "17.'* &&
      "$reported" != *'version "1.8.'* ]]; then
    echo "BISON requires JDK 8, 11 or 17." >&2
    exit 1
fi

mkdir -p "$OUTPUT_DIR"
OUTPUT_DIR="$(cd "$OUTPUT_DIR" && pwd)"

if [[ "$SKIP_BUILD" != "1" ]]; then
    "$BISON_DIR/bison-oprf/gradlew" --no-daemon -p "$BENCH_DIR" classes copyRuntimeDependencies
fi

CLASSPATH="$BENCH_DIR/build/classes/kotlin/main:$BENCH_DIR/build/runtime/*"
export ITERATIONS
export BISON_EXECUTION="$EXECUTION"

printf 'BISON User: %s iterations, %s warmup\n' "$ITERATIONS" "$NODE_WARMUP" >&2
WARMUP="$NODE_WARMUP" node "$BENCH_DIR/src/user_benchmark.cjs" \
    > "$OUTPUT_DIR/User.ndjson"

printf 'BISON IdP: %s iterations, %s warmup\n' "$ITERATIONS" "$JVM_WARMUP" >&2
WARMUP="$JVM_WARMUP" "$JAVA" -cp "$CLASSPATH" bison.bench.IdpBenchmark \
    > "$OUTPUT_DIR/IdP.ndjson"

printf 'BISON RP: %s iterations, %s warmup\n' "$ITERATIONS" "$JVM_WARMUP" >&2
WARMUP="$JVM_WARMUP" "$JAVA" -cp "$CLASSPATH" bison.bench.RpBenchmark \
    > "$OUTPUT_DIR/RP.ndjson"

for role in User IdP RP; do
    samples="$(grep -c '"type":"sample"' "$OUTPUT_DIR/$role.ndjson" || true)"
    if [[ "$samples" != "$ITERATIONS" ]]; then
        echo "$role produced $samples samples, expected $ITERATIONS" >&2
        exit 1
    fi
done

printf 'BISON SSO benchmark output: %s\n' "$OUTPUT_DIR" >&2
