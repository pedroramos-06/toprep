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
    console.error('check-deps: FAILED — osv-scanner could not complete the scan');
    console.error(`Where: dependency scan under ${root}`);
    console.error('Why: the dependency gate fails closed when the external vulnerability database scan cannot run.');
    console.error('Fix: make sure osv-scanner is installed and can reach its database, then rerun npm run check:deps.');
    console.error('Do not: bypass the scan or edit dependency metadata to hide findings.');
    console.error('Report to orchestrator instead when: osv-scanner is unavailable, offline, or keeps erroring.');
    process.exit(2);
  }
}

let report;
try {
  report = JSON.parse(out);
} catch {
  console.error('check-deps: FAILED — unreadable osv-scanner report');
  console.error('Where: osv-scanner JSON output');
  console.error('Why: the dependency gate cannot verify vulnerability severity from an unreadable report and fails closed.');
  console.error('Fix: rerun osv-scanner and make sure the JSON report is complete and not truncated.');
  console.error('Do not: bypass the dependency gate or fabricate a report.');
  console.error('Report to orchestrator instead when: the scanner output stays unreadable after a rerun.');
  process.exit(2);
}
if (!Array.isArray(report?.results)) {
  console.error('check-deps: FAILED — incomplete osv-scanner report');
  console.error('Where: osv-scanner JSON output (missing results array)');
  console.error('Why: an incomplete report cannot prove there are no high/critical vulnerabilities, so the gate fails closed.');
  console.error('Fix: rerun the scan with the current osv-scanner version and verify it completes.');
  console.error('Do not: bypass the gate or hand-edit the report.');
  console.error('Report to orchestrator instead when: the scanner keeps producing incomplete reports.');
  process.exit(2);
}

let total = 0;
let blocking = 0;
const blockingFindings = [];
for (const result of report.results) {
  for (const pkg of result?.packages ?? []) {
    for (const group of pkg?.groups ?? []) {
      const severity = Number(group?.max_severity);
      if (!Number.isFinite(severity)) {
        console.error('check-deps: FAILED — finding with unknown severity; refusing to pass');
        console.error(`Where: ${result?.source?.path ?? 'dependency manifest'}`);
        console.error('Why: an unknown severity cannot be compared with the CVSS >= 7.0 bar, so the gate fails closed.');
        console.error('Fix: update osv-scanner and rerun so severities are reported correctly.');
        console.error('Do not: ignore the finding or bypass the gate.');
        console.error('Report to orchestrator instead when: the scanner version/report shape needs an update.');
        process.exit(2);
      }
      total += 1;
      if (severity >= 7.0) {
        blocking += 1;
        const ids = Array.isArray(group?.ids) && group.ids.length ? group.ids.join(', ') : 'unknown advisory';
        const name = pkg?.package?.name ?? 'unknown package';
        const version = pkg?.package?.version ? `@${pkg.package.version}` : '';
        blockingFindings.push(`${result?.source?.path ?? 'manifest'}: ${name}${version} — ${ids} (max CVSS ${severity})`);
      }
    }
  }
}

console.log(`osv-scanner: ${total} findings, ${blocking} high/critical blocking`);
if (blocking) {
  console.error(`check-deps: FAILED — ${blocking} high/critical dependency vulnerability finding(s) (CVSS >= 7.0)`);
  console.error('Where:');
  for (const finding of blockingFindings) console.error(`  - ${finding}`);
  console.error('Why: high and critical dependency vulnerabilities are actionable supply-chain risk and block review/CI.');
  console.error('Fix: upgrade or remove the affected dependency, or pin a fixed version in the dependency manifest, then rerun check:deps.');
  console.error('Do not: ignore or allowlist the finding, suppress the scanner, or lower the CVSS threshold.');
  console.error('Report to orchestrator instead when: the dependency update needs approval, no fixed version exists, or the finding looks like a false positive.');
}
process.exit(blocking ? 1 : 0);
