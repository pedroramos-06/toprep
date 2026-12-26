#!/usr/bin/env node
// Fixture tests proving check-review-blocking.mjs catches missing and invalid references.
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const checker = resolve(dirname(fileURLToPath(import.meta.url)), 'check-review-blocking.mjs');
const testPath = 'app/src/test/java/app/toprep/SampleTest.kt';
const testSource = `package app.toprep

class SampleTest {
    @Test
    fun regressionTest() {
        assertThat(true).isTrue()
    }
}
`;
const git = (cwd, args) => spawnSync('git', args, { cwd, encoding: 'utf8' });

const runFixture = (name, buildEntry, expectPass, extraFiles = {}) => {
  const dir = mkdtempSync(join(tmpdir(), 'toprep-blocking-'));
  try {
    spawnSync('git', ['init', '-q', '--initial-branch=main'], { cwd: dir, encoding: 'utf8' });
    const target = join(dir, testPath);
    mkdirSync(dirname(target), { recursive: true });
    writeFileSync(target, testSource);
    for (const [rel, content] of Object.entries(extraFiles)) {
      const extra = join(dir, rel);
      mkdirSync(dirname(extra), { recursive: true });
      writeFileSync(extra, content);
    }
    mkdirSync(join(dir, 'tasks'), { recursive: true });
    writeFileSync(join(dir, 'tasks', 'review-blocking.md'), '# Review Blocking Findings\n\n');
    git(dir, ['add', '-A']);
    const commit = git(dir, [
      '-c', 'user.name=Fixture',
      '-c', 'user.email=fixture@example.invalid',
      '-c', 'commit.gpgsign=false',
      'commit', '-q', '-m', 'fixture base',
    ]);
    if (commit.status !== 0) throw new Error(commit.stderr);
    const sha = git(dir, ['rev-parse', 'HEAD']).stdout.trim();
    writeFileSync(
      join(dir, 'tasks', 'review-blocking.md'),
      `# Review Blocking Findings\n\n## Task #99 (fixture)\n\n- **F1 [Required] [class: correctness]** fixture finding\n${buildEntry(sha, testPath)}\n`,
    );
    const result = spawnSync(process.execPath, [checker], { cwd: dir, encoding: 'utf8' });
    const passed = result.status === 0;
    if (passed !== expectPass) {
      console.error(`check-review-blocking-fixture: ${name} failed (exit ${result.status}, expected pass=${expectPass})`);
      if (result.stdout) console.error(result.stdout.trim());
      if (result.stderr) console.error(result.stderr.trim());
      process.exit(1);
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
};

runFixture(
  'valid fixed entry passes',
  (sha, path) => `  - **Disposition:** fixed in \`${sha}\`\n  - **Regression test:** \`${path}::regressionTest\``,
  true,
);
runFixture(
  'valid addressed entry passes',
  (sha, path) => `  - **Disposition:** addressed in \`${sha}\`\n  - **Regression test:** \`${path}::regressionTest\``,
  true,
);
runFixture(
  'addressed entry missing fix commit fails',
  (sha, path) => `  - **Disposition:** addressed\n  - **Regression test:** \`${path}::regressionTest\``,
  false,
);
runFixture(
  'done entry missing regression test fails',
  (sha) => `  - **Disposition:** done in \`${sha}\``,
  false,
);
runFixture(
  'missing disposition entry is validated and fails',
  (sha, path) => `  - **Regression test:** \`${path}::regressionTest\``,
  false,
);
runFixture(
  'rejected disposition skips validation',
  () => '  - **Disposition:** rejected — not reproducible on the fixture\n  - **Decision:** No change',
  true,
);
runFixture(
  'not a finding disposition skips validation',
  () => '  - **Disposition:** not a finding — fixture premise does not hold\n  - **Decision:** No change',
  true,
);
runFixture(
  'resolved disposition mentioning invalid is still validated',
  (sha) => `  - **Disposition:** fixed in \`${sha}\` — invalid input now rejected`,
  false,
);
runFixture(
  'missing commit fails',
  (sha, path) => `  - **Disposition:** fixed\n  - **Regression test:** \`${path}::regressionTest\``,
  false,
);
runFixture(
  'nonexistent commit fails',
  (sha, path) => `  - **Disposition:** fixed in \`deadbeefdeadbeefdeadbeefdeadbeefdeadbeef\`\n  - **Regression test:** \`${path}::regressionTest\``,
  false,
);
runFixture(
  'missing regression test fails',
  (sha) => `  - **Disposition:** fixed in \`${sha}\``,
  false,
);
runFixture(
  'missing test file fails',
  (sha) => `  - **Disposition:** fixed in \`${sha}\`\n  - **Regression test:** \`app/src/test/java/app/toprep/MissingTest.kt::regressionTest\``,
  false,
);
runFixture(
  'missing test function fails',
  (sha, path) => `  - **Disposition:** fixed in \`${sha}\`\n  - **Regression test:** \`${path}::missingTest\``,
  false,
);

const verifyPath = '.agents/skills/verify-toprep/verify.sh';
const validEntry = (sha, path) =>
  `  - **Disposition:** fixed in \`${sha}\`\n  - **Regression test:** \`${path}::regressionTest\``;
const verifyScript = ({
  usage = 'assert-no-token-logs [file] Fail if the device logcat buffer (all processes since the last clear) contains token-like data.',
  logcatBody = '    adbs logcat -d > "$raw"',
  sessionBody = '    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml | python3 -c "print(1)"',
}) => `#!/usr/bin/env bash
usage() {
    cat <<'EOF'
${usage}
EOF
}

capture_logcat_token_check() {
${logcatBody}
}

capture_session_state() {
${sessionBody}
}
`;
runFixture(
  'harness logcat scope documented and session prefs piped passes',
  validEntry,
  true,
  { [verifyPath]: verifyScript({}) },
);
runFixture(
  'harness full-buffer logcat check documented as app-only fails',
  validEntry,
  false,
  { [verifyPath]: verifyScript({ usage: 'assert-no-token-logs [file] Fail if app logcat contains token-like data.' }) },
);
const filteredLogcatBody = `    pid="$(adbs shell pidof app.toprep)"
    adbs logcat -d --pid "$pid" > "$raw"`;
runFixture(
  'harness filtered logcat check with application logcat wording passes',
  validEntry,
  true,
  {
    [verifyPath]: verifyScript({
      usage: 'assert-no-token-logs [file] Fail if application logcat contains token-like data.',
      logcatBody: filteredLogcatBody,
    }),
  },
);
runFixture(
  'harness filtered logcat check with TopRep logs wording passes',
  validEntry,
  true,
  {
    [verifyPath]: verifyScript({
      usage: 'assert-no-token-logs [file] Fail if TopRep logs contain token-like data.',
      logcatBody: filteredLogcatBody,
    }),
  },
);
runFixture(
  'harness filtered logcat check with app wording and all-processes claim fails',
  validEntry,
  false,
  {
    [verifyPath]: verifyScript({
      usage:
        'assert-no-token-logs [file] Fail if app logcat across all processes contains token-like data.',
      logcatBody: filteredLogcatBody,
    }),
  },
);
runFixture(
  'harness filtered logcat check with app-scoped docs passes',
  validEntry,
  true,
  {
    [verifyPath]: verifyScript({
      usage: 'assert-no-token-logs [file] Fail if app logcat contains token-like data.',
      logcatBody: filteredLogcatBody,
    }),
  },
);
runFixture(
  'harness filtered logcat check documented as all processes fails',
  validEntry,
  false,
  { [verifyPath]: verifyScript({ logcatBody: filteredLogcatBody }) },
);
runFixture(
  'harness filtered logcat check with full-buffer SKILL doc fails',
  validEntry,
  false,
  {
    [verifyPath]: verifyScript({
      usage: 'assert-no-token-logs [file] Fail if app logcat contains token-like data.',
      logcatBody: filteredLogcatBody,
    }),
    '.agents/skills/verify-toprep/SKILL.md':
      'assert-no-token-logs scans the device logcat buffer (all processes since the last clear) for token-like data.\n',
  },
);
runFixture(
  'harness filtered logcat check with app-scoped SKILL doc passes',
  validEntry,
  true,
  {
    [verifyPath]: verifyScript({
      usage: 'assert-no-token-logs [file] Fail if app logcat contains token-like data.',
      logcatBody: filteredLogcatBody,
    }),
    '.agents/skills/verify-toprep/SKILL.md':
      'assert-no-token-logs scans app logcat for token-like data.\n',
  },
);
runFixture(
  'harness raw session prefs temp file without trap fails',
  validEntry,
  false,
  {
    [verifyPath]: verifyScript({
      sessionBody: `    raw="$(temp_file)"
    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml > "$raw"
    python3 - "$raw" > "$out" <<'PY'
print(1)
PY
    rm -f "$raw"`,
    }),
  },
);
runFixture(
  'harness raw session prefs renamed mktemp without trap fails',
  validEntry,
  false,
  {
    [verifyPath]: verifyScript({
      sessionBody: `    tmp="$(mktemp)"
    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml > "$tmp"
    python3 -c "print(open('$tmp').read())"
    rm -f "$tmp"`,
    }),
  },
);
runFixture(
  'harness raw session prefs redirect without temp helper fails',
  validEntry,
  false,
  {
    [verifyPath]: verifyScript({
      sessionBody: `    prefs="$HOME/prefs.xml"
    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml > "$prefs"`,
    }),
  },
);
runFixture(
  'harness raw session prefs dev-null redirect with 2>&1 passes',
  validEntry,
  true,
  {
    [verifyPath]: verifyScript({
      sessionBody: `    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml >/dev/null 2>&1`,
    }),
  },
);
runFixture(
  'harness raw session prefs real redirect with 2>&1 fails',
  validEntry,
  false,
  {
    [verifyPath]: verifyScript({
      sessionBody: `    prefs="$HOME/prefs.xml"
    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml > "$prefs" 2>&1`,
    }),
  },
);
runFixture(
  'harness raw session prefs bash &>>/dev/null redirect passes',
  validEntry,
  true,
  {
    [verifyPath]: verifyScript({
      sessionBody: `    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml &>>/dev/null`,
    }),
  },
);
runFixture(
  'harness raw session prefs bash &>/dev/null redirect passes',
  validEntry,
  true,
  {
    [verifyPath]: verifyScript({
      sessionBody: `    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml &>/dev/null`,
    }),
  },
);
runFixture(
  'harness raw session prefs mktemp redirect with or-fallback fails',
  validEntry,
  false,
  {
    [verifyPath]: verifyScript({
      sessionBody: `    raw="$(mktemp)"
    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml > "$raw" || die "read failed"`,
    }),
  },
);
runFixture(
  'harness raw session prefs line-continued redirect without helper fails',
  validEntry,
  false,
  {
    [verifyPath]: verifyScript({
      sessionBody: `    prefs="$HOME/prefs.xml"
    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml \\
        > "$prefs"`,
    }),
  },
);
runFixture(
  'harness raw session prefs temp file with trap passes',
  validEntry,
  true,
  {
    [verifyPath]: verifyScript({
      sessionBody: `    tmp="$(mktemp)"
    trap 'rm -f "$tmp"' EXIT
    adbs exec-out run-as app.toprep cat shared_prefs/app.toprep_preferences.xml > "$tmp"
    python3 -c "print(1)"`,
    }),
  },
);

console.log('check-review-blocking-fixture: reference and harness invariants validated');
