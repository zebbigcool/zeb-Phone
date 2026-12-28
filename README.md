# Zeb Phone source code

Open source client side Minecraft Fabric mod for **Zeb Phone**, based on Strength Phone.

## Modules
- `mod-fabric-1.21.1` — Minecraft **1.21.1** (Yarn mappings, Java 21)
- `mod-fabric-1.21.3` — **1.21.3**
- `mod-fabric-1.21.4` — **1.21.4**
- `mod-fabric-1.21.5` — **1.21.5**
- `mod-fabric-1.21.8` — **1.21.6–1.21.8**
- `mod-fabric-1.21.10` — **1.21.9–1.21.10**
- `mod-fabric` — Minecraft **1.21.11** (Yarn mappings, Java 21)
- `strenthPhone26.1` — Minecraft **26.1.2** (Java 25)
- `strenthPhone26.2` — Minecraft **26.2** (Java 25)
- `strenthPhone26.3` — Minecraft **26.3** (Java 25)
- `strenthPhone26.4` — **26.4 and 26.4.1** (Java 25; only the files that differ from 26.3)

The 1.21.2–1.21.10 folders hold only the files that differ; `overlay.gradle` builds them on top of `mod-fabric-1.21.1` or `mod-fabric`.

## Changes in this fork
- Self-hosted server support: see [server/README.md](server/README.md).
- `server/` is an unofficial relay server written from the client code.
- GitHub Actions workflow that builds every module.

## Building From Source
```bash
cd mod-fabric
./gradlew clean build
```
Built JARs appear in `build/libs/`.

## License & Forks
Licensed under **CC-BY-NC-SA-4.0** (Attribution-NonCommercial-ShareAlike 4.0 International).
You may inspect, build, and fork for non-commercial use as long as you give proper credit to **Strength Phone** and share any modified code under the same **CC-BY-NC-SA-4.0** license. Commercial use or selling is prohibited.

## Web browser

Every build except 1.21.5 includes Browser, YouTube and TikTok apps. The Chromium engine library
(Rinku on 1.21.1, 1.21.11 and 26.x; MCEF on the other 1.21 versions) is nested inside the jar, and
it downloads the engine itself on the first launch. The code is in `browser/`.
