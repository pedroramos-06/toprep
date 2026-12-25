#!/usr/bin/env node
// Checks active docs against build config keys and the frozen identity gateway contract.
// Usage: node scripts/check-doc-keys.mjs [--root <dir>]
import { existsSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';

const arg = (name) => {
  const i = process.argv.indexOf(name);
  return i > -1 ? process.argv[i + 1] : null;
};
const root = resolve(arg('--root') ?? process.cwd());
const failures = [];
const fail = (message) => failures.push(message);
const readIfExists = (rel) => {
  const p = join(root, rel);
  if (!existsSync(p)) {
    fail(`${rel} is missing`);
    return null;
  }
  return readFileSync(p, 'utf8');
};

const gradle = readIfExists('app/build.gradle.kts');
const readme = readIfExists('README.md');
const spec = readIfExists('spec/SPEC-identity.md');
const identityConfig = readIfExists('app/src/main/java/app/toprep/data/remote/auth/IdentityConfig.kt');
const gatewaySource = readIfExists('app/src/main/java/app/toprep/data/remote/auth/GoogleTokenGateway.kt');

const buildKeys = new Set(
  gradle ? [...gradle.matchAll(/localConfigValue\("([A-Z0-9_]+)"\)/g)].map((m) => m[1]) : [],
);
if (gradle && buildKeys.size === 0) {
  fail('app/build.gradle.kts declares no localConfigValue(...) keys');
}

if (readme && buildKeys.size > 0) {
  const lines = readme.split('\n');
  const start = lines.findIndex((line) => line.trim() === '## Local configuration');
  if (start === -1) {
    fail('README.md has no "## Local configuration" section');
  } else {
    const sectionLines = [];
    for (let i = start + 1; i < lines.length; i++) {
      if (/^##\s/.test(lines[i])) break;
      sectionLines.push(lines[i]);
    }
    const documented = new Set(
      [...sectionLines.join('\n').matchAll(/`([A-Z][A-Z0-9_]*)`/g)].map((m) => m[1]),
    );
    for (const key of buildKeys) {
      if (!documented.has(key)) fail(`README.md Local configuration is missing build config key ${key}`);
    }
    for (const key of documented) {
      if (!buildKeys.has(key)) fail(`README.md Local configuration documents stale key ${key}`);
    }
  }
}

for (const doc of ['README.md', 'spec/SPEC-identity.md']) {
  const content = doc === 'README.md' ? readme : spec;
  if (!content) continue;
  for (const match of content.matchAll(/\bSUPABASE_[A-Z0-9_]+\b/g)) {
    if (!buildKeys.has(match[0])) {
      fail(`${doc} references stale config key ${match[0]} (not read by app/build.gradle.kts)`);
    }
  }
}

if (identityConfig && buildKeys.size > 0) {
  for (const match of identityConfig.matchAll(/BuildConfig\.([A-Z0-9_]+)/g)) {
    if (!buildKeys.has(match[1])) {
      fail(`IdentityConfig.kt reads BuildConfig.${match[1]} which is not a build config key`);
    }
  }
}

const normalizeParams = (params) =>
  params
    .replace(/\s+/g, ' ')
    .replace(/,\s*$/, '')
    .replace(/\s*,\s*/g, ', ')
    .trim();
const normalizeReturn = (type) => type.replace(/\s+/g, ' ').trim();
const extractGatewaySignatures = (source) => {
  const signatures = [];
  for (const match of source.matchAll(/suspend\s+fun\s+getIdToken\s*\(([\s\S]*?)\)\s*:\s*([A-Za-z0-9_<>?,. ]+)/g)) {
    signatures.push(
      `suspend fun getIdToken(${normalizeParams(match[1])}): ${normalizeReturn(match[2])}`,
    );
  }
  return signatures;
};
if (gatewaySource && spec) {
  const sourceSignatures = extractGatewaySignatures(gatewaySource);
  if (sourceSignatures.length !== 1) {
    fail(`GoogleTokenGateway.kt should declare exactly one getIdToken signature (found ${sourceSignatures.length})`);
  } else {
    const expected = sourceSignatures[0];
    const specSignatures = extractGatewaySignatures(spec);
    if (!specSignatures.includes(expected)) {
      const found = specSignatures.length > 0 ? specSignatures.join('; ') : 'none';
      fail(`SPEC-identity.md GoogleTokenGateway signature drift: expected "${expected}", found ${found}`);
    }
    for (const token of ['GoogleTokenResult', 'GoogleIdToken', 'rawNonce']) {
      if (!spec.includes(token)) fail(`SPEC-identity.md is missing frozen gateway contract token ${token}`);
    }
  }
}

if (failures.length > 0) {
  console.error(`check-doc-keys: FAILED — ${failures.length} doc/config drift issue(s)`);
  console.error('Where:');
  for (const failure of failures) console.error(`  - ${failure}`);
  console.error('Why: stale config keys or a drifted frozen gateway contract make the docs and build config disagree, which breaks local setup and identity wiring.');
  console.error('Fix: update the named docs, build config, spec, or source together so the keys and the frozen getIdToken signature match exactly.');
  console.error('Do not: alter the checker, delete active config keys, or change the frozen spec contract to silence drift.');
  console.error('Report to orchestrator instead when: the config or gateway contract change looks intentional, needs spec approval, or expected files are missing unexpectedly.');
  process.exit(1);
}
console.log(
  `check-doc-keys: active docs match ${buildKeys.size} build config keys and the identity gateway contract`,
);
