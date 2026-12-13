# Save the Kweebecs — game design

Two-team asymmetric PvP. Authoritative rules captured here; behavior code
must match this document, and this document changes only through commit
messages that explain the playtest reason.

## Teams

| Team | Role |
|---|---|
| **Kweebecs** | Attackers on every map: infiltrate the defenders' fort and rescue their caged friends |
| **Defenders** | One faction per map: keep the cages intact until the round ends |

The defending faction is fixed per map (`MapFactions`, keyed by instance name).
Each faction has its own team name, colour, looks, starting kit and shop.
Defender spawns use the tag the map already carries, so no map needs
re-authoring.

| Map | Defenders | Colour | Defender spawn tag |
|---|---|---|---|
| Runes | Trorks | `#C62828` | `SPAWN_TRORKS` |
| Goblins | Goblins | `#83B84D` | `SPAWN_GOBLIN` |
| Canyon | Ferans | `#E0A040` | `SPAWN_TRORKS` |
| Circus | Outlanders | `#7E57C2` | `SPAWN_TRORKS` |

A map missing from the table plays with Trorks on `SPAWN_TRORKS`.

## Objectives

- The defenders' fort contains **cages**, each holding an imprisoned NPC kweebec
  (spawned by the plugin at the site's center, role `Intelligent/Neutral/Kweebec`;
  positions differ per map, same *count* is a design constant per map).
- Kweebec rescue sequence per cage: **break the cage → click the kweebec**
  (two steps, both server-verified: the break only OPENS the site; the click
  on the kweebec NPC rescues them). A rescued kweebec is saved permanently
  for the round and the NPC despawns.
- **Kweebecs win** when every caged kweebec is rescued before the round
  timer runs out (`Phase.ending(WIN_CONDITION)`).
- **The defenders win** when the timer expires with any kweebec still unrescued
  (`Phase.ending(TIMEOUT)`).
- **A team that empties ends the round.** Once a team that had players
  has none connected (left or disconnected), the other team wins at once.
  If everyone is gone the round ends with `ALL_LEFT`.
- The winner is announced in chat and on the win card (see HUD and shop
  below), which shows the winning faction's vanilla Memories category icon
  (`Faction.memory`) as its crest. Ending lasts
  10 seconds (`WorldContract.ENDING_SECONDS`) with fireworks over the
  winners; there is no results board yet.
- Caged kweebecs are **unkillable** (damage shielded) — the rescue is the
  click, not a kill.
- There is **no friendly fire** (`TeamDamageGate`). Damage from bombs and
  ability projectiles such as the Fireball rune is traced back to the
  player who threw them (`attackerOf`), so it is blocked for teammates and
  credits the thrower with the kill.
- Players **respawn** after 8 seconds (`WorldContract.RESPAWN_SECONDS`).
  A dying member spectates in place (the world's death game mode is
  `SaveTheKweebecs_DeathSpectator`, a child of vanilla `Spectator`) under
  a "Respawning in N" title, then returns to a team spawn with full
  health. The camera follows the nearest living teammate, and the
  primary and secondary clicks cycle through living teammates only. With
  no teammate alive the spectator flies free. During a round,
  `RoundEmptyCondition` counts connected spectators so the instance stays
  open even when everyone is waiting to respawn. Empty instances still
  follow the map's removal rules.
- Deaths leave **no death marker** on the map or compass: the round world
  drops the vanilla death marker provider when the round activates.

## Round flow

- GamesUI queues players per map on the hubs and starts a game at 6 players
  (`MinPlayers`), up to 20, after its own lobby countdown. The players are
  transferred to an STK server into a fresh copy of the map's instance.
- Until the round starts, arriving players are held in place (`WaitingRoom`):
  Adventure mode, the countdown freeze, no damage, block changes or shop.
  GamesUI starts the round once everyone has arrived, or after 45 seconds if
  `MinPlayers` are present. Otherwise it cancels the launch and removes the
  instance.
- Teams are split when the round starts (`TeamSplit`): the roster is
  shuffled, parties from GamesUI (`GameStartEvent.getParties`) stay on one
  team where the sizes allow, and the teams end up at most one player
  apart. A party larger than half the roster is cut into team sized
  pieces, and balance wins over keeping a party whole. Players arriving
  later join the team with fewer connected members. A player who
  reconnects rejoins their old team.
