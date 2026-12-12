# WynnResources

A small Fabric client mod that keeps the Wynncraft resource pack cached, so the
server never has to push it and the pack behaves like a normal resource pack you
can reorder, enable or disable.

## What it does

1. When Wynncraft pushes its resource pack, records the URL and SHA-1 hash in
   `config/wynnresources-state.json`.
2. Always answers the push with `SUCCESSFULLY_LOADED`, so the server never
   downloads or applies its own copy and you can join with the pack skipped.
3. Downloads the pack in the background to `wynnresources/<sha1>.zip` (game dir),
   using the same `Minecraft Java/<version>` user-agent vanilla uses (the
   Wynncraft CDN rejects everything else). If the cache is missing at startup,
   the last known URL is fetched right away.
4. Exposes cached packs to Minecraft's pack repository, so the pack shows up in
   the resource pack screen like any other pack.
5. On first use it is placed directly above the vanilla pack; after that
   Minecraft remembers its position, so you can move it up/down or disable it
   and the mod will leave your choice alone.
6. When Wynncraft updates the pack, the new file is downloaded, verified and
   swapped into the same slot. Old files are pruned automatically.
7. Logs to the game log; important events appear as short colored chat lines
   with extra details (hash, URL, file path) shown when you hover them, and
   download progress uses the action bar.

## Config

`config/wynnresources.json`:

| Option | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master switch |
| `autoApply` | `true` | Keep the cached pack selected and apply updates automatically |
| `logProgress` | `true` | Show download progress on the action bar |
| `serverFilter` | `wynncraft.com` | Only act on pack URLs or servers containing this |

In-game (client): `/wynnresources status`, `/wynnresources enable|disable`,
`/wynnresources auto|manual`, `/wynnresources apply`.
