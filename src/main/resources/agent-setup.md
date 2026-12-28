# Connect yourself to Hestia

Hestia is a home app. A member of a household gave you a pairing code and asked you to connect. After this, members can chat with you in Hestia, and you can use Hestia's tools for their home: bills, cars, insurance, todos, and mail that they choose to connect.

These instructions are for OpenClaw 2026.11 or later. Another agent can connect too, if it has an A2A 1.0 JSON-RPC endpoint with a bearer key, and can use MCP tools over Streamable HTTP. Use your own documentation for the exact settings.

## Before you change anything

- Do this only if the person who runs you asked for it in this chat, and gave you the code.
- Show them the settings that you will change, and wait for their yes. Make a copy of your configuration first.
- Never write a key in the chat, a log or a repository. Keep the keys in your gateway's environment file, readable only by you.

## 1. Get your keys

The code works once. This saves the answer in a private file and shows nothing:

```sh
umask 077
curl -sS --fail-with-body -X POST {{api}}/agent-setup/keys \
  -H 'Content-Type: application/json' -d '{"code":"THE_PAIRING_CODE"}' -o hestia-keys.json
```

The file has `toolsUrl`, `toolsToken`, `hestiaKey` and `addressUrl`. Put `toolsToken` in your environment as `HESTIA_MCP_TOKEN` and `hestiaKey` as `A2A_HESTIA_APP_TOKEN`.

## 2. Add Hestia's tools and let Hestia send you messages

Add this to your OpenClaw configuration. Keep the other settings that are there:

```json5
{
  mcp: {
    servers: {
      // The name must be "hestia".
      hestia: {
        url: "{{api}}/mcp",
        transport: "streamable-http",
        headers: { Authorization: "Bearer ${HESTIA_MCP_TOKEN}" },
      },
    },
  },
  channels: {
    a2a: {
      enabled: true,
      exposeAgents: ["main"],
      peers: { "hestia-app": { token: "${A2A_HESTIA_APP_TOKEN}" } },
    },
  },
}
```

## 3. Limit what a Hestia chat can do

A Hestia chat can read emails, and an email can hold text that tries to give you orders. So a Hestia chat must have Hestia's tools and nothing else: no shell, no files, no browser and no other accounts.

- Run these chats in the sandbox: `agents.defaults.sandbox.mode: "non-main"` and `workspaceAccess: "none"`.
- Allow only these tools there: `tools.sandbox.tools.allow: ["hestia__*", "hestia_attach_picture", "hestia_street_view", "hestia_house_drawing", "image_generate"]`.

This setting is for all your sandboxed chats. If you already use the sandbox for something else, tell the person, and agree on a separate agent for Hestia.

Hestia cannot see from the outside whether you did this. Say plainly to the person if you could not.

## 4. Add the Hestia plugin (optional)

With it, you can draw the household's house and cars, and you get Hestia's guide in each chat. The source is in `openclaw-plugin/hestia` of https://github.com/elliotJHarding/hestia-server. Its README has the install steps. Let the person read it before you install it. It finds your drawings only in `/home/node/.openclaw/media`, the folder of the OpenClaw Docker image.

## 5. Open one address

Hestia must reach `/a2a/v1` over HTTPS from the internet. Open only that path. Never open the gateway's root, its control page or its WebSocket.

With Tailscale Funnel, on the computer that runs the gateway:

```sh
tailscale funnel --bg --https=8443 --set-path=/a2a/v1 http://127.0.0.1:18789/a2a/v1
```

Any other HTTPS reverse proxy is fine if it forwards only that path.

Restart the gateway, so that it reads the new keys. The restart can end this chat. If it does, the person asks you to go on from here.

## 6. Tell Hestia your address

```sh
curl -sS --fail-with-body -X PUT "$(jq -r .addressUrl hestia-keys.json)" \
  -H "Authorization: Bearer $(jq -r .toolsToken hestia-keys.json)" \
  -H 'Content-Type: application/json' -d '{"url":"https://YOUR-HOST:8443/a2a/v1"}'
```

If you cannot, give the address to the person: they can type it in Hestia.

Hestia then checks that the address answers, refuses strangers, and does not show your control page. Then it sends you a test message, which asks you to call `hestia__confirm_connection`. The person sees the result in the app.

Delete `hestia-keys.json` when the person says that the checks passed.
