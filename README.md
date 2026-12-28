# Zeb Phone source code

Open source client side Minecraft Fabric mod for **Zeb Phone**, based on Strength Phone.

## Modules
- `mod-fabric` — Minecraft **1.21.11** (Yarn mappings, Java 21)
- `strenthPhone26.1` — Minecraft **26.1** (Java 25)
- `strenthPhone26.2` — Minecraft **26.2** (Java 25)
- `strenthPhone26.3` — Minecraft **26.3** (Java 25)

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