- Players are placed on their team spawns, then prepare for 10 seconds
  (`WorldContract.PREPARE_SECONDS`) under the countdown HUD. Damage, block
  breaks and the shop are locked until play starts, and players cannot move
  (`SaveTheKweebecs_CountdownFreeze`, refreshed every quarter second).
- The round lasts 7 minutes (`WorldContract.ROUND_SECONDS`).
- After the 10 second ending everyone returns to the STK server's default
  world, and GamesUI transfers them back to their hub.

## Presentation

- Every member is dressed as their faction for the round: a random
  Kweebec sapling look at 1.2x scale (still smaller than the defenders), or
  a random look of the map's defenders. Their own skin returns when they
  leave or the instance ends.

| Faction | Looks (model ids) |
|---|---|
| Kweebecs | `Kweebec_Sapling` and its colour, HardHat, Razorleaf, Treesinger and Christmas variants |
| Trorks | `Trork`, `Trork_Brawler`, `Trork_Guard`, `Trork_Hunter`, `Trork_Mauler`, `Trork_Sentry`, `Trork_Shaman`, `Trork_Warrior`, `Trork_Christmas` |
| Goblins | `Goblin_Scrapper`, `Goblin_Miner`, `Goblin_Thief`, `Goblin_Guardian` |
| Ferans | `Feran`, `Feran_Burrower`, `Feran_Longtooth`, `Feran_Sharptooth`, `Feran_Windwalker` |
| Outlanders | `Outlander`, `Outlander_Berserker`, `Outlander_Cultist`, `Outlander_Hunter`, `Outlander_Marauder`, `Outlander_Peon`, `Outlander_Priest`, `Outlander_Sorcerer`, `Outlander_Stalker` |

- A look's hitbox is at most 0.4 blocks from the centre to each side
  (0.8 wide). The client only lets a player mantle a ledge when a probe half
  a block ahead of their centre lands inside the ledge block, so wider
  models (the Trork family is 1.0 wide) are narrowed to keep mantling.
- Nameplates read `[Team] Name` in the team colour.
- The original Save the Kweebecs theme loops through the round. Kills,
  rescues and victory use the original sound effects; the last seconds of
  the countdown tick.
- Titles mark the round start (per team), each kill (for the killer) and
  the result (victory or defeat).
- Every caged prisoner carries a dim green outline for the whole round, so
  defenders spot the cages they guard at a glance. Each rescue puffs leaves
  at the prisoner and swaps the outline of every remaining prisoner for a
  bright 5 second glow, after which the outline returns.
- Every cage site that still holds a prisoner has a marker on the map and
  compass for both teams, at any distance.
- Defenders see a green "Kweebec" label above every caged prisoner, through
  walls, from the countdown until the round ends. Kweebecs do not.

### HUD and shop

The round HUDs (`RoundHuds.kt`, driven by `HudBehavior`) are small,
translucent and anchored to the screen edges and centre, so they scale with
the client's 1080 reference height at any resolution. They keep clear of the
vanilla compass (top centre, down to 46 px with a marker name) and of the
Major event titles (89 to 311 px), which announce the round start and the
result. Team colours are `#7CB342` for the Kweebecs and `Faction.color` for
the defenders. Text uses a lighter tint of the same colour.

- **Countdown** (last 10 seconds of preparing): a stack centred at 318 px
  with a "Round starts in" caption, the number (96 px tall art, "Go!" at 0
  for a second) and a 30 px chip with a team colour bar, the player's own
  faction crest, "You are a Kweebec" (or the defender) and a one line hint.
  The round sends each number and its sound together, then waits a full
  second before advancing. A server stall extends preparation so no number
  gets skipped. The seven-minute game clock starts at "Go!".
- **Round strip** (playing): one 28 px bar centred at 50 px, under the
  compass. It shows the player's team name with a colour bar, the kweebecs
  still caged as `left/total` with one pip per cage (green saved, gold
  broken open, grey caged, up to 12 pips, more cages show the count alone),
  the round timer (red for the last 30 seconds) and the coin balance with a
  gold `+N` beside it for 3 seconds after a gain.
- **Win card** (ending): an 88 px card centred at 318 px with a winner
  colour bar, the 64 px crest, "<Winner> win!", the reason, and one row of
  the player's kills, kweebecs freed (Kweebecs only) and coins earned. The
  rest of the screen stays clear for the 10 second ending.
