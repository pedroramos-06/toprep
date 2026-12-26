#!/usr/bin/env bash
# Live-app verification harness for TopRep on a physical Android device.
# Usage: .agents/skills/verify-toprep/verify.sh <command> [args]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
APK_META="$ROOT/app/build/outputs/apk/debug/output-metadata.json"
PACKAGE="app.toprep"
MAIN_ACTIVITY="$PACKAGE/.MainActivity"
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
  launch [--restored]         Cold-launch the app; wait for the sign-in screen, or with
                              --restored wait for the signed-in shell from a stored session.
  dump <output.xml>           Save the current UI hierarchy XML to a host file.
  screenshot <output.png>     Save a PNG screenshot to a host file.
  datastore <path-prefix>     Copy the settings DataStore and its strings to host files.
  session-state <output.txt>  Write token-free Supabase session metadata to a host file.
  assert-no-token-logs [file] Fail if the device logcat buffer (all processes since the
                              last clear) contains token-like data (values redacted).
  tap-text <exact text>       Tap the last visible node with that exact text.
  tap-nav <exact label>       Tap the bottom-navigation node with that exact label.
  back                        Press the Android Back key.
  wait-text [seconds] <text> [<text> ...]
                              Wait until every given text is visible.
  wait-any-text [seconds] <text> [<text> ...]
                              Wait until at least one given text is visible.
  assert-no-text <text>       Fail if the text is visible.
  journey sign-in [dir]       Run real Google sign-in through onboarding to the shell.
  journey settings [dir]      Run the settings persistence journey through real sign-in.
  cleanup                     Force-stop the app, clear its data and session, remove device scratch.
  help                        Show this usage text.

Environment:
  ADB             Path to adb (defaults to PATH or sdk.dir/platform-tools/adb).
  ANDROID_SERIAL  Device serial when more than one authorized device is attached.
  VERIFY_WAIT_TIMEOUT  Default wait timeout in seconds (default 20).
  VERIFY_SIGNIN_TIMEOUT  Seconds to wait for manual Google sign-in (default 120).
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

wait_any_text() {
    local timeout="$1"
    shift
    local -a wanted=("$@")
    local deadline=$((SECONDS + timeout))
    local tmp
    tmp="$(temp_file)"
    while true; do
        if dump_ui "$tmp"; then
            local text
            for text in "${wanted[@]}"; do
                if text_center "$tmp" "$text" any >/dev/null 2>&1; then
                    rm -f "$tmp"
                    return 0
                fi
            done
        fi
        if (( SECONDS >= deadline )); then
            rm -f "$tmp"
            return 1
        fi
        sleep 0.4
    done
}

text_is_visible() {
    local wanted="$1"
    local tmp
    tmp="$(temp_file)"
    if ! dump_ui "$tmp"; then
        rm -f "$tmp"
        return 1
    fi
    if text_center "$tmp" "$wanted" any >/dev/null 2>&1; then
        rm -f "$tmp"
        return 0
    fi
    rm -f "$tmp"
    return 1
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

# Writes token-free Supabase session metadata from the app's shared preferences.
# The raw session XML is streamed directly into Python; it is never written to a
# host file, printed, or copied to host evidence.
capture_session_state() {
    local out="$1"
    mkdir -p "$(dirname "$out")"
    local script
    script="$(cat <<'PY'
import json
import sys
import xml.etree.ElementTree as ET

raw = sys.stdin.read()
if not raw.strip():
    print("supabase session present: false")
    sys.exit(0)
try:
    root = ET.fromstring(raw)
except Exception:
    print("session preferences parse: failed")
    print("supabase session present: false")
    sys.exit(0)

sessions = []
for node in root.findall("string"):
    name = node.get("name") or ""
    if name == "session" or name.endswith("-session"):
        sessions.append(node.text or "")

if not sessions:
    print("supabase session present: false")
    sys.exit(0)

for value in sessions:
    print("supabase session present: true")
    try:
        data = json.loads(value)
    except Exception:
        print("session JSON parse: failed")
        continue
    if not isinstance(data, dict):
        print("session JSON parse: failed")
        continue
    user = data.get("user")
    user_id = user.get("id") if isinstance(user, dict) else None
    print(f"user id: {user_id if isinstance(user_id, str) and user_id else '(absent)'}")
    for field in ("access_token", "refresh_token"):
        token = data.get(field)
        print(f"{field}: {'present (redacted)' if isinstance(token, str) and token else 'absent'}")
    print(f"expires_at: {'present' if data.get('expires_at') is not None else 'absent'}")
PY
)"
    if adbs shell run-as "$PACKAGE" test -f shared_prefs/app.toprep_preferences.xml >/dev/null 2>&1 &&
        adbs exec-out run-as "$PACKAGE" cat shared_prefs/app.toprep_preferences.xml 2>/dev/null |
            python3 -c "$script" > "$out"; then
        :
    else
        printf 'supabase session present: false\n' > "$out"
    fi
    note "session state saved: ${out#"$ROOT"/}"
    cat "$out"
}

