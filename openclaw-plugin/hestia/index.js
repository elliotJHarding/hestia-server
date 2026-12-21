// The Hestia plugin for OpenClaw: an adapter only. Hestia (hestia-server) owns the data, the tools and the guidance;
// OpenClaw owns the capabilities, such as image_generate. The plugin does the things that MCP cannot do:
//   1. It puts Hestia's core guide in each agent prompt (before_prompt_build).
//   2. It sends a picture file that the agent made to Hestia (hestia_attach_picture). MCP carries only JSON
//      arguments from the model, and the model never holds the file bytes.
//   3. It saves the Street View photo of the house as a file (hestia_street_view), for image_generate to read as
//      its reference image.
// It reaches Hestia with the URL and token of the "hestia" MCP server in the OpenClaw config.
import fs from "node:fs/promises";
import path from "node:path";
import { definePluginEntry } from "openclaw/plugin-sdk/plugin-entry";

const MEDIA_DIR = "/home/node/.openclaw/media";
const MAX_PICTURE_BYTES = 8_000_000;
const PNG_MAGIC = "89504e470d0a1a0a";
const STREET_VIEW_FILE = "hestia-street-view.jpg";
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

/** Hestia's answer to a failed request, as one line for the agent. */
async function problemOf(response) {
  const problem = await response.json().catch(() => ({}));
  return new Error(problem.detail ?? `Hestia answered ${response.status}.`);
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

/** Where a drawing goes in Hestia: a car, or with house true, the house. Exactly one. */
function pictureTargetOf(params) {
  const vehicleId = params?.vehicleId ? String(params.vehicleId) : null;
  const house = params?.house === true;
  if (Boolean(vehicleId) === house) throw new Error("Give either vehicleId or house: true, not both.");
  return house
    ? { url: "/agent/house/picture", done: "The picture is on the house in Hestia." }
    : { url: `/agent/vehicles/${encodeURIComponent(vehicleId)}/picture`, done: "The picture is on the car in Hestia." };
}

function attachPictureTool(api) {
  return {
    contextVersion: 2,
    create: (context) => ({
      name: "hestia_attach_picture",
      label: "Attach a picture in Hestia",
      description: "Attaches a picture that image_generate made to a car or to the house in Hestia, in place of its "
        + "old picture. Follow the Hestia guide car-picture or house-picture.",
      parameters: {
        type: "object",
        additionalProperties: false,
        required: ["path"],
        properties: {
          path: { type: "string", description: "The picture's path, exactly as image_generate gave it." },
          vehicleId: { type: "string", description: "For a car: its id, from hestia__list_vehicles." },
          house: { type: "boolean", description: "For the house: true." },
        },
      },
      execute: async (_id, params) => {
        try {
          const target = pictureTargetOf(params);
          const picture = await readPicture(params?.path);
          const { baseUrl, authorization } = hestiaOf(context.config ?? api.config);
          const response = await fetch(`${baseUrl}${target.url}`, {
            method: "PUT",
            headers: { Authorization: authorization, "Content-Type": "image/png" },
            body: picture,
            signal: AbortSignal.timeout(TIMEOUT_MS),
          });
          if (!response.ok) throw await problemOf(response);
          return { content: [{ type: "text", text: target.done }] };
        } catch (e) {
          return { isError: true, content: [{ type: "text", text: `Could not attach the picture: ${e?.message ?? e}` }] };
        }
      },
    }),
  };
}

// The photo goes in the chat's sandbox workspace, not in the media folder. Why: in a sandboxed chat, image_generate
// reads a reference image only through the sandbox bridge, which sees the workspace and not the media folder.
// context.workspaceDir is the chat's private workspace, because agents.defaults.sandbox.workspaceAccess is "none".
function streetViewTool(api) {
  return {
    contextVersion: 2,
    create: (context) => ({
      name: "hestia_street_view",
      label: "Get the Street View photo of the house",
      description: "Saves the Google Street View photo of the household's address in your workspace, and gives its "
        + "path for image_generate's image. Follow the Hestia guide house-picture.",
      parameters: { type: "object", additionalProperties: false, properties: {} },
      execute: async () => {
        try {
          if (!context.workspaceDir) throw new Error("This chat has no workspace to save the photo in.");
          const { baseUrl, authorization } = hestiaOf(context.config ?? api.config);
          const response = await fetch(`${baseUrl}/agent/house/street-view`, {
            headers: { Authorization: authorization, Accept: "image/jpeg" },
            signal: AbortSignal.timeout(TIMEOUT_MS * 3),
          });
          if (!response.ok) throw await problemOf(response);
          await fs.writeFile(path.join(context.workspaceDir, STREET_VIEW_FILE), Buffer.from(await response.arrayBuffer()));
          return { content: [{ type: "text", text: STREET_VIEW_FILE }] };
        } catch (e) {
          return { isError: true, content: [{ type: "text", text: `Could not get the Street View photo: ${e?.message ?? e}` }] };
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
    // OpenClaw registers a tool only when openclaw.plugin.json names it in both contracts.tools and toolMetadata.
    api.registerTool(attachPictureTool(api), { names: ["hestia_attach_picture"], workspaceAccess: "execute" });
    api.registerTool(streetViewTool(api), { names: ["hestia_street_view"], workspaceAccess: "execute" });
    api.on("before_prompt_build", async () => {
      const core = await guide();
      return core ? { appendSystemContext: core } : undefined;
    });
  },
});
