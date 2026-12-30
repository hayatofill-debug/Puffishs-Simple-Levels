# Puffishs Simple Levels

Adds the concept of levels to Puffish's Skills.

[English](docs/en/README.md) | [日本語](docs/ja/README.md)

[![CurseForge Downloads](https://img.shields.io/curseforge/dt/1912435?logo=curseforge)](https://www.curseforge.com/minecraft/mc-mods/puffishs-simple-levels)

## Branches & Versions
- `main`: Latest version (currently Minecraft 1.21.11)
- `mc/1.21.3` / tag `v0.1.0-mc1.21.3`: Minecraft 1.21.3 baseline
- `mc/1.21.4` / tag `v0.1.0-mc1.21.4`: Minecraft 1.21.4 branch
- Additional `mc/*` branches for intermediate versions as needed

## Requirements
- Minecraft 1.21.3 – 1.21.11 (varies by branch)
- Fabric or NeoForge
- Puffish's Skills Mod

## Documentation
- Detailed usage (`metadata`, `refund_mode`, rewards, connections, reset): [English](docs/en/README.md) / [日本語](docs/ja/README.md)

## Known Issues
- **Fabric (Legacy World Upgrade):** When opening a pre-update world on Fabric for the first time, skill levels may temporarily appear as `0` or fail to re-unlock due to join-time sync timing. Running the reset command once resyncs the state and persists across rejoins/reloads (does not occur on new worlds).

## License
This project is licensed under the MIT License. See [LICENSE](LICENSE) for details.

## Credits
Project structure based on the MultiLoader Template.
