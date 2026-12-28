#!/usr/bin/env node
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const checker = resolve(dirname(fileURLToPath(import.meta.url)), 'floor-guard.mjs');
const testPath = 'app/src/test/java/app/toprep/SampleTest.kt';

const baseTest = `package app.toprep

class SampleTest {
    private companion object {
        const val TEST_ANON_KEY = "test-anon-key"
    }

    fun checksHeader() {
        val request = fakeRequest()
        assertThat(request.headers["apikey"]).isEqualTo(TEST_ANON_KEY)
        assertThat(request.headers["apikey"]).isEqualTo(TEST_ANON_KEY)
    }
}
`;

const renameDeclaration = (body) =>
  body.replace('const val TEST_ANON_KEY = "test-anon-key"', 'const val TEST_PUBLISHABLE_KEY = "test-publishable-key"');

const writeFiles = (dir, files) => {
  for (const [relPath, content] of Object.entries(files)) {
    const target = join(dir, relPath);
    mkdirSync(dirname(target), { recursive: true });
    writeFileSync(target, content);
  }
};

const runGuardFixture = (name, baseFiles, workingFiles, expectPass, expectedRule) => {
  const dir = mkdtempSync(join(tmpdir(), 'toprep-floor-guard-'));
  try {
    const runGit = (args) => {
      const result = spawnSync('git', args, { cwd: dir, encoding: 'utf8' });
      if (result.status !== 0) throw new Error(result.stderr || `git ${args.join(' ')} failed`);
      return result;
    };
    runGit(['init', '-q', '--initial-branch=main']);
    writeFiles(dir, baseFiles);
    runGit(['add', '-A']);
    runGit([
      '-c', 'user.name=Fixture',
      '-c', 'user.email=fixture@example.invalid',
      '-c', 'commit.gpgsign=false',
      '-c', 'core.hooksPath=/dev/null',
      'commit', '-q', '-m', 'base',
    ]);
    const baseSha = runGit(['rev-parse', 'HEAD']).stdout.trim();
    writeFiles(dir, workingFiles);
    const result = spawnSync(process.execPath, [checker, '--base', baseSha], {
      cwd: dir,
      encoding: 'utf8',
    });
    const passed = result.status === 0;
    if (passed !== expectPass) {
      console.error(`floor-guard-fixture: ${name} failed (exit ${result.status}, expected pass=${expectPass})`);
      if (result.stdout) console.error(result.stdout.trim());
      if (result.stderr) console.error(result.stderr.trim());
      process.exit(1);
    }
    const output = `${result.stdout}\n${result.stderr}`;
    if (!expectPass && expectedRule && !output.includes(expectedRule)) {
      console.error(`floor-guard-fixture: ${name} did not report ${expectedRule}`);
      process.exit(1);
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
};

const runFixture = (name, workingTest, expectPass) =>
  runGuardFixture(
    name,
    { [testPath]: baseTest },
    { [testPath]: workingTest },
    expectPass,
    'assertion-removed',
  );

const runConstraintsFixture = (name, baseConstraints, workingConstraints, expectPass, expectedRule) =>
  runGuardFixture(
    name,
    { 'CONSTRAINTS.md': baseConstraints },
    { 'CONSTRAINTS.md': workingConstraints },
    expectPass,
    expectedRule,
  );

const trueRename = renameDeclaration(baseTest)
  .replaceAll('isEqualTo(TEST_ANON_KEY)', 'isEqualTo(TEST_PUBLISHABLE_KEY)');

runFixture('true constant rename preserves both assertions', trueRename, true);

const deletedSecondAssertion = renameDeclaration(baseTest)
  .replace('assertThat(request.headers["apikey"]).isEqualTo(TEST_ANON_KEY)', 'assertThat(request.headers["apikey"]).isEqualTo(TEST_PUBLISHABLE_KEY)')
  .replace('        assertThat(request.headers["apikey"]).isEqualTo(TEST_ANON_KEY)\n', '');

runFixture('deleting one of two identical-skeleton assertions fails', deletedSecondAssertion, false);

const swappedUnrelatedSymbol = renameDeclaration(baseTest)
  .replace(
    'const val TEST_PUBLISHABLE_KEY = "test-publishable-key"',
    'const val TEST_PUBLISHABLE_KEY = "test-publishable-key"\n        const val UNRELATED_SYMBOL = "unrelated"',
  )
  .replace(
    'assertThat(request.headers["apikey"]).isEqualTo(TEST_ANON_KEY)',
    'assertThat(request.headers["apikey"]).isEqualTo(UNRELATED_SYMBOL)',
  )
  .replace(
    'assertThat(request.headers["apikey"]).isEqualTo(TEST_ANON_KEY)',
    'assertThat(request.headers["apikey"]).isEqualTo(TEST_PUBLISHABLE_KEY)',
  );

runFixture('swapping an assertion to an unrelated declared symbol fails', swappedUnrelatedSymbol, false);

const swappedUnrelatedDistinctSkeleton = renameDeclaration(baseTest)
  .replace(
    'const val TEST_PUBLISHABLE_KEY = "test-publishable-key"',
    'const val TEST_PUBLISHABLE_KEY = "test-publishable-key"\n        const val UNRELATED_SYMBOL = computeUnrelated()',
  )
  .replace(
    'assertThat(request.headers["apikey"]).isEqualTo(TEST_ANON_KEY)',
    'assertThat(request.headers["apikey"]).isEqualTo(UNRELATED_SYMBOL)',
  )
  .replace(
    'assertThat(request.headers["apikey"]).isEqualTo(TEST_ANON_KEY)',
    'assertThat(request.headers["apikey"]).isEqualTo(TEST_PUBLISHABLE_KEY)',
  );

runFixture(
  'swapping to an unrelated declared symbol with a different declaration shape fails',
  swappedUnrelatedDistinctSkeleton,
  false,
);

const removedAssertionWithoutRename = baseTest.replace(
  '        assertThat(request.headers["apikey"]).isEqualTo(TEST_ANON_KEY)\n',
  '',
);

runFixture('ordinary assertion deletion still fails', removedAssertionWithoutRename, false);

const constraintsWith = (line) => `# Constraints\n\n${line}\n`;

runConstraintsFixture(
  'loosened minimum threshold fails',
  constraintsWith('- Coverage floor: changed lines >= 80%.'),
  constraintsWith('- Coverage floor: changed lines >= 70%.'),
  false,
  'threshold-loosened',
);

runConstraintsFixture(
  'tightened minimum threshold passes',
  constraintsWith('- Coverage floor: changed lines >= 70%.'),
  constraintsWith('- Coverage floor: changed lines >= 80%.'),
  true,
);

runConstraintsFixture(
  'loosened maximum threshold fails',
  constraintsWith('- Warning limit: at most 3 warnings.'),
  constraintsWith('- Warning limit: at most 5 warnings.'),
  false,
  'threshold-loosened',
);

runConstraintsFixture(
  'ambiguous threshold change fails',
  constraintsWith('- Coverage floor: 80% changed lines.'),
  constraintsWith('- Coverage floor: 70% changed lines.'),
  false,
  'threshold-changed',
);

runConstraintsFixture(
  'removed threshold fails',
  constraintsWith('- Coverage floor: changed lines >= 80%.'),
  constraintsWith('- Coverage floor: changed lines reviewed by owner.'),
  false,
  'threshold-removed',
);

runConstraintsFixture(
  'number added elsewhere keeps threshold pairing',
  constraintsWith('- Coverage floor: changed lines >= 80%.'),
  constraintsWith('- Coverage floor: 2 reviewers approve; changed lines >= 80%.'),
  true,
);

console.log('floor-guard-fixture: rename preservation is 1:1 and symbol-paired');
console.log('floor-guard-fixture: threshold direction rules are enforced');
