# WynnResources

A small Fabric client mod that keeps the Wynncraft resource pack cached, so the
server never has to push it and the pack behaves like a normal resource pack you
can reorder, enable or disable.

> **Made with AI assistance.** Reviewed and tested by the maintainer, but
> provided as-is, without warranty — use at your own risk.

## Why this exists

Wynntils has an auto-apply resource pack feature, but for me it sometimes failed
to keep the Wynncraft pack applied on join — the pack ended up unselected or
vanilla handled the push instead. I wanted something that reliably caches the
pack, always answers the push itself, and gives me control over the cached
versions, so I built this small standalone mod with AI assistance.

It is not meant to replace Wynntils; it only handles the resource pack and can be
used alongside it.

## How it works

The mod hooks two Minecraft extension points: the resource pack push packet and
the pack repository.

### 1. The push is intercepted

`ClientCommonPacketListenerImplMixin` runs at the head of
`handleResourcePackPush`. A push is treated as Wynncraft when the URL host is
`wynncraft.com` or a subdomain, matches `serverFilter`, matches the host of the
last captured pack, or the hash matches the stored hash. The current server entry
is deliberately not required, because it can still be null when the packet
arrives.

For a match, the mod stores the pack id, URL and SHA-1 in
`config/wynnresources-state.json`, answers `SUCCESSFULLY_LOADED` itself, and
cancels vanilla handling, so the server never starts its own download.

### 2. The pack is downloaded and verified

The file is downloaded to `wynnresources/<sha1>.zip` with the
`Minecraft Java/<version>` user-agent the CDN requires. Bytes go to a `.part`
file first; the finished file is only moved into place after its SHA-1 matches
the advertised hash. If the request fails, an existing copy in vanilla's
`downloads/` folder can be adopted instead. On startup the last captured URL is
used to refill a missing cache.

### 3. The cache is exposed as a normal pack

A mixin adds `AutoApplyPackProvider` to `PackRepository`. It lists
`wynnresources/*.zip`, validates each file as a client resource pack, checks that
its description says "Wynncraft Resource Pack", and registers it with the id
`wynnresources_preloaded/<sha1>`. Older cached versions are exposed the same way,
which is why cache cleanup matters.

### 4. Selection and position

After Minecraft loads the saved pack list, `preload()` finds the preloaded entry.
On first use it is inserted above the vanilla pack (or above the last required
pack). Later runs keep the exact slot the user chose, even after the hash
changes. If the user disables the pack, `autoSelected` records that and the mod
does not force it back on. `autoApply=false` keeps caching and push interception,
but leaves selection to the user.

### 5. Updates and cleanup

When a download finishes, the mod selects the new file, reloads resources, and
only then deletes old pack files. Deleting before the reload fails on Windows
because the outgoing zip is still open, and a deleted file also stays in
`PackRepository` until it rescans. Cleanup therefore runs after the reload and
calls `repository.reload()` when anything was deleted. The current hash, every
selected pack, and `cacheKeepOld` newer versions are always kept. Leftovers from
a failed delete are retried at the next startup.

### 6. Feedback

Download progress is a `SystemToast` updated through
`SystemToast.addOrUpdate`, so it looks like vanilla's pack download toast. Chat
messages stay short, with the hash, URL and file path on hover. Everything is
mirrored to `wynnresources/wynnresources.log`.

### 7. Export

`/wynnresources export` verifies the current cached zip's SHA-1 and rebuilds it as
a standard zip at `resourcepacks/Wynncraft Resource Pack (<short hash>).zip`.
Wynncraft's CDN archive has stripped local headers and unusual central directory
fields that Java's `ZipFile` accepts but normal unzip tools like 7-Zip reject,
so export copies the entries through `ZipOutputStream` instead of copying the
file. The archive is then a normal resource pack that can be extracted, shared,
or enabled with or without the mod. The pack repository is reloaded so the copy
appears in the resource pack screen like any other pack. If the cached file is
corrupt, the mod starts a fresh download instead of exporting it.

## Config

`config/wynnresources.json`:

| Option | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master switch |
| `autoApply` | `true` | Keep the cached pack selected and apply updates automatically |
| `logProgress` | `true` | Show the download toast and progress lines in the mod log |
| `serverFilter` | `wynncraft.com` | Only act on pack URLs or servers containing this |
| `autoCleanCache` | `true` | Delete old cached packs automatically after an update |
| `cacheKeepOld` | `0` | How many older pack versions to keep when auto-cleaning (`0` = only the current one) |

The pack that is currently in use and any pack still selected in the resource
pack screen are never deleted. With `autoCleanCache` disabled nothing is removed
automatically; use `/wynnresources clean` when you want to clear old versions.

## Commands

In-game (client):

- `/wynnresources status`
- `/wynnresources enable|disable`
- `/wynnresources auto|manual`
- `/wynnresources apply`
- `/wynnresources export` — copy the current pack to `resourcepacks/` as a normal resource pack file
- `/wynnresources clean` — delete every cached pack that is not in use
- `/wynnresources autoclean on|off`
- `/wynnresources keep <count>` — how many old versions auto-clean keeps
- `/wynnresources log` — print the log file path
