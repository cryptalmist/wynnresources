# WynnResources

A small Fabric client mod that preloads the Wynncraft resource pack, so the
server's pack push is skipped instead of re-downloaded and re-applied on every
join.

## What it does

1. When Wynncraft pushes its resource pack, records the pack id, URL and SHA-1
   hash in `config/wynnresources-state.json`.
2. Downloads the pack in the background to `wynnresources/<sha1>.zip` (game dir).
3. Exposes cached packs to Minecraft's pack repository and keeps the known one
   selected at startup, directly above the vanilla pack so any pack you place
   higher still overrides it.
4. If the server pushes the pack again and the matching cached pack is already
   selected, cancels the push and replies `SUCCESSFULLY_LOADED` - no download,
   no resource reload.
5. On game start, HEADs the stored URL and downloads a newer pack if the
   server's copy changed.
6. Writes every step to the game log and mirrors it in chat; download progress
   is shown on the action bar.
7. Cleans the cache after a new download: keeps the pack the server expects and
   the newest file, removes the rest.

## Config

`config/wynnresources.json`:

| Option | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master switch |
| `autoApply` | `true` | Cancel the server push when the cached pack is ready |
| `checkForUpdates` | `true` | HEAD the pack URL on startup |
| `logProgress` | `true` | Log download progress |
| `serverFilter` | `wynncraft.com` | Only act on servers whose address contains this |

In-game (client): `/wynnresources status`, `/wynnresources enable|disable`,
`/wynnresources apply|manual`, `/wynnresources check`.
