# Hestia plugin for OpenClaw

The adapter between the household agent (OpenClaw) and Hestia (hestia-server). Hestia owns the data, the tools and
the guidance. OpenClaw owns the capabilities, such as `image_generate`. This plugin does only what MCP cannot do:

- `before_prompt_build`: puts Hestia's core guide (`GET /api/agent/guides/core`) in each prompt. It keeps a copy
  for 5 minutes, and keeps the last good copy when Hestia does not answer.
- `hestia_attach_picture(path, vehicleId | tripId | house: true | look, lastDay)`: reads a PNG that `image_generate` made (only from
  the `media` folder in OpenClaw's state folder) and sends it to `PUT /api/agent/vehicles/{id}/picture`, or with `tripId` to
  `PUT /api/agent/trips/{id}/picture`, or with `house: true` to
  `PUT /api/agent/house/picture`, or with `look` to `PUT /api/agent/house/look`. MCP cannot carry a file.
- `hestia_street_view()`: gets the Street View photo of the house (`GET /api/agent/house/street-view`) and saves it
  as `hestia-street-view.jpg` in the chat's sandbox workspace, for `image_generate` to read as its reference image.
  Not in the media folder: in a sandboxed chat, `image_generate` reads a reference image only through the sandbox
  bridge, which sees the workspace only.
- `hestia_house_drawing()`: the same for the house's own drawing (`GET /api/agent/house/picture`, saved as
  `hestia-house-drawing.png`), which the agent dresses up as a look.

It uses the URL and the Authorization header of `mcp.servers.hestia` in the OpenClaw config (the main agent token).

## Install on the OpenClaw host

```sh
# Copy this folder into plugins/hestia in OpenClaw's state folder, then install it from there.
# The state folder is /home/node/.openclaw in the Docker image, and normally ~/.openclaw without Docker.
openclaw plugins install ~/.openclaw/plugins/hestia --link --force
openclaw config set plugins.entries.hestia.hooks.allowConversationAccess true
openclaw config set plugins.entries.hestia.hooks.allowPromptModification true
# Chats may use Hestia's tools, the picture tools and image_generate only:
openclaw config set tools.sandbox.tools.allow '["hestia__*","hestia_attach_picture","hestia_street_view","hestia_house_drawing","image_generate"]' --strict-json
```

A plugin tool needs both `contracts.tools` and `toolMetadata` in `openclaw.plugin.json`, or OpenClaw does not
register it. A prompt hook of a plugin that OpenClaw does not bundle needs the two `hooks` permissions above.
