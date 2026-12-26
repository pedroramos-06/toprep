#!/usr/bin/env node
// Fixture tests proving check-test-quality.mjs catches tautological test assertions.
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const checker = resolve(dirname(fileURLToPath(import.meta.url)), 'check-test-quality.mjs');
const testPath = 'app/src/test/java/app/toprep/SampleTest.kt';

const runFilesFixture = (name, filesMap, expectPass) => {
  const dir = mkdtempSync(join(tmpdir(), 'toprep-test-quality-'));
  try {
    for (const [relPath, content] of Object.entries(filesMap)) {
      const target = join(dir, relPath);
      mkdirSync(dirname(target), { recursive: true });
      writeFileSync(target, content);
    }
    const result = spawnSync(process.execPath, [checker, '--root', dir], { encoding: 'utf8' });
    const passed = result.status === 0;
    if (passed !== expectPass) {
      console.error(`check-test-quality-fixture: ${name} failed (exit ${result.status}, expected pass=${expectPass})`);
      if (result.stdout) console.error(result.stdout.trim());
      if (result.stderr) console.error(result.stderr.trim());
      process.exit(1);
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
};

const runFileFixture = (name, relPath, content, expectPass) =>
  runFilesFixture(name, { [relPath]: content }, expectPass);

const runFixture = (name, body, expectPass) =>
  runFileFixture(
    name,
    testPath,
    `package app.toprep\n\nclass SampleTest {\n${body}\n}\n`,
    expectPass,
  );

runFixture(
  'observable value toString check passes',
  `    fun check() {
        val notice = repository.notices.first()
        assertThat(notice.toString()).doesNotContain("secret")
    }`,
  true,
);
runFixture(
  'constant local toString assertion fails',
  `    fun check() {
        val notice = AuthNotice.SessionExpired
        assertThat(notice.toString()).doesNotContain("secret")
    }`,
  false,
);
runFixture(
  'transitive constant local toString assertion fails',
  `    fun check() {
        val notice = AuthNotice.SessionExpired
        val copy = notice
        assertThat(copy.toString()).doesNotContain("secret")
    }`,
  false,
);
runFixture(
  'inline constant toString assertion fails',
  `    fun check() {
        assertThat(AuthNotice.SessionExpired.toString()).doesNotContain("secret")
    }`,
  false,
);
runFixture(
  'self equality assertion fails',
  `    fun check() {
        val value = deriveValue()
        assertThat(value).isEqualTo(value)
    }`,
  false,
);
runFixture(
  'self equality via assertEquals fails',
  `    fun check() {
        val value = deriveValue()
        assertEquals(value, value)
    }`,
  false,
);
runFixture(
  'real value compared to constant passes',
  `    fun check() {
        val notice = repository.notices.first()
        assertThat(notice).isEqualTo(AuthNotice.SessionExpired)
    }`,
  true,
);
runFixture(
  'failure test asserting UI text echoed by timeout diagnostics fails',
  `    @Test
    fun failure() {
        val result = runVerify()
        assertThat(result.exitCode).isNotEqualTo(0)
        assertThat(result.output).contains("Routines are coming soon")
    }`,
  false,
);
runFixture(
  'failure test asserting timeout diagnostic passes',
  `    @Test
    fun failure() {
        val result = runVerify()
        assertThat(result.exitCode).isNotEqualTo(0)
        assertThat(result.output).contains("waiting for text: Routines are coming soon")
    }`,
  true,
);

const sqlPath = 'docs/verification/sql/Sample.sql';
runFileFixture(
  'static PASS row claiming rollback before rollback fails',
  sqlPath,
  `begin;
select check_name, 'PASS' as result
from (values
    (1, 'A1: seed ok'),
    (2, 'TRANSACTION: all probe rows rolled back')
) as checks(seq, check_name)
order by seq;
rollback;
`,
  false,
);
runFileFixture(
  'static PASS row for executed assertions passes',
  sqlPath,
  `begin;
select check_name, 'PASS' as result
from (values
    (1, 'A1: seed ok')
) as checks(seq, check_name)
order by seq;
rollback;
`,
  true,
);
runFileFixture(
  'select-into comparison without not-found guard fails',
  sqlPath,
  `do $$
declare
    v_row record;
begin
    select * into v_row from public.sync_apply('custom_exercises');
    if v_row.user_id <> '00000000-0000-4000-8000-0000000000a8'::uuid then
        raise exception 'failed: %', row_to_json(v_row);
    end if;
end $$;
`,
  false,
);
runFileFixture(
  'select-into comparison guarded by not found and is distinct from passes',
  sqlPath,
  `do $$
declare
    v_row record;
    v_count integer;
begin
    select * into v_row from public.sync_apply('custom_exercises');
    if not found or v_row.user_id is distinct from '00000000-0000-4000-8000-0000000000a8'::uuid then
        raise exception 'failed: %', row_to_json(v_row);
    end if;
    select count(*) into v_count from public.custom_exercises;
    if v_count <> 1 then
        raise exception 'count failed: %', v_count;
    end if;
end $$;
`,
  true,
);

const mainActivity = 'app/src/main/java/app/toprep/MainActivity.kt';
const mainActivityTest = 'app/src/test/java/app/toprep/MainActivityTest.kt';
runFilesFixture(
  'missing bypass regression guard fails',
  {
    [mainActivity]: 'package app.toprep\n\nclass MainActivity\n',
    [mainActivityTest]:
      'package app.toprep\n\nclass MainActivityTest {\n    @Test\n    fun shell() {}\n}\n',
  },
  false,
);
runFilesFixture(
  'bypass regression guard for split tests fails',
  {
    [mainActivity]: 'package app.toprep\n\nclass MainActivity\n',
    [mainActivityTest]: `package app.toprep

class MainActivityTest {
    @Test
    fun signedInExtra() {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra("app.toprep.verification.SIGNED_IN", true)
    }

    @Test
    fun signedOutLaunch() {
        FakeAuthState.reset(AuthState.SignedOut)
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java))
    }
}
`,
  },
  false,
);
runFilesFixture(
  'bypass regression guard for comment-only literal fails',
  {
    [mainActivity]: 'package app.toprep\n\nclass MainActivity\n',
    [mainActivityTest]: `package app.toprep

class MainActivityTest {
    @Test
    fun signedInVerificationExtraDoesNotBypassAuthGate() {
        FakeAuthState.reset(AuthState.SignedOut)
        // .putExtra("app.toprep.verification.SIGNED_IN", true)
        ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java))
    }
}
`,
  },
  false,
);
runFilesFixture(
  'bypass regression guard without scenario launch fails',
  {
    [mainActivity]: 'package app.toprep\n\nclass MainActivity\n',
    [mainActivityTest]: `package app.toprep

class MainActivityTest {
    @Test
    fun signedInVerificationExtraDoesNotBypassAuthGate() {
        FakeAuthState.reset(AuthState.SignedOut)
        val intent = Intent(context, MainActivity::class.java)
            .putExtra("app.toprep.verification.SIGNED_IN", true)
    }
}
`,
  },
  false,
);
runFilesFixture(
  'bypass regression guard passes',
  {
    [mainActivity]: 'package app.toprep\n\nclass MainActivity\n',
    [mainActivityTest]: `package app.toprep

class MainActivityTest {
    @Test
    fun signedInVerificationExtraDoesNotBypassAuthGate() {
        FakeAuthState.reset(AuthState.SignedOut)
        val intent = Intent(context, MainActivity::class.java)
            .putExtra("app.toprep.verification.SIGNED_IN", true)
        ActivityScenario.launch<MainActivity>(intent).use {
            assertThat(true).isTrue()
        }
    }
}
`,
  },
  true,
);

const sessionEvidenceTest = (
  assertions,
  fixture = '{"access_token":"fake-access-value","refresh_token":"fake-refresh-value"}',
) => `package app.toprep

class HarnessTest {
    private val prefs = """${fixture}"""

    @Test
    fun journey() {
        val sessionState = File(runDir, "session-state.txt").readText()
        assertThat(sessionState).contains("supabase session present: true")
${assertions}
    }
}
`;
runFilesFixture(
  'session-evidence test without redaction and token-absence assertions fails',
  {
    [testPath]: sessionEvidenceTest(
      '        assertThat(sessionState).contains("access_token: present (redacted)")',
    ),
  },
  false,
);
runFilesFixture(
  'session-evidence test omitting refresh_token redaction fails',
  {
    [testPath]: sessionEvidenceTest(`        assertThat(sessionState).contains("access_token: present (redacted)")
        assertThat(sessionState).doesNotContain("fake-access-value")
        assertThat(sessionState).doesNotContain("fake-refresh-value")`),
  },
  false,
);
runFilesFixture(
  'session-evidence test omitting refresh_token redaction fails even when fixture omits refresh_token',
  {
    [testPath]: sessionEvidenceTest(
      `        assertThat(sessionState).contains("access_token: present (redacted)")
        assertThat(sessionState).doesNotContain("fake-access-value")`,
      '{"access_token":"fake-access-value"}',
    ),
  },
  false,
);
runFilesFixture(
  'session-evidence test asserting redaction and fixture-token absence passes',
  {
    [testPath]: sessionEvidenceTest(`        assertThat(sessionState).contains("access_token: present (redacted)")
        assertThat(sessionState).contains("refresh_token: present (redacted)")
        assertThat(sessionState).doesNotContain("fake-access-value")
        assertThat(sessionState).doesNotContain("fake-refresh-value")`),
  },
  true,
);

const verifyScript = `#!/usr/bin/env bash
# jwt-like token
# could not read captured logcat for token check
`;
const tokenTest = (extra) => `package app.toprep

class HarnessTest {
    @Test
    fun tokenCheck() {
        val output = File(runDir, "logcat.txt").readText()
        assertThat(output).contains("token matches: 0")
${extra}
    }
}
`;
runFilesFixture(
  'missing logcat branch fixture coverage fails',
  {
    '.agents/skills/verify-toprep/verify.sh': verifyScript,
    [testPath]: tokenTest(''),
  },
  false,
);
runFilesFixture(
  'logcat branch fixture coverage passes',
  {
    '.agents/skills/verify-toprep/verify.sh': verifyScript,
    [testPath]: tokenTest(`        assertThat(output).contains("jwt-like token")
        assertThat(result.output).contains("could not read captured logcat for token check")`),
  },
  true,
);
runFilesFixture(
  'logcat branch literals only in comments fail',
  {
    '.agents/skills/verify-toprep/verify.sh': verifyScript,
    [testPath]: tokenTest(`        // jwt-like token
        // could not read captured logcat for token check`),
  },
  false,
);
runFilesFixture(
  'logcat branch literals only outside @Test blocks fail',
  {
    '.agents/skills/verify-toprep/verify.sh': verifyScript,
    [testPath]: tokenTest('').replace(
      'class HarnessTest {',
      'class HarnessTest {\n    private val labels = listOf("jwt-like token", "could not read captured logcat for token check")',
    ),
  },
  false,
);
runFilesFixture(
  'logcat branch literals only in helper after @Test fail',
  {
    '.agents/skills/verify-toprep/verify.sh': verifyScript,
    [testPath]: `package app.toprep

class HarnessTest {
    @Test
    fun tokenCheck() {
        val output = File(runDir, "logcat.txt").readText()
        assertThat(output).contains("token matches: 0")
    }

    private fun helper(): String =
        "jwt-like token + could not read captured logcat for token check"
}
`,
  },
  false,
);

const evidencePath = 'verification/evidence/identity/README.md';
runFileFixture(
  'evidence bash block with undefined variable fails',
  evidencePath,
  `# Evidence

\`\`\`bash
grep -Eic 'eyJ' "$raw"
\`\`\`
`,
  false,
);
runFileFixture(
  'policy-link evidence without command block fails',
  evidencePath,
  `# Evidence

Policy links were checked; see policy-01-privacy.png and policy-02-terms.png.
`,
  false,
);
runFileFixture(
  'policy-link evidence with reproducible commands and output passes',
  evidencePath,
  `# Evidence

\`\`\`bash
V=.agents/skills/verify-toprep/verify.sh
E=verification/evidence/identity/run
raw="$(mktemp)"
$ADB -s SERIAL logcat -d > "$raw"
$V tap-text "Privacy Policy"
$V screenshot "$E/policy-01-privacy.png"
$V back
$V tap-text "Terms"
$V screenshot "$E/policy-02-terms.png"
rm -f "$raw"
\`\`\`

\`\`\`text
policy-01-privacy.png
policy-02-terms.png
\`\`\`
`,
  true,
);

const blockingFixtureStub = [
  'harness raw session prefs dev-null redirect with 2>&1 passes',
  'harness raw session prefs real redirect with 2>&1 fails',
  'harness raw session prefs bash &>/dev/null redirect passes',
].join('\n');
const qualityFixtureStub =
  'session-evidence test omitting refresh_token redaction fails even when fixture omits refresh_token';
runFilesFixture(
  'checker fixture test-gap guard passes when required fixtures exist',
  {
    'scripts/check-review-blocking-fixture.mjs': blockingFixtureStub,
    'scripts/check-test-quality-fixture.mjs': qualityFixtureStub,
  },
  true,
);
runFilesFixture(
  'checker fixture test-gap guard fails when required fixture is missing',
  {
    'scripts/check-review-blocking-fixture.mjs': blockingFixtureStub,
    'scripts/check-test-quality-fixture.mjs': '// no fixture',
  },
  false,
);

console.log('check-test-quality-fixture: vacuous, test-gap, and evidence checks detected');
