export const USER_DATA_TABLES = [
  "custom_exercises",
  "routines",
  "sessions",
] as const;

export interface VerifiedUser {
  readonly userId: string;
}

export interface AuthVerifier {
  verify(token: string): Promise<VerifiedUser | null>;
}

export interface UserDataDeletion {
  deleteRows(userId: string): Promise<void>;
  deleteStorageObjects(userId: string): Promise<void>;
}

export interface AuthAdminDeletion {
  deleteUser(userId: string): Promise<void>;
}

export interface DeleteAccountDeps {
  readonly authVerifier: AuthVerifier;
  readonly userData: UserDataDeletion;
  readonly authAdmin: AuthAdminDeletion;
  readonly logError?: (message: string) => void;
}

function jsonResponse(
  status: number,
  body: Record<string, string>,
  headers: Record<string, string> = {},
): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "Content-Type": "application/json",
      ...headers,
    },
  });
}

function extractBearerToken(header: string | null): string | null {
  if (header === null) return null;
  const parts = header.trim().split(/\s+/);
  if (parts.length !== 2 || parts[0]?.toLowerCase() !== "bearer") return null;
  const token = parts[1];
  return token !== undefined && token.length > 0 ? token : null;
}

export async function handleDeleteAccount(
  request: Request,
  deps: DeleteAccountDeps,
): Promise<Response> {
  if (request.method !== "POST") {
    return jsonResponse(
      405,
      { error: "method_not_allowed" },
      { Allow: "POST" },
    );
  }

  const token = extractBearerToken(request.headers.get("Authorization"));
  if (token === null) {
    return jsonResponse(401, { error: "unauthorized" });
  }

  let verified: VerifiedUser | null;
  try {
    verified = await deps.authVerifier.verify(token);
  } catch {
    deps.logError?.("delete-account: auth verification unavailable");
    return jsonResponse(500, { error: "deletion_failed" });
  }

  if (verified === null || verified.userId.trim() === "") {
    return jsonResponse(401, { error: "unauthorized" });
  }

  const userId = verified.userId.trim();
  const deletionStages: ReadonlyArray<readonly [string, () => Promise<void>]> =
    [
      ["rows", () => deps.userData.deleteRows(userId)],
      ["storage", () => deps.userData.deleteStorageObjects(userId)],
      ["auth user", () => deps.authAdmin.deleteUser(userId)],
    ];

  for (const [stage, runStage] of deletionStages) {
    try {
      await runStage();
    } catch {
      deps.logError?.(`delete-account: deletion failed at ${stage} stage`);
      return jsonResponse(500, { error: "deletion_failed" });
    }
  }

  return jsonResponse(200, { status: "deleted" });
}

export type FetchLike = (
  input: string | URL | Request,
  init?: RequestInit,
) => Promise<Response>;

export interface SupabaseDepsOptions {
  readonly supabaseUrl: string;
  readonly serviceRoleKey: string;
  readonly fetchImpl?: FetchLike;
}

export interface EnvReader {
  get(key: string): string | undefined;
}

const STORAGE_PAGE_LIMIT = 100;
const STORAGE_DELETE_BATCH_SIZE = 100;

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

interface ListStorageParams {
  readonly baseUrl: string;
  readonly bucket: string;
  readonly prefix: string;
  readonly serviceHeaders: Readonly<Record<string, string>>;
  readonly fetchImpl: FetchLike;
}

async function listStorageObjectPaths(
  params: ListStorageParams,
): Promise<string[]> {
  const { baseUrl, bucket, prefix, serviceHeaders, fetchImpl } = params;
  const paths: string[] = [];
  let offset = 0;

  while (true) {
    const response = await fetchImpl(
      `${baseUrl}/storage/v1/object/list/${encodeURIComponent(bucket)}`,
      {
        method: "POST",
        headers: {
          ...serviceHeaders,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          prefix,
          limit: STORAGE_PAGE_LIMIT,
          offset,
          sortBy: { column: "name", order: "asc" },
        }),
      },
    );
    if (!response.ok) {
      throw new Error(`storage listing failed for ${bucket}`);
    }
    const entries: unknown = await response.json();
    if (!Array.isArray(entries)) {
      throw new Error(`malformed storage listing for ${bucket}`);
    }
    for (const entry of entries) {
      if (
        !isRecord(entry) ||
        typeof entry.name !== "string" ||
        entry.name === ""
      ) {
        continue;
      }
      if (entry.id === null) {
        const nested = await listStorageObjectPaths({
          baseUrl,
          bucket,
          prefix: `${prefix}${entry.name}/`,
          serviceHeaders,
          fetchImpl,
        });
        paths.push(...nested);
      } else if (typeof entry.id === "string") {
        paths.push(`${prefix}${entry.name}`);
      }
    }
    if (entries.length < STORAGE_PAGE_LIMIT) break;
    offset += entries.length;
  }

  return paths;
}

