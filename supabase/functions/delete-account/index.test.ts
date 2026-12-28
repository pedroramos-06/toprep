function assertEqual(
  actual: unknown,
  expected: unknown,
  message?: string,
): void {
  if (!Object.is(actual, expected)) {
    throw new Error(
      message ??
        `expected ${JSON.stringify(expected)}, got ${JSON.stringify(actual)}`,
    );
  }
}

function assertDeepEqual(
  actual: unknown,
  expected: unknown,
  message?: string,
): void {
  if (JSON.stringify(actual) !== JSON.stringify(expected)) {
    throw new Error(
      message ??
        `expected ${JSON.stringify(expected)}, got ${JSON.stringify(actual)}`,
    );
  }
}

function assertOk(value: unknown, message?: string): void {
  if (!value) {
    throw new Error(
      message ?? `expected truthy value, got ${JSON.stringify(value)}`,
    );
  }
}

import {
  createDepsFromEnv,
  createSupabaseDeps,
  type DeleteAccountDeps,
  type FetchLike,
  handleDeleteAccount,
  USER_DATA_TABLES,
} from "./index.ts";

const USER_A = "11111111-1111-4111-8111-111111111111";
const USER_B = "22222222-2222-4222-8222-222222222222";
const TOKEN_A = "token-for-user-a";
const TOKEN_B = "token-for-user-b";
const INVALID_TOKEN = "invalid-or-expired-token";
const BUCKET_IDS = ["exercise-media"] as const;

Deno.test("user data tables match the identity deletion contract", () => {
  assertDeepEqual([...USER_DATA_TABLES], [
    "custom_exercises",
    "routines",
    "sessions",
  ]);
});

interface FakeState {
  rows: Record<string, Array<{ id: string; userId: string }>>;
  storage: Record<string, string[]>;
  authUsers: string[];
  calls: string[];
  failAt: "rows" | "storage" | "auth" | null;
}

function createState(): FakeState {
  const rows: Record<string, Array<{ id: string; userId: string }>> = {};
  for (const table of USER_DATA_TABLES) {
    rows[table] = [
      { id: "row-a-1", userId: USER_A },
      { id: "row-a-2", userId: USER_A },
      { id: "row-b-1", userId: USER_B },
    ];
  }
  const storage: Record<string, string[]> = {};
  for (const bucket of BUCKET_IDS) {
    storage[bucket] = [
      `${USER_A}/photo.jpg`,
      `${USER_A}/nested/clip.mp4`,
      `${USER_B}/photo.jpg`,
    ];
  }
  return {
    rows,
    storage,
    authUsers: [USER_A, USER_B],
    calls: [],
    failAt: null,
  };
}

function createFakeDeps(
  state: FakeState,
  logs: string[] = [],
): DeleteAccountDeps {
  return {
    authVerifier: {
      verify(token) {
        if (token === TOKEN_A) return Promise.resolve({ userId: USER_A });
        if (token === TOKEN_B) return Promise.resolve({ userId: USER_B });
        return Promise.resolve(null);
      },
    },
    userData: {
      deleteRows(userId) {
        state.calls.push(`rows:${userId}`);
        if (state.failAt === "rows") {
          return Promise.reject(new Error("rows deletion failed"));
        }
        for (const table of USER_DATA_TABLES) {
          state.rows[table] = (state.rows[table] ?? []).filter(
            (row) => row.userId !== userId,
          );
        }
        return Promise.resolve();
      },
      deleteStorageObjects(userId) {
        state.calls.push(`storage:${userId}`);
        if (state.failAt === "storage") {
          return Promise.reject(new Error("storage deletion failed"));
        }
        for (const bucket of BUCKET_IDS) {
          state.storage[bucket] = (state.storage[bucket] ?? []).filter(
            (path) => !path.startsWith(`${userId}/`),
          );
        }
        return Promise.resolve();
      },
    },
    authAdmin: {
      deleteUser(userId) {
        state.calls.push(`auth:${userId}`);
        if (state.failAt === "auth") {
          return Promise.reject(new Error("auth deletion failed"));
        }
        state.authUsers = state.authUsers.filter((id) => id !== userId);
        return Promise.resolve();
      },
    },
    logError: (message) => logs.push(message),
  };
}

