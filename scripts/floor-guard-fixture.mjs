#!/usr/bin/env node
// Fixture tests for floor-guard's symbol-rename assertion preservation carve-out.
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

const runFixture = (name, workingTest, expectPass) => {
  const dir = mkdtempSync(join(tmpdir(), 'toprep-floor-guard-'));
  try {
    const runGit = (args) => {
      const result = spawnSync('git', args, { cwd: dir, encoding: 'utf8' });
      if (result.status !== 0) throw new Error(result.stderr || `git ${args.join(' ')} failed`);
      return result;
    };
    runGit(['init', '-q', '--initial-branch=main']);
    const target = join(dir, testPath);
    mkdirSync(dirname(target), { recursive: true });
    writeFileSync(target, baseTest);
    runGit(['add', '-A']);
    runGit([
      '-c', 'user.name=Fixture',
      '-c', 'user.email=fixture@example.invalid',
      '-c', 'commit.gpgsign=false',
      '-c', 'core.hooksPath=/dev/null',
      'commit', '-q', '-m', 'base',
    ]);
    const baseSha = runGit(['rev-parse', 'HEAD']).stdout.trim();
    writeFileSync(target, workingTest);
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
    if (!expectPass && !`${result.stdout}\n${result.stderr}`.includes('assertion-removed')) {
      console.error(`floor-guard-fixture: ${name} did not report assertion-removed`);
      process.exit(1);
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
};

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

console.log('floor-guard-fixture: rename preservation is 1:1 and symbol-paired');
