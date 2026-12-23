#!/usr/bin/env node
// Dependency vulnerability gate: zero CVSS >= 7.0 (high/critical) findings via OSV.
// Exit 0: clean (or no dependency manifests); 1: blocking findings; 2: scanner error/incomplete report.
import { execFileSync } from 'node:child_process';

const rootArg = (() => {
  const i = process.argv.indexOf('--root');
  return i > -1 ? process.argv[i + 1] : null;
})();
const root = rootArg ?? process.cwd();

let out;
try {
  out = execFileSync(
    'osv-scanner',
    ['scan', 'source', '-r', root, '--allow-no-lockfiles', '--format', 'json'],
    { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], maxBuffer: 64 * 1024 * 1024 },
  );
} catch (e) {
  // osv-scanner exits 1 when it finds vulnerabilities; that is a report, not a scanner failure.
  if (e.status === 1 && typeof e.stdout === 'string' && e.stdout.trim()) {
    out = e.stdout;
  } else {
    console.error('check-deps: osv-scanner could not complete the scan');
    process.exit(2);
  }
}

let report;
try {
  report = JSON.parse(out);
} catch {
  console.error('check-deps: unreadable osv-scanner report');
  process.exit(2);
}
if (!Array.isArray(report?.results)) {
  console.error('check-deps: incomplete osv-scanner report');
  process.exit(2);
}

let total = 0;
let blocking = 0;
for (const result of report.results) {
  for (const pkg of result?.packages ?? []) {
    for (const group of pkg?.groups ?? []) {
      const severity = Number(group?.max_severity);
      if (!Number.isFinite(severity)) {
        console.error('check-deps: finding with unknown severity; refusing to pass');
        process.exit(2);
      }
      total += 1;
      if (severity >= 7.0) blocking += 1;
    }
  }
}

console.log(`osv-scanner: ${total} findings, ${blocking} high/critical blocking`);
process.exit(blocking ? 1 : 0);
