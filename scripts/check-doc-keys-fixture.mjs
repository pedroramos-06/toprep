#!/usr/bin/env node
// Fixture tests proving check-doc-keys.mjs catches active-doc key and contract drift.
import { spawnSync } from 'node:child_process';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const checker = resolve(dirname(fileURLToPath(import.meta.url)), 'check-doc-keys.mjs');
const paths = {
  gradle: 'app/build.gradle.kts',
  readme: 'README.md',
  spec: 'spec/SPEC-identity.md',
  identityConfig: 'app/src/main/java/app/toprep/data/remote/auth/IdentityConfig.kt',
  gateway: 'app/src/main/java/app/toprep/data/remote/auth/GoogleTokenGateway.kt',
  features: '.agents/skills/verify-toprep/features/onboarding.md',
  evidenceReadme: 'verification/evidence/identity/README.md',
  settingsRepository: 'app/src/main/java/app/toprep/data/settings/SettingsRepository.kt',
  deleteAccount: 'supabase/functions/delete-account/index.ts',
  identityRls: 'docs/verification/identity-rls.md',
};
const baseFiles = {
  [paths.gradle]: `
android {
    defaultConfig {
        buildConfigField("String", "SUPABASE_URL", buildConfigString(localConfigValue("SUPABASE_URL")))
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", buildConfigString(localConfigValue("SUPABASE_PUBLISHABLE_KEY")))
        buildConfigField("String", "GOOGLE_SERVER_CLIENT_ID", buildConfigString(localConfigValue("GOOGLE_SERVER_CLIENT_ID")))
        buildConfigField("String", "PRIVACY_POLICY_URL", buildConfigString(localConfigValue("PRIVACY_POLICY_URL")))
        buildConfigField("String", "TERMS_URL", buildConfigString(localConfigValue("TERMS_URL")))
    }
}
`,
  [paths.readme]: `# TopRep

## Local configuration

Add keys in \`KEY=value\` form:

- \`SUPABASE_URL\` — Supabase project URL
- \`SUPABASE_PUBLISHABLE_KEY\` — Supabase publishable key
- \`GOOGLE_SERVER_CLIENT_ID\` — Google OAuth server client ID
- \`PRIVACY_POLICY_URL\` — privacy policy URL
- \`TERMS_URL\` — terms URL

## Development
`,
  [paths.spec]: `# Spec: Identity

The Supabase key is \`SUPABASE_PUBLISHABLE_KEY\`.

\`\`\`kotlin
interface GoogleTokenGateway {
    suspend fun getIdToken(
        serverClientId: String,
        activityContext: Context,
    ): GoogleTokenResult
}

data class GoogleIdToken(
    val idToken: String,
    val rawNonce: String,
)

sealed interface GoogleTokenResult
\`\`\`
`,
  [paths.identityConfig]: `class IdentityConfig {
    companion object {
        fun fromBuildConfig(): IdentityConfig = IdentityConfig(
            googleServerClientId = BuildConfig.GOOGLE_SERVER_CLIENT_ID,
            privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL,
            termsUrl = BuildConfig.TERMS_URL,
        )
    }
}
`,
  [paths.gateway]: `package app.toprep.data.remote.auth

interface GoogleTokenGateway {
    suspend fun getIdToken(
        serverClientId: String,
        activityContext: Context,
    ): GoogleTokenResult
}
`,
  [paths.features]: `# Onboarding

## Driving it with verify-toprep

Preconditions:

- Local config has valid \`GOOGLE_SERVER_CLIENT_ID\`, \`PRIVACY_POLICY_URL\`,
  \`TERMS_URL\`, \`SUPABASE_URL\`, and \`SUPABASE_PUBLISHABLE_KEY\` values.
- There is no auth bypass.

- **Render.** Run the flow.
`,
  [paths.evidenceReadme]: `# Identity evidence

Historical \`--signed-in\` artifacts predate the bypass removal and are not auth proof.

Sign-out matches \`SettingsRepository.resetUserSettings()\`.

### Review fix round 1

- one entry
`,
  [paths.settingsRepository]: `package app.toprep.data.settings

class SettingsRepository {
    suspend fun resetUserSettings() {}
}
`,
  [paths.deleteAccount]: `export async function handleDeleteAccount(request: Request) {
  if (token === null) {
    return jsonResponse(401, { error: "unauthorized" });
  }
}
`,
  [paths.identityRls]: `# Identity RLS

missing JWT: status=401 code=unauthorized body={"error":"unauthorized"} (function's own 401 handler)
`,
};

