// Minimal editor typings for OpenCode's runtime-provided plugin API and Node built-ins.
// No runtime effect: OpenCode bundles `@opencode/plugin` and provides `node:child_process`.
declare module "@opencode/plugin" {
  export interface Registration {
    dispose(): Promise<void>
  }

  export interface ToolExecuteEvent {
    tool: string
    status: string
    input?: unknown
    result?: unknown
    error?: { message?: string }
  }

  export interface PluginContext {
    location: {
      directory: string
      project: { id: string; directory: string; canonical: string }
    }
    tool: {
      hook(
        name: "execute.before" | "execute.after",
        callback: (event: ToolExecuteEvent) => Promise<void> | void,
      ): Promise<Registration>
    }
    storage: {
      get(key: string): Promise<unknown>
      set(key: string, value: unknown): Promise<void>
    }
  }

  export const Plugin: {
    define<const T extends { id: string; setup(ctx: PluginContext): Promise<void> | void | (() => void) }>(
      definition: T,
    ): T
  }
}

declare const process: {
  platform: string
  env: Record<string, string | undefined>
}

declare module "node:child_process" {
  export interface SpawnSyncOptions {
    cwd?: string
    encoding?: "utf8"
    timeout?: number
    shell?: boolean
    env?: Record<string, string | undefined>
  }

  export interface SpawnSyncReturns {
    stdout: string
    stderr: string
    status: number | null
    error?: Error
  }

  export function spawnSync(
    command: string,
    args?: readonly string[],
    options?: SpawnSyncOptions,
  ): SpawnSyncReturns
}
