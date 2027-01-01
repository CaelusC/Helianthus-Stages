# Season 1 allowlist

The live tiers are in `modpack_configs/season_1/config/`. The five-stage templates and the mock pack (`starter` to `endgame_tier`) are separate and unchanged.

To install: copy `helianthus_allowlist.json` to `kubejs/config/`, `helianthus_gating.js` to `kubejs/server_scripts/`, `season_1/kubejs/server_scripts/helianthus_recipes.js` to the same place, and `helianthus_stages/stages.json` to `config/helianthus_stages/`. Do not put this `stages.json` over a world that runs the template stages.

## Tiers

| Tier | Stage | Dimension | Opens |
| --- | --- | --- | --- |
| 0 | none (`exempt`) | Overworld | No Tree Punching, RightClickHarvest, Comfortable Campfires, Map Atlases, wood to iron gear, shield, bucket, redstone dust, raw Farmer's Delight crops |
| 1 | `novice_tier` | | MasterCutter and the stonecutter, Villager Workers, diamonds and emeralds, Create starters (andesite alloy, water wheel, millstone), Tinkers' grout and seared blocks, Farmer's Delight kitchen, Ars Nouveau with the novice book |
| 2 | `apprentice_tier` | Nether | Rest of Create, Slice & Dice, Tinkers' alloys, Miner's Delight, Brewin' and Chewin', Vinery, Ocean's Delight, Piglin Proliferation, apprentice spell book, Relics, low Apotheosis, diamond gear, enchanting, brewing |
| 3 | `master_tier` | Twilight Forest | Twilight's Flavors & Delight, crushing wheels, Vintage Improvements, Valkyrien Skies, Eureka, My Nether's Delight, NetherVinery, Strawgolem, Bosses of Mass Destruction, Apotheosis gems and high rarities, netherite |
| 4 | `grandmaster_tier` | End | End Remastered, End's Delight, L_Ender's Delight, Cataclysm, archmage spell book, late Ars rituals, elytra, shulkers, beacon |

Each tier needs the one before it and a ceremony with all three houses. Houses finish the quests of their current tier, which ready them for the next stage: `gate ready "{team_id}" apprentice_tier` comes from the last novice quest and leads to the Nether.

## Why it is set up this way

- **No Tree Punching**: flint, sticks, gravel, clay, plant fiber and the whole mod are Tier 0, so the first knife, axe and fire never wait for a stage. `helianthus_recipes.js` removes the cobblestone tool recipes that Quark adds, which would skip this step. Its diamond tools wait for `apprentice_tier` and its netherite tools for `master_tier`, like the vanilla ones.
- **Iron, shield and redstone dust** are Tier 0. The compass for a map needs redstone, and activator rails need the redstone torch.
- **MasterCutter** adds only recipes for the vanilla stonecutter, no block. `recipes: ["master_cutter"]` locks them until `novice_tier`, and the stonecutter itself opens there too. Stairs, slabs and walls can still be crafted at Tier 0.
- **Villager Workers** has no items except spawn eggs, so AStages cannot lock the hiring itself. Hiring costs `RecruitCurrency` from the Recruits mod, by default emeralds, and those open with `novice_tier`. Keep that setting, and keep emeralds out of Tier 0 rewards.
- **Ars Nouveau glyphs** are not listed one by one. The apprentice and archmage spell books carry the tier.
- **Vintage Improvements** is the Create 6 port, with the mod id `vintage`. The original, `vintageimprovements`, is for older versions of Create.
- **End Remastered eyes** open with the End. Do not ask for them in a master quest.
- **Incendium, YUNG's Nether Fortresses, Moog's End Structures and True Ending** have no entry. Their dimension gates them.
- **House monopolies** (gold block, bell, pumpkin pie, honey bottle, armor stand, flower pot) open with `novice_tier` and never in Tier 0. Which house may use them is decided by `helianthus_monopolies.json`.

## Writing quests against it

- Ask only for items of the current tier or earlier ones.
- Tags such as `minecraft:stairs` also open shapes of later blocks, for example nether brick stairs. They are unlocked early, but cannot be made before their dimension opens, so do not use them in early quests.
- Caps on Apotheosis affixes are set in the Apotheosis config, not here.

## Shared questbook

The quest book in `modpack_configs/season_1/config/ftbquests/quests/` has three chapter groups, in this order:

| Group | Chapters |
| --- | --- |
| Your House | `greed`, `gluttony`, `vanity` |
| Main Progression | `shared_foundations` (The First Days), `shared_frontier` (Beyond the Overworld) |
| World & Utility | `world_utility` (Packs, Saddles & Roads), `towns_and_kin` (Towns, Workers & Kin), `the_hunt` (The Hunt), `hearth_and_craft` (Hearth & Craft) |

To install, copy the whole `quests` folder to `config/ftbquests/`, with `chapter_groups.snbt` and `data.snbt`. Delete `chapters/shared_commons.snbt` from an older install: its quests moved to `world_utility` and `towns_and_kin` with the same ids, and ids must not exist twice.

The last two groups are for everyone, with or without a house.

