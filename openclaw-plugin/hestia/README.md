# Hestia plugin for OpenClaw

The adapter between the household agent (OpenClaw) and Hestia (meals_server). Hestia owns the data, the tools and
the guidance. OpenClaw owns the capabilities, such as `image_generate`. This plugin does only what MCP cannot do:

- `before_prompt_build`: puts Hestia's core guide (`GET /api/agent/guides/core`) in each prompt. It keeps a copy
  for 5 minutes, and keeps the last good copy when Hestia does not answer.
- `hestia_attach_picture(vehicleId, path)`: reads a PNG that `image_generate` made (only from
  `/home/node/.openclaw/media`) and sends it to `PUT /api/agent/vehicles/{id}/picture`. MCP cannot carry a file.

It uses the URL and the Authorization header of `mcp.servers.hestia` in the OpenClaw config (the main agent token).

## Install on the OpenClaw host

```sh
# Copy this folder into the gateway's state volume, then:
openclaw plugins install /home/node/.openclaw/plugins/hestia --link --force
openclaw config set plugins.entries.hestia.hooks.allowConversationAccess true
openclaw config set plugins.entries.hestia.hooks.allowPromptModification true
# Chats may use Hestia's tools, the picture tool and image_generate only:
openclaw config set tools.sandbox.tools.allow '["hestia__*","hestia_attach_picture","image_generate"]' --strict-json
```

A plugin tool needs both `contracts.tools` and `toolMetadata` in `openclaw.plugin.json`, or OpenClaw does not
register it. A prompt hook of a plugin that OpenClaw does not bundle needs the two `hooks` permissions above.
