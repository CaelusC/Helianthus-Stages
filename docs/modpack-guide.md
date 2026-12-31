# Modpack guide

Checked on a Forge 47.4.0 dedicated server with AStages 2.5.3, FTB Teams 2001.3.2, FTB Quests 2001.4.22, FTB Library 2001.2.13, Architectury 9.2.14, KubeJS 2001.6.5-build.26 and Rhino 2001.2.3-build.10.

## Install the templates

1. Copy `modpack_configs/helianthus_stages/` to `config/helianthus_stages/`.
2. Copy `modpack_configs/kubejs/server_scripts/helianthus_gating.js` to `kubejs/server_scripts/`.
3. Optional: copy a season over it, see [Change houses and gods](#change-houses-and-gods).

Each house needs an FTB party whose name matches `team` in `houses.json`. FTB Teams reports the name as `greed#1a2b3c4d`; the mod ignores the suffix. Letters are case-sensitive.

## FTB Quests rewards

Add a **Command** reward and turn on its elevated permissions option. Without it the command runs with the player's own permissions and is refused.

| Goal | Command |
| --- | --- |
| Mark the player's house ready | `/helianthus gate ready "{team_id}" novice_tier` |
| Unlock a stage without a ceremony | `/helianthus gate unlock novice_tier` |
| Open a stage sealed by `requiresQuest` | `/astages server add quest_apprentice_trial` |

- The house comes first, then the stage.
- Use `{team_id}` with the quotes. It contains a `#`, which the command does not accept unquoted. `{team}` is the display name.
- `ready` does not unlock anything. It counts the house as ready, so the altar does not need its players. At least one player still has to stand at the altar to run the ceremony.
- Completing the ceremony and `gate unlock` both add the AStages stage, show the title, send the broadcast and run `onUnlockCommands`.
- `requiresQuest` is not an FTB Quests id. It is the name of an AStages server stage (or another stage in `stages.json`) that has to exist first. AStages prints "not recognized" for a stage no restriction uses, but still adds it.
- Stages with the same `order` form a tier. One ceremony unlocks all of its available stages together, and a `requiresQuest` on one of them seals the whole tier. A house can be marked ready through any stage of the tier.
- `/helianthus gate reload` aborts running ceremonies.
- `onUnlockCommands` run from the server at world spawn. To play a sound for everyone, use `execute as @a at @s run playsound <sound> master @s ~ ~ ~`.

## AStages gating

`helianthus_gating.js` locks the Nether until `novice_tier`, enchanting tables and anvils until `apprentice_tier`, and the End and elytra until `master_tier`:

```js
AStages.addRestrictionForDimension('helianthus/nether', 'novice_tier', 'minecraft:the_nether')
AStages.addRestrictionForItem('helianthus/elytra', 'master_tier', 'minecraft:elytra')
```

The arguments are a unique restriction id, the stage (`astagesStage` in `stages.json`), and what to lock. `addRestrictionForItem` accepts several items. Restart the server after editing the script.

The mod grants stages to the whole server, not to one player. `/astages server info` lists them.

## Change houses and gods

`modpack_configs/examples/season_1/` has the houses Greed, Gluttony and Vanity with The Collector, The Ravenous and The Rapturous. Nothing in the Java code depends on these names.

1. Stop the server and back up `config/helianthus_stages/` and `config/helianthus_gods/`.
2. Delete `config/helianthus_gods/gods/`, otherwise the old gods stay active next to the new ones.
3. Copy the two folders of the season into `config/`.
4. Name the FTB parties after the `team` values.
5. Start the server, or run `/helianthus gate reload` and `/god reload` if it is running.

To write your own season, keep these in sync:

| File | Must match |
| --- | --- |
| `helianthus_stages/houses.json` `team` | The FTB party name |
| `helianthus_gods/houses.json` `team` | The same party name |
| `gods/<id>/god.json` `id` | The folder name |
| `gods/<id>/god.json` `house` | An `id` in `helianthus_gods/houses.json` |

A file with errors is rejected and the previous config stays active; the reload command lists the errors. Unlocked stages, debts and active deals are stored in the world, not in the config, so a new season in an old world keeps them. Debts are stored per god id.
