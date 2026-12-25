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

const runFixture = (name, buildEntry, expectPass) => {
  const dir = mkdtempSync(join(tmpdir(), 'toprep-blocking-'));
  try {
    spawnSync('git', ['init', '-q', '--initial-branch=main'], { cwd: dir, encoding: 'utf8' });
    const target = join(dir, testPath);
    mkdirSync(dirname(target), { recursive: true });
    writeFileSync(target, testSource);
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

console.log('check-review-blocking-fixture: reference validation catches missing/invalid entries');
