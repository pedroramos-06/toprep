#!/usr/bin/env node
// Wrapper for the Gradle checks that activate when Kotlin sources land.
// Usage: node scripts/check-android.mjs <types|lint|tests|android-lint>
// Exit 0: passed (or deferred because there is no code yet); 1: check failed; 2: missing wrapper.
import { existsSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { execFileSync } from 'node:child_process';

const mode = process.argv[2];
const TASKS = {
  types: null, // computed from which modules exist
  lint: ['spotlessCheck'],
  tests: ['test'],
  'android-lint': ['lintDebug'],
};
if (!(mode in TASKS)) {
  console.error('check-android: FAILED — unknown check mode');
  console.error(`Where: command argument "${mode ?? ''}"`);
  console.error('Why: the wrapper only knows how to run the project Gradle gates (types, lint, tests, android-lint).');
  console.error('Fix: invoke node scripts/check-android.mjs with one of: types, lint, tests, android-lint.');
  console.error('Do not: bypass the gate or run a different command without telling the orchestrator.');
  console.error('Report to orchestrator instead when: a check seems to be missing from the wrapper.');
  process.exit(2);
}

const walkKotlin = (dir) => {
  if (!existsSync(dir)) return 0;
  let count = 0;
  for (const entry of readdirSync(dir)) {
    if (entry === 'build' || entry === '.gradle') continue;
    const p = join(dir, entry);
    let st;
    try { st = statSync(p); } catch { continue; }
    if (st.isDirectory()) count += walkKotlin(p);
    else if (/\.(kt|java)$/.test(entry)) count += 1;
  }
  return count;
};

const sourceCount = walkKotlin('app') + walkKotlin('domain');
if (sourceCount === 0) {
  console.log(`check-android: no Kotlin/Java sources yet — ${mode} deferred until scaffold`);
  process.exit(0);
}

if (!existsSync('./gradlew')) {
  console.error('check-android: FAILED — Kotlin sources exist but the Gradle wrapper is missing');
  console.error('Where: ./gradlew at the repository root');
  console.error('Why: types, formatting lint, tests, and Android Lint must run through the project Gradle wrapper so results match CI.');
  console.error('Fix: restore the Gradle wrapper (gradlew and gradle/wrapper files) from the scaffold commit, or set up the scaffold as the spec requires.');
  console.error('Do not: delete Kotlin sources, skip the check, or run an unrelated toolchain to fake a pass.');
  console.error('Report to orchestrator instead when: the scaffold or wrapper is missing/broken unexpectedly.');
  process.exit(2);
}

// Newly activated checks warn for their first 14 days (measured from the first commit that
// touched app/ or domain/) instead of blocking immediately. See CONSTRAINTS.md.
const warnWindowOpen = () => {
  try {
    const first = execFileSync('git', ['log', '--reverse', '--format=%ct', '--', 'app', 'domain'], {
      encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'],
    }).split('\n').filter(Boolean)[0];
    if (!first) return false;
    return (Date.now() / 1000 - Number(first)) < 14 * 24 * 60 * 60;
  } catch {
    return false;
  }
};

let tasks = TASKS[mode];
if (mode === 'types') {
  tasks = [];
  if (walkKotlin('domain') > 0) tasks.push(':domain:compileKotlin');
  if (walkKotlin('app') > 0) tasks.push(':app:compileDebugKotlin');
  if (tasks.length === 0) tasks = ['compileDebugKotlin'];
}

try {
  execFileSync('./gradlew', tasks, { stdio: 'inherit' });
} catch (e) {
  const code = typeof e.status === 'number' ? e.status : 2;
  if (warnWindowOpen()) {
    console.error(`check-android: WARNING — ${mode} failed (warning only during the 14-day activation window)`);
    console.error(`Where: ./gradlew ${(tasks ?? []).join(' ')} (Gradle output above)`);
    console.error('Why: newly activated checks warn for 14 days so the new behavior is visible before it blocks.');
    console.error('Fix: fix the reported compile/style/test errors now; run the relevant Gradle task directly to confirm.');
    console.error('Do not: rely on the warning window, suppress errors, or skip the check.');
    console.error('Report to orchestrator instead when: the warning window is masking a toolchain or dependency setup problem.');
    process.exit(0);
  }
  console.error(`check-android: FAILED — ${mode} check failed`);
  console.error(`Where: ./gradlew ${(tasks ?? []).join(' ')} (Gradle output above shows files and lines)`);
  console.error('Why: the compiler and Spotless are the ground truth for types and style; failures block every downstream gate.');
  console.error('Fix: fix the reported compile or formatting errors; run ./gradlew spotlessApply for safe formatting fixes when appropriate, then rerun the check.');
  console.error('Do not: add suppressions, disable checks, hand-edit generated files, or bypass the gate.');
  console.error('Report to orchestrator instead when: the failure needs a dependency or build-config change, or the toolchain/scaffold is broken.');
  process.exit(code === 0 ? 1 : code);
}
