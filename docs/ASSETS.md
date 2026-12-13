# Save the Kweebecs — bundled asset pack

The plugin jar **is** its own asset pack. `build.gradle.kts` sets
`includesAssetPack = true`, hygradle stamps `IncludesAssetPack: true` into
`manifest.json`, and the server registers the jar itself as an `AssetPack`
(zip filesystem, `PackSource.RUNTIME`) right after `setup()` returns,
dispatching `AssetPackRegisterEvent`. Anything under `src/main/resources/`
following the pack layout
ships with the jar and is live by the time plugins' `start()` rounds read it.

Each map is an instance asset. GamesUI spawns a fresh copy of one on an STK
server when a queue starts a game, and the plugin runs the round in that copy (see the
README's GamesUI section).

## Pack layout (as shipped)

```
Server/
└── Instances/
    ├── Canyon/
    │   ├── instance.bson         # imported authored desert world (play-adapted)
    │   ├── chunks/               # 12 authored region files
    │   └── resources/            # authored world resources; PointData tagged
    └── <Map>/                    # Circus, Goblins, Runes
```

## Map status

Cage sites must be `CAGE` **trigger volumes** (`CageBehavior` reads regions,
which are volumes) and spawn pools bare-tagged **points**; shops are points
too. A map without the contract throws at instance activation rather than
running half-broken. A cage volume is **centred one block above the floor the
prisoner stands on**: `CageBehavior` spawns the NPC at the region's bottom cell
+ 1 and stamps the placeholder cage block at its top cell, so a volume centred
*on* the floor buries the prisoner by a block.

| Map | Spawn pools | CAGE sites | Shops |
|---|---|---|---|
| Canyon | 10 / 10 points | 8 volumes | 2 + 2 points |
| Circus | 12 / 7 points (author `KweebSpawn`/`TrorkSpawn`, re-tagged on import) | 7 volumes (author `CAGE`) | 1 + 1 points |
| Runes | 16 / 16 points | 9 volumes | 2 + 2 points |
| Goblins | 12 / 12 points | 7 volumes | 4 + 2 points |

`tools/mapmarkers.py` edits those two resource files by coordinate;
`tools/devserver.sh` builds, deploys `run/mods` and boots the dev server via
`hyctl serve` (console reachable through `/tmp/stk-in`).

### Canyon (imported)

Authored world (`stk_canyon`: desert canyon fort, void-gen, paused 05:30
morning, haze weather) imported from a universe save. `config.json` became
`instance.bson` with minigame adaptations (PvP on, `DeleteOnRemove`, ambient
NPC/block spawning off, static `WorldMap: Disabled`, `SpawnProvider` fixed to
authored point `spawn_kwee_1`, `WorldEmpty` removal). The author's 28 points
became the contract, with per-team spawn pools: the 10 `spawn_kwee_*` points
carry a bare `SPAWN_KWEEBECS` tag key, the 10 `spawn_tror_*` points
`SPAWN_TRORKS`, the `SPAWN_<TEAM-NAME-uppercase>` convention
(`Regions.spawnTypeFor("Kweebecs")`). `TeamRespawnController` cycles players
through their team's pool, facing included, when they join and on every
respawn. The 8
`jail_kwee_*` points became eight `CAGE`-keyed box volumes under the same
anchors — cage sites must be volumes (`CageBehavior` reads regions, not
points).

## Playing a map

Asset ids are the file name minus extension, and Hytale asset keys must be
PascalCase (the vanilla asset store rejects lowercase file names with an
`incorrect format` warning), so instance names read as one word: `Canyon`.
`WorldContract.MAPS` lists the instance names the plugin plays. A GamesUI map
whose `Instance` is one of them (or whose `Game` reads "Save the Kweebecs")
starts a round. For testing without GamesUI, `/instances spawn <Name>` and
then `/stk start` inside the copy.

## Authoring a map (instance)

1. **Build the world.** Author geometry plus the contract regions of
   `WorldContract` (`SPAWN_KWEEBECS` / `SPAWN_TRORKS` spawn types, one `CAGE`
   volume/point per cage, optional `SHOP_*`): build in a creative/edit world,
   author regions with the vanilla point/volume tools (a region is any point
   or trigger volume carrying a bare `<type>` tag key with no value — spawn
   points keyed `SPAWN_<TEAM>`, cage volumes keyed `CAGE` — the tool sets
   keys without values; see the Canyon import for a worked example), or edit
   the `PointData.json`/`TriggerVolumeData.json`
   resources directly (`tools/mapmarkers.py spawn|shop|cage|list <Map>` —
   cage sites only exist as volumes). If the edit world's worldgen is
   non-void, make sure every generated chunk you depend on is pregenerated —
   the instance ships its own `chunks/` and generates nothing else (template
   worldgen is `Void`).
2. **Extract the folder** that defines the world (`instance.bson`, `chunks/`,
   `resources/`) from the edit world's universe directory, or export it from a
   development pack loaded via the server's `--assets` flag (hot-reloadable;
   the packaged jar is read-only in spirit — zip-backed).
3. **Drop it into the pack**: `src/main/resources/Server/Instances/<Name>/` —
   and check the `SpawnProvider`/`Seed`/time values copied from the edit world
   make sense as instanced defaults.
4. **Register it**: add the name to `WorldContract.MAPS` and a map entry
   with `"Instance": "<Name>"` to GamesUI's `config.json`. Keep a
   `RemovalConditions` entry in `instance.bson` (the shipped maps use
   `WorldEmpty`) so abandoned copies are removed.

## Runtime notes

- Instance assets are read when spawned, so a changed `instance.bson` or
  world resource takes effect for the next copy after a restart (the pack is
  registered once per boot).
