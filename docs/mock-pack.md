# Season 1 mock pack

A ready-made set of configs, scripts and quests to test a build in Prism. Players should not get it: the `[TEST]` quests unlock stages and contain mistakes on purpose.

The quest files, layout and presets are checked by `./gradlew build`. The pack does not contain any mods.

## Install

1. Get `helianthus-season-1-mock.zip`: run `./gradlew mockPack` and take it from `build/mock-pack/`, or download the `season_1_mock_pack` artifact of a green `Build` run on `main` (GitHub wraps it in a second zip).
2. Use a fresh Forge 1.20.1 instance with the mods and versions from the [modpack guide](https://github.com/CaelusC/Helianthus-Stages/blob/main/docs/modpack-guide.md), and the Helianthus jar. Close the game.
3. In an instance that was used before, delete `minecraft/config/ftbquests/quests/`, `minecraft/ftbquests/` and `minecraft/config/helianthus_gods/gods/` first. Otherwise old chapters and gods stay next to the new ones.
4. Extract the zip into the instance folder, so its `minecraft` folder merges with the existing one. If yours is called `.minecraft`, copy the contents of `minecraft` into it.
5. Start the game and create a new world with cheats.

FTB Quests 2001.4.22 reads and saves `minecraft/config/ftbquests/quests/`. Edit the quests there, then run `/ftbquests reload`.

Check after the first start:

- `logs/latest.log` has no `Invalid config` line and no error about `ftbquests`.
- `logs/kubejs/server.log` has `Helianthus allowlist: 5 stages` and `Helianthus monopolies: 3 houses`.
- The quest book shows Shared (3 chapters), Houses (Greed, Gluttony, Vanity) and Test drills.

## Presets

The pack starts with `solo`. Switch with the script in the `minecraft` folder (macOS, Linux or Git Bash):

```sh
sh mock/use.sh party
sh mock/use.sh pinned-uuid vanity=<party uuid> greed=<party uuid>
sh mock/use.sh solo
```

Then run `/helianthus gate reload` and `/god reload`. Each switch starts from `solo`, so presets do not add up. Without the script, copy the files of `mock/base/` and then `mock/presets/<preset>/` into `config/` by hand.

| Preset | Changes |
| --- | --- |
| `solo` | Houses matched by the party names `greed`, `gluttony` and `vanity`. Quorum 0: one player at the altar is enough |
| `party` | Quorum 1: one player of each house at the altar, or the house marked ready |
| `season` | Live values: 2 for Greed and Gluttony, 1 for Vanity |
| `atomic-tiers` | The Novice and Late tiers have two stages each, which unlock in one ceremony. In Novice both stages name the seal, in Late only one does, and it still holds both |
| `pinned-uuid` | `partyId` with the full UUID. Also pins the gods file through `team#id` |
| `pinned-short` | `partyId` with the first 8 digits. Takes the same full UUIDs as arguments |
| `broken-case` | Two houses that differ only in case |
| `broken-json` | `houses.json` without its last bracket |

- Houses you do not pass to a pinned preset keep a placeholder id, so no party matches them.
- The broken files end in `.broken` inside `mock/`, so nothing loads them until you switch. Use them with a reload, not a restart: after a restart there are no previous houses to fall back to and the mod uses its built-in ones.

## Checklist

"Reset" means the [reset steps](#reset-a-claimed-test) below. Solo Prism players are operators; the unready test needs a second player without operator rights.

| Test | Do | Expect |
| --- | --- | --- |
| Nether lock | Enter a Nether portal before and after `novice_tier` | Refused, then allowed. Finishes the quest Nether Gate |
| Ceremony | `solo`, stand at an altar in survival | `starter` unlocks |
| Seal HUD | After `starter`, stand at the altar. Then claim `[TEST] Open Seal: Novice` | Sealed, then the ceremony starts |
| Quorum | `party`, stand at the altar as one house. Then mark the others ready from the console | `Quorum Pending`, then it runs |
| Atomic tier | `atomic-tiers`, open the seal and run the Novice ceremony | `/helianthus gate status` shows `novice_tier` and `novice_rites` unlocked together |
| House gate | In the party `vanity`, run `/tag <player> remove house_vanity_member`, open the Vanity chapter and hold 16 white wool. Then run `/helianthus gate reload`, which sets the tag again | House Vanity stays open and Starter Offering does not count the wool. With the tag, the gate finishes within a second and the quests open one after the other |
| Ready claim | In the party `greed` and with the tag `house_greed_member`, claim Greed: Starter Offering before `starter` is unlocked | `/helianthus gate status` shows Greed as ready |
| Wrong house | In the party `greed`, claim `[TEST] Greed: Cross-House Trap` | `WRONG_HOUSE` in the log, Vanity is not ready |
| No house | Without a party, claim `[TEST] Vanity: Reset Drill` | `NO_PARTY` or `UNMAPPED` in the log |
| No house, shared | Without a party, claim Settle In and `[TEST] Direct Unlock: Starter` | Both work |
| No house, gods | Without a party, place a Godly Altar as an operator, pick The Collector, then right-click it without operator rights | An offer. `/god speak the_collector` is refused without operator rights |
| Pinned party | Create the party, run `/helianthus gate whoami <player>`, pass its ID to `pinned-uuid`, reload, claim the drill | Works, also after renaming the party |
| Spoofed party | Second player creates another party `vanity` and claims the Vanity drill | `solo`: `AMBIGUOUS_COLLISION`. Pinned: `UNMAPPED` |
| Unready | Mark Greed ready for `endgame_tier`. A Greed player who is not an operator claims `[TEST] Greed: Unready` | `NO_PERMISSION`, Greed stays ready |
| Rollback | Switch to `broken-json` or `broken-case` and run `/helianthus gate reload` | The error is named, the old houses stay, and ready claims are refused with `CONFIG_INVALID`. Switch to `solo` and reload |
| Monopoly | After `starter`, use a bell. Then `/astages add <player> monopoly_greed` | Restricted, then allowed |

`[TEST] Gluttony: Item Reward` and `[TEST] Vanity: Raw Seal` are authoring mistakes: a house quest whose reward every house can claim. The game allows both. The repository check reports them, and the test expects exactly the mistakes in this pack.

## House gates

Greed, Gluttony and Vanity each start with a gate quest that waits for the tag `house_<h>_member`, and continue as one line of quests. The reset drills are in Test Drills, so they also work without the tag.

The mod sets the tag from the FTB party. Setting it by hand works with `/tag`, not with `/astages`. See the [modpack guide](https://github.com/CaelusC/Helianthus-Stages/blob/main/docs/modpack-guide.md#house-questlines).

The repository check fails when a house chapter has no gate, several roots, a fork or a cycle, when a quest depends on a quest of another house, and when a quest needs an item before its stage opens it. If it does not know an item that only a tag opens, add the item to `ITEM_TAGS` in `MockPackTest`.

Edit the SNBT only under `config/ftbquests/quests/`. In the repository that is `modpack_configs/mock/season_1/ftbquests/quests/`.

## Monopolies

The monopolies show how an item can be tied to a house with player stages. AStages does not know houses, so an operator has to grant the stage and take it away when a player leaves.

## Reset a claimed test

FTB Quests counts a refused command as claimed. Reset the reward, not the quest: a quest ID also resets tasks and other rewards, so items could be claimed twice.

1. Fix the cause, for example join the right party.
2. Run `/ftbquests change_progress <player> reset <reward id>` while the player is online.
3. Claim again and check `/helianthus gate status`.

| Quest | Reward ID |
| --- | --- |
| `[TEST] Greed: Reset Drill` | `4E13040600002001` |
| `[TEST] Gluttony: Reset Drill` | `4E13050600002001` |
| `[TEST] Vanity: Reset Drill` | `4E13060600002001` |
| `[TEST] Greed: Cross-House Trap` | `4E13070100002001` |
| `[TEST] Greed: Unready` | `4E13070200002001` |
| `[TEST] Gluttony: Item Reward` | `4E13070300002001` |
| `[TEST] Vanity: Raw Seal` | `4E13070400002001` |
| `[TEST] Ready By Party Id` | `4E13070500002001` |

The drills use `endgame_tier`, so they also work after the earlier tiers are unlocked. Before the real Endgame ceremony, undo them from the server console with `/helianthus gate unready <house> endgame_tier`.

## Gods

- Right-clicking a Godly Altar, or `/god speak <god>` as an operator, gives one of the three deals of the day. After an answer the god has nothing more until midnight UTC. To see all deals, set `deals_per_day` to `20` before the first visit; the `rotation` line in the log lists the pool. An accepted deal never comes back for that player.
- **Secret costs**: each god has a deal that takes more than it says, for example Free Feast of The Ravenous. The screen may not hint at it before you accept. Afterwards `/god status` shows the debt.
- **Max health**: accept Extra Hearts of The Ravenous (16 golden carrots), die, then restart the server. The hearts stay until the hour is over.
- **Global request**: run `/god global trigger the_ravenous`, open a Godly Altar and hand in items on the Request tab. `/god global clear` ends it without a penalty.
- **Debt**: accept Free Feast, die and restart. `/god status` shows the same debt. Settle Debt is only offered while you owe something.
- Some deals use items that open with `novice_tier`. Unlock it first, or you receive items you cannot use yet.
