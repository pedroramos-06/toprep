#!/usr/bin/env node
// Checks active docs against build config keys and the frozen identity gateway contract.
// Usage: node scripts/check-doc-keys.mjs [--root <dir>]
import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import { basename, join, relative, resolve } from 'node:path';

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

const walkMatching = (dir, predicate, out) => {
  if (!existsSync(dir)) return;
  for (const entry of readdirSync(dir)) {
    if (entry === '.git' || entry === 'build' || entry === 'node_modules' || entry === '.gradle') continue;
    const p = join(dir, entry);
    let st;
    try {
      st = statSync(p);
    } catch {
      continue;
    }
    if (st.isDirectory()) walkMatching(p, predicate, out);
    else if (predicate(entry, p)) out.push(p);
  }
};
const relPath = (file) => relative(root, file).replaceAll('\\', '/');
const readOptional = (rel) => {
  const p = join(root, rel);
  return existsSync(p) ? readFileSync(p, 'utf8') : null;
};

// Every verify-toprep feature preconditions section that lists any auth config key must list
// all required auth config keys, so partial key lists cannot drift from the other features.
const requiredAuthKeys = [...buildKeys].filter((key) =>
  /^(GOOGLE_SERVER_CLIENT_ID|PRIVACY_POLICY_URL|TERMS_URL|SUPABASE_URL|SUPABASE_PUBLISHABLE_KEY)$/.test(key),
);
const featureFiles = [];
walkMatching(
  join(root, '.agents', 'skills', 'verify-toprep', 'features'),
  (entry) => entry.endsWith('.md') && entry !== 'README.md',
  featureFiles,
);
for (const file of featureFiles.sort()) {
  const content = readFileSync(file, 'utf8');
  const preconditions = /^Preconditions:\s*$/m.exec(content);
  if (!preconditions) continue;
  const rest = content.slice(preconditions.index + preconditions[0].length);
  const end = /\n- \*\*|\n##\s/.exec(rest);
  const section = end ? rest.slice(0, end.index) : rest;
  const mentioned = new Set(
    [...section.matchAll(/`([A-Z][A-Z0-9_]*)`/g)].map((m) => m[1]).filter((key) => buildKeys.has(key)),
  );
  if (mentioned.size === 0) continue;
  for (const key of requiredAuthKeys) {
    if (!mentioned.has(key)) {
      fail(`${relPath(file)} Preconditions lists auth config keys but omits ${key}`);
    }
  }
}

// Evidence READMEs must keep historical bypass artifacts labelled, must not repeat the same
// review fix-round heading across task sections, and must not reference nonexistent repository
// methods.
const evidenceReadmes = [];
walkMatching(join(root, 'verification', 'evidence'), (entry) => entry === 'README.md', evidenceReadmes);
for (const file of evidenceReadmes.sort()) {
  const content = readFileSync(file, 'utf8');
  if (content.includes('--signed-in')) {
    if (
      !/(?:bypass[^.\n]*remov|remov[^.\n]*bypass)/i.test(content) ||
      !/not\s+auth\s+proof/i.test(content)
    ) {
      fail(`${relPath(file)} mentions --signed-in without noting the bypass removal and "not auth proof"`);
    }
  }
  const seenHeadings = new Set();
  for (const match of content.matchAll(/^###\s+Review fix round\s+\d+\s*$/gm)) {
    const heading = match[0].trim();
    if (seenHeadings.has(heading)) {
      fail(`${relPath(file)} repeats heading "${heading}" across task sections`);
      break;
    }
    seenHeadings.add(heading);
  }
}

const sourceMethods = new Map();
const sourceFiles = [];
walkMatching(join(root, 'app', 'src', 'main'), (entry) => entry.endsWith('.kt'), sourceFiles);
walkMatching(join(root, 'domain', 'src', 'main'), (entry) => entry.endsWith('.kt'), sourceFiles);
for (const file of sourceFiles) {
  const className = basename(file).replace(/\.kt$/, '');
  const source = readFileSync(file, 'utf8');
  const entry = sourceMethods.get(className) ?? { file: relPath(file), methods: new Set() };
  for (const match of source.matchAll(/\bfun\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(/g)) {
    entry.methods.add(match[1]);
  }
  sourceMethods.set(className, entry);
}
const docFiles = [];
walkMatching(join(root, 'docs'), (entry) => entry.endsWith('.md'), docFiles);
walkMatching(join(root, 'spec'), (entry) => entry.endsWith('.md'), docFiles);
walkMatching(join(root, 'verification'), (entry) => entry.endsWith('.md'), docFiles);
walkMatching(join(root, '.agents', 'skills', 'verify-toprep'), (entry) => entry.endsWith('.md'), docFiles);
for (const rel of ['README.md', 'AGENTS.md', 'PRODUCT.md', 'DESIGN.md', 'CONSTRAINTS.md']) {
  if (existsSync(join(root, rel))) docFiles.push(join(root, rel));
}
const methodSuffixRe =
  /(?:Repository|Store|Coordinator|Manager|Client|Dao|ViewModel|Screen|Cleaner|Applier|Provider|Monitor|Gateway|Scheduler)$/;
const methodRefRe = /`([A-Z][A-Za-z0-9_]*)\.([a-z][A-Za-z0-9_]*)(?:\(\))?`/g;
for (const file of [...new Set(docFiles)].sort()) {
  const content = readFileSync(file, 'utf8');
  for (const match of content.matchAll(methodRefRe)) {
    const className = match[1];
    const method = match[2];
    if (!methodSuffixRe.test(className)) continue;
    const source = sourceMethods.get(className);
    if (!source || source.methods.has(method)) continue;
    fail(`${relPath(file)} references ${className}.${method} but ${source.file} declares no fun ${method}`);
  }
}

// A recorded hosted missing-JWT code that matches the delete-account function's own 401 body
// must be attributed to the function handler rather than the Edge gateway.
const deleteAccountSource = readOptional('supabase/functions/delete-account/index.ts');
if (deleteAccountSource) {
  const functionCodes = new Set(
    [...deleteAccountSource.matchAll(/jsonResponse\(\s*401\s*,\s*\{\s*error:\s*"([^"]+)"/g)].map((m) => m[1]),
  );
  for (const file of [...new Set(docFiles)].sort()) {
    const content = readFileSync(file, 'utf8');
    for (const match of content.matchAll(/missing JWT:\s*status=401[^\n]*?code=([A-Za-z0-9_]+)/g)) {
      if (!functionCodes.has(match[1])) continue;
      const window = content.slice(match.index, match.index + 700);
      if (!/function(?:'s)?\s+(?:own\s+)?(?:401\s+handler|handler|body)/i.test(window)) {
        fail(
          `${relPath(file)} records missing-JWT code ${match[1]} from the function handler without stating it is the function's own 401 body`,
        );
      }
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