- **Shop** (`ShopPage`): a 648 px wide dialog that sizes itself to the
  offers, with the balance and a hint on top, then Gear and Runes sections
  of 298 x 58 cards, two per row (eight offers fit in four rows without
  scrolling). A card shows the item, its quantity, name, a two line
  description and the price in gold, red when unaffordable. Unaffordable
  cards and equipped runes are dimmed and cannot be clicked. An equipped
  rune's card turns green and reads EQUIPPED. The close button or Escape
  closes it.

## Kits

- Members receive their team's **basic kit** the moment they join the
  round (and again on reconnect, since leaving the round world clears the
  inventory). Joining replaces whatever the player carried in.

| Team | Starting kit (hotbar slot 9 is always the Team Store Gift) |
|---|---|
| Kweebecs | Leaf Sword, Leaf Spear, Starter Pickaxe (`SaveTheKweebecs_StarterPickaxe`) |
| Trorks | Trork Battle Axe, Trork Crossbow (`SaveTheKweebecs_Crossbow`), 16 crude arrows, 16 stone rubble |
| Goblins | Scrap Sword (`Weapon_Sword_Scrap`), Scrap Flamethrower (`SaveTheKweebecs_Flamethrower`), 6 throwable bombs (`Weapon_Bomb`) |
| Ferans | Bone Sword (`Weapon_Sword_Bone`), Bone Spear (`SaveTheKweebecs_BoneSpear`) |
| Outlanders | Outlander Battle Axe (`SaveTheKweebecs_OutlanderBattleaxe`), Doomed Outlander Shortbow (`Weapon_Shortbow_Doomed`), 16 crude arrows |

- The **Trork Crossbow** uses the Ancient Steel Hand Crossbow appearance
  and holds one arrow. The **Upgraded Crossbow** costs 35 coins, uses the
  original Iron Hand Crossbow appearance and holds three arrows. Both use
  the same standard, combo and signature damage settings.
- The **Starter Pickaxe** has Rocks power 0.075 against the cage bars and
  the shop's **Upgraded Pickaxe** (`SaveTheKweebecs_UpgradedPickaxe`, the
  iron pickaxe with its Rocks power cut) 0.25, against 0.25 for a vanilla
  crude and 0.5 for a vanilla iron pickaxe. A bar has 1.0 health, so it
  takes 14 starter swings or 4 upgraded swings.
- Goblin bombs only damage entities (`Explode_Generic_Entities`), so they
  never break blocks.
- The **Scrap Flamethrower** is the vanilla one without its `PlaceFluid`
  fire on block hits (`SaveTheKweebecs_FlamethrowerBurn`). Vanilla fire hurts
  anyone standing in it, teammates included, and spreads to flammable
  blocks. Each burst costs 8 Mana (`SaveTheKweebecs_FlamethrowerFuel`). A
  full 100 Mana pool regenerates 1 point every 0.3s, so the flamethrower
  fires about 6 seconds from full and refills in 30. The Goblin runes
  draw on the same pool (Fireball 30, Poison Imbue 40).
- **Spears are never lost.** The Leaf Spear and the Bone Spear share
  `SaveTheKweebecs_SpearAttack`: a quick click stabs, holding for 0.85s
  throws. The throw (`SaveTheKweebecs_SpearThrow`) keeps the spear in hand
  and starts a 3s cooldown for the Leaf Spear and Upgraded Bone Spear, or
  5s for the standard Bone Spear. Holding during the cooldown stabs instead.
- The **Outlander Battle Axe** is the Trork Battle Axe with the doomed axe's
  model. The vanilla doomed axe uses the Outlander Brute's NPC animation set,
  which players lack, and hits about 10% harder.
- **Gear never wears out.** Every inventory change in a round world puts
  worn stacks straight back to full durability (`WeaponDurability.Gate`),
  and respawning does the same. The server has no switch that turns
  durability loss off outside Creative, and a durability of 0 (unbreakable
  to the server) makes the client refuse bow and crossbow shots.
- **Items are never dropped on death**: the instance world's death config
  is pinned to `ItemsLossMode.NONE` at activation, so kits persist across
  respawns — the economy, not item loss, is the death consequence.

## Economy

- Both teams earn **coins**: kills for anyone (PvP inside the round),
  rescues for kweebecs, and a steady wage for defenders (see Defender
  income below).
