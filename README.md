<div align="center">

# Vantage Sync

**Server-driven mod sync for Minecraft Forge.**
Players add one file once. Every launch after that installs, updates and removes mods to match the server.

[![Build](https://github.com/Beerus57/vantage-sync/actions/workflows/build.yml/badge.svg)](https://github.com/Beerus57/vantage-sync/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/Beerus57/vantage-sync)](https://github.com/Beerus57/vantage-sync/releases)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![Minecraft 1.20.1 | 26.3](https://img.shields.io/badge/Minecraft-1.20.1%20%7C%2026.3-green)
![Forge 47 | 66](https://img.shields.io/badge/Forge-47%20%7C%2066-orange)

</div>

## Why

Modded servers lose players at the "install these 80 mods" step. Launchers fix that, but they are one more app to install.
Vantage Sync runs inside the game: no launcher, no extra program, nothing to update by hand.

## How it works

```
 Server owner                     Player's game                          Server
 ────────────                     ─────────────                          ──────
 publishes vantage-sync.json ──▶  at launch, before Forge loads mods:
                                  reads the manifest, downloads
                                  missing/changed files (SHA-1
                                  checked), removes old ones
                                                          joins ──────▶  checks the player is in sync,
                                                                         otherwise explains what to do
                                                                         in the player's language
```

## Features

- **Before mod loading** — sync runs as a startup service, so new mods load in the same launch and a broken pack fixed on the server repairs itself. No restart.
- **Install, update, remove** — only files it installed itself. Player's own mods are left alone.
- **Configs** — a config the player edited is kept, unless the server changes it.
- **Duplicates** — a player jar carrying the same mod id is moved to `mods-vantagesync-doublons/`, never deleted.
- **Self-update** — a new Vantage Sync published by the server is applied when the game closes.
- **Multiplayer list** — the server is added on first launch.
- **Join gate** — players without the mod, or out of date, get an in-game dialog in their language (English, French, Russian, Belarusian, Ukrainian, Polish, German, Spanish, Portuguese) with buttons to open or copy the guide. Vanilla clients included.
- **Resilient downloads** — network errors, `429` and `5xx` are retried (up to 3 tries, `Retry-After` honored); `404`, size or hash errors are not.
- **Offline-safe** — if the manifest cannot be reached, the game starts with what is installed.

## Requirements

| | |
|---|---|
| Minecraft | Forge | Java |
|---|---|---|
| 1.20.1 | 47+ | 17 |
| 26.3 | 66.1+ | 25 |

One jar for every supported version, on the client and the server. It is a startup service, not a mod: at launch it places the mod built for the running Minecraft version in `mods/VantageSync-noyau.jar`, and moves aside a copy built for another version. On 1.20.1 there are no in-game dialogs, so the join check answers with a text message.

## Setup (server owners)

1. Host a manifest over HTTPS (format below).
2. Add `vantagesync/serveur.json` to the jar:
   ```sh
   jar uf vantagesync-1.1.0.jar vantagesync/serveur.json
   ```
3. Put the jar in the server's `mods/` folder and give it to players.

Without `serveur.json` the mod does nothing.

### `vantagesync/serveur.json`

```json
{
  "nom": "My Server",
  "adresse": "play.example.com",
  "manifeste": "https://packs.example.com/vantage-sync.json",
  "page": "https://packs.example.com/"
}
```

| Field | |
|---|---|
| `nom` | Server name shown to players |
| `adresse` | Added to the Multiplayer list (optional) |
| `manifeste` | Manifest URL, HTTPS only |
| `page` | Help page opened from the join dialog (optional) |

### Manifest (format 1)

```json
{
  "format": 1,
  "nom": "My Server",
  "mc": "26.3",
  "chargeur": "forge",
  "chargeurVersion": "66.1.9",
  "generation": "3f2a…",
  "fichiers": [
    { "chemin": "mods/voicechat-forge-2.6.27+26.3.jar", "sha1": "0832bcb3…", "url": "https://cdn.modrinth.com/…" },
    { "chemin": "config/voicechat/voicechat-client.properties", "sha1": "9b1c…" }
  ],
  "mod": { "sha1": "…", "url": "https://packs.example.com/vantagesync.jar" }
}
```

- `generation` changes whenever a file changes; the server compares it at join time.
- A file without `url` is fetched next to the manifest.
- `mod` (optional) announces the Vantage Sync jar players should run.

## Security

- HTTPS only. Files come from Modrinth, CurseForge or the manifest's own host; redirects must stay on them.
- Every file is streamed, SHA-1 checked, then moved in place atomically. Limits: 256 MB per file, 2000 files.
- Paths are restricted to game folders (`mods`, `config`, `resourcepacks`, `shaderpacks`, …); no `..`, nothing outside the game directory.
- Nothing outside its own list is ever deleted.

Report vulnerabilities privately: see [SECURITY.md](SECURITY.md).

## Build

```sh
(cd versions/forge-1.20.1 && ./gradlew build)   # Java 17: the 1.20.1 mod (ForgeGradle 6)
./gradlew build                                # Java 25: build/libs/vantagesync-<version>.jar, also runs the sync test bench
```

Shared code: `src/precoce` (startup service and sync, built for Java 17) and `src/commun` (texts). Each Minecraft version keeps only its own in-game code: `src/main` (26.3) and `versions/forge-1.20.1`.

## License

[MIT](LICENSE). Mods distributed through a manifest keep their own licenses.
Minecraft is a trademark of Mojang AB. This project is not affiliated with Mojang or Microsoft.
