#!/usr/bin/env bash
# Live-app verification harness for TopRep on a physical Android device.
# Usage: .agents/skills/verify-toprep/verify.sh <command> [args]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
APK_META="$ROOT/app/build/outputs/apk/debug/output-metadata.json"
PACKAGE="app.toprep"
MAIN_ACTIVITY="$PACKAGE/.MainActivity"
SIGNED_IN_EXTRA="app.toprep.verification.SIGNED_IN"
DEVICE_DUMP="/data/local/tmp/toprep-verify-ui.xml"
EVIDENCE_ROOT="$ROOT/verification/evidence"
WAIT_TIMEOUT="${VERIFY_WAIT_TIMEOUT:-20}"

ADB_BIN=""
SERIAL=""

die() {
    printf 'verify-toprep: %s\n' "$*" >&2
    exit 1
}

note() {
    printf '[verify-toprep] %s\n' "$*"
}

usage() {
    cat <<'EOF'
Usage: verify.sh <command> [args]

Commands:
  install                     Build the debug APK and install it on the device.
  doctor                      Read-only check that the device and debug app are worth driving.
  launch [--signed-in]        Cold-launch the app and wait for its entry screen to be visible (debug-only signed-in override).
  dump <output.xml>           Save the current UI hierarchy XML to a host file.
  screenshot <output.png>     Save a PNG screenshot to a host file.
  datastore <path-prefix>     Copy the settings DataStore and its strings to host files.
  tap-text <exact text>       Tap the last visible node with that exact text.
  tap-nav <exact label>       Tap the bottom-navigation node with that exact label.
  back                        Press the Android Back key.
  wait-text [seconds] <text> [<text> ...]
                              Wait until every given text is visible.
  assert-no-text <text>       Fail if the text is visible.
  journey settings [dir]      Run the settings persistence journey and capture evidence.
  cleanup                     Force-stop the app, clear its data, and remove device scratch.
  help                        Show this usage text.

Environment:
  ADB             Path to adb (defaults to PATH or sdk.dir/platform-tools/adb).
  ANDROID_SERIAL  Device serial when more than one authorized device is attached.
  VERIFY_WAIT_TIMEOUT  Default wait timeout in seconds (default 20).
EOF
}

resolve_adb() {
    if [[ -n "${ADB:-}" ]]; then
        [[ -x "$ADB" ]] || die "ADB is set to '$ADB' but is not executable"
        ADB_BIN="$ADB"
        return 0
    fi
    if command -v adb >/dev/null 2>&1; then
        ADB_BIN="$(command -v adb)"
        return 0
    fi
    local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
    if [[ -z "$sdk" && -f "$ROOT/local.properties" ]]; then
        sdk="$(sed -n 's/^[[:space:]]*sdk\.dir[[:space:]]*=[[:space:]]*//p' "$ROOT/local.properties" | head -n 1)"
    fi
    if [[ -n "$sdk" && -x "$sdk/platform-tools/adb" ]]; then
        ADB_BIN="$sdk/platform-tools/adb"
        return 0
    fi
    die "adb not found. Set ADB, put adb on PATH, or set sdk.dir in local.properties."
}

