// The Hestia plugin for OpenClaw: an adapter only. Hestia (hestia-server) owns the data, the tools and the guidance;
// OpenClaw owns the capabilities, such as image_generate. The plugin does the things that MCP cannot do:
//   1. It puts Hestia's core guide in each agent prompt (before_prompt_build).
//   2. It sends a picture file that the agent made to Hestia (hestia_attach_picture). MCP carries only JSON
//      arguments from the model, and the model never holds the file bytes.
//   3. It saves the Street View photo of the house (hestia_street_view) or the house's own drawing
//      (hestia_house_drawing) as a file, for image_generate to read as its reference image.
// It reaches Hestia with the URL and token of the "hestia" MCP server in the OpenClaw config.
import fs from "node:fs/promises";
import path from "node:path";
import { definePluginEntry } from "openclaw/plugin-sdk/plugin-entry";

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

/** Hestia's answer to a failed request, as one line for the agent. */
async function problemOf(response) {
  const problem = await response.json().catch(() => ({}));
  return new Error(problem.detail ?? `Hestia answered ${response.status}.`);
}

/** Where OpenClaw keeps the pictures that it makes, on this computer: in Docker or not. */
async function mediaDirOf(api) {
  const dir = path.join(api.runtime.state.resolveStateDir(process.env), "media");
  return fs.realpath(dir).catch(() => dir);
}

/** A PNG that the agent made, read only from OpenClaw's media folder. */
async function readPicture(api, given) {
  const mediaDir = await mediaDirOf(api);
  const real = await fs.realpath(path.resolve(String(given ?? "")));
  if (!real.startsWith(mediaDir + path.sep)) {
    throw new Error(`Give the path of a picture that image_generate made. It must be in ${mediaDir}.`);
  }
  const bytes = await fs.readFile(real);
  if (bytes.length > MAX_PICTURE_BYTES) throw new Error("The picture is larger than 8 MB.");
  if (bytes.subarray(0, 8).toString("hex") !== PNG_MAGIC) throw new Error("The file is not a PNG picture.");
  return bytes;
}

/** Where a drawing goes in Hestia: a car, a trip, the house, or a look that dresses the house up. Exactly one. */
function pictureTargetOf({ vehicleId, tripId, house, look, lastDay } = {}) {
  if ([vehicleId, tripId, house === true, look].filter(Boolean).length !== 1) {
    throw new Error("Give exactly one of vehicleId, tripId, house: true and look.");
  }
  if (vehicleId) {
    return { url: `/agent/vehicles/${encodeURIComponent(vehicleId)}/picture`, done: "The picture is on the car in Hestia." };
  }
  if (tripId) {
    return { url: `/agent/trips/${encodeURIComponent(tripId)}/picture`, done: "The picture is on the trip in Hestia." };
  }
  if (look) {
    const query = new URLSearchParams({ name: look, ...(lastDay ? { lastDay } : {}) });
    return { url: `/agent/house/look?${query}`, done: "The house wears the look in Hestia." };
  }
  return { url: "/agent/house/picture", done: "The picture is on the house in Hestia." };
}

function attachPictureTool(api) {
  return {
    contextVersion: 2,
    create: (context) => ({
      name: "hestia_attach_picture",
      label: "Attach a picture in Hestia",
      description: "Attaches a picture that image_generate made to a car, a trip or the house in Hestia, in place of "
        + "its old picture, or as a look that dresses the house up. Follow the Hestia guide car-picture, trip-picture, "
        + "house-picture or house-look.",
      parameters: {
        type: "object",
        additionalProperties: false,
        required: ["path"],
        properties: {
          path: { type: "string", description: "The picture's path, exactly as image_generate gave it." },
          vehicleId: { type: "string", description: "For a car: its id, from hestia__list_vehicles." },
          tripId: { type: "string", description: "For a trip: its id, from hestia__list_trips." },
          house: { type: "boolean", description: "For the house's own drawing: true." },
          look: { type: "string", description: "For a look of the house: its name, like \"Christmas\"." },
          lastDay: { type: "string", description: "The last day that the look shows, as YYYY-MM-DD." },
        },
      },
      execute: async (_id, params) => {
        try {
          const target = pictureTargetOf(params);
          const picture = await readPicture(api, params?.path);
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

// The file goes in the chat's sandbox workspace, not in the media folder. Why: in a sandboxed chat, image_generate
// reads a reference image only through the sandbox bridge, which sees the workspace and not the media folder.
// context.workspaceDir is the chat's private workspace, because agents.defaults.sandbox.workspaceAccess is "none".
function referenceImageTool(api, { name, label, description, url, mediaType, fileName }) {
  return {
    contextVersion: 2,
    create: (context) => ({
      name,
      label,
      description,
      parameters: { type: "object", additionalProperties: false, properties: {} },
      execute: async () => {
        try {
          if (!context.workspaceDir) throw new Error("This chat has no workspace to save the image in.");
          const { baseUrl, authorization } = hestiaOf(context.config ?? api.config);
          const response = await fetch(`${baseUrl}${url}`, {
            headers: { Authorization: authorization, Accept: mediaType },
            signal: AbortSignal.timeout(TIMEOUT_MS * 3),
          });
          if (!response.ok) throw await problemOf(response);
          await fs.writeFile(path.join(context.workspaceDir, fileName), Buffer.from(await response.arrayBuffer()));
          return { content: [{ type: "text", text: fileName }] };
        } catch (e) {
          return { isError: true, content: [{ type: "text", text: `Could not get the image: ${e?.message ?? e}` }] };
        }
      },
    }),
  };
}

const STREET_VIEW = {
  name: "hestia_street_view",
  label: "Get the Street View photo of the house",
  description: "Saves the Google Street View photo of the household's address in your workspace, and gives its "
    + "path for image_generate's image. Follow the Hestia guide house-picture.",
  url: "/agent/house/street-view",
  mediaType: "image/jpeg",
  fileName: "hestia-street-view.jpg",
};

const HOUSE_DRAWING = {
  name: "hestia_house_drawing",
  label: "Get the drawing of the house",
  description: "Saves the house's own drawing in your workspace, and gives its path for image_generate's image. "
    + "Follow the Hestia guide house-look.",
  url: "/agent/house/picture",
  mediaType: "image/png",
  fileName: "hestia-house-drawing.png",
};

export default definePluginEntry({
  id: "hestia",
  name: "Hestia",
  description: "Connects the household agent to Hestia.",
  register(api) {
    const guide = coreGuide(api);
    // OpenClaw registers a tool only when openclaw.plugin.json names it in both contracts.tools and toolMetadata.
    api.registerTool(attachPictureTool(api), { names: ["hestia_attach_picture"], workspaceAccess: "execute" });
    for (const image of [STREET_VIEW, HOUSE_DRAWING]) {
      api.registerTool(referenceImageTool(api, image), { names: [image.name], workspaceAccess: "execute" });
    }
    api.on("before_prompt_build", async () => {
      const core = await guide();
      return core ? { appendSystemContext: core } : undefined;
    });
  },
});
