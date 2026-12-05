# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Versions: [SemVer](https://semver.org/).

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

[1.2.0]: https://github.com/Beerus57/vantage-sync/releases/tag/v1.2.0
[1.1.0]: https://github.com/Beerus57/vantage-sync/releases/tag/v1.1.0
[1.0.1]: https://github.com/Beerus57/vantage-sync/releases/tag/v1.0.1
[1.0.0]: https://github.com/Beerus57/vantage-sync/releases/tag/v1.0.0