resolve_serial() {
    if [[ -z "$ADB_BIN" ]]; then
        resolve_adb
    fi
    if [[ -n "${ANDROID_SERIAL:-}" ]]; then
        local state
        state="$("$ADB_BIN" -s "$ANDROID_SERIAL" get-state 2>/dev/null || true)"
        [[ "$state" == "device" ]] || die "ANDROID_SERIAL=$ANDROID_SERIAL is not an authorized device (state: ${state:-absent})."
        SERIAL="$ANDROID_SERIAL"
        return 0
    fi
    local -a devices=()
    mapfile -t devices < <("$ADB_BIN" devices | awk 'NR > 1 && $2 == "device" { print $1 }')
    if [[ ${#devices[@]} -ne 1 ]]; then
        local listing="none"
        if [[ ${#devices[@]} -gt 0 ]]; then
            listing="${devices[*]}"
        fi
        die "expected exactly one authorized device, found ${#devices[@]} ($listing). Set ANDROID_SERIAL."
    fi
    SERIAL="${devices[0]}"
}

adbs() {
    "$ADB_BIN" -s "$SERIAL" "$@"
}

device_model() {
    adbs shell getprop ro.product.model | tr -d '\r'
}

device_release() {
    adbs shell getprop ro.build.version.release | tr -d '\r'
}

device_sdk() {
    adbs shell getprop ro.build.version.sdk | tr -d '\r'
}

temp_file() {
    mktemp "${TMPDIR:-/tmp}/toprep-verify.XXXXXX"
}

text_center() {
    python3 - "$1" "$2" "${3:-any}" <<'PY'
import re
import sys

path, wanted, mode = sys.argv[1], sys.argv[2], sys.argv[3]
try:
    xml = open(path, encoding="utf-8").read()
except OSError:
    sys.exit(1)

root_height = None
root = re.search(r'bounds="\[0,0\]\[(\d+),(\d+)\]"', xml)
if root:
    root_height = int(root.group(2))

nodes = []
for tag in re.findall(r"<node[^>]*>", xml):
    text_match = re.search(r'\btext="([^"]*)"', tag)
    if not text_match or text_match.group(1) != wanted:
        continue
    bounds_match = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
    if not bounds_match:
        continue
    x1, y1, x2, y2 = map(int, bounds_match.groups())
    nodes.append((x1, y1, x2, y2))


def center(bounds):
    x1, y1, x2, y2 = bounds
    return (x1 + x2) // 2, (y1 + y2) // 2


if mode == "nav":
    if root_height is None:
        sys.exit(1)
    nodes = [node for node in nodes if center(node)[1] >= root_height * 0.8]

if not nodes:
    sys.exit(1)

x, y = center(nodes[-1])
print(f"{x} {y}")
PY
}

dump_ui() {
    local out="$1"
    adbs shell uiautomator dump "$DEVICE_DUMP" >/dev/null 2>&1 || return 1
    adbs exec-out cat "$DEVICE_DUMP" > "$out" || return 1
    adbs shell rm -f "$DEVICE_DUMP" >/dev/null 2>&1 || true
    [[ -s "$out" ]]
}

wait_text() {
    local timeout="$1"
    shift
    local -a wanted=("$@")
    local deadline=$((SECONDS + timeout))
    local tmp
    tmp="$(temp_file)"
    while true; do
        if dump_ui "$tmp"; then
            local all_present=1
            local text
            for text in "${wanted[@]}"; do
                if ! text_center "$tmp" "$text" any >/dev/null 2>&1; then
                    all_present=0
                    break
                fi
            done
            if [[ $all_present -eq 1 ]]; then
                rm -f "$tmp"
                return 0
            fi
        fi
        if (( SECONDS >= deadline )); then
            rm -f "$tmp"
            return 1
        fi
        sleep 0.4
    done
}

wait_process_gone() {
    local timeout="$1"
    local deadline=$((SECONDS + timeout))
    local pid probe status line
    while true; do
        if ! probe="$(adbs shell "pidof $PACKAGE; echo pidof_rc=\$?" 2>/dev/null)"; then
            die "adb shell failed while checking whether $PACKAGE exited"
        fi
        probe="${probe//$'\r'/}"
        pid=""
        status=""
        while IFS= read -r line; do
            case "$line" in
                "") ;;
                pidof_rc=*) status="${line#pidof_rc=}" ;;
                *) pid="${pid:+$pid }$line" ;;
            esac
        done <<< "$probe"
        if [[ ! "$status" =~ ^[0-9]+$ ]]; then
            die "adb shell did not report pidof status while checking whether $PACKAGE exited"
        fi
        if [[ "$status" != "0" && "$status" != "1" ]]; then
            die "pidof $PACKAGE failed with status $status while checking whether the process exited"
        fi
        if [[ "$status" == "0" && -z "$pid" ]]; then
            die "pidof $PACKAGE reported success without a pid"
        fi
        if [[ -z "$pid" ]]; then
            return 0
        fi
        if (( SECONDS >= deadline )); then
            printf '%s\n' "$pid"
            return 1
        fi
        sleep 0.2
    done
}

require_text() {
    local timeout="$1"
    shift
    if ! wait_text "$timeout" "$@"; then
        die "timed out after ${timeout}s waiting for text: $*"
    fi
}

capture_screenshot() {
    local out="$1"
    mkdir -p "$(dirname "$out")"
    adbs exec-out screencap -p > "$out"
    [[ -s "$out" ]] || die "screenshot is empty: $out"
    note "screenshot saved: ${out#"$ROOT"/}"
}

capture_dump() {
    local out="$1"
    mkdir -p "$(dirname "$out")"
    dump_ui "$out" || die "could not dump UI hierarchy"
    note "UI dump saved: ${out#"$ROOT"/}"
}

assert_no_text_visible() {
    local wanted="$1"
    local tmp
    tmp="$(temp_file)"
    dump_ui "$tmp" || {
        rm -f "$tmp"
        die "could not dump UI while checking absence of '$wanted'"
    }
    if text_center "$tmp" "$wanted" any >/dev/null 2>&1; then
        rm -f "$tmp"
        die "unexpected text is visible: $wanted"
    fi
    rm -f "$tmp"
}

tap_text_with_mode() {
    local wanted="$1"
    local mode="$2"
    local tmp
    tmp="$(temp_file)"
    dump_ui "$tmp" || {
        rm -f "$tmp"
        die "could not dump UI before tapping '$wanted'"
    }
    local xy
    if ! xy="$(text_center "$tmp" "$wanted" "$mode")"; then
        rm -f "$tmp"
        die "text not found on screen: $wanted"
    fi
    rm -f "$tmp"
    local x y
    read -r x y <<< "$xy"
    adbs shell input tap "$x" "$y" >/dev/null
    note "tapped '$wanted' at $x,$y"
}

copy_datastore() {
    local prefix="$1"
    mkdir -p "$(dirname "$prefix")"
    local pb="${prefix}.preferences_pb"
    local strings_file="${prefix}.strings.txt"
    if ! adbs exec-out run-as "$PACKAGE" cat files/datastore/toprep_settings.preferences_pb > "$pb" 2>/dev/null; then
        rm -f "$pb"
        die "could not read settings DataStore; open the Settings screen first"
    fi
    if [[ ! -s "$pb" ]]; then
        rm -f "$pb"
        die "settings DataStore is empty; open the Settings screen first"
    fi
    strings "$pb" > "$strings_file"
    note "settings DataStore copied: ${pb#"$ROOT"/}"
    cat "$strings_file"
}

read_installed_field() {
    local pkg_dump="$1"
    local pattern="$2"
    printf '%s\n' "$pkg_dump" | sed -n "$pattern" | head -n 1
}

cmd_install() {
    resolve_serial
    note "building debug APK"
    (cd "$ROOT" && ./gradlew :app:assembleDebug --console=plain)
    [[ -f "$APK" ]] || die "debug APK missing at $APK"
    local output
    if ! output="$(adbs install -r "$APK" 2>&1)"; then
        die "adb install failed: $output"
    fi
    [[ "$output" == *Success* ]] || die "adb install did not report success: $output"
    note "installed debug APK on $SERIAL"
}

cmd_doctor() {
    resolve_adb
    resolve_serial
    local failed=0
    local pass_count=0
    local fail_count=0

    pass() {
        pass_count=$((pass_count + 1))
        printf 'PASS  %s\n' "$*"
    }

    fail() {
        fail_count=$((fail_count + 1))
        failed=1
        printf 'FAIL  %s\n' "$*"
    }

    if command -v python3 >/dev/null 2>&1; then
        pass "python3 available for UI hierarchy parsing"
    else
        fail "python3 not found on PATH"
    fi
    if command -v strings >/dev/null 2>&1; then
        pass "strings available for DataStore inspection"
    else
        fail "strings not found on PATH"
    fi

    local model release sdk
    model="$(device_model)"
    release="$(device_release)"
    sdk="$(device_sdk)"
    note "device $SERIAL: $model, Android $release (API $sdk)"
    if [[ "$sdk" =~ ^[0-9]+$ ]] && (( sdk >= 26 )); then
        pass "device API $sdk meets minSdk 26"
    else
        fail "device API '$sdk' is below minSdk 26"
    fi

    if [[ -f "$APK" ]]; then
        pass "debug APK built: ${APK#"$ROOT"/}"
    else
        fail "debug APK missing; run verify.sh install"
    fi

    local pkg_dump
    pkg_dump="$(adbs shell dumpsys package "$PACKAGE" 2>/dev/null | tr -d '\r' || true)"
    if [[ -z "$pkg_dump" || "$pkg_dump" != *"versionName="* ]]; then
        fail "$PACKAGE is not installed on $SERIAL"
    else
        pass "$PACKAGE is installed"
        local installed_name installed_code
        installed_name="$(read_installed_field "$pkg_dump" 's/^[[:space:]]*versionName=//p')"
        installed_code="$(read_installed_field "$pkg_dump" 's/^[[:space:]]*versionCode=\([0-9]*\).*/\1/p')"
        if printf '%s\n' "$pkg_dump" | grep -q 'pkgFlags=\[.*DEBUGGABLE'; then
            pass "installed build is debuggable"
        else
            fail "installed build is not debuggable; cannot inspect DataStore with run-as"
        fi
        if adbs shell run-as "$PACKAGE" true >/dev/null 2>&1; then
            pass "run-as $PACKAGE works"
        else
            fail "run-as $PACKAGE failed"
        fi
        if [[ -f "$APK_META" ]]; then
            local expected_name expected_code
            expected_name="$(sed -n 's/.*"versionName": "\([^"]*\)".*/\1/p' "$APK_META" | head -n 1)"
            expected_code="$(sed -n 's/.*"versionCode": \([0-9]*\).*/\1/p' "$APK_META" | head -n 1)"
            if [[ "$installed_name" == "$expected_name" && "$installed_code" == "$expected_code" ]]; then
                pass "installed version $installed_name ($installed_code) matches the built APK"
            else
                fail "installed $installed_name ($installed_code) != built $expected_name ($expected_code); run verify.sh install"
            fi
        else
            fail "APK metadata missing at ${APK_META#"$ROOT"/}; run verify.sh install"
        fi
    fi

    local resolved
    resolved="$(adbs shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PACKAGE" 2>/dev/null | tr -d '\r' | tail -n 1 || true)"
    if [[ "$resolved" == "$MAIN_ACTIVITY" ]]; then
        pass "launcher activity resolves to $MAIN_ACTIVITY"
    else
        fail "launcher activity did not resolve to $MAIN_ACTIVITY (got: ${resolved:-none})"
    fi

    if [[ $failed -ne 0 ]]; then
        printf 'doctor: %d check(s) failed\n' "$fail_count"
        exit 1
    fi
    printf 'doctor: %d checks passed; device %s is ready to drive\n' "$pass_count" "$SERIAL"
}

cmd_launch() {
    local signed_in=0
    while [[ $# -gt 0 ]]; do
        case "$1" in
            --signed-in) signed_in=1 ;;
            *) die "unknown launch option: $1" ;;
        esac
        shift
    done
    resolve_serial
    local args=(-S -W -n "$MAIN_ACTIVITY")
    if [[ $signed_in -eq 1 ]]; then
        args+=(--ez "$SIGNED_IN_EXTRA" true)
    fi
    note "cold-launching $MAIN_ACTIVITY (signed-in override: $signed_in)"
    adbs shell am start "${args[@]}" >/dev/null
    if [[ $signed_in -eq 1 ]]; then
        require_text "$WAIT_TIMEOUT" "Routines are coming soon"
        note "ready: signed-in shell showing the Routines placeholder"
    else
        require_text "$WAIT_TIMEOUT" "Continue with Google"
        note "ready: signed-out entry showing the sign-in screen"
    fi
}

cmd_dump() {
    [[ $# -eq 1 ]] || die "usage: verify.sh dump <output.xml>"
    resolve_serial
    capture_dump "$1"
}

cmd_screenshot() {
    [[ $# -eq 1 ]] || die "usage: verify.sh screenshot <output.png>"
    resolve_serial
    capture_screenshot "$1"
}

cmd_datastore() {
    [[ $# -eq 1 ]] || die "usage: verify.sh datastore <path-prefix>"
    resolve_serial
    copy_datastore "$1"
}

cmd_tap_text() {
    [[ $# -eq 1 ]] || die "usage: verify.sh tap-text <exact text>"
    resolve_serial
    tap_text_with_mode "$1" any
}

cmd_tap_nav() {
    [[ $# -eq 1 ]] || die "usage: verify.sh tap-nav <exact label>"
    resolve_serial
    tap_text_with_mode "$1" nav
}

cmd_back() {
    [[ $# -eq 0 ]] || die "usage: verify.sh back"
    resolve_serial
    adbs shell input keyevent KEYCODE_BACK >/dev/null
    note "pressed Back"
}

cmd_wait_text() {
    local timeout="$WAIT_TIMEOUT"
    if [[ $# -ge 1 && "$1" =~ ^[0-9]+$ ]]; then
        timeout="$1"
        shift
    fi
    [[ $# -ge 1 ]] || die "usage: verify.sh wait-text [seconds] <text> [<text> ...]"
    resolve_serial
    require_text "$timeout" "$@"
    note "visible: $*"
}

cmd_assert_no_text() {
    [[ $# -eq 1 ]] || die "usage: verify.sh assert-no-text <text>"
    resolve_serial
    assert_no_text_visible "$1"
    note "absent as expected: $1"
}

cmd_journey() {
    [[ "${1:-}" == "settings" ]] || die "usage: verify.sh journey settings [evidence-dir]"
    shift
    local evidence_dir="${1:-$EVIDENCE_ROOT/foundation}"
    resolve_serial
    mkdir -p "$evidence_dir"
    # Pipeline through tee so the shell waits for tee to reach EOF and flush
    # journey.txt before the script exits (pipefail preserves the journey status).
    run_settings_journey "$evidence_dir" 2>&1 | tee "$evidence_dir/journey.txt"
}

run_settings_journey() {
    local evidence_dir="$1"

    cmd_doctor
    note "journey: settings persistence"
    note "device: $(device_model), Android $(device_release) (API $(device_sdk)), serial $SERIAL"
    note "evidence: ${evidence_dir#"$ROOT"/}"

    note "step 1/7: clear app data so settings start from defaults"
    local clear_output
    clear_output="$(adbs shell pm clear "$PACKAGE" 2>&1 || true)"
    [[ "$clear_output" == *Success* ]] || die "pm clear failed: $clear_output"
    note "app data cleared on $SERIAL"

    note "step 2/7: cold launch without override -> signed-out sign-in screen"
    adbs shell am start -S -W -n "$MAIN_ACTIVITY" >/dev/null
    require_text "$WAIT_TIMEOUT" "Continue with Google" "Sign in with Google to keep your lifts and progress in sync across devices."
    assert_no_text_visible "Routines are coming soon"
    capture_screenshot "$evidence_dir/signed-out-entry.png"
    capture_dump "$evidence_dir/signed-out-entry.xml"
    note "PASS signed-out entry: sign-in screen visible and no signed-in placeholder"

    note "step 3/7: cold launch with debug signed-in override -> shell"
    adbs shell am start -S -W -n "$MAIN_ACTIVITY" --ez "$SIGNED_IN_EXTRA" true >/dev/null
    require_text "$WAIT_TIMEOUT" "Routines are coming soon" "Routines" "History" "Exercises" "Settings"
    capture_screenshot "$evidence_dir/shell-routines.png"
    capture_dump "$evidence_dir/shell-routines.xml"
    note "PASS signed-in shell: Routines placeholder and four bottom-navigation labels visible"

    note "step 4/7: navigate to Settings -> defaults visible"
    tap_text_with_mode "Settings" nav
    require_text "$WAIT_TIMEOUT" "Default rep style" "Hypertrophy" "Weight unit" "kg"
    capture_screenshot "$evidence_dir/settings-01-default-hypertrophy.png"
    capture_dump "$evidence_dir/settings-01-default-hypertrophy.xml"
    note "PASS settings defaults: Default rep style=Hypertrophy and fixed Weight unit=kg"

    note "step 5/7: select Strength and inspect DataStore"
    tap_text_with_mode "Default rep style" any
    require_text "$WAIT_TIMEOUT" "Strength" "Endurance"
    tap_text_with_mode "Strength" any
    require_text "$WAIT_TIMEOUT" "Default rep style"
    require_text "$WAIT_TIMEOUT" "Strength"
    assert_no_text_visible "Hypertrophy"
    capture_screenshot "$evidence_dir/settings-02-selected-strength.png"
    capture_dump "$evidence_dir/settings-02-selected-strength.xml"
    copy_datastore "$evidence_dir/settings-datastore-after-select"
    grep -qx "STRENGTH" "$evidence_dir/settings-datastore-after-select.strings.txt" || {
        die "DataStore does not contain STRENGTH after selection"
    }
    note "PASS selection: UI shows Strength and DataStore stores STRENGTH"

    note "step 6/7: force-stop the process and confirm it is gone"
    adbs shell am force-stop "$PACKAGE" >/dev/null
    local pid
    if ! pid="$(wait_process_gone 10)"; then
        if [[ -z "$pid" ]]; then
            die "could not confirm app process death after force-stop"
        fi
        die "app process still running after force-stop: $pid"
    fi
    note "PASS process death: pidof $PACKAGE returned nothing"

    note "step 7/7: cold relaunch -> settings persisted across restart"
    adbs shell am start -S -W -n "$MAIN_ACTIVITY" --ez "$SIGNED_IN_EXTRA" true >/dev/null
    require_text "$WAIT_TIMEOUT" "Routines are coming soon"
    tap_text_with_mode "Settings" nav
    require_text "$WAIT_TIMEOUT" "Default rep style" "Strength"
    assert_no_text_visible "Hypertrophy"
    capture_screenshot "$evidence_dir/settings-03-after-restart-strength.png"
    capture_dump "$evidence_dir/settings-03-after-restart-strength.xml"
    copy_datastore "$evidence_dir/settings-datastore-after-restart"
    grep -qx "STRENGTH" "$evidence_dir/settings-datastore-after-restart.strings.txt" || {
        die "DataStore lost STRENGTH after restart"
    }
    note "datastore after select sha256:  $(sha256sum "$evidence_dir/settings-datastore-after-select.preferences_pb" | cut -d' ' -f1)"
    note "datastore after restart sha256: $(sha256sum "$evidence_dir/settings-datastore-after-restart.preferences_pb" | cut -d' ' -f1)"
    note "PASS persistence: cold relaunch restored Default rep style=Strength"
    note "journey complete: evidence written to ${evidence_dir#"$ROOT"/}"
}

cmd_cleanup() {
    resolve_serial
    adbs shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
    adbs shell rm -f "$DEVICE_DUMP" >/dev/null 2>&1 || true
    local clear_output
    clear_output="$(adbs shell pm clear "$PACKAGE" 2>&1 || true)"
    if [[ "$clear_output" == *Success* ]]; then
        note "cleanup: force-stopped $PACKAGE and cleared its data on $SERIAL"
    else
        note "cleanup: force-stopped $PACKAGE on $SERIAL (pm clear: $clear_output)"
    fi
    note "cleanup leaves host evidence under verification/evidence/ untouched"
}

main() {
    local command="${1:-help}"
    if [[ $# -gt 0 ]]; then
        shift
    fi
    case "$command" in
        install) cmd_install "$@" ;;
        doctor) cmd_doctor "$@" ;;
        launch) cmd_launch "$@" ;;
        dump) cmd_dump "$@" ;;
        screenshot) cmd_screenshot "$@" ;;
        datastore) cmd_datastore "$@" ;;
        tap-text) cmd_tap_text "$@" ;;
        tap-nav) cmd_tap_nav "$@" ;;
        back) cmd_back "$@" ;;
        wait-text) cmd_wait_text "$@" ;;
        assert-no-text) cmd_assert_no_text "$@" ;;
        journey) cmd_journey "$@" ;;
        cleanup) cmd_cleanup "$@" ;;
        help | -h | --help) usage ;;
        *) die "unknown command: $command (run verify.sh help)" ;;
    esac
}

main "$@"