function deleteRequest(token?: string, body?: string): Request {
  const headers = new Headers();
  if (token !== undefined) {
    headers.set("Authorization", `Bearer ${token}`);
  }
  return new Request("http://localhost/functions/v1/delete-account", {
    method: "POST",
    headers,
    body,
  });
}

function assertNoDeletions(state: FakeState): void {
  assertDeepEqual(state.calls, []);
  assertDeepEqual(state.authUsers, [USER_A, USER_B]);
  for (const table of USER_DATA_TABLES) {
    assertEqual((state.rows[table] ?? []).length, 3);
  }
  for (const bucket of BUCKET_IDS) {
    assertEqual((state.storage[bucket] ?? []).length, 3);
  }
}

Deno.test("valid JWT deletes caller rows, storage objects, then auth user", async () => {
  const state = createState();
  const logs: string[] = [];

  const response = await handleDeleteAccount(
    deleteRequest(TOKEN_A),
    createFakeDeps(state, logs),
  );

  assertEqual(response.status, 200);
  assertDeepEqual(await response.json(), { status: "deleted" });
  for (const table of USER_DATA_TABLES) {
    assertDeepEqual(
      (state.rows[table] ?? []).map((row) => row.id),
      ["row-b-1"],
    );
  }
  for (const bucket of BUCKET_IDS) {
    assertDeepEqual(state.storage[bucket], [`${USER_B}/photo.jpg`]);
  }
  assertDeepEqual(state.authUsers, [USER_B]);
  assertDeepEqual(state.calls, [
    `rows:${USER_A}`,
    `storage:${USER_A}`,
    `auth:${USER_A}`,
  ]);
  assertDeepEqual(logs, []);
});

Deno.test("missing Authorization header returns 401 and deletes nothing", async () => {
  const state = createState();

  const response = await handleDeleteAccount(
    deleteRequest(),
    createFakeDeps(state),
  );

  assertEqual(response.status, 401);
  assertDeepEqual(await response.json(), { error: "unauthorized" });
  assertNoDeletions(state);
});

Deno.test("malformed Authorization header returns 401 and deletes nothing", async () => {
  const state = createState();
  const request = new Request("http://localhost/functions/v1/delete-account", {
    method: "POST",
    headers: { Authorization: `Basic ${TOKEN_A}` },
  });

  const response = await handleDeleteAccount(request, createFakeDeps(state));

  assertEqual(response.status, 401);
  assertDeepEqual(await response.json(), { error: "unauthorized" });
  assertNoDeletions(state);
});

Deno.test("invalid or expired JWT returns 401 and deletes nothing", async () => {
  const state = createState();
  const logs: string[] = [];

  const response = await handleDeleteAccount(
    deleteRequest(INVALID_TOKEN),
    createFakeDeps(state, logs),
  );

  assertEqual(response.status, 401);
  assertDeepEqual(await response.json(), { error: "unauthorized" });
  assertNoDeletions(state);
  assertDeepEqual(logs, []);
});

Deno.test("auth verification error returns 500 and deletes nothing", async () => {
  const state = createState();
  const deps: DeleteAccountDeps = {
    ...createFakeDeps(state),
    authVerifier: {
      verify() {
        return Promise.reject(new Error("auth service unavailable"));
      },
    },
  };

  const response = await handleDeleteAccount(deleteRequest(TOKEN_A), deps);

  assertEqual(response.status, 500);
  assertDeepEqual(await response.json(), { error: "deletion_failed" });
  assertNoDeletions(state);
});

