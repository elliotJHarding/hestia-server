// The Hestia plugin for OpenClaw: an adapter only. Hestia (meals_server) owns the data, the tools and the guidance;
// OpenClaw owns the capabilities, such as image_generate. The plugin does the two things that MCP cannot do:
//   1. It puts Hestia's core guide in each agent prompt (before_prompt_build).
//   2. It sends a picture file that the agent made to Hestia (hestia_attach_picture). MCP carries only JSON
//      arguments from the model, and the model never holds the file bytes.
// It reaches Hestia with the URL and token of the "hestia" MCP server in the OpenClaw config.
import fs from "node:fs/promises";
import path from "node:path";
import { definePluginEntry } from "openclaw/plugin-sdk/plugin-entry";

const MEDIA_DIR = "/home/node/.openclaw/media";
const MAX_PICTURE_BYTES = 8_000_000;
const PNG_MAGIC = "89504e470d0a1a0a";
const GUIDE_TTL_MS = 5 * 60 * 1000;
const TIMEOUT_MS = 10_000;

/** The config can name an environment variable, like "Bearer ${HESTIA_MCP_TOKEN}". */
const withEnvironment = (text) => text?.replace(/\$\{([A-Z0-9_]+)\}/g, (_, name) => process.env[name] ?? "");

/** The Hestia API base URL (the MCP URL without /mcp) and the main agent token header. */
function hestiaOf(config) {
  const server = config?.mcp?.servers?.hestia;
  const authorization = withEnvironment(server?.headers?.Authorization ?? server?.headers?.authorization);
  if (!server?.url || !authorization || authorization.trim() === "Bearer") {
    throw new Error("The hestia MCP server is not in the OpenClaw config.");
  }
  return { baseUrl: withEnvironment(server.url).replace(/\/mcp\/?$/, ""), authorization };
}

/** The core guide, fetched at most once in GUIDE_TTL_MS. If Hestia does not answer, the last good copy stays. */
function coreGuide(api) {
  let copy = null;
  let fetchedAt = 0;
  return async () => {
    if (copy && Date.now() - fetchedAt < GUIDE_TTL_MS) return copy;
    try {
      const { baseUrl, authorization } = hestiaOf(api.config);
      const response = await fetch(`${baseUrl}/agent/guides/core`, {
        headers: { Authorization: authorization },
        signal: AbortSignal.timeout(TIMEOUT_MS),
      });
      if (!response.ok) throw new Error(`Hestia answered ${response.status}`);
      copy = await response.text();
      fetchedAt = Date.now();
    } catch (e) {
      api.logger?.warn?.(`hestia: could not get the core guide, so the last copy stays: ${e?.message ?? e}`);
    }
    return copy;
  };
}

/** A PNG that the agent made, read only from OpenClaw's media folder. */
async function readPicture(given) {
  const real = await fs.realpath(path.resolve(String(given ?? "")));
  if (!real.startsWith(MEDIA_DIR + path.sep)) {
    throw new Error(`Give the path of a picture that image_generate made. It must be in ${MEDIA_DIR}.`);
  }
  const bytes = await fs.readFile(real);
  if (bytes.length > MAX_PICTURE_BYTES) throw new Error("The picture is larger than 8 MB.");
  if (bytes.subarray(0, 8).toString("hex") !== PNG_MAGIC) throw new Error("The file is not a PNG picture.");
  return bytes;
}

function attachPictureTool(api) {
  return {
    contextVersion: 2,
    create: (context) => ({
      name: "hestia_attach_picture",
      label: "Attach a car picture in Hestia",
      description: "Attaches a picture that image_generate made to a car in Hestia, in place of its old picture. "
        + "Follow the Hestia guide car-picture.",
      parameters: {
        type: "object",
        additionalProperties: false,
        required: ["vehicleId", "path"],
        properties: {
          vehicleId: { type: "string", description: "The car's id, from hestia__list_vehicles." },
          path: { type: "string", description: "The picture's path, exactly as image_generate gave it." },
        },
      },
      execute: async (_id, params) => {
        try {
          const picture = await readPicture(params?.path);
          const { baseUrl, authorization } = hestiaOf(context.config ?? api.config);
          const vehicleId = encodeURIComponent(String(params?.vehicleId ?? ""));
          const response = await fetch(`${baseUrl}/agent/vehicles/${vehicleId}/picture`, {
            method: "PUT",
            headers: { Authorization: authorization, "Content-Type": "image/png" },
            body: picture,
            signal: AbortSignal.timeout(TIMEOUT_MS),
          });
          if (!response.ok) {
            const problem = await response.json().catch(() => ({}));
            throw new Error(problem.detail ?? `Hestia answered ${response.status}.`);
          }
          return { content: [{ type: "text", text: "The picture is on the car in Hestia." }] };
        } catch (e) {
          return { isError: true, content: [{ type: "text", text: `Could not attach the picture: ${e?.message ?? e}` }] };
        }
      },
    }),
  };
}

export default definePluginEntry({
  id: "hestia",
  name: "Hestia",
  description: "Connects the household agent to Hestia.",
  register(api) {
    const guide = coreGuide(api);
    api.registerTool(attachPictureTool(api), { names: ["hestia_attach_picture"], workspaceAccess: "execute" });
    api.on("before_prompt_build", async () => {
      const core = await guide();
      return core ? { appendSystemContext: core } : undefined;
    });
  },
});