- Coins are player-scoped and persist across respawns within the round
  (dying keeps your coins; the economy rewards participation, not
  survival).
- Coins live in the round stats (`kills`, `rescues`, `coins` per
  player, the ledger) mirrored into an in-memory wallet for fast reads;
  `/shop` shows the balance, the shop page spends from the wallet.
- Every member carries a **Team Store Gift** in hotbar slot 9. Using it
  opens their team's shop page.
- Upgrades are **permanent** for the round: purchases survive respawns.
- **An upgrade replaces the gear it upgrades.** Buying a weapon or tool
  takes the slot of the first item of the same kind the player carries
  (pickaxe for pickaxe, sword for sword, spear, battle axe, bow, crossbow,
  shield and so on). The kind is the item's `PlayerAnimationsId`, which
  items inherit from their template, so the Leaf Sword counts as a sword.
  Without one of that kind the item is added normally, and buying an item
  the player already holds is refused. Arrows, bombs, potions and blocks
  always stack. Coins are only charged once the item is delivered.
- **Both rune slots are usable.** A bought rune is equipped
  automatically into a free ability line (Hytale has two). Every shop
  sells two runes, so a player can run both at once. Runes are cleared
  at the start of each round and kept through respawns.

| Team | Shop (item id, price in coins, quantity) |
|---|---|
| Kweebecs | Poison Imbue rune 40, Wind Strike rune 35, Upgraded Pickaxe `SaveTheKweebecs_UpgradedPickaxe` 30, Kweebec Shield 30, small potion 10, big potion 20 |
| Trorks | Ground Slam rune 35, Enrage rune 35, Upgraded Battleaxe 35, Upgraded Crossbow 35, 16 crude arrows 8, small potion 5, large potion 10, 3 barricade blocks 10 |
| Goblins | Poison Imbue rune 40, Fireball rune 30, Flamethrower 40, 3 Flame Essence 8, Upgraded Scrap Sword 35, Rocket Boots 45, small potion 5, large potion 10 |
| Ferans | Chain Hook rune 30, Wind Strike rune 35, Upgraded Bone Sword 35, Upgraded Bone Spear 35, speed potion 15, small potion 5, large potion 10, 3 barricade blocks 10 |
| Outlanders | Charged Shot rune 35, Chain Hook rune 30, 16 crude arrows 8, Upgraded Doomed Battleaxe 35, Upgraded Doomed Shortbow 35 (25% faster draw, same damage), small potion 5, large potion 10, 3 barricade blocks 10 |

The Feran and Outlander shops are placeholders priced like the Trork shop
until they are balanced.

- Defender-placed **barricade blocks** (`SaveTheKweebecs_Barricade`, sold
  as "Blocks") are the **only breakable blocks on the map**, alongside the
  cage bars. All world blocks (the fort shell, terrain) are indestructible.
  A barricade breaks in 9 hits of the crude pickaxe and 3 of the upgraded
  one (gather type `GoblinMetal`, powers 0.12 and 0.34), against 4 and 2
  for a cage bar (`Rocks`). It drops nothing. Weapons and bare hands cannot
  damage it: vanilla gathering gives held weapons no tool power on hard
  blocks.
  (Enforced server-side by BLOCK IDENTITY, not tracked coordinates: the
  block gate cancels damage/break on everything whose type is not one of
  the two breakable ids. There is no per-block bookkeeping. Connected
  blocks place generated state ids such as
  `*Deco_Iron_Bars_State_Definitions_T`, so the gate compares the id of the
  block a state was declared under.)
- World plants cannot be harvested with Use (`BlockGate.HarvestGate`), and
  nothing gathered straight from the world reaches a round inventory
  (`BlockGate.PickupGate`).

### Defender income

Attackers earn 25 coins per rescue (`WorldContract.COINS_PER_RESCUE`).
Defenders have nothing to rescue, so they are paid on a timer instead. Every
30 seconds of play (`Balance.DEFENDER_INCOME_INTERVAL_SECONDS`) each
connected defender receives

```
income per payday = 25 × cages × 2/3 ÷ (13 × attackers)
```

`cages` is the map's cage count, `attackers` the connected Kweebecs at that
payday, and 13 the paydays in a 7 minute round (`Balance.DEFENDER_PAYDAYS`:
420 s ÷ 30 s, the last interval ends with the round). Fractions carry over to
the next payday, starting at half a coin so each payment rounds to nearest.

