# Review Blocking Findings

## Task #37 (fa6f517)

- **F1 [Required] [class: correctness]** `app/src/main/java/app/toprep/data/remote/auth/CredentialManagerGoogleTokenGateway.kt:31-32,84` — `getCredential` was called with the application context, so Credential Manager's Play Services UI (`HiddenActivity`) could not launch on device.
  - **Disposition:** fixed in `06848cf` — `getIdToken` now takes a per-call Activity context and forwards it to `getCredential`.
