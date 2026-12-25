#!/usr/bin/env node
// Fixture tests proving check-duplication.mjs catches normalized duplicate function bodies.
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const checker = resolve(dirname(fileURLToPath(import.meta.url)), 'check-duplication.mjs');
const longBody = `        val first = listOf(1, 2, 3).map { value -> value * 2 }.filter { value -> value > 0 }.sortedBy { value -> -value }
        val second = listOf(4, 5, 6).map { value -> value + 2 }.filter { value -> value < 100 }.sortedBy { value -> value }
        val third = first.zip(second).map { (left, right) -> left + right }.fold(0) { total, value -> total + value }
        return third`;

const runFixture = (name, files, expectPass) => {
  const dir = mkdtempSync(join(tmpdir(), 'toprep-duplication-'));
  try {
    for (const [rel, content] of Object.entries(files)) {
      const target = join(dir, rel);
      mkdirSync(dirname(target), { recursive: true });
      writeFileSync(target, content);
    }
    const result = spawnSync(process.execPath, [checker, '--root', dir], { encoding: 'utf8' });
    const passed = result.status === 0;
    if (passed !== expectPass) {
      console.error(`check-duplication-fixture: ${name} failed (exit ${result.status}, expected pass=${expectPass})`);
      if (result.stdout) console.error(result.stdout.trim());
      if (result.stderr) console.error(result.stderr.trim());
      process.exit(1);
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
};

const fileA = `package fixture

class Alpha {
    fun first(): Int {
${longBody}
    }

    fun unique(): Int {
        return listOf(1, 2, 3).sum()
    }
}
`;
const fileB = `package fixture

class Beta {
    fun second(): Int {
${longBody}
    }
}
`;

runFixture(
  'duplicate block bodies fail',
  {
    'app/src/main/java/fixture/Alpha.kt': fileA,
    'app/src/main/java/fixture/Beta.kt': fileB,
  },
  false,
);
runFixture(
  'unique bodies pass',
  {
    'app/src/main/java/fixture/Alpha.kt': fileA,
    'app/src/main/java/fixture/Other.kt': `package fixture\n\nclass Other {\n    fun other(): Int {\n        return 42\n    }\n}\n`,
  },
  true,
);
runFixture(
  'tiny duplicate bodies below threshold pass',
  {
    'app/src/main/java/fixture/One.kt': `package fixture\n\nclass One {\n    fun one(): Int {\n        return 1 + 1\n    }\n}\n`,
    'app/src/main/java/fixture/Two.kt': `package fixture\n\nclass Two {\n    fun two(): Int {\n        return 1 + 1\n    }\n}\n`,
  },
  true,
);
const longExpression = `listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)
        .map { value -> value * 2 + 1 }
        .filter { value -> value % 3 != 0 }
        .map { value -> value * 3 - 2 }
        .filter { value -> value % 5 != 0 }
        .sortedByDescending { value -> value }
        .take(5)
        .fold(0) { total, value -> total + value }`;
runFixture(
  'duplicate expression bodies fail',
  {
    'app/src/main/java/fixture/One.kt': `package fixture\n\nclass One {\n    fun one(): Int = ${longExpression}\n}\n`,
    'app/src/main/java/fixture/Two.kt': `package fixture\n\nclass Two {\n    fun two(): Int = ${longExpression}\n}\n`,
  },
  false,
);

console.log('check-duplication-fixture: duplicate function bodies detected across files');