Why this formula: a map's rescue pool is 25 × cages coins, shared by the
attacking team, so the average attacker earns 25 × rescued ÷ attackers. A
full-length round ends in a defender win, so some cages stay shut; the
design expects the attackers to free about two thirds of them
(`Balance.EXPECTED_RESCUE_SHARE`). Paying every defender that per-head
amount spread over the 13 paydays means the average defender and the
average attacker leave a full-length round with the same rescue-sized
income. Dividing by the attacker count keeps that parity at every lobby
size and through disconnects: a bigger attacking team splits the rescue pool
more ways, and the defenders' pay shrinks with it. Kill coins (10 each) pay
both teams alike, so they stay out of the comparison.

Full-round income per defender, which equals the average attacker's rescue
income at two thirds of the cages freed (teams are balanced, 6 to 20
players):

| Cages (maps) | 3v3 | 5v5 | 7v7 | 10v10 |
|---|---|---|---|---|
| 7 (Circus, Goblins) | 39 | 23 | 17 | 12 |
| 8 (Canyon) | 44 | 27 | 19 | 13 |
| 9 (Runes) | 50 | 30 | 21 | 15 |

A payday is worth 3.8 coins in a 3v3 on Runes and 0.9 in a 10v10 on Circus,
so even the largest lobby pays a coin on nearly every payday. Against the
shop (8 to 10 coins for arrows, barricades and small potions, 25 to 35 for
weapons, 30 to 55 for runes), a defender in a small lobby earns a rune or
a weapon per round and one in a full lobby a potion or a barricade bundle,
the same as the average attacker's rescues buy. Kills fund the rest on both
sides. When the attackers win early the round stops paying early too: a win
at 5 minutes leaves the defenders 10 of their 13 paydays.

Paydays show as a gold "+N" beside the HUD coin counter for 3 seconds
instead of a chat line (kills and rescues flash there too, next to their
chat line). When play starts, defenders get one chat line saying they are
paid every 30 seconds.

## World contract (both the dev map and the real world obey this)

The world asset *itself* carries the geometry; the plugin reads only these
**region/type contracts** (regions are world content, so the real world
ships with the same types):

| Contract | Meaning |
|---|---|
| `SPAWN_KWEEBECS` / `SPAWN_TRORKS` / `SPAWN_GOBLIN` | spawn points: `SPAWN_KWEEBECS` for the Kweebecs, and the defender tag from the map table under Teams for the defenders (`MapFactions.spawnTag`) |
| `CAGE` region per cage site | cage anchor; the plugin opens the cage, spawns the kweebec NPC, and tracks the rescue state at that site |
| `SHOP_KWEEBEC` / `SHOP_TRORK` (optional) | shopkeeper spawn points; the NPC is spawned at the point and opens that team's shop on click |

Behavior code never hardcodes coordinates — it looks up the contract and
fails loudly at instance start when the world is missing it (better a red
console than silent wrong-plugin-on-wrong-map behavior).

## Round core mapping

- One `Round` per instance world (`Round.kt`) owns the round: phases
  (Waiting, Preparing, Playing, Ending), team membership by player uuid,
  the per-round stats ledger, and the behaviors. GamesUI's
  `GameStartEvent` (adapter in `GamesUi.kt`) or `/stk start` creates it.