Deno.test("non-POST requests are rejected and delete nothing", async () => {
  const state = createState();
  const request = new Request("http://localhost/functions/v1/delete-account", {
    method: "GET",
    headers: { Authorization: `Bearer ${TOKEN_A}` },
  });

  const response = await handleDeleteAccount(request, createFakeDeps(state));

  assertEqual(response.status, 405);
  assertEqual(response.headers.get("Allow"), "POST");
  assertDeepEqual(await response.json(), { error: "method_not_allowed" });
  assertNoDeletions(state);
});

Deno.test("request body cannot target another user's rows or storage", async () => {
  const state = createState();
  const body = JSON.stringify({
    userId: USER_B,
    user_id: USER_B,
    id: USER_B,
  });

  const response = await handleDeleteAccount(
    deleteRequest(TOKEN_A, body),
    createFakeDeps(state),
  );

  assertEqual(response.status, 200);
  for (const table of USER_DATA_TABLES) {
    assertOk(
      (state.rows[table] ?? []).some((row) => row.userId === USER_B),
      `user B row must remain in ${table}`,
    );
    assertOk(
      (state.rows[table] ?? []).every((row) => row.userId !== USER_A),
      `user A rows must be gone from ${table}`,
    );
  }
  for (const bucket of BUCKET_IDS) {
    assertDeepEqual(state.storage[bucket], [`${USER_B}/photo.jpg`]);
  }
  assertDeepEqual(state.authUsers, [USER_B]);
});

for (const failAt of ["rows", "storage", "auth"] as const) {
  Deno.test(`deletion failure at ${failAt} returns error without leaking credentials`, async () => {
    const state = createState();
    state.failAt = failAt;
    const logs: string[] = [];

    const response = await handleDeleteAccount(
      deleteRequest(TOKEN_A),
      createFakeDeps(state, logs),
    );

    const text = await response.text();
    assertEqual(response.status, 500);
    assertEqual(text, JSON.stringify({ error: "deletion_failed" }));
    assertOk(!text.includes(TOKEN_A));
    assertOk(logs.every((line) => !line.includes(TOKEN_A)));
    assertOk(logs.every((line) => !line.includes("rows deletion failed")));
    assertOk(logs.every((line) => !line.includes("storage deletion failed")));
    assertOk(logs.every((line) => !line.includes("auth deletion failed")));
    if (failAt !== "auth") {
      assertOk(state.authUsers.includes(USER_A));
    }
  });
}

const SUPABASE_URL = "https://project.example.test";
const SERVICE_ROLE_KEY = "test-only-service-role-value";

interface RecordedRequest {
  readonly url: string;
  readonly method: string;
  readonly headers: Headers;
  readonly body: string | null;
}

function createFetchStub(
  handler: (request: RecordedRequest) => Response,
): { requests: RecordedRequest[]; fetchImpl: FetchLike } {
  const requests: RecordedRequest[] = [];
  const fetchImpl: FetchLike = (input, init) => {
    const url = typeof input === "string"
      ? input
      : input instanceof URL
      ? input.toString()
      : input.url;
    const request: RecordedRequest = {
      url,
      method: init?.method ?? "GET",
      headers: new Headers(init?.headers),
      body: typeof init?.body === "string" ? init.body : null,
    };
    requests.push(request);
    return Promise.resolve(handler(request));
  };
  return { requests, fetchImpl };
}

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

