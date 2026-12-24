#!/usr/bin/env bash
# Run the TopRep sync protocol TLA+ check with pinned TLC 1.7.4 and Temurin 25.
# Usage: .agents/skills/verify-sync-formal/check.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
SPEC="$ROOT/verification/SyncProtocol.tla"
CFG="$ROOT/verification/SyncProtocol.cfg"

# Last commit at which the model was confirmed to match the covered sync code.
# Move this forward only after reviewing the covered diff and confirming the model
# still describes the code.
SYNC_COMMIT="6b571f065ad9d31915cb5c0ad88b7cf1d3afc86e"
COVERED=(
    "domain/src/main/kotlin/app/toprep/domain/sync/RecordVersion.kt"
    "domain/src/main/kotlin/app/toprep/domain/sync/MergeOutcome.kt"
    "domain/src/main/kotlin/app/toprep/domain/sync/SyncRecord.kt"
    "domain/src/main/kotlin/app/toprep/domain/sync/SyncStateMachine.kt"
    "domain/src/main/kotlin/app/toprep/domain/sync/Effects.kt"
    "app/src/main/java/app/toprep/data/local/AggregateRepositoryImpl.kt"
    "app/src/main/java/app/toprep/data/sync/SyncEngine.kt"
    "app/src/main/java/app/toprep/data/sync/SyncEffectApplier.kt"
    "app/src/main/java/app/toprep/data/sync/SyncLocalStore.kt"
    "app/src/main/java/app/toprep/data/remote/SupabaseSyncRemoteDataSource.kt"
    "supabase/migrations/20261223000002_sync_apply.sql"
    "supabase/migrations/20261223000004_fix_sync_apply_ambiguity.sql"
)

TLC_TOOL='http:tla2tools[url=https://github.com/tlaplus/tlaplus/releases/download/v1.7.4/tla2tools.jar,checksum=sha256:936a262061c914694dfd669a543be24573c45d5aa0ff20a8b96b23d01e050e88]@1.7.4'
JAVA_TOOL='java@temurin-25'

if [[ -n "${TLA2TOOLS:-}" ]]; then
    JAR="$TLA2TOOLS"
    JAVA_BIN="${JAVA:-java}"
else
    if ! command -v mise >/dev/null 2>&1; then
        echo "verify-sync-formal: mise is needed to resolve the pinned TLC/Java tools; set TLA2TOOLS and JAVA instead." >&2
        exit 2
    fi
    RESOLVED="$(mise where "$TLC_TOOL" 2>/dev/null || mise where 'http:tla2tools@1.7.4' 2>/dev/null || true)"
    if [[ -z "$RESOLVED" ]]; then
        echo "verify-sync-formal: TLC 1.7.4 is not installed. Run: mise install \"$TLC_TOOL\" \"$JAVA_TOOL\"" >&2
        exit 2
    fi
    JAR="$RESOLVED/tla2tools.jar"
    if [[ -n "${JAVA:-}" ]]; then
        JAVA_BIN="$JAVA"
    else
        JAVA_BIN="$(mise which java --tool "$JAVA_TOOL" 2>/dev/null || true)"
        if [[ -z "$JAVA_BIN" ]]; then
            echo "verify-sync-formal: Java 25 is not installed. Run: mise install \"$JAVA_TOOL\"" >&2
            exit 2
        fi
    fi
fi

if [[ ! -f "$JAR" ]]; then
    echo "verify-sync-formal: tla2tools.jar not found at $JAR. Set TLA2TOOLS to the jar path." >&2
    exit 2
fi
if ! command -v "$JAVA_BIN" >/dev/null 2>&1; then
    echo "verify-sync-formal: java binary not found at $JAVA_BIN. Set JAVA to a Java 11+ binary." >&2
    exit 2
fi

WORK="$(mktemp -d "${TMPDIR:-/tmp}/toprep-sync-formal.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$WORK/meta"

"$JAVA_BIN" -XX:+UseParallelGC \
    -Djava.io.tmpdir="$WORK" \
    -cp "$JAR" tlc2.TLC \
    -workers 1 -fp 0 -lncheck final \
    -metadir "$WORK/meta" \
    -config "$CFG" "$SPEC"

if ! git -C "$ROOT" rev-parse --verify --quiet "${SYNC_COMMIT}^{commit}" >/dev/null; then
    echo "verify-sync-formal: sync commit $SYNC_COMMIT is not available in this clone." >&2
    exit 2
fi
if ! git -C "$ROOT" diff --quiet "$SYNC_COMMIT" -- "${COVERED[@]}"; then
    echo >&2
    echo "verify-sync-formal: covered sync code changed since $SYNC_COMMIT." >&2
    echo "Review verification/SyncProtocol.tla and .agents/skills/verify-sync-formal/SKILL.md against:" >&2
    git -C "$ROOT" --no-pager diff --stat "$SYNC_COMMIT" -- "${COVERED[@]}" >&2
    echo "Then move SYNC_COMMIT in this script forward once the model still describes the code." >&2
    exit 1
fi
echo "verify-sync-formal: covered sync code matches $SYNC_COMMIT."