async function listStorageBucketIds(
  params: Pick<ListStorageParams, "baseUrl" | "serviceHeaders" | "fetchImpl">,
): Promise<string[]> {
  const { baseUrl, serviceHeaders, fetchImpl } = params;
  const response = await fetchImpl(`${baseUrl}/storage/v1/bucket`, {
    method: "GET",
    headers: serviceHeaders,
  });
  if (!response.ok) {
    throw new Error("storage bucket listing failed");
  }
  const entries: unknown = await response.json();
  if (!Array.isArray(entries)) {
    throw new Error("malformed storage bucket listing");
  }
  const bucketIds: string[] = [];
  for (const entry of entries) {
    if (!isRecord(entry) || typeof entry.id !== "string" || entry.id === "") {
      throw new Error("malformed storage bucket listing");
    }
    bucketIds.push(entry.id);
  }
  return bucketIds;
}

export function createSupabaseDeps(
  options: SupabaseDepsOptions,
): DeleteAccountDeps {
  const baseUrl = options.supabaseUrl.trim().replace(/\/+$/, "");
  const serviceRoleKey = options.serviceRoleKey.trim();
  const fetchImpl = options.fetchImpl ?? fetch;
  if (baseUrl === "" || serviceRoleKey === "") {
    throw new Error("missing Supabase configuration");
  }
  const serviceHeaders: Readonly<Record<string, string>> = {
    apikey: serviceRoleKey,
    Authorization: `Bearer ${serviceRoleKey}`,
  };

  return {
    authVerifier: {
      async verify(token) {
        const response = await fetchImpl(`${baseUrl}/auth/v1/user`, {
          method: "GET",
          headers: {
            ...serviceHeaders,
            Authorization: `Bearer ${token}`,
          },
        });
        if (
          response.status >= 400 &&
          response.status < 500 &&
          response.status !== 429
        ) {
          return null;
        }
        if (!response.ok) {
          throw new Error("auth verification failed");
        }
        const payload: unknown = await response.json();
        if (
          !isRecord(payload) ||
          typeof payload.id !== "string" ||
          payload.id.trim() === ""
        ) {
          throw new Error("malformed auth user response");
        }
        return { userId: payload.id };
      },
    },
    userData: {
      async deleteRows(userId) {
        const encodedUserId = encodeURIComponent(userId);
        for (const table of USER_DATA_TABLES) {
          const response = await fetchImpl(
            `${baseUrl}/rest/v1/${table}?user_id=eq.${encodedUserId}`,
            {
              method: "DELETE",
              headers: {
                ...serviceHeaders,
                Prefer: "return=minimal",
              },
            },
          );
          if (!response.ok) {
            throw new Error(`row deletion failed for ${table}`);
          }
        }
      },
      async deleteStorageObjects(userId) {
        const prefix = `${userId}/`;
        const bucketIds = await listStorageBucketIds({
          baseUrl,
          serviceHeaders,
          fetchImpl,
        });
        for (const bucket of bucketIds) {
          const paths = await listStorageObjectPaths({
            baseUrl,
            bucket,
            prefix,
            serviceHeaders,
            fetchImpl,
          });
          for (
            let start = 0;
            start < paths.length;
            start += STORAGE_DELETE_BATCH_SIZE
          ) {
            const batch = paths.slice(
              start,
              start + STORAGE_DELETE_BATCH_SIZE,
            );
            const response = await fetchImpl(
              `${baseUrl}/storage/v1/object/${encodeURIComponent(bucket)}`,
              {
                method: "DELETE",
                headers: {
                  ...serviceHeaders,
                  "Content-Type": "application/json",
                },
                body: JSON.stringify({ prefixes: batch }),
              },
            );
            if (!response.ok) {
              throw new Error(`storage deletion failed for ${bucket}`);
            }
          }
        }
      },
    },
    authAdmin: {
      async deleteUser(userId) {
        const response = await fetchImpl(
          `${baseUrl}/auth/v1/admin/users/${encodeURIComponent(userId)}`,
          {
            method: "DELETE",
            headers: serviceHeaders,
          },
        );
        if (!response.ok) {
          throw new Error("auth user deletion failed");
        }
      },
    },
  };
}

export function createDepsFromEnv(env: EnvReader): DeleteAccountDeps {
  const supabaseUrl = env.get("SUPABASE_URL")?.trim() ?? "";
  const serviceRoleKey = env.get("SERVICE_ROLE_KEY")?.trim() ?? "";
  if (supabaseUrl === "" || serviceRoleKey === "") {
    throw new Error(
      "delete-account requires SUPABASE_URL and SERVICE_ROLE_KEY",
    );
  }
  return createSupabaseDeps({ supabaseUrl, serviceRoleKey });
}

if (import.meta.main) {
  Deno.serve(async (request) => {
    let deps: DeleteAccountDeps;
    try {
      deps = createDepsFromEnv({
        get: (key) => Deno.env.get(key),
      });
    } catch {
      return jsonResponse(500, { error: "server_misconfigured" });
    }
    return await handleDeleteAccount(request, {
      ...deps,
      logError: (message) => console.error(message),
    });
  });
}
