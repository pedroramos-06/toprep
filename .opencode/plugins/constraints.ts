/// <reference path="../types/plugin-env.d.ts" />
import { Plugin } from "@opencode/plugin"
import { spawnSync } from "node:child_process"

const EDIT_TOOLS = /^(write|edit|multiedit|apply_patch|patch|delete)$/i

export default Plugin.define({
  id: "toprep.constraints",
  async setup(ctx) {
    const cwd = ctx.location.directory

    await ctx.tool.hook("execute.after", (event) => {
      if (event.status !== "completed" || !EDIT_TOOLS.test(String(event.tool ?? ""))) return

      const result = spawnSync("npm", ["run", "--silent", "check:fast"], {
        cwd,
        encoding: "utf8",
        timeout: 60_000,
        shell: process.platform === "win32",
        env: { ...process.env, NO_COLOR: "1" },
      })
      if (result.status === 0) return

      const output = [result.stdout, result.stderr].filter(Boolean).join("\n").trim()
      const tail = output.length > 4000 ? output.slice(-4000) : output
      const reason = result.error
        ? `could not run check:fast: ${result.error.message}`
        : tail || `check:fast exited with status ${result.status}`
      throw new Error(
        `CONSTRAINTS check:fast failed after ${event.tool}. Fix the violation before continuing; do not weaken CONSTRAINTS.md.\n\n${reason}`,
      )
    })
  },
})