Deno.test("production deps delete only the verified user's rows, storage objects, and auth user", async () => {
  const state = createState();
  const { requests, fetchImpl } = createFetchStub((request) => {
    if (
      request.url === `${SUPABASE_URL}/auth/v1/user` &&
      request.method === "GET"
    ) {
      assertEqual(request.headers.get("apikey"), SERVICE_ROLE_KEY);
      if (request.headers.get("Authorization") === `Bearer ${TOKEN_A}`) {
        return json({ id: USER_A });
      }
      return json({ message: "invalid token" }, 401);
    }
    if (
      request.url.startsWith(`${SUPABASE_URL}/rest/v1/`) &&
      request.method === "DELETE"
    ) {
      assertEqual(request.headers.get("apikey"), SERVICE_ROLE_KEY);
      assertEqual(
        request.headers.get("Authorization"),
        `Bearer ${SERVICE_ROLE_KEY}`,
      );
      const table = request.url
        .slice(`${SUPABASE_URL}/rest/v1/`.length)
        .split("?")[0] ?? "";
      assertOk((USER_DATA_TABLES as readonly string[]).includes(table));
      assertOk(request.url.endsWith(`?user_id=eq.${USER_A}`));
      state.rows[table] = (state.rows[table] ?? []).filter(
        (row) => row.userId !== USER_A,
      );
      return new Response(null, { status: 204 });
    }
    if (
      request.url === `${SUPABASE_URL}/storage/v1/bucket` &&
      request.method === "GET"
    ) {
      assertEqual(
        request.headers.get("Authorization"),
        `Bearer ${SERVICE_ROLE_KEY}`,
      );
      return json([{ id: "exercise-media", name: "exercise-media" }]);
    }
    if (
      request.url ===
        `${SUPABASE_URL}/storage/v1/object/list/exercise-media` &&
      request.method === "POST"
    ) {
      assertEqual(
        request.headers.get("Authorization"),
        `Bearer ${SERVICE_ROLE_KEY}`,
      );
      const payload = JSON.parse(request.body ?? "{}") as { prefix?: string };
      if (payload.prefix === `${USER_A}/`) {
        return json([
          { name: "photo.jpg", id: "object-a-1" },
          { name: "nested", id: null },
        ]);
      }
      if (payload.prefix === `${USER_A}/nested/`) {
        return json([{ name: "clip.mp4", id: "object-a-2" }]);
      }
      throw new Error(`unexpected storage prefix ${String(payload.prefix)}`);
    }
    if (
      request.url === `${SUPABASE_URL}/storage/v1/object/exercise-media` &&
      request.method === "DELETE"
    ) {
      assertEqual(
        request.headers.get("Authorization"),
        `Bearer ${SERVICE_ROLE_KEY}`,
      );
      const payload = JSON.parse(request.body ?? "{}") as {
        prefixes?: string[];
      };
      for (const path of payload.prefixes ?? []) {
        for (const bucket of BUCKET_IDS) {
          state.storage[bucket] = (state.storage[bucket] ?? []).filter(
            (candidate) => candidate !== path,
          );
        }
      }
      return json({}, 200);
    }
    if (
      request.url ===
        `${SUPABASE_URL}/auth/v1/admin/users/${USER_A}` &&
      request.method === "DELETE"
    ) {
      assertEqual(
        request.headers.get("Authorization"),
        `Bearer ${SERVICE_ROLE_KEY}`,
      );
      state.authUsers = state.authUsers.filter((id) => id !== USER_A);
      return json({}, 200);
    }
    throw new Error(`unexpected request ${request.method} ${request.url}`);
  });
  const deps = createSupabaseDeps({
    supabaseUrl: `${SUPABASE_URL}/`,
    serviceRoleKey: SERVICE_ROLE_KEY,
    fetchImpl,
  });

  const response = await handleDeleteAccount(
    deleteRequest(TOKEN_A, JSON.stringify({ userId: USER_B })),
    deps,
  );

  const text = await response.text();
  assertEqual(response.status, 200);
  assertEqual(text, JSON.stringify({ status: "deleted" }));
  assertOk(!text.includes(SERVICE_ROLE_KEY));
  assertOk(!text.includes(TOKEN_A));
  for (const table of USER_DATA_TABLES) {
    assertDeepEqual(
      (state.rows[table] ?? []).map((row) => row.id),
      ["row-b-1"],
    );
  }
  for (const bucket of BUCKET_IDS) {
    assertDeepEqual(state.storage[bucket], [`${USER_B}/photo.jpg`]);
  }
  assertDeepEqual(state.authUsers, [USER_B]);
  for (const request of requests) {
    assertOk(!request.url.includes(USER_B));
    assertOk(!(request.body ?? "").includes(USER_B));
    assertOk(!request.url.includes(SERVICE_ROLE_KEY));
    assertOk(!(request.body ?? "").includes(SERVICE_ROLE_KEY));
  }
  assertEqual(requests[0]?.url, `${SUPABASE_URL}/auth/v1/user`);
  assertEqual(requests[0]?.headers.get("Authorization"), `Bearer ${TOKEN_A}`);
});

