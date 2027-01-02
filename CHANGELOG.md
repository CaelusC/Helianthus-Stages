# Changelog

## Unreleased

- **House check**: `/helianthus gate ready` and `unready` only work for the player's own house, also from elevated quest rewards. Players without a house party are refused, and each refusal is logged. Party names now match `houses.json` regardless of case, and a player without a party no longer counts for a house that shares their name.
- **Party pinning**: an optional `partyId` in `helianthus_stages/houses.json` ties a house to one FTB party, so a party with the same name cannot act for it. Without a pin, a house whose name is used by several parties is refused until you pin it. `/helianthus gate whoami [player]` shows the party ID to copy.
- **Denial log**: `House claim denied` now names the outcome, the party ID and all parties with the same name. Accepted changes log who made them and the previous state. Errors in `houses.json` name both colliding entries.
- **`gate unready`**: players now have to be real operators, so elevated quest rewards can no longer use it. The console and command blocks still can.
- **Denied rewards**: FTB Quests keeps them as claimed; the modpack guide explains how to reset a single reward.
- **Shared tiers**: one ceremony now unlocks every available stage with the same `order`, all or none. A quest seal on one of them holds the whole tier. An altar bound with `/helianthus gate bind` still unlocks only its own stage.
- **Interrupted ceremonies**: a house leaving, a quest seal returning, a config reload, a restart or an error aborts the ceremony without unlocking anything.
- **Altar HUD**: it clears on abort, disconnect, dimension change and altar removal, and names what an altar waits for: a locked stage, a quest or missing houses. `/helianthus gate status` lists the same locks and seals.
- **Indestructible altar**: like bedrock, it can only be removed in creative or by commands.
- **Altar looks and sounds**: the altar has a new model that shows whether it is idle, active, sealed or complete, and its own sounds for start, countdown, unlock, denial and abort. An existing `gate.json` keeps the sounds it names; set `completionSound` to `helianthus_stages:altar.unlock` and `ceremonyTickSound` to `helianthus_stages:altar.tick` for the new ones.
- **God screen**: `/god speak <god>` now also opens a screen with the offer, active pacts and debts, and Accept and Decline buttons. The chat lines and commands still work. Hidden costs are never sent to the client.
- **Sample progression**: the templates now have five stages from `starter` to `endgame_tier`, an allowlist that locks every vanilla item until its stage, FTB Quests chapters and more Season 1 deals. `apprentice_tier` and `master_tier` are gone from the templates, so do not copy the new `stages.json` over a running world.
- **Season 1 mock pack**: `./gradlew mockPack` builds a zip for Prism with quests for all three houses, test quests for refused claims, and config presets for quorum, pinning and broken files. See `docs/mock-pack.md`.
- **House questlines**: in the mock pack each house chapter starts with a gate quest for members and continues as one line. Operators grant membership with `/tag <player> add house_<h>_member`, see the modpack guide.
- **Season 1 allowlist**: `modpack_configs/season_1/config/` has the live tiers `novice_tier` to `grandmaster_tier` with their mods and dimensions. `helianthus_gating.js` now also reads `mods` and `recipes` per stage. See `docs/season-1-allowlist.md`.
- **Season 1 shared quests**: chapters for all players, such as `shared_foundations` and `shared_frontier`, under `modpack_configs/season_1/config/ftbquests/`.
- **Season 1 house quests**: the live chapters `greed`, `gluttony` and `vanity` run from Tier 0 to Grandmaster. A hand-in at the end of each tier marks the house ready for the next stage. Reward IDs and what to check on the first boot are in `docs/season-1-allowlist.md`.
- **Godly Altar**: a new unbreakable block that belongs to one god. An operator picks the god when placing it, or with `/god bind <god> [pos]`, and `/god unbind` frees it. Right-clicking it opens that god's deals. The Helianthus Altar is now only for ceremonies.
- **Gods only at their altar**: `/god speak` is only for operators, and login and respawn events no longer make offers, unless `require_altar_for_gods` is `false` in `helianthus_gods/settings.json`.
- **Stages in god conditions**: `when` accepts `stage` and `notStage`. Diamond Loan, Iron Buyout and Free Apples of Season 1 wait for `novice_tier`, and the early Collector deals pay iron instead of emeralds.
- **House tags**: `house_<h>_member` now follows the FTB party. Tags set by hand that do not fit the party are removed at the next check.
- **Season 1 pack fixes**: Vintage Improvements uses the id `vintage` of its Create 6 port, three items that do not exist are gone from the allowlist, and `helianthus_recipes.js` removes Quark's cobblestone tools.
- **Season 1 quest book**: chapters now sit in the groups Your House, Main Progression and World & Utility. All titles and descriptions are rewritten as short stories, each house has new quests for its role, and there are four side chapters: `world_utility`, `towns_and_kin`, `the_hunt` and `hearth_and_craft`. They replace `shared_commons`, so delete that file when updating. Reward IDs of the house hand-ins are unchanged.
- **Season 1 quest trees**: each tier of a house chapter now forks into branches that join again at the hand-in. Most checkmarks are now item, kill or dimension tasks, house quests give small rewards, and icons come from the mods they are about. Hand-in reward IDs are unchanged.
- **Daily deals**: each god draws three deals a day, by default at midnight UTC, and a player gets one answer per god and day. A deal that a player accepted never comes back for them. This replaces `offerCooldownSeconds`, `offerExpirySeconds` and `cooldownSeconds`, which are ignored now.
- **Silent Godly Altars**: opening an altar and answering there no longer writes to the chat, only errors do.
- **Global requests**: a god can demand a tribute from the whole server, at most once every 7 days. There is a boss bar for 4 hours and a deadline of 12 hours. If it is missed everyone pays a penalty, offline players on their next login. Operators have `/god global trigger|status|clear`. Requests are in `gods/<id>/requests/`, and only Season 1 has some.
- **Devil's bargains**: deals can use two new effects, `food` and `effect` (a status effect). The Season 1 gods now have 11 or 12 deals each, all with a drawback.
- **Lasting curses**: status effects from deals and missed global requests are now in the world save. They come back after death and a restart and end at a fixed real time.
- **Debt limits**: a god can have a debt cap and a time to repay. Beyond them come interest, penalties that grow each day, and no more deals. All Season 1 gods have them, and debts from before the update get a full week.
- **Tithe**: the Debts tab at a Godly Altar takes items against debt, once per god and day. Each tithe makes the next one 25% more expensive, up to 150%, and one step wears off every 3 days. It does not stop the time to repay or a running penalty. Season 1 asks for 32 gold, 96 bread or 24 paintings per 5 debt.
- **Debt tiers**: the debt to all gods together puts a player into one of four tiers with a random upside and downside each day. From 45 debt on there are only drawbacks: three hearts less, no deals and daily interest. The tiers are in the new `helianthus_gods/debt_tiers.json`, which is also created in existing installs.
- **Taking over debt**: a player can ask another one to take over debt at a Godly Altar. A tenth is forgiven, and the other player has to accept.
- **Ledger Plaque**: a new unbreakable block that shows the debts of the houses, the three players who owe the most and what each god is owed.
- **Scaled global requests**: the tribute can depend on the players of the last 7 days, within a minimum and maximum. All Season 1 requests do.
- **Debt HUD**: a small line in the top left corner with your debt, a warning near a limit and the time left for a global request.
- **`/god stats`**: debt and tribute of each house, for everyone.
- **Season 1 quests**: three hints to the temples of the gods, and food for the first day.
- **Network**: the protocol changed to 7, so update the server and all clients together.

## 1.2.0

- **Quest rewards**: `/helianthus gate ready "{team_id}" <stage>` marks a house ready from an FTB Quests command reward. Keep the quotes around `{team_id}` and give the reward elevated permissions.
- **`requiresQuest`**: this is the name of an AStages server stage (or another stage in `stages.json`), not an FTB Quests id. The altar stays sealed until that stage exists. Open it with `/astages server add <name>`.
- **Gods**: the `/god` commands, with chat deals, debts and config in `helianthus_gods`.
- **Forge**: 47.1.47 or newer is now required, as FTB Teams needs it.
- **Downloads**: every `main` build uploads the mod jar as a GitHub Actions artifact, and `v*` tags attach it to a GitHub Release.

See the [modpack guide](https://github.com/CaelusC/Helianthus-Stages/blob/main/docs/modpack-guide.md) for setup.