# Scans the device logcat buffer (all processes since the last clear) for token-like data and
# prints only counts/categories, never the matched text.
capture_logcat_token_check() {
    local out="$1"
    mkdir -p "$(dirname "$out")"
    local raw
    raw="$(temp_file)"
    if ! adbs logcat -d > "$raw"; then
        printf 'logcat capture failed: token check did not run\n' > "$out"
        rm -f "$raw"
        note "logcat token check failed: ${out#"$ROOT"/}"
        die "could not capture logcat for token check"
    fi
    if [[ ! -r "$raw" || ! -s "$raw" ]]; then
        printf 'logcat capture empty: cannot verify token-free logs\n' > "$out"
        rm -f "$raw"
        note "logcat token check failed: ${out#"$ROOT"/}"
        die "logcat capture is missing or empty; cannot verify token-free logs"
    fi
    local token_status=0
    if python3 - "$raw" "$out" <<'PY'
import re
import sys

src, dst = sys.argv[1], sys.argv[2]
try:
    with open(src, encoding="utf-8", errors="replace") as handle:
        lines = handle.read().splitlines()
except OSError as exc:
    with open(dst, "w", encoding="utf-8") as out_handle:
        out_handle.write(f"logcat capture read failed: {exc}\n")
        out_handle.write("token matches: unknown\n")
    sys.exit(2)

jwt_re = re.compile(r"eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}")
key_re = re.compile(r"\b(access_token|refresh_token|id_token|provider_token|provider_refresh_token)\b", re.I)
matches = []
for number, line in enumerate(lines, 1):
    categories = []
    if jwt_re.search(line):
        categories.append("jwt-like token")
    if key_re.search(line):
        categories.append("token key name")
    if categories:
        matches.append((number, categories))

try:
    with open(dst, "w", encoding="utf-8") as out_handle:
        out_handle.write(f"logcat lines scanned: {len(lines)}\n")
        out_handle.write(f"token matches: {len(matches)}\n")
        for number, categories in matches[:20]:
            out_handle.write(f"line {number}: {', '.join(categories)}\n")
except OSError as exc:
    print(f"logcat check output write failed: {exc}", file=sys.stderr)
    sys.exit(2)
sys.exit(1 if matches else 0)
PY
    then
        token_status=0
    else
        token_status=$?
    fi
    rm -f "$raw"
    note "logcat token check saved: ${out#"$ROOT"/}"
    if [[ -f "$out" ]]; then
        cat "$out"
    fi
    if [[ $token_status -eq 2 ]]; then
        die "could not read captured logcat for token check (see ${out#"$ROOT"/})"
    fi
    if [[ $token_status -ne 0 ]]; then
        die "token-like data found in logcat (values redacted; see ${out#"$ROOT"/})"
    fi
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
    local mode="signed-out"
    while [[ $# -gt 0 ]]; do
        case "$1" in
            --restored) mode="restored" ;;
            *) die "usage: verify.sh launch [--restored]" ;;
        esac
        shift
    done
    resolve_serial
    note "cold-launching $MAIN_ACTIVITY"
    adbs shell am start -S -W -n "$MAIN_ACTIVITY" >/dev/null
    if [[ "$mode" == "restored" ]]; then
        require_text "$WAIT_TIMEOUT" "Routines are coming soon" "Routines" "History" "Exercises" "Settings"
        assert_no_text_visible "Continue with Google"
        note "ready: signed-in shell restored from the stored session"
    else
        require_text "$WAIT_TIMEOUT" "Continue with Google" "Sign in with Google to keep your lifts and progress in sync across devices."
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

cmd_session_state() {
    [[ $# -eq 1 ]] || die "usage: verify.sh session-state <output.txt>"
    resolve_serial
    capture_session_state "$1"
}

cmd_assert_no_token_logs() {
    [[ $# -le 1 ]] || die "usage: verify.sh assert-no-token-logs [output.txt]"
    resolve_serial
    if [[ $# -eq 1 ]]; then
        capture_logcat_token_check "$1"
    else
        local tmp
        tmp="$(temp_file)"
        capture_logcat_token_check "$tmp"
        rm -f "$tmp"
    fi
}

cmd_wait_any_text() {
    local timeout="$WAIT_TIMEOUT"
    if [[ $# -ge 1 && "$1" =~ ^[0-9]+$ ]]; then
        timeout="$1"
        shift
    fi
    [[ $# -ge 1 ]] || die "usage: verify.sh wait-any-text [seconds] <text> [<text> ...]"
    resolve_serial
    if ! wait_any_text "$timeout" "$@"; then
        die "timed out after ${timeout}s waiting for any of: $*"
    fi
    note "visible (any): $*"
}

cmd_journey() {
    local journey="${1:-}"
    case "$journey" in
        sign-in | settings) ;;
        *) die "usage: verify.sh journey <sign-in|settings> [evidence-dir]" ;;
    esac
    shift
    local stamp default_dir
    stamp="$(date -u +%Y%m%dT%H%M%SZ)"
    default_dir="$EVIDENCE_ROOT/foundation/settings-run-$stamp"
    if [[ "$journey" == "sign-in" ]]; then
        default_dir="$EVIDENCE_ROOT/identity/sign-in-run-$stamp"
    fi
    local evidence_dir="${1:-$default_dir}"
    resolve_serial
    mkdir -p "$evidence_dir"
    # Pipeline through tee so the shell waits for tee to reach EOF and flush
    # journey.txt before the script exits (pipefail preserves the journey status).
    if [[ "$journey" == "sign-in" ]]; then
        run_sign_in_journey "$evidence_dir" 2>&1 | tee "$evidence_dir/journey-sign-in.txt"
    else
        run_settings_journey "$evidence_dir" 2>&1 | tee "$evidence_dir/journey.txt"
    fi
}

sign_in_to_shell() {
    local onboarding_capture_prefix="${1:-}"
    local signin_timeout="${VERIFY_SIGNIN_TIMEOUT:-120}"
    tap_text_with_mode "Continue with Google" any
    if ! wait_any_text "$signin_timeout" "Choose your rep style" "Routines are coming soon"; then
        die "timed out after ${signin_timeout}s waiting for onboarding or the signed-in shell; complete Google sign-in on the device"
    fi
    if text_is_visible "Choose your rep style"; then
        note "first sign-in onboarding rendered"
        require_text "$WAIT_TIMEOUT" "Choose your rep style" "Strength" "Hypertrophy" "Endurance" "Continue"
        assert_no_text_visible "Routines are coming soon"
        if [[ -n "$onboarding_capture_prefix" ]]; then
            capture_screenshot "${onboarding_capture_prefix}.png"
            capture_dump "${onboarding_capture_prefix}.xml"
        fi
        tap_text_with_mode "Continue" any
        require_text "$WAIT_TIMEOUT" "Routines are coming soon" "Routines" "History" "Exercises" "Settings"
        note "PASS onboarding complete: signed-in shell reached"
    else
        note "returning signed-in user skipped onboarding"
    fi
    require_text "$WAIT_TIMEOUT" "Routines are coming soon" "Routines" "History" "Exercises" "Settings"
}

force_stop_and_confirm_dead() {
    adbs shell am force-stop "$PACKAGE" >/dev/null
    local pid
    if ! pid="$(wait_process_gone 10)"; then
        if [[ -z "$pid" ]]; then
            die "could not confirm app process death after force-stop"
        fi
        die "app process still running after force-stop: $pid"
    fi
}

run_sign_in_journey() {
    local evidence_dir="$1"

    cmd_doctor
    note "journey: sign in and reach the app"
    note "device: $(device_model), Android $(device_release) (API $(device_sdk)), serial $SERIAL"
    note "evidence: ${evidence_dir#"$ROOT"/}"
    note "prerequisite: complete the Google account chooser on the device when it opens"

    note "step 1/8: clear app data so the journey starts signed out"
    local clear_output
    clear_output="$(adbs shell pm clear "$PACKAGE" 2>&1 || true)"
    [[ "$clear_output" == *Success* ]] || die "pm clear failed: $clear_output"
    adbs logcat -c >/dev/null 2>&1 || true
    note "app data cleared on $SERIAL and logcat cleared"

    note "step 2/8: cold launch -> signed-out sign-in screen"
    adbs shell am start -S -W -n "$MAIN_ACTIVITY" >/dev/null
    require_text "$WAIT_TIMEOUT" "TopRep" "Sign in with Google to keep your lifts and progress in sync across devices." "Continue with Google" "Privacy Policy" "Terms"
    assert_no_text_visible "Routines are coming soon"
    local label
    for label in "Routines" "History" "Exercises" "Settings"; do
        assert_no_text_visible "$label"
    done
    capture_screenshot "$evidence_dir/sign-in-01-launch.png"
    capture_dump "$evidence_dir/sign-in-01-launch.xml"
    note "PASS signed-out entry: sign-in screen visible with no signed-in destinations"

    note "step 3/8: tap Continue with Google and complete the Google account chooser on the device"
    sign_in_to_shell "$evidence_dir/sign-in-02-onboarding"

    note "step 5/8: capture signed-in shell"
    require_text "$WAIT_TIMEOUT" "Routines are coming soon" "Routines" "History" "Exercises" "Settings"
    capture_screenshot "$evidence_dir/sign-in-03-shell.png"
    capture_dump "$evidence_dir/sign-in-03-shell.xml"
    note "PASS signed-in shell: Routines placeholder and four bottom-navigation labels visible"

    note "step 6/8: capture session-state evidence (no tokens printed)"
    capture_session_state "$evidence_dir/sign-in-session-state.txt"
    grep -qx "supabase session present: true" "$evidence_dir/sign-in-session-state.txt" || {
        die "no Supabase session stored after sign-in"
    }
    grep -qx "access_token: present (redacted)" "$evidence_dir/sign-in-session-state.txt" || {
        die "stored Supabase session has no access token after sign-in"
    }
    note "PASS session state: stored Supabase session present with redacted token flags"

    note "step 7/8: cold relaunch restores the signed-in session"
    force_stop_and_confirm_dead
    adbs shell am start -S -W -n "$MAIN_ACTIVITY" >/dev/null
    require_text "$WAIT_TIMEOUT" "Routines are coming soon" "Routines" "History" "Exercises" "Settings"
    assert_no_text_visible "Continue with Google"
    capture_screenshot "$evidence_dir/sign-in-04-restored-session.png"
    capture_dump "$evidence_dir/sign-in-04-restored-session.xml"
    note "PASS session restore: cold relaunch opened the signed-in shell without the sign-in screen"

    note "step 8/8: check device logcat buffer for token leaks (all processes; values redacted)"
    capture_logcat_token_check "$evidence_dir/sign-in-logcat-token-check.txt"
    note "PASS logcat token check: no token-like data in device logcat buffer"
    note "journey complete: evidence written to ${evidence_dir#"$ROOT"/}"
}

run_settings_journey() {
    local evidence_dir="$1"

    cmd_doctor
    note "journey: settings persistence through real sign-in"
    note "device: $(device_model), Android $(device_release) (API $(device_sdk)), serial $SERIAL"
    note "evidence: ${evidence_dir#"$ROOT"/}"
    note "prerequisite: complete the Google account chooser on the device when it opens"

    note "step 1/8: clear app data so settings start from defaults"
    local clear_output
    clear_output="$(adbs shell pm clear "$PACKAGE" 2>&1 || true)"
    [[ "$clear_output" == *Success* ]] || die "pm clear failed: $clear_output"
    note "app data cleared on $SERIAL"

    note "step 2/8: cold launch -> signed-out sign-in screen"
    adbs shell am start -S -W -n "$MAIN_ACTIVITY" >/dev/null
    require_text "$WAIT_TIMEOUT" "Continue with Google" "Sign in with Google to keep your lifts and progress in sync across devices."
    assert_no_text_visible "Routines are coming soon"
    capture_screenshot "$evidence_dir/signed-out-entry.png"
    capture_dump "$evidence_dir/signed-out-entry.xml"
    note "PASS signed-out entry: sign-in screen visible and no signed-in placeholder"

    note "step 3/8: tap Continue with Google and complete the Google account chooser on the device"
    sign_in_to_shell
    capture_screenshot "$evidence_dir/shell-routines.png"
    capture_dump "$evidence_dir/shell-routines.xml"
    note "PASS signed-in shell: Routines placeholder and four bottom-navigation labels visible"

    note "step 4/8: navigate to Settings -> defaults visible"
    tap_text_with_mode "Settings" nav
    require_text "$WAIT_TIMEOUT" "Default rep style" "Hypertrophy" "Weight unit" "kg"
    capture_screenshot "$evidence_dir/settings-01-default-hypertrophy.png"
    capture_dump "$evidence_dir/settings-01-default-hypertrophy.xml"
    note "PASS settings defaults: Default rep style=Hypertrophy and fixed Weight unit=kg"

    note "step 5/8: select Strength and inspect DataStore"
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

    note "step 6/8: force-stop the process and confirm it is gone"
    force_stop_and_confirm_dead
    note "PASS process death: pidof $PACKAGE returned nothing"

    note "step 7/8: cold relaunch -> session restored and settings persisted"
    adbs shell am start -S -W -n "$MAIN_ACTIVITY" >/dev/null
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

    note "step 8/8: capture session-state evidence (no tokens printed)"
    capture_session_state "$evidence_dir/settings-session-state.txt"
    grep -qx "supabase session present: true" "$evidence_dir/settings-session-state.txt" || {
        die "no Supabase session stored after restart"
    }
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
        wait-any-text) cmd_wait_any_text "$@" ;;
        assert-no-text) cmd_assert_no_text "$@" ;;
        session-state) cmd_session_state "$@" ;;
        assert-no-token-logs) cmd_assert_no_token_logs "$@" ;;
        journey) cmd_journey "$@" ;;
        cleanup) cmd_cleanup "$@" ;;
        help | -h | --help) usage ;;
        *) die "unknown command: $command (run verify.sh help)" ;;
    esac
}

main "$@"
