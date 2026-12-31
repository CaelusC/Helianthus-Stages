# Helianthus Stages

A Forge 1.20.1 mod with three modules in one jar:

- `com.helianthus.core`: shared config loading, placeholders, clock and bridge interfaces
- `com.helianthus.stages`: the altar ceremony, stage gating and `/helianthus`
- `com.helianthus.gods`: gods, deals and `/god`

AStages and FTB Teams are optional. Without them the mod still loads, but stages are only tracked by the mod and players have no house.

## Build and test

| Command | What it does |
| --- | --- |
| `./gradlew test` | Unit tests |
| `./gradlew build` | Unit tests and the release jar in `build/libs/` |
| `./gradlew runGameTestServer` | GameTests on a real server, in `build/gametest-run/` |

`runGameTestServer` fails when a test fails, and also when the server never gets as far as running the tests. Minecraft exits with code 0 when it fails to start, so the task checks the log for the "All N required tests passed" line. CI runs `build` and `runGameTestServer` as two parallel jobs.

## Docs

- [Modpack guide](docs/modpack-guide.md): FTB Quests rewards, AStages gating, season houses and gods
- [Release checklist](docs/release-checklist.md): manual checks in game
- [Changelog](CHANGELOG.md): what changed in each release