- **Ready means the next tier**: finishing the work of a tier readies a house for the one after it. The last novice quest of each house runs `gate ready "<house>" apprentice_tier`, the last apprentice quest `master_tier`, and so on. That reward belongs in the house chapters. Shared quests only explain it and run no commands.
- **The first ceremony** (`novice_tier`) is readied by the three Tier 0 quests at the start of each house chapter. A house can also bring its quorum to the altar.
- **Tier tags**: a shared quest that needs a tier carries it as a quest tag, for example `tags: ["novice_tier"]`. Without a tag it is Tier 0. `SeasonAllowlistTest` checks items, rewards, dimensions and dependencies against it.
- **Mods without an allowlist entry**, such as Sophisticated Backpacks, Wares, Chipped and Supplementaries, are never locked, so their items count as Tier 0 in quests; backpack upgrades follow the tiers through their iron, gold, diamond and netherite.

- **Mod names** only belong in a text when they help the player, as with MCA: Reborn. Describe the thing itself otherwise.
- **Text**: descriptions are short prose without fixed headings, and every title is used once. Write `&` as `\\&` in the SNBT, because FTB Quests reads a plain `&` as a color code and shows an error.

Check on the first boot with the real pack:

- `twilightforest:twilight_forest` is the only Twilight Forest id in the quests. Enter the forest and see that `A Puddle Full of Stars` completes. Run `/forge dimensions` if it does not.
- `logs/kubejs/server.log` has no `unknown item` line, and the quest book shows no missing items or icons. The script only checks allowlist items, so look at the quests that use `notreepunching` and `map_atlases` too.

## House questbooks

`greed`, `gluttony` and `vanity` in the same folder are the live house chapters. Install them the same way. Do not mix them with the mock pack, which has chapters with the same names.

The chapters also tell the houses apart: Greed mines, smiths and builds machines, Gluttony farms, brews and cooks, and Vanity casts spells, scouts and guards. Each text names what a house needs from the other two.

Each one starts with a gate quest for `house_<house>_member` and continues as a tree from Tier 0 to `grandmaster_tier`. After each hand-in the tier forks into branches that can be done in any order, and the next hand-in needs all of them. See the [modpack guide](modpack-guide.md) for how the tag is set. Other quests give a few consumables or some experience, never gear or emeralds. There is no hand-in after the Grandmaster quests, as no stage follows.

| House | Branches |
| --- | --- |
| greed | Mining, smithing and armor, machines, logistics and ships |
| gluttony | Farmland, kitchen, brewing, variety and the food of other dimensions |
| vanity | Spells, enchanting and affixes, relics and mob farms, scouting and bosses |

| House | Quest | Readies | Reward ID |
| --- | --- | --- | --- |
| greed | The Opening Bid | `novice_tier` | `4E18010400002001` |
| greed | A Small, Tasteful Treasury | `apprentice_tier` | `4E18010A00002001` |
| greed | Bridge: Lunch at Bedrock | `master_tier` | `4E18011000002001` |
| greed | Black Ingots in the Vault | `grandmaster_tier` | `4E18011500002001` |
| gluttony | Dinner for the Doubtful | `novice_tier` | `4E18020400002001` |
| gluttony | Pies for Peace | `apprentice_tier` | `4E18020A00002001` |
| gluttony | The Sea Owes Us Dinner | `master_tier` | `4E18021000002001` |
| gluttony | A Banquet in Hell | `grandmaster_tier` | `4E18021500002001` |
| vanity | A Hall Worth Entering | `novice_tier` | `4E18030400002001` |
| vanity | Please Do Touch the Exhibits | `apprentice_tier` | `4E18030A00002001` |
| vanity | Shelves with a Temper | `master_tier` | `4E18030F00002001` |
| vanity | The Prettiest Way to Win | `grandmaster_tier` | `4E18031400002001` |

Each reward runs `/helianthus gate ready "<house>" <stage>` with elevated permissions, once per team. A player of another house or without a house is refused and nothing changes, but FTB Quests still marks the reward as claimed. The modpack guide explains how to reset it.

Check on the first boot with the real pack:

- **Checkmarks** are only left where nothing can be counted, such as a duel, a rescue or a talk with a villager. House quests always have at least one item, kill or dimension task as well.
- **Ids that were not compared** with a jar: the Twilight Forest items and `twilightforest:naga`, as the mod is not on Modrinth. Check that these quests show icons and count.
- **Boss kills** count for the player who lands the last hit and their team. Kill tasks name one entity id, so a mod that replaces a boss with its own entity breaks them. Check `The True Ending` before the season ends.
- **Item ids** of the other mods exist in their newest 1.20.1 Forge jars on Modrinth. Older versions in the pack may differ, so look for missing icons in the three chapters.
- **Recipes**: KubeJS or datapacks can change them. Check that every item can be made in its own tier. Most Apotheosis tables need gem dust, so they wait for `master_tier`.
- **Affix caps** are set in the Apotheosis config. The quest `Of the Something, Something` only says that there is a limit.

## What the tests cover

`SeasonAllowlistTest` checks the chapter groups and their order, the texts, the stage chain, dimensions, duplicates, MasterCutter and monopolies. For the house chapters it checks the gate, that every quest is reachable without cycles, the branches of each tier, the tier of every item and mob, small rewards and the 12 hand-in ids. The GameTest resolves every vanilla item and tag, and checks that no listed vanilla item can only be crafted from a later tier.

Item ids of other mods are not in the test registry. They were compared with the 1.20.1 Forge jars from Modrinth, except `vintage`, which is not there. Twilight Forest is not on Modrinth, so its mod id and dimension id were not compared. The script logs `unknown item` for an id that does not exist; check `logs/kubejs/server.log` after installing or updating mods.