Deno.test("production deps tolerate a user with no storage objects", async () => {
  const calls: string[] = [];
  const { fetchImpl } = createFetchStub((request) => {
    calls.push(`${request.method} ${request.url}`);
    if (request.url.endsWith("/auth/v1/user")) return json({ id: USER_A });
    if (request.url.includes("/rest/v1/")) {
      return new Response(null, { status: 204 });
    }
    if (request.url === `${SUPABASE_URL}/storage/v1/bucket`) {
      return json([{ id: "exercise-media", name: "exercise-media" }]);
    }
    if (request.url.includes("/storage/v1/object/list/exercise-media")) {
      return json([]);
    }
    if (request.url.endsWith(`/auth/v1/admin/users/${USER_A}`)) {
      return json({}, 200);
    }
    throw new Error(`unexpected request ${request.method} ${request.url}`);
  });
  const deps = createSupabaseDeps({
    supabaseUrl: SUPABASE_URL,
    serviceRoleKey: SERVICE_ROLE_KEY,
    fetchImpl,
  });

  const response = await handleDeleteAccount(deleteRequest(TOKEN_A), deps);

  assertEqual(response.status, 200);
  assertOk(
    !calls.some((call) =>
      call.startsWith("DELETE ") &&
      call.includes("/storage/v1/object/exercise-media")
    ),
  );
  assertOk(
    calls.includes(
      `DELETE ${SUPABASE_URL}/auth/v1/admin/users/${USER_A}`,
    ),
  );
});

Deno.test("production deps discover and delete from every storage bucket", async () => {
  const listedBuckets: string[] = [];
  const { fetchImpl } = createFetchStub((request) => {
    if (request.url === `${SUPABASE_URL}/auth/v1/user`) {
      return json({ id: USER_A });
    }
    if (request.url.startsWith(`${SUPABASE_URL}/rest/v1/`)) {
      assertEqual(request.method, "DELETE");
      return new Response(null, { status: 204 });
    }
    if (
      request.url === `${SUPABASE_URL}/storage/v1/bucket` &&
      request.method === "GET"
    ) {
      return json([
        { id: "exercise-media", name: "exercise-media" },
        { id: "progress-media", name: "progress-media" },
      ]);
    }
    if (
      request.url.startsWith(`${SUPABASE_URL}/storage/v1/object/list/`) &&
      request.method === "POST"
    ) {
      const bucket = request.url.slice(
        `${SUPABASE_URL}/storage/v1/object/list/`.length,
      );
      listedBuckets.push(decodeURIComponent(bucket));
      return json([]);
    }
    if (request.url.endsWith(`/auth/v1/admin/users/${USER_A}`)) {
      assertEqual(request.method, "DELETE");
      return json({}, 200);
    }
    throw new Error(`unexpected request ${request.method} ${request.url}`);
  });
  const deps = createSupabaseDeps({
    supabaseUrl: SUPABASE_URL,
    serviceRoleKey: SERVICE_ROLE_KEY,
    fetchImpl,
  });

  const response = await handleDeleteAccount(deleteRequest(TOKEN_A), deps);

  assertEqual(response.status, 200);
  assertDeepEqual(listedBuckets, ["exercise-media", "progress-media"]);
});

