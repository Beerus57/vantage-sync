# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Versions: [SemVer](https://semver.org/).

## [1.4.4] - 2026-12-07

### Added
- Forge 1.13–1.20.x games add a `VSYNC` field after Forge's `FML` marker in the first packet of a connection. A router in front of the server can then tell, before anything else, a Forge game with Vantage Sync from one without it, and welcome the latter elsewhere (clickable guide links) instead of the server's text-only refusal. Forge reads only the field before it, so connecting to any other server is unchanged.

## [1.4.3] - 2026-12-07

### Changed
- Refusal screens that cannot hold a clickable link (Minecraft before 1.21.6, and the text fallback on 26.3) show the guide address without `https://` or language anchor, so it is short enough to type. With a server published by the panel this is the short address `vantagewl.com/mc/<server>` instead of the 60-character link with its secret token. The 26.3 window keeps its Open and Copy buttons.

## [1.4.2] - 2026-12-06

### Fixed
- Forge 1.20.1 server: a player with Vantage Sync installed could be told to install it. The game only answers the server's check once the world has loaded (24 s measured with 76 mods), after the 10 s the server waited. The server now waits up to 2 minutes.
- Forge 1.20.1 server: a Forge 1.20.1 game without Vantage Sync stopped on Forge's own screens ("Missing required datapack registries", "Unexpected custom data from client", "Failed to synchronize registry data", or the list of missing mods), with no link to the guide. The server now checks the game's mod list itself during the handshake and answers first: the install checklist (✔ Minecraft, ✔ Forge, ✘ Vantage Sync) and the guide link, or, when Vantage Sync is there but mods are not loaded yet, which mods are missing and that restarting the game installs them.
- Forge 1.20.1 server: the "server is starting" refusal is explained (French and English) instead of Forge's English text.

### Added
- Separate messages when Vantage Sync is installed but did not answer the server, and when some mods could not be installed at the last launch (in the 9 languages).
- Checklist shows the player's Minecraft version by name (1.8 to 26.3, snapshots), in every refusal at the handshake.

## [1.4.1] - 2026-12-06

### Fixed
- Forge 1.20.1 server: a game without Forge, or on another Minecraft version, was turned away during the handshake with Forge's English message ("This server has mods that require Forge…") or Minecraft's "Incompatible client", before Vantage Sync could explain anything. It now gets the server name, the exact setup to use (Minecraft, Forge and Vantage Sync versions) in the game's own language, and the link to the guide.

## [1.4.0] - 2026-12-06

### Added
- Every loader and version from one jar: Forge 1.8 to 26.x, NeoForge (all versions, including 1.21.9+ without ModLauncher), Fabric and Quilt. Each loader runs the sync at its earliest hook: coremod on Forge 1.8–1.12.2, ModLauncher service on Forge 1.13+ and NeoForge up to 1.21.8, early bootstrap service on NeoForge 1.21.9+, `preLaunch` on Fabric and Quilt.
- Fabric and Quilt: when mods changed, the game restarts itself once, before its window opens, with the same Java options and game arguments (also with launchers that pass them through standard input).
- Forge: a coremod or startup service added by the sync triggers the same single restart, since the loader only reads those at startup.
- The server is added to the Multiplayer list before the game starts, on every version (`servers.dat` written directly; existing entries kept, previous file saved as `servers.dat_old`).
- Progress window during downloads on loaders that show nothing at that point (Fabric, Quilt, older Forge, NeoForge 1.21.9+). Not on macOS.

### Changed
- The sync core targets Java 8 and no longer depends on Gson or `java.net.http`.
- Let's Encrypt and Starfield root certificates ship in the jar and are added to Java's own, so the Java 8 runtime of older launcher profiles can download.
- Self-update on Java 8 waits for the jar to be released instead of the game process.

## [1.3.0] - 2026-12-06

### Added
- Resource packs and shader packs from the server pack can be turned on for the player: `impose` (on at every launch) or `choix` (turned on once, then the player decides). Shaders use Oculus or Iris settings.

### Fixed
- A pack made for another Minecraft version (server moved to a new version and not republished yet, or the wrong game profile launched) is no longer installed: its mods would stop the game from starting. Mods Vantage Sync had installed for another version are moved to `mods-vantagesync-<version>/` (never deleted); the pack for the right version brings the right ones back.
- On Windows, replacing the Vantage Sync mod could fail when the file was held open (AccessDeniedException); the sync was then skipped. The mod is now replaced with retries and fallbacks, and a failure there no longer stops the sync.

## [1.2.0] - 2026-12-06

### Added
- Minecraft 1.20.1 (Forge 47, Java 17). The same jar serves 1.20.1 and 26.3: the startup service places the mod built for the running version.

### Fixed
- A Vantage Sync mod built for another Minecraft version is moved to `mods-vantagesync-doublons/` instead of stopping the game.
- The jar now finds its own file on every Forge version, so self-updates are applied again.

## [1.1.0] - 2026-12-05

### Changed
- Sync now runs before Forge loads mods (a ModLauncher startup service). New or fixed mods load in the same launch: no restart prompt, and a pack whose broken mod or missing dependency was fixed on the server repairs itself at the next launch.
- The published jar holds the startup service; it places the mod itself in `mods/VantageSync-noyau.jar`.

### Fixed
- Older Vantage Sync jars left in `mods/` are moved to `mods-vantagesync-doublons/` instead of loading twice.

## [1.0.1] - 2026-12-05

### Changed
- Join gate is now an in-game dialog (Minecraft dialogs): readable text, buttons to open the guide (with the game’s link confirmation), copy the link, or leave. Falls back to the text message after 5 minutes or if the dialog cannot be sent.
- Each file is hashed once per launch instead of twice.

### Fixed
- Downloads are retried on network errors, `429` and `5xx` (up to 3 tries, `Retry-After` honored), so a busy CDN or per-IP rate limit no longer leaves the player out of sync.

## [1.0.0] - 2026-12-05

### Added
- Sync at launch: install, update and remove files from the server manifest, SHA-1 checked.
- Player-edited configs kept unless the server changes them.
- Duplicate mod jars moved aside, never deleted.
- Self-update of the mod, applied when the game closes.
- Server added to the Multiplayer list on first launch.
- Join gate with a localized message (en, fr, ru, be, uk, pl, de, es, pt).
- Restart prompt when mods changed.

[1.4.0]: https://github.com/Beerus57/vantage-sync/releases/tag/v1.4.0
[1.3.0]: https://github.com/Beerus57/vantage-sync/releases/tag/v1.3.0
[1.2.0]: https://github.com/Beerus57/vantage-sync/releases/tag/v1.2.0
[1.1.0]: https://github.com/Beerus57/vantage-sync/releases/tag/v1.1.0
[1.0.1]: https://github.com/Beerus57/vantage-sync/releases/tag/v1.0.1
[1.0.0]: https://github.com/Beerus57/vantage-sync/releases/tag/v1.0.0
