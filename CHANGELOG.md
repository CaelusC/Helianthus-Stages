# Changelog

## 1.2.0

- **Quest rewards**: `/helianthus gate ready "{team_id}" <stage>` marks a house ready from an FTB Quests command reward. Keep the quotes around `{team_id}` and give the reward elevated permissions.
- **`requiresQuest`**: this is the name of an AStages server stage (or another stage in `stages.json`), not an FTB Quests id. The altar stays sealed until that stage exists. Open it with `/astages server add <name>`.
- **Gods**: the `/god` commands, with chat deals, debts and config in `helianthus_gods`.
- **Forge**: 47.1.47 or newer is now required, as FTB Teams needs it.
- **Downloads**: every `main` build uploads the mod jar as a GitHub Actions artifact, and `v*` tags attach it to a GitHub Release.

See the [modpack guide](https://github.com/CaelusC/Helianthus-Stages/blob/main/docs/modpack-guide.md) for setup.
