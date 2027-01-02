# Modpack guide

Checked on a Forge 47.4.0 dedicated server with AStages 2.5.3, FTB Teams 2001.3.2, FTB Quests 2001.4.22, FTB Library 2001.2.13, Architectury 9.2.14, KubeJS 2001.6.5-build.26 and Rhino 2001.2.3-build.10.

## Install the templates

1. Copy `modpack_configs/helianthus_stages/` to `config/helianthus_stages/`.
2. Copy `modpack_configs/kubejs/` over the `kubejs/` folder of the instance. The script needs `kubejs/config/helianthus_allowlist.json`.
3. Optional: copy `modpack_configs/ftbquests/` to `config/ftbquests/`. This replaces your own quests, so back them up first.
4. Optional: copy a season over it, see [Change houses and gods](#change-houses-and-gods).

Each house needs an FTB party whose name matches `team` in `houses.json`. FTB Teams reports the name as `greed#1a2b3c4d`; the mod ignores the suffix. Upper and lower case do not matter, so two houses may not differ only in case. A player without a party belongs to no house.

To test a build with Season 1 houses, quests and edge cases already set up, use the [mock pack](mock-pack.md) instead.

## Pin the house parties

Party names are not unique: anyone can create a second party called `vanity`. Before going live, pin each house to one party with `partyId` in `helianthus_stages/houses.json`:

```json
[
  {"name": "Greed", "team": "greed", "color": "yellow", "partyId": "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d"},
  {"name": "Vanity", "team": "vanity", "color": "light_purple", "partyId": "deadbeef"}
]
```

1. Create the parties.
2. As an operator, run `/helianthus gate whoami <player>` for a member of each party. It prints the party name, the party ID and the matched house.
3. Copy the ID into `partyId`. Use the full UUID; the first 8 digits, as in `vanity#deadbeef`, also work.
4. Run `/helianthus gate reload`.

- A pinned house only accepts that party, also at the altar, and keeps accepting it after a rename. `team` stays the name used in commands and saved readiness, so do not change it.
- `"team": "vanity#deadbeef"` without `partyId` also pins a house. Do not combine the two.
- A house without a pin still matches by name. If two parties share that name, neither counts as the house until you pin it or one party is renamed.
- `helianthus_gods/houses.json` has no `partyId`. To pin a house there, write `"team": "vanity#deadbeef"`. This needs the current party name, so update it after a rename.

Each refused claim logs `House claim denied` with an `outcome`, the player, the party and its ID. `sameName` lists the IDs of all parties with that name.

| `outcome` | Meaning |
| --- | --- |
| `NO_PARTY` | The player is in no party |
| `UNMAPPED` | The party is no house, or has the name of a house pinned to another party |
| `AMBIGUOUS_COLLISION` | Several parties have the name of an unpinned house |
| `WRONG_HOUSE` | The player belongs to another house |
| `UNKNOWN_HOUSE` | The command names a house that is not in `houses.json` |
| `CONFIG_INVALID` | `houses.json` has errors |
| `NO_PERMISSION` | A player who is not an operator ran `unready` |

## FTB Quests rewards

Add a **Command** reward and turn on its elevated permissions option. Without it the command runs with the player's own permissions and is refused.

| Goal | Command |
| --- | --- |
| Mark the player's house ready | `/helianthus gate ready "{team_id}" novice_tier` |
| Unlock a stage without a ceremony | `/helianthus gate unlock novice_tier` |
| Open a stage sealed by `requiresQuest` | `/astages server add quest_novice_trial` |

- The house comes first, then the stage.
- Use `{team_id}` with the quotes. It contains a `#`, which the command does not accept unquoted. `{team}` is the display name.
- A player can only mark their own house, also through an elevated reward or as an operator. The party is checked when the reward is claimed. Without a house party, or while `houses.json` has errors, the claim is refused, nothing changes and the server log gets a `House claim denied` warning. The console and command blocks can name any house.
- To tie a reward to one house, name it: `/helianthus gate ready vanity novice_tier`. Only Vanity players can claim that.
- FTB Quests does not know that a command was refused and still counts the reward as claimed. See [Recover a denied reward](#recover-a-denied-reward).
- Only `gate ready` checks the house. Items, `/astages server add` and `gate unlock` go to whoever claims them, so keep them on shared quests. Let house quests progress through `/helianthus gate ready "<house>" <stage>` only.
- `/helianthus gate unready` does not work as a quest reward. It needs the console, a command block or a real operator of that house; elevated permissions are not enough.
- Players without a party can still claim those shared rewards, speak to gods at a Godly Altar and take deals.
- `ready` does not unlock anything. It counts the house as ready, so the altar does not need its players. At least one player still has to stand at the altar to run the ceremony.
- Completing the ceremony and `gate unlock` both add the AStages stage, show the title, send the broadcast and run `onUnlockCommands`.
- `requiresQuest` is not an FTB Quests id. It is the name of an AStages server stage (or another stage in `stages.json`) that has to exist first. AStages prints "not recognized" for a stage no restriction uses, but still adds it.
- Stages with the same `order` form a tier. One ceremony unlocks all of its available stages together, and a `requiresQuest` on one of them seals the whole tier. A house can be marked ready through any stage of the tier.
- `/helianthus gate reload` aborts running ceremonies.
- `onUnlockCommands` run from the server at world spawn. To play a sound for everyone, use `execute as @a at @s run playsound <sound> master @s ~ ~ ~`.

### Recover a denied reward

1. Find the `House claim denied` line in the server log and fix its cause, for example the pin or the player's party.
2. In the quest editor, copy the ID of the command reward, not of the quest.
3. While the player is online and in the right party, run `/ftbquests change_progress <player> reset <reward id>`.
4. The player claims the reward again. Check it with `/helianthus gate status`.

With the quest ID instead, the command also resets the task progress of the whole party and that player's other rewards, so items could be claimed twice.

If the quest does not matter, skip the reset and run `/helianthus gate ready <house> <stage>` from the console.

The sample chapters in `modpack_configs/ftbquests/` have one chapter per stage: gather items, finish the trial that opens the seal, then report the house as ready. The first house to claim a trial opens the seal for everyone.

## House questlines

A chapter that belongs to one house starts with a gate quest, so other players cannot work through it. The [mock pack](mock-pack.md) has one for each house.

- The gate has a single **Game Stage** task for `house_<h>_member`, where `<h>` is the `team` value, for example `house_vanity_member`. Its text says whose questline it is and nothing about the other houses.
- Every other quest has exactly one dependency: the quest before it.
- Set `progression_mode: "linear"` on the chapter. With `flexible`, FTB Quests counts items for quests that are still locked.
- No quest outside the chapter may depend on a quest in it, and the chapter may not depend on another house.
- Never grant the tag from gods, deals, shared quests or scripts. Players without a house do not need it for shared quests or the gods.

The gate only controls the quest book. `/helianthus gate ready "<house>" <stage>` still checks the party, also when an operator finishes a quest by hand.

### Grant and revoke membership

FTB Quests reads the vanilla player tags here, not AStages stages, so `/astages add` does not open the gate. With a mod that replaces this, such as FTB XMod Compat, test the gate first. `/tag` needs the player to be online.

With FTB Teams installed the mod sets the tag itself, from the same mapping and pins as the altar. It checks a player at login and when they join, leave, switch or are kicked, and everyone online after a party is renamed or deleted and after `/helianthus reload` or `/helianthus gate reload`. An offline player is corrected at the next login.

Every check writes `House tag sync` to the log, with a `reason`:

| `reason` | Meaning |
| --- | --- |
| `added`, `removed` | The tag was changed. Tags of other houses are always removed |
| `unchanged` | The player already has the right tag |
| `unmapped_team` | The player is in no party, or in one that is no house |
| `collision_skipped` | Several parties have the name of an unpinned house. Nobody new gets its tag, and members keep theirs. [Pin the house](#pin-the-house-parties) |
| `missing_player` | The player was offline |
| `sync_error` | Something failed, for example `houses.json` has errors. The tags stay as they are |

Operators can still use `/tag <player> add house_vanity_member`, for example during a collision. The next check removes a tag that does not fit the party, so fix the party as well. Without FTB Teams the mod never touches the tags.

One player with the tag opens the gate for the whole party, and a player's own progress is merged into a party they join. If the wrong party already finished the gate, run `/ftbquests change_progress <player> reset <gate quest id>` once the tag is gone. This resets the gate for the whole party of that player. Later quests that were already finished need the same.

The old house keeps its progress.

### Rules for writing quests

These also apply to quests written by an AI:

- Edit SNBT only under `config/ftbquests/quests/`. Files in other folders are not loaded.
- A quest that opens or readies a stage may only ask for items of earlier stages. The same goes for every quest before it. Iron and shields open with `starter`, so they can lead to `novice_tier` but not to `starter`.
- Keep wood and stone tools, basic food, beds, chests and torches in `exempt`. Players need them before the first ceremony.
- A stage may not wait for something that only it or a later stage opens.

## Stage tree

| Stage | `order` | Sealed by | Opens |
| --- | --- | --- | --- |
| `starter` | 0 | | Iron and gold gear, farming, building blocks |
| `novice_tier` | 1 | `quest_novice_trial` | Diamonds, redstone, the Nether |
| `mid_tier` | 2 | `quest_mid_trial` | Enchanting, brewing, diamond gear, pistons, hoppers, TNT |
| `late_tier` | 3 | `quest_late_trial` | Netherite, the End, ender chests |
| `endgame_tier` | 4 | `quest_endgame_trial` | Elytra, shulker boxes, beacons |

Give every new stage its own `order`. Stages with the same `order` unlock in one ceremony, and a seal on one holds all of them.

## AStages gating

AStages itself allows every item that no restriction names. `helianthus_gating.js` turns that around for the mods in `denyMods`: everything is locked, and `helianthus_allowlist.json` lists what each stage opens.

- `exempt` is never locked: basic food, wood and stone tools, beds, chests. Players need these before the first ceremony.
- `stages` uses the `astagesStage` names, in the order they unlock. An item listed twice, also through a tag, opens with the earlier stage.
- Whatever is not listed stays locked for good, because nothing grants `unlistedStage`. That covers command blocks, spawn eggs and spawners.
- `dimensions` locks a dimension until a stage.
- `mods` (optional, per stage) opens a whole mod with that stage and locks it before. A later stage can hold back single items of it by listing them, an earlier one can open single items.
- `recipes` (optional, per stage) locks all recipes of a namespace until that stage, for mods that only add recipes.

Only `minecraft` is in `denyMods`. Items of other mods stay open until you add the mod id there and list its items, so do this for every content mod, or name the mod under `mods` of a stage. The live Season 1 list does that, see [season-1-allowlist.md](season-1-allowlist.md).

`helianthus_high_risk.json` is only read by the tests: `never` may not be listed at all, and `notEarly` (teleporters, storage with heavy NBT, items used for dupes) may not open in `exempt` or `starter`. Run `./gradlew test runGameTestServer` after editing the vanilla lists.

Restart the server after editing the script or the list. `logs/kubejs/server.log` then shows `Helianthus allowlist: 5 stages`.

The mod grants stages to the whole server, not to one player. `/astages server info` lists them.

## Gods at the altar

There are two altars, and neither does the work of the other:

| Block | Purpose |
| --- | --- |
| `helianthus_stages:helianthus_altar` | Stage ceremonies. Right-clicking it does nothing |
| `helianthus_stages:godly_altar` | The deals of one god. Put one in each temple |

Both are unbreakable outside creative mode and have no recipe.

1. Place a Godly Altar as an operator. A screen asks which god it belongs to.
2. If you closed the screen, right-click the altar to open it again, or run `/god bind <god> [pos]`. Without a position the command takes the altar you look at.
3. From then on a right-click opens that god for every player. To change the god, run `/god unbind [pos]` first.

- Players get no answer from an altar without a god. Only operators see the selection screen.
- The god is stored in the block and in `data/helianthus_gods.dat`. If the two differ, the block wins, and a `mismatch` line is logged.
- Removing an altar removes its binding.
- Sneak with an item in hand to place blocks against a Godly Altar.
- `/helianthus gate bind` is something else: it picks the stage of a ceremony.

**Updating**: bindings on Helianthus Altars and other blocks no longer count, and `/god bind any` is gone. Place Godly Altars instead.

`config/helianthus_gods/settings.json` decides whether gods can also be reached without an altar:

```json
{"require_altar_for_gods": true}
```

The file has more settings, see [Daily deals](#daily-deals) and [Global requests](#global-requests). A missing one uses its default.

With `true`, the default, `/god speak` only works for operators, and events with `offer: true`, such as login greetings, are dropped together with their text. Events without an offer, such as debt reminders, still show. With `false` both work for everyone. Run `/god reload` after a change.

The log has a `[helianthus/gods]` line for each `bind`, `unbind`, `unbound`, `open`, `denied`, `suppressed`, `mismatch`, `rotation`, `duplicate_deal`, `debt_penalty`, `tithe`, `debt_tier` and `tier_interest`, and for the `global_*` and `debt_transfer_*` events. The `detail` of a denial is `altar_required`, `not_an_altar`, `unbound`, `unknown_god`, `not_operator`, `too_far` or `not_bound`.

Opening an altar writes nothing to the chat, and neither does accepting or declining there. Only errors do. `/god speak` still shows the offer in the chat as well.

### Daily deals

Once per rotation each god draws a few deals, the same for everyone. A player gets the first one that fits them and can answer once per god until the next rotation. The offer stays open until then.

| Setting | Default | Meaning |
|---|---|---|
| `deals_per_day` | `3` | Deals drawn per god |
| `rotation_hours` | `24` | Length of a rotation, at least 24 |
| `rotation_offset_minutes` | `0` | Moves the reset away from midnight UTC |

- **Each deal only once**: an accepted deal never comes back for that player. This is stored in the world, so a god runs out of deals for a player at some point. Add new deals with new `id`s, and give each god several that lower debt.
- The pool is drawn when the first player asks. New settings and new deals count from the next rotation.
- `offerCooldownSeconds` and `offerExpirySeconds` in `god.json` and `cooldownSeconds` in deals are gone. Old files that still have them load fine.

Effects in `gain`, `cost` and `hiddenCost`:

| `type` | `amount` |
|---|---|
| `item` | Count, with the id in `item` |
| `levels`, `debt` | Levels, debt |
| `max_health` | Half hearts. Undone after `durationSeconds`, permanent with `0` |
| `food` | Half drumsticks, together with saturation |
| `effect` | Level of the status effect, with its id in `effect` and its time in `seconds`. Milk does not cure it. As a cost it is a curse: it comes back after death and ends at a fixed real time, also while the player is offline. As a gain it is a normal potion effect and ends with death |

Players of another house get the weighting of `god.json` on the amounts. For a status effect it changes the time, not the level.

### Debt limits and tithes

Both are optional in `god.json`. Every Season 1 god has them, the sample gods do not.

```json
"debtLimit": {
  "cap": 40, "repaymentHours": 168, "interestPercent": 10, "repeatHours": 24, "maxStep": 3, "lockoutStep": 2,
  "penalty": [{"type": "max_health", "amount": 2}]
},
"tithe": {
  "item": "minecraft:gold_ingot", "amount": 32, "debt": 5,
  "surchargePercent": 25, "maxSurchargePercent": 150, "decayDays": 3, "perDay": 1
}
```

| `debtLimit` | Default | Meaning |
|---|---|---|
| `cap` | required | A debt above this is punished at once |
| `repaymentHours` | `168` | So is any debt this long after the player last owed nothing. Real time |
| `repeatHours` | `24` | Time between two penalties. Also how long the `max_health` part lasts |
| `interestPercent` | `10` | Debt added each time, but never above twice the cap |
| `maxStep` | `3` | The `penalty` is multiplied by the step: once, twice, and so on up to this |
| `lockoutStep` | `2` | From this step on the god makes no deals. `0` never locks |

- It ends when the debt is at or below the cap and not past its time, and the last penalty has run its `repeatHours`. Paying does not cut that short, only paying everything does. A debt past its time has to be paid in full.
- Penalties are only charged while the player is online and alive, and missed ones do not add up.
- Debts from before the update get the full time from the next login.
- **Tithe**: the button on the Debts tab of that god's altar takes the items and lowers the debt, also during a lockout. It gives nothing else, and the time to repay keeps running. A god with a `debtLimit` needs one. Choose an item that is open from the first tier.
- **Tithe price**: each tithe makes the next one to that god `surchargePercent` more expensive, up to `maxSurchargePercent`. One such step wears off for every `decayDays` without a tithe. A god takes `perDay` tithes between two daily resets. The values above are the defaults.
- The top left corner shows a player's total debt and debt tier, a warning from 80% of a cap or 24 hours before the time is up, and the time left for a global request.
- `/god stats` shows every player the debt of each house and the items it gave to global requests. Players count for the house they were last seen in.

### Debt tiers

`config/helianthus_gods/debt_tiers.json` turns the debt to all gods together into a curse. It is created with these tiers, also in existing worlds. An empty list `[]` turns them off.

| Tier | Debt | One upside a day | One downside a day |
|---|---|---|---|
| Marked | 1 | 10% XP, 10% ore and mob drops, 8% move speed | Hunger, particles, 10% less natural healing |
| Indebted | 15 | 20% XP, 15% from deals, 10% mining speed | 1 heart, 15% fall and fire damage, half the saturation from food |
| Cursed | 30 | 15% damage, rare deals twice as often, 20% crits and boss loot | 2 hearts, 25% damage taken, no natural healing above half hunger |
| Forsaken | 45 | none | Always: 3 hearts, no deals from any god, 10% interest a day |

- Each player draws one entry of `upsides` and one of `downsides` per tier and day, at the same reset as the daily deals. The draw depends only on the player, the day and the tier and is saved, so neither death, milk, a restart nor leaving the tier changes it. `fixed` entries always count.
- Each entry has a `type`, a `text` that players read, and an `amount` in percent. For `max_health` it is half hearts, and `particles` and `no_regen` have none.
- Upsides: `xp`, `luck` (chance to get each ore or mob drop twice), `speed`, `deal_payout` (not for paid back debt), `mining_speed`, `damage`, `rare_deals` (`100` is twice as often, rare is a weight below the god's average), `crit_and_boss_loot`.
- Downsides: `hunger` (percent of the vanilla Hunger effect), `particles`, `slow_regen`, `max_health`, `fall_and_fire`, `less_saturation`, `damage_taken`, `no_regen`.
- The last tier can have `forsaken: true` and an `interestPercent`. The interest comes at each daily reset for gods with a `debtLimit`, up to twice their cap. A god that already charges its own interest adds none, and missed days do not add up.
- A god without a tithe still makes deals with a forsaken player, as its debt could not be paid otherwise.
- The caps and deadlines of the gods work as before, next to the tiers.

### Taking over debt

On the Debts tab a player with enough debt to that god can pick another player and an amount and ask them to take it over. The other player gets a chat message with two buttons, and the same buttons on their own Debts tab. Nothing moves before they accept. The settings are in `debt_transfer` of `settings.json`:

| Setting | Default | Meaning |
|---|---|---|
| `discount_percent` | `10` | Part that is forgiven, rounded down but at least 1 debt |
| `min_amount` | `10` | Smallest amount, at least 2. Low values let players erase debt in small pieces |
| `lock_hours` | `48` | Debt that was taken over cannot be passed on for this long |
| `min_hours_since_join` | `24` | The receiver first joined at least this long ago |
| `expiry_seconds` | `60` | Time to answer |

- Both players have to be online, and a player can have one open request on each side.
- It is refused if the receiver would be above the cap of the god or reach the forsaken tier.
- The older of the two deadlines counts for the receiver.

### Ledger Plaque

`helianthus_stages:ledger_plaque` is an unbreakable plaque for a wall, two blocks wide and placed by operators in creative mode or with `/setblock`. Leave the blocks around it free. Right-clicking it shows everyone the debt, average and tributes of each house, the three players with the most debt and what each god is owed. The list is up to 10 seconds old, like the one of `/god stats`. Its trim glows red while any player, online or not, is forsaken.

### Global requests

Now and then a god demands a tribute from the whole server. Put the requests in `gods/<id>/requests/*.json`; without any, the feature is off.

```json
{
  "id": "cold_kitchen", "name": "Cold Kitchen", "text": "You build nothing and my kitchen is cold.",
  "reason": "stalled", "weight": 20,
  "item": "minecraft:golden_carrot", "amount": 64,
  "penalty": [{"type": "max_health", "amount": 2}], "penaltySeconds": 86400
}
```

| `reason` | Can start when |
|---|---|
| `debt` | At least half of the online players owe this god |
| `stalled` | No stage was unlocked for `global_request_stalled_days` |
| `impatience` | Always |

| Setting | Default | Meaning |
|---|---|---|
| `global_request_chance_per_hour` | `0.02` | Chance per hour while someone is online. `0` turns the roll off |
| `global_request_cooldown_days` | `7` | Days between two starts, at least 7 |
| `global_request_deadline_hours` | `12` | Time to hand in the tribute |
| `global_request_boss_bar_hours` | `4` | How long the boss bar shows |
| `global_request_active_days` | `7` | Who counts as an active player: online within this many days |

To scale the tribute, replace `amount` with these three. The result is fixed when the request starts:

```json
"amountPerPlayer": 12, "minAmount": 24, "maxAmount": 192
```

- Players hand in items on the Request tab of any god's screen. The chat announces the start, every quarter, and the end.
- If the tribute is late, everyone who ever joined pays the `penalty`. Players who are offline or dead pay when they are back. `penaltySeconds` only limits the `max_health` part and counts from that moment.
- The deadline is real time and keeps running while the server is off.
- `/god global trigger [god]`, `status` and `clear` are for operators. `trigger` ignores the cooldown and the reasons, and starts the cooldown over. `clear` ends a request without a penalty.

### Conditions

Deals, lines and events take an optional `when`. All fields that are set have to match.

| Field | Matches when |
| --- | --- |
| `house` | The player is in the house of the god (`home`) or not (`off`) |
| `minDebt`, `maxDebt` | The debt to this god is at least or at most this |
| `flag`, `notFlag` | The player has, or does not have, this flag |
| `stage`, `notStage` | The server has, or does not have, this stage: an `id` from `stages.json` or an AStages server stage |

A stage name with a typo is not reported. The deal is then never offered.

## Change houses and gods

`modpack_configs/examples/season_1/` has the houses Greed, Gluttony and Vanity with The Collector, The Ravenous and The Rapturous. Nothing in the Java code depends on these names. Every deal has a drawback beyond its price, and each god has at least one with a hidden cost.

The houses set their own `quorum`, which overrides `quorumPerHouse` in `gate.json`. The deals trade diamonds, emeralds and golden apples, which the allowlist opens with `novice_tier`, so those deals have `"stage": "novice_tier"` in `when` and are not offered earlier.

Keep a `pitch` to about 80 characters. The god screen does not scroll, and longer text runs into the buttons.

1. Stop the server and back up `config/helianthus_stages/` and `config/helianthus_gods/`.
2. Delete `config/helianthus_gods/gods/`, otherwise the old gods stay active next to the new ones.
3. Copy the two folders of the season into `config/`. `helianthus_gods/settings.json` is part of it.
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
