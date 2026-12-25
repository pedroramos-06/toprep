#!/usr/bin/env node
// Fixture proving the data/{local,remote,sync} branch coverage gate blocks below 80%.
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const checker = resolve(dirname(fileURLToPath(import.meta.url)), 'check-coverage.mjs');
const sourcePath = 'app/src/main/java/app/toprep/data/remote/FixtureRemote.kt';
const source = `package app.toprep.data.remote

fun first(value: Int): Int =
    if (value > 0) 1 else 2
`;

const report = ({ missed, covered, includeSourceFile = true }) => `<?xml version="1.0" encoding="UTF-8"?>
<report name="fixture">
${includeSourceFile ? `  <package name="app/toprep/data/remote">
    <sourcefile name="FixtureRemote.kt">
      <line nr="3" mi="0" ci="1" mb="${missed}" cb="${covered}"/>
      <line nr="4" mi="0" ci="1"/>
    </sourcefile>
  </package>` : ''}
</report>
`;

const git = (cwd, args) =>
  spawnSync('git', args, { cwd, encoding: 'utf8' });

const setupRepo = () => {
  const dir = mkdtempSync(join(tmpdir(), 'toprep-coverage-'));
  const runGit = (args) => {
    const result = git(dir, args);
    if (result.status !== 0) throw new Error(result.stderr || `git ${args.join(' ')} failed`);
    return result;
  };
  runGit(['init', '-q', '--initial-branch=main']);
  writeFileSync(join(dir, 'README.md'), '# fixture\n');
  runGit(['add', '-A']);
  runGit([
    '-c', 'user.name=Fixture',
    '-c', 'user.email=fixture@example.invalid',
    '-c', 'commit.gpgsign=false',
    '-c', 'core.hooksPath=/dev/null',
    'commit', '-q', '-m', 'base',
  ]);
  runGit(['checkout', '-q', '-b', 'feature']);
  const target = join(dir, sourcePath);
  mkdirSync(dirname(target), { recursive: true });
  writeFileSync(target, source);
  runGit(['add', '-A']);
  runGit([
    '-c', 'user.name=Fixture',
    '-c', 'user.email=fixture@example.invalid',
    '-c', 'commit.gpgsign=false',
    '-c', 'core.hooksPath=/dev/null',
    'commit', '-q', '-m', 'feature',
  ]);
  return dir;
};

const runCase = (name, missed, covered, expectPass, includeSourceFile = true) => {
  const dir = setupRepo();
  try {
    const reportPath = join(dir, 'coverage.xml');
    writeFileSync(reportPath, report({ missed, covered, includeSourceFile }));
    const result = spawnSync(
      process.execPath,
      [checker, '--base', 'main', '--report', reportPath],
      { cwd: dir, encoding: 'utf8' },
    );
    const passed = result.status === 0;
    if (passed !== expectPass) {
      console.error(`check-coverage-fixture: ${name} failed (exit ${result.status}, expected pass=${expectPass})`);
      if (result.stdout) console.error(result.stdout.trim());
      if (result.stderr) console.error(result.stderr.trim());
      process.exit(1);
    }
    if (!expectPass) {
      const output = `${result.stdout}\n${result.stderr}`;
      if (!output.includes('FAIL') || !output.includes('data/{local,remote,sync}')) {
        console.error(`check-coverage-fixture: ${name} did not report a blocking data-branch failure`);
        console.error(output.trim());
        process.exit(1);
      }
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
};

runCase('25% data branch coverage blocks even in activation window', 3, 1, false);
runCase('80% data branch coverage passes', 1, 4, true);
runCase('changed data file missing from report fails closed', 0, 0, false, false);

console.log('check-coverage-fixture: data-branch gate blocks below 80%, missing files, and passes at 80%');
