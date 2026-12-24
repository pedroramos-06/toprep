// Plain-English statechart view for verification/SyncProtocol.tla.

const deviceName = (device) => (device === 1 ? "A" : device === 2 ? "B" : "?");

const recordText = (record) => {
  if (!record || record.time === 0) return "nothing";
  const kind = record.deleted ? "tombstone" : "record";
  return `${kind} v${record.time}/${deviceName(record.device)}`;
};

const clientText = (vars, client) => {
  const local = vars.local[String(client)];
  const state = vars.syncState[String(client)];
  const pending = state === "PENDING" ? " pending" : "";
  const inFlight = vars.rpcOwner === client && vars.rpcKind !== "NONE";
  if (inFlight) return `${recordText(local)} (${vars.rpcKind.toLowerCase()} in flight)`;
  return `${recordText(local)}${pending}`;
};

export const state = (vars) =>
  `Server ${recordText(vars.serverRecord)}; A ${clientText(vars, 1)}; B ${clientText(vars, 2)}`;

export const step = (action) => {
  if (action.startsWith("LocalWrite")) return "a device saves a local edit [pending]";
  if (action.startsWith("PushCall")) return "a device sends its pending row through sync_apply";
  if (action.startsWith("PushAck")) return "the device saves the push result";
  if (action.startsWith("PushCrash")) return "the app crashes before saving the push result";
  if (action.startsWith("PullCall")) return "a device starts a pull since its watermark";
  if (action.startsWith("PullAck")) return "the device merges the pull page and saves its watermark";
  if (action.startsWith("PullCrash")) return "the app crashes before saving the pull result";
  return action;
};

export const title = "TopRep offline sync protocol";
