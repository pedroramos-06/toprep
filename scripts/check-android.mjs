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
  console.error('check-android: usage: node scripts/check-android.mjs <types|lint|tests|android-lint>');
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
  console.error('check-android: Kotlin sources exist but ./gradlew is missing');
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
    console.error(`check-android: ${mode} failed (warning only during the 14-day activation window)`);
    process.exit(0);
  }
  process.exit(code === 0 ? 1 : code);
}
