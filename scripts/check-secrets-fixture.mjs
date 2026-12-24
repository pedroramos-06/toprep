#!/usr/bin/env node
// Proves the local .env allowlist in .gitleaks.toml does not hide leaks in tracked files
// and that the narrowed build/ allowlist only covers generated outputs.
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const configPath = join(repoRoot, '.gitleaks.toml');
const fakeKey = ['sb_publishable', 'Ab3dEf7hIj9kLm2nOp4qRs6tUv8wXy0zAbCdEf'].join('_');
const fakeLine = `SUPABASE_PUBLISHABLE_KEY=${fakeKey}\n`;

const runFixture = (name, files, expectLeak) => {
  const dir = mkdtempSync(join(tmpdir(), 'toprep-secrets-'));
  try {
    for (const [relativePath, content] of Object.entries(files)) {
      const target = join(dir, relativePath);
      mkdirSync(dirname(target), { recursive: true });
      writeFileSync(target, content);
    }
    const result = spawnSync(
      'gitleaks',
      ['dir', '.', '--config', configPath, '--redact', '--no-banner'],
      { cwd: dir, encoding: 'utf8' },
    );
    const caught = result.status === 1;
    if (caught !== expectLeak) {
      console.error(`check-secrets-fixture: ${name} failed (exit ${result.status}, expected leak=${expectLeak})`);
      if (result.stderr) console.error(result.stderr.trim());
      process.exit(1);
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
};

runFixture('root local .env is allowlisted', { '.env': fakeLine }, false);
runFixture('nested .env is not allowlisted', { 'nested/.env': fakeLine }, true);
runFixture('tracked file with same secret is caught', { 'leaked.properties': fakeLine }, true);
runFixture(
  'generated build output is allowlisted',
  { 'app/build/generated/source/BuildConfig.java': `// ${fakeLine}` },
  false,
);
runFixture(
  'non-generated build path is still scanned',
  { 'app/build/manual/leaked.properties': fakeLine },
  true,
);
console.log('check-secrets-fixture: allowlist scoped correctly');
