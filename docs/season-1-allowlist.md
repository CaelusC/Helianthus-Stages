# Season 1 allowlist

The live tiers are in `modpack_configs/season_1/config/`. The five-stage templates and the mock pack (`starter` to `endgame_tier`) are separate and unchanged.

To install: copy `helianthus_allowlist.json` to `kubejs/config/`, `helianthus_gating.js` to `kubejs/server_scripts/`, and `helianthus_stages/stages.json` to `config/helianthus_stages/`. Do not put this `stages.json` over a world that runs the template stages.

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

- **No Tree Punching**: flint, sticks, gravel, clay, plant fiber and the whole mod are Tier 0, so the first knife, axe and fire never wait for a stage. Its diamond tools wait for `apprentice_tier` and its netherite tools for `master_tier`, like the vanilla ones.
- **Iron, shield and redstone dust** are Tier 0. The compass for a map needs redstone, and activator rails need the redstone torch.
- **MasterCutter** adds only recipes for the vanilla stonecutter, no block. `recipes: ["master_cutter"]` locks them until `novice_tier`, and the stonecutter itself opens there too. Stairs, slabs and walls can still be crafted at Tier 0.
- **Villager Workers** has no items except spawn eggs, so AStages cannot lock the hiring itself. Hiring costs `RecruitCurrency` from the Recruits mod, by default emeralds, and those open with `novice_tier`. Keep that setting, and keep emeralds out of Tier 0 rewards.
- **Ars Nouveau glyphs** are not listed one by one. The apprentice and archmage spell books carry the tier.
- **End Remastered eyes** open with the End. Do not ask for them in a master quest.
- **Incendium, YUNG's Nether Fortresses, Moog's End Structures and True Ending** have no entry. Their dimension gates them.
- **House monopolies** (gold block, bell, pumpkin pie, honey bottle, armor stand, flower pot) open with `novice_tier` and never in Tier 0. Which house may use them is decided by `helianthus_monopolies.json`.

## Writing quests against it

- Ask only for items of the current tier or earlier ones.
- Tags such as `minecraft:stairs` also open shapes of later blocks, for example nether brick stairs. They are unlocked early, but cannot be made before their dimension opens, so do not use them in early quests.
- Caps on Apotheosis affixes are set in the Apotheosis config, not here.

## What the tests cover

`SeasonAllowlistTest` checks the stage chain, dimensions, duplicates, MasterCutter and monopolies. The GameTest resolves every vanilla item and tag, and checks that no listed vanilla item can only be crafted from a later tier.

Item ids of other mods are not in the test registry. They were compared with the 1.20.1 Forge jars from Modrinth. Twilight Forest is not on Modrinth, so its mod id and dimension id were not compared. The script logs `unknown item` for an id that does not exist; check `logs/kubejs/server.log` after installing or updating mods.