Deno.test("production deps fail closed when storage bucket discovery fails", async () => {
  const calls: string[] = [];
  const { fetchImpl } = createFetchStub((request) => {
    calls.push(`${request.method} ${request.url}`);
    if (request.url.endsWith("/auth/v1/user")) return json({ id: USER_A });
    if (request.url.includes("/rest/v1/")) {
      return new Response(null, { status: 204 });
    }
    if (request.url === `${SUPABASE_URL}/storage/v1/bucket`) {
      return json({ message: "unavailable" }, 500);
    }
    throw new Error(`unexpected request ${request.method} ${request.url}`);
  });
  const deps = createSupabaseDeps({
    supabaseUrl: SUPABASE_URL,
    serviceRoleKey: SERVICE_ROLE_KEY,
    fetchImpl,
  });

  const response = await handleDeleteAccount(deleteRequest(TOKEN_A), deps);

  assertEqual(response.status, 500);
  assertDeepEqual(await response.json(), { error: "deletion_failed" });
  assertOk(!calls.some((call) => call.includes("/auth/v1/admin/users/")));
});

Deno.test("production deps fail closed on malformed storage bucket listing", async () => {
  const { fetchImpl } = createFetchStub((request) => {
    if (request.url.endsWith("/auth/v1/user")) return json({ id: USER_A });
    if (request.url.includes("/rest/v1/")) {
      return new Response(null, { status: 204 });
    }
    if (request.url === `${SUPABASE_URL}/storage/v1/bucket`) {
      return json([{ name: "missing-id" }]);
    }
    throw new Error(`unexpected request ${request.method} ${request.url}`);
  });
  const deps = createSupabaseDeps({
    supabaseUrl: SUPABASE_URL,
    serviceRoleKey: SERVICE_ROLE_KEY,
    fetchImpl,
  });

  const response = await handleDeleteAccount(deleteRequest(TOKEN_A), deps);

  assertEqual(response.status, 500);
  assertDeepEqual(await response.json(), { error: "deletion_failed" });
});

Deno.test("production deps page through storage listings and delete in batches", async () => {
  const objectNames = Array.from(
    { length: 102 },
    (_, index) => `object-${String(index).padStart(3, "0")}.jpg`,
  );
  const objectPaths = objectNames.map((name) => `${USER_A}/${name}`);
  const listOffsets: number[] = [];
  const deleteBatches: string[][] = [];
  const { fetchImpl } = createFetchStub((request) => {
    if (request.url === `${SUPABASE_URL}/auth/v1/user`) {
      return json({ id: USER_A });
    }
    if (request.url.startsWith(`${SUPABASE_URL}/rest/v1/`)) {
      assertEqual(request.method, "DELETE");
      return new Response(null, { status: 204 });
    }
    if (
      request.url === `${SUPABASE_URL}/storage/v1/bucket` &&
      request.method === "GET"
    ) {
      return json([{ id: "exercise-media", name: "exercise-media" }]);
    }
    if (
      request.url ===
        `${SUPABASE_URL}/storage/v1/object/list/exercise-media` &&
      request.method === "POST"
    ) {
      const payload = JSON.parse(request.body ?? "{}") as {
        prefix?: string;
        limit?: number;
        offset?: number;
      };
      assertEqual(payload.prefix, `${USER_A}/`);
      assertEqual(payload.limit, 100);
      const offset = payload.offset ?? 0;
      listOffsets.push(offset);
      return json(
        objectNames
          .slice(offset, offset + 100)
          .map((name) => ({ name, id: `object-id-${name}` })),
      );
    }
    if (
      request.url ===
        `${SUPABASE_URL}/storage/v1/object/exercise-media` &&
      request.method === "DELETE"
    ) {
      const payload = JSON.parse(request.body ?? "{}") as {
        prefixes?: string[];
      };
      deleteBatches.push(payload.prefixes ?? []);
      return json({}, 200);
    }
    if (request.url.endsWith(`/auth/v1/admin/users/${USER_A}`)) {
      assertEqual(request.method, "DELETE");
      return json({}, 200);
    }
    throw new Error(`unexpected request ${request.method} ${request.url}`);
  });
  const deps = createSupabaseDeps({
    supabaseUrl: SUPABASE_URL,
    serviceRoleKey: SERVICE_ROLE_KEY,
    fetchImpl,
  });

  const response = await handleDeleteAccount(deleteRequest(TOKEN_A), deps);

  assertEqual(response.status, 200);
  assertDeepEqual(await response.json(), { status: "deleted" });
  assertDeepEqual(listOffsets, [0, 100]);
  assertDeepEqual(deleteBatches.map((batch) => batch.length), [100, 2]);
  assertDeepEqual(deleteBatches.flat(), objectPaths);
  assertEqual(deleteBatches[0]?.at(-1), objectPaths[99]);
  assertEqual(deleteBatches[1]?.at(0), objectPaths[100]);
});

