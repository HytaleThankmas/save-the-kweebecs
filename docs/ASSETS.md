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

Each cage needs a **trigger volume** tagged `CAGE`. Team spawns use tagged
**points**. Players open the shop with the Team Store Gift, so shop markers
are optional. A map without cages fails to activate.
`CageBehavior` places the prisoner's feet on the solid
surface in the centre of the volume's bottom layer or the layer directly
below it. The map supplies all cage blocks. Spawning a prisoner leaves them untouched.

| Map | Kweebec spawns | Defender spawns | CAGE volumes | Region files |
|---|---:|---:|---:|---:|
| Canyon | 10 | 9 | 9 | 12 |
| Circus | 12 | 11 | 9 | 13 |
| Runes | 16 | 16 | 9 | 13 |
| Goblins | 12 | 12 | 8 | 12 |

`tools/mapmarkers.py` edits those two resource files by coordinate;
`tools/devserver.sh` builds, deploys `run/mods` and boots the dev server via
`hyctl serve` (console reachable through `/tmp/stk-in`).

### Import notes

Keep the minigame settings in `instance.bson` when importing authored worlds.
Circus moved to more negative Z coordinates. Use the new
world spawn near (48, 70, -267). Its four `KweebSpawn` points belong to the
Kweebecs despite the source tag `SPAWN_TRORK`. On Goblins, defender points
use `SPAWN_GOBLIN`. Other maps use `SPAWN_TRORKS`.

Canyon uses `spawn_kwee_1` for the initial world spawn. The old defender point
`spawn_tror_2` is now inside a trunk. The imported pool omits it, moves
`spawn_tror_1` one block off a ladder and raises `spawn_tror_5` one block
above a log. Use the nine authored cage volumes, since the `jail_kwee_*`
points include duplicates and old coordinates.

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

- The round theme loops from the start of `Common/Music/SaveTheKweebecs/MainTheme.ogg`
  to the segment's `ExitMarker` at 51,200 ms. When replacing the recording,
  update `ExitMarker.Ms` in `Track_SaveTheKweebecs_Theme.json` to match the
  new duration. Keep `LoopCount` at zero for continuous playback.
- Instance assets are read when spawned, so a changed `instance.bson` or
  world resource takes effect for the next copy after a restart (the pack is
  registered once per boot).
