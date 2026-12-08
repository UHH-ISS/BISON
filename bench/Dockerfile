FROM gradle:8.2-jdk17@sha256:16ef1894635126ef2040faa8c042c479b992b5167a976be7a2dc82e389712a94 AS builder

WORKDIR /opt/bison
COPY --chown=gradle:gradle bison-oprf/src/main/kotlin bison-oprf/src/main/kotlin
COPY --chown=gradle:gradle bench/build.gradle.kts bench/settings.gradle.kts bench/gradle.lockfile bench/gradle.properties bench/
COPY --chown=gradle:gradle bench/src bench/src
RUN gradle --no-daemon -p bench classes copyRuntimeDependencies

FROM node:20-bookworm-slim@sha256:2cf067cfed83d5ea958367df9f966191a942351a2df77d6f0193e162b5febfc0

RUN apt-get update \
    && apt-get install --yes --no-install-recommends openjdk-17-jre-headless \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /opt/bison
COPY --from=builder /opt/bison/bench/build bench/build
COPY --from=builder /opt/bison/bench/src bench/src
COPY bench/run_benchmarks.sh bench/run_benchmarks.sh
COPY extension/ristretto255.min.js extension/ristretto255.min.js

ENV BISON_SKIP_BUILD=1 \
    BISON_EXECUTION=docker
ENTRYPOINT ["/opt/bison/bench/run_benchmarks.sh"]