- The round clock starts at the Preparing to Playing transition
  (`PhaseChangedEvent`), and both win paths end the round by setting
  `Phase.ending(reason)`. When Ending runs out, the behaviors deactivate,
  everyone leaves through `InstancesPlugin.exitInstance` (the instance's
  return point, the STK server's default world) and the instance is flagged with `safeRemoveInstance`.
- Behaviors (`save-the-kweebecs-cages`, `-economy`, `-round`, `-kits`,
  `-respawn`, `-nameplates`, `-hud`, `-appearance`, `-fx`) activate with
  their round and listen through its `RoundContext`: round events
  (phase changes, members joining and leaving) and timers end with the
  round. ECS gate systems (block damage/break/place, rescue click, kill
  coins, kweebec shield, team damage; see `BlockGate.kt`, `RescueGate.kt`
  and `CombatGates.kt`) are registered once at plugin setup and act only in
  worlds with a live round, or in a map instance still waiting for its round
  (`WaitingRoom.kt`), where every block change and all damage are cancelled. The shop opens from the store item
  (`OpenStoreInteraction`).
- A player leaving a round world any way (world change, disconnect) is
  cleaned by `RoundExit`: kit, nameplate and music are stripped from the
  entity before it is saved or moves on, and round HUDs and the death game
  mode are cleared once the player is ready wherever they land. The skin
  returns on arrival in another world.
- Coins: round stats counters (per-player `kills`/`rescues`/`coins` +
  round totals) with the wallet as the fast read layer. Stats are not
  kept past the round.

## Deliberately out of scope

- NPC trork mobs (both teams are players; caged kweebecs and the two
  shopkeepers are the only NPCs)
- Results board at Ending (a chat announcement covers it)
- Ranked/balancing systems, multiple rounds, map rotation

## Server mechanism notes

- **Block breakability gate**: `DamageBlockEvent` / `BreakBlockEvent`
  (cancellable ECS events carrying the target block) are consumed by
  `EntityEventSystem`s registered on the entity-store registry (the
  `TriggerVolumeBlockEvents.BlockBroken` builtin pattern; queries are
  `Archetype.empty()` — the dispatch hands the event's own entity chunk).
  The plugin gates them: cancel everything whose target block is not one
  of the two breakable ids (compared by declaring block, see Economy).
  Only bars whose block centres fall within a `CAGE` volume can take
  damage or break. A break changes that site from INTACT to BROKEN in
  `RoundState`. The plugin removes the block without dropping an item.
- **Block placement**: `PlaceBlockEvent` cancels for anyone but the
  defenders placing barricade blocks.
- **Rescue click**: `UseEntityEvent.Pre` (ECS event dispatched for the
  interacting player, `getTargetEntity()` = the kweebec NPC) completes the
  rescue when the site is BROKEN and the clicker is a Kweebec. Kweebec
  NPCs spawn via `NPCPlugin.spawnNPC(store, role, null, position,
  rotation)`, are frozen (`Frozen`) so they have no wander AI, and are
  marked interactable per player — including players who join after the
  prisoners spawn — so the client offers the click interaction. They are
  registered by uuid → site for the click lookup and the damage shield.
- **Shop click**: `UseEntityEvent.Pre` on a registered shopkeeper NPC
  checks the clicker's round membership and team, cancels the vanilla
  interaction and opens `ShopPage`. Purchases re-check the team and spend
  from `Wallets` before adding the item.
- **Death markers**: `DeathSystems.PlayerDeathMarker` records a death
  position per player and world, and the world map's built-in `death`
  marker provider (`DeathMarkerProvider`) shows them on the map and compass.
  Both read the shared gameplay config's `WorldMap.DisplayDeathMarker`, so
  `RoundBehavior` removes the provider from the round world instead.
- **Prisoner outline**: the client keeps one model VFX per entity and resets
  it whenever any effect ends. `FxBehavior` therefore re-applies the infinite
  `SaveTheKweebecs_PrisonerOutline` effect every quarter second to each
  prisoner that has neither it nor the glow (new prisoners, effect clears,
  expired glows), and removes it before adding the glow.
- **Prisoner labels**: the v0.8.0 client draws debug text
  (`DisplayDebug` with `DebugShape.Text`) with the depth test off, and no
  other world-space element ignores walls. Every second `FxBehavior` sends
  each defender a `ClearDebugShapes` followed by one 1.5 second text per
  caged prisoner, and resends at once on a rescue. The packets go to
  defenders only, so the labels are per player. The clear also wipes any
  other debug shapes those players had, and the Ending transition clears
  every member.
- **Kill coins**: `KillFeedEvent.Display` (damage module, dispatched for
  the decedent) names the killer through `Damage.EntitySource.ref`; both
  parties must be round members for the award to pay.
- **Threading**: ECS event handlers may run mid-scan; store writes
  (stats, messages, phase changes, `removeEntity`) are deferred to the
  world thread via `world.execute { … }` from every gate.
- **Timer**: `RoundContext.runLater` (tick-scheduled, world thread)
  started by the Playing transition; expiry re-checks the live phase
  before declaring the defenders' win.

The reusable Team Store Gift is placed directly in hotbar slot 9 when kits are
given. Its gift-box model and texture are bundled from Thankmas Delivery; primary
and secondary clicks still open the shop.
