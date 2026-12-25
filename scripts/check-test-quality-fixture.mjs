#!/usr/bin/env node
// Fixture tests proving check-test-quality.mjs catches tautological test assertions.
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const checker = resolve(dirname(fileURLToPath(import.meta.url)), 'check-test-quality.mjs');
const testPath = 'app/src/test/java/app/toprep/SampleTest.kt';

const runFixture = (name, body, expectPass) => {
  const dir = mkdtempSync(join(tmpdir(), 'toprep-test-quality-'));
  try {
    const target = join(dir, testPath);
    mkdirSync(dirname(target), { recursive: true });
    writeFileSync(
      target,
      `package app.toprep\n\nclass SampleTest {\n${body}\n}\n`,
    );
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

console.log('check-test-quality-fixture: tautological assertions detected');