Deno.test("production deps reject invalid JWT with 401 before any deletion request", async () => {
  const { requests, fetchImpl } = createFetchStub((request) => {
    assertEqual(request.url, `${SUPABASE_URL}/auth/v1/user`);
    return json({ message: "invalid JWT" }, 401);
  });
  const deps = createSupabaseDeps({
    supabaseUrl: SUPABASE_URL,
    serviceRoleKey: SERVICE_ROLE_KEY,
    fetchImpl,
  });

  const response = await handleDeleteAccount(
    deleteRequest("not-a-valid-token"),
    deps,
  );

  assertEqual(response.status, 401);
  assertDeepEqual(await response.json(), { error: "unauthorized" });
  assertEqual(requests.length, 1);
});

Deno.test("production deletion failure returns generic error and never leaks key or JWT", async () => {
  const logs: string[] = [];
  const { requests, fetchImpl } = createFetchStub((request) => {
    if (request.url.endsWith("/auth/v1/user")) return json({ id: USER_A });
    if (request.url.includes("/rest/v1/")) {
      return json({ message: "boom" }, 500);
    }
    throw new Error(`unexpected request ${request.method} ${request.url}`);
  });
  const deps = createSupabaseDeps({
    supabaseUrl: SUPABASE_URL,
    serviceRoleKey: SERVICE_ROLE_KEY,
    fetchImpl,
  });

  const response = await handleDeleteAccount(deleteRequest(TOKEN_A), {
    ...deps,
    logError: (line) => logs.push(line),
  });

  const text = await response.text();
  assertEqual(response.status, 500);
  assertEqual(text, JSON.stringify({ error: "deletion_failed" }));
  assertOk(!text.includes(SERVICE_ROLE_KEY));
  assertOk(!text.includes(TOKEN_A));
  for (const line of logs) {
    assertOk(!line.includes(SERVICE_ROLE_KEY));
    assertOk(!line.includes(TOKEN_A));
  }
  assertEqual(requests.length, 2);
  assertOk(
    requests.every((request) =>
      !request.url.includes("/storage/") &&
      !request.url.includes("/admin/")
    ),
  );
});

Deno.test("createDepsFromEnv fails closed when SERVICE_ROLE_KEY or SUPABASE_URL is missing", () => {
  const envCases = [
    {
      get: (name: string) => name === "SUPABASE_URL" ? SUPABASE_URL : undefined,
    },
    {
      get: (name: string) =>
        name === "SERVICE_ROLE_KEY" ? SERVICE_ROLE_KEY : undefined,
    },
  ];
  for (const env of envCases) {
    let threw = false;
    try {
      createDepsFromEnv(env);
    } catch (error) {
      threw = true;
      assertOk(error instanceof Error);
    }
    assertOk(threw);
  }
});