const runFixture = (name, mutate, expectPass) => {
  const dir = mkdtempSync(join(tmpdir(), 'toprep-doc-keys-'));
  try {
    const files = { ...baseFiles };
    mutate(files);
    for (const [rel, content] of Object.entries(files)) {
      if (content === null) continue;
      const target = join(dir, rel);
      mkdirSync(dirname(target), { recursive: true });
      writeFileSync(target, content);
    }
    const result = spawnSync(process.execPath, [checker, '--root', dir], { encoding: 'utf8' });
    const passed = result.status === 0;
    if (passed !== expectPass) {
      console.error(`check-doc-keys-fixture: ${name} failed (exit ${result.status}, expected pass=${expectPass})`);
      if (result.stdout) console.error(result.stdout.trim());
      if (result.stderr) console.error(result.stderr.trim());
      process.exit(1);
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
};

runFixture('consistent active docs pass', () => {}, true);
runFixture(
  'stale README key fails',
  (files) => {
    files[paths.readme] = files[paths.readme].replace(
      '- `SUPABASE_PUBLISHABLE_KEY` — Supabase publishable key',
      '- `SUPABASE_ANON_KEY` — stale key',
    );
  },
  false,
);
runFixture(
  'build key missing from README fails',
  (files) => {
    files[paths.readme] = files[paths.readme].replace('- `TERMS_URL` — terms URL\n', '');
  },
  false,
);
runFixture(
  'stale SPEC key fails',
  (files) => {
    files[paths.spec] = files[paths.spec].replace(
      '`SUPABASE_PUBLISHABLE_KEY`',
      '`SUPABASE_PUBLISHABLE_KEY` and `SUPABASE_ANON_KEY`',
    );
  },
  false,
);
runFixture(
  'stale SPEC gateway signature fails',
  (files) => {
    files[paths.spec] = files[paths.spec].replace(
      'suspend fun getIdToken(\n        serverClientId: String,\n        activityContext: Context,\n    ): GoogleTokenResult',
      'suspend fun getIdToken(serverClientId: String): Result<String>',
    );
  },
  false,
);
runFixture(
  'gateway source drift fails',
  (files) => {
    files[paths.gateway] = files[paths.gateway].replace(
      'serverClientId: String,\n        activityContext: Context,',
      'serverClientId: String,\n        activityContext: Context,\n        extra: String,',
    );
  },
  false,
);
runFixture(
  'identity config reading undeclared build key fails',
  (files) => {
    files[paths.identityConfig] = files[paths.identityConfig].replace(
      'termsUrl = BuildConfig.TERMS_URL,',
      'termsUrl = BuildConfig.TERMS_URL,\n            extra = BuildConfig.UNDECLARED_KEY,',
    );
  },
  false,
);
runFixture(
  'feature preconditions missing auth config key fails',
  (files) => {
    files[paths.features] = files[paths.features].replace(
      '`TERMS_URL`, `SUPABASE_URL`, and `SUPABASE_PUBLISHABLE_KEY` values.',
      '`TERMS_URL`, and `SUPABASE_PUBLISHABLE_KEY` values.',
    );
  },
  false,
);
runFixture(
  'historical signed-in evidence without bypass-removal note fails',
  (files) => {
    files[paths.evidenceReadme] = files[paths.evidenceReadme].replace(
      'Historical `--signed-in` artifacts predate the bypass removal and are not auth proof.',
      'Historical `--signed-in` artifacts.',
    );
  },
  false,
);
runFixture(
  'duplicate review fix-round heading in evidence README fails',
  (files) => {
    files[paths.evidenceReadme] += '\n### Review fix round 1\n\n- duplicated\n';
  },
  false,
);
runFixture(
  'doc referencing nonexistent repository method fails',
  (files) => {
    files[paths.evidenceReadme] = files[paths.evidenceReadme].replace(
      'SettingsRepository.resetUserSettings()',
      'SettingsRepository.clearUserScopedData',
    );
  },
  false,
);
runFixture(
  'missing-JWT function code without function attribution fails',
  (files) => {
    files[paths.identityRls] = files[paths.identityRls].replace(
      "(function's own 401 handler)",
      '(Edge gateway rejection)',
    );
  },
  false,
);

console.log('check-doc-keys-fixture: config, precondition, evidence, method, and gateway drift detected');
