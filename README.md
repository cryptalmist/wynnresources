# Auto Apply

A small Fabric client mod that preloads the Wynncraft resource pack, so the
server's pack push is skipped instead of re-downloaded and re-applied on every
join.

## What it does

1. When Wynncraft pushes its resource pack, records the pack id, URL and SHA-1
   hash in `config/autoapply-state.json`.
2. Downloads the pack in the background to `autoapply/<sha1>.zip` (game dir).
3. Exposes cached packs to Minecraft's pack repository and keeps the known one
   selected at startup.
4. If the server pushes the pack again and the matching cached pack is already
   selected, cancels the push and replies `SUCCESSFULLY_LOADED` - no download,
   no resource reload.
5. On game start, HEADs the stored URL and downloads a newer pack if the
   server's copy changed.

## Config

`config/autoapply.json`:

| Option | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master switch |
| `autoApply` | `true` | Cancel the server push when the cached pack is ready |
| `checkForUpdates` | `true` | HEAD the pack URL on startup |
| `logProgress` | `true` | Log download progress |
| `serverFilter` | `wynncraft.com` | Only act on servers whose address contains this |

In-game (client): `/autoapply status`, `/autoapply enable|disable`,
`/autoapply apply|manual`, `/autoapply check`.

## Building

Builds run in GitHub Actions (`.github/workflows/build.yml`), so nothing heavy
runs on your PC.

1. Create an empty repository on GitHub.
2. Push this folder:
   ```
   git remote add origin https://github.com/<you>/<repo>.git
   git push -u origin master
   ```
3. Open the repository's **Actions** tab, wait for the `Build` run to finish.
4. Download the `autoapply-jar` artifact from the run summary.
5. Drop the jar into `.minecraft/mods` together with Fabric Loader and Fabric API.
