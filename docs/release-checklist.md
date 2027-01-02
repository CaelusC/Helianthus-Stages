# Release checklist

Automatic checks: `./gradlew build` and `./gradlew runGameTestServer` both pass, and CI is green on `main`.

In game, with AStages, FTB Teams, FTB Quests and KubeJS installed and the templates from the [modpack guide](modpack-guide.md) copied:

The [Season 1 mock pack](mock-pack.md) has a quest or config for the house, quorum, seal and rollback checks.

- [ ] **Altar item**: it is in the Functional Blocks tab, and is indestructible in survival like bedrock: no tool, TNT or wither removes it. Creative players and `/setblock` can.
- [ ] **Altar looks and sounds**: it looks different when idle, active, sealed and complete. Start, countdown, unlock, denial and abort each play at the altar and fade with distance. The client log names no missing model, texture or sound.
- [ ] **Solo quorum**: set `quorumPerHouse` to 0 (and remove `quorum` from `houses.json` if you copied a season), run `/helianthus gate reload`, stand at an altar in survival. The ceremony runs and unlocks `starter` with title, sound and broadcast.
- [ ] **Gating**: before `starter`, bread and a stone pickaxe work and an iron pickaxe is restricted; afterwards it works. The Nether portal is refused until `novice_tier`, an elytra is restricted until `endgame_tier`, and a spawn egg always is.
- [ ] **Sealed HUD**: with `starter` unlocked, stand at the altar. The HUD shows the stage as sealed. `/astages server add quest_novice_trial` opens it.
- [ ] **Multi-house abort**: with `quorumPerHouse` 1 and a player of each house at the altar, let one leave during the countdown. The HUD clears and `/helianthus gate status` shows no new unlock.
- [ ] **Stuck HUD**: during a countdown disconnect, change dimension, or break the altar in creative. The HUD is gone each time.
- [ ] **Blocked HUD**: bind an altar to a stage whose prerequisite is locked and it shows `Stage Locked`. With a house missing it shows `Quorum Pending`.
- [ ] **Quest reward**: claim a quest with `/helianthus gate ready "{team_id}" <stage>` and elevated permissions. `/helianthus gate status` shows the house as ready.
- [ ] **Sample quests**: with `modpack_configs/ftbquests` copied, the five chapters show. A trial's reward opens the seal and Report Ready marks the house ready.
- [ ] **Gate reload**: put a typo in `stages.json` and run `/helianthus gate reload`. It names the error and the old stages stay active. Fix it and reload again.
- [ ] **God reload**: the same with a file in `helianthus_gods` and `/god reload`.
- [ ] **Godly Altar**: place one as an operator and pick a god on the screen. Right-clicking it then opens only that god, also after a restart. Without operator rights an unbound altar stays silent and `/god speak <god>` is refused. Right-clicking a Helianthus Altar does nothing.
- [ ] **No login offers**: log in several times as a member of a god's house. No offer appears in the chat, and `latest.log` has `event=suppressed` lines.
- [ ] **House tags**: join, switch and leave a house party. `/tag <player> list` follows each time, and `latest.log` has `House tag sync` lines.
- [ ] **Chat deal**: as an operator run `/god speak <god>` and click Accept in the chat. Items, levels and debt change as offered. The buttons do nothing a second time. Repeat with Decline and another god.
- [ ] **God screen**: right-clicking a bound Godly Altar opens the screen and writes nothing to the chat. Nothing hints at a hidden cost. Accept and Decline work once, a second visit on the same day has no offer, and the Pacts and Debts tabs update.
- [ ] **Global request**: `/god global trigger` shows the chat message and the boss bar, also after a relog and a respawn. Handing in on the Request tab moves the bar, and the full tribute ends it. `/god global clear` removes it.
- [ ] **Persistence**: take a max health deal, die, and restart the server. The hearts, `/god status` debts and unlocked stages are all still there.
- [ ] **Curses**: accept a deal with a status effect, then drink milk, die and restart the server. The effect is back each time with less time left.
- [ ] **Debt limit**: go above a god's cap. The penalty, the HUD warning and `/god status` agree. Pay a tithe on the Debts tab. A second one on the same day is refused, and the next one costs more.
- [ ] **Debt tiers**: get into each tier. The HUD and the Debts tab show the same upside and downside, and they work, above all mining speed. Die, drink milk, restart and leave the tier and return: they stay the same until midnight UTC.
- [ ] **Forsaken**: with 45 debt there are three hearts less, no deals, and interest after the next reset. A tithe still works.
- [ ] **Taking over debt**: with two players, ask, refuse, let a request run out and accept one. The debts move only on accept, and the receiver cannot pass them on.
- [ ] **Ledger Plaque**: it looks right on all four walls, cannot be broken in survival, and opens without a chat message. The trim glows while someone is forsaken.
- [ ] **HUD**: the line in the top left corner does not cover a minimap or another mod's HUD.

### Season 1 balance

Needs the full pack and several players. Tune the configs of the mods, not this one.

- [ ] **Apotheosis, Apothic Combat and Attributes**: affix damage and health against mid-tier bosses. Cap high rolls with `apotheosis_balance`.
- [ ] **Relics, Curios and TrimsEffects**: stacked damage, mobility and immunity, before endgame bosses open. Immunity to an effect also blocks the curses of the gods.
- [ ] **Better Combat and Cataclysmic Combat**: reach, cleave and stuns on Cataclysm, BOMD and Mowzie's bosses.
- [ ] **Ars Nouveau**: glyph damage, mana regeneration and automation loops in the early tiers.
- [ ] **Sophisticated Backpacks and Create**: upgrade tiers, and contraption and storage performance with 4 or more players per house.
- [ ] **Backups**: they run outside this mod, from a host script or a backup mod, and one was restored as a test.

## Getting the jar

- **Test build**: open the latest green `Build` run on `main` in GitHub Actions and download the `helianthus_stages` artifact. Unzip it to get the jar.
- **Release**: set `mod_version` in `gradle.properties`, merge to `main`, then push the matching tag (`mod_version=1.2.0` needs `v1.2.0`). CI attaches the jar to a GitHub Release once both checks pass.

Put the jar in the instance's `mods` folder. The config templates are not in the jar, copy them from `modpack_configs` as described in the [modpack guide](modpack-guide.md).
