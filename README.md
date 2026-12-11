# Save the Kweebecs

A Hytale plugin (minigame) built with [hygradle](https://plugins.gradle.org/plugin/gg.ginco.hygradle).

## Naming

The project name is `save-the-kweebecs`; context picks the spelling:

- Prose (docs, logs, display names, descriptions): `Save the Kweebecs`
- Machine ids, paths, filenames, command args: `save-the-kweebecs`
- Kotlin identifiers (dashes illegal): `savethekweebecs`

Hytale asset ids break the machine-id rule on purpose: asset keys must be
PascalCase (vanilla asset-store format check), so pack asset files and the
ids they mint are `SaveTheKweebecs` / `Canyon` — see `docs/ASSETS.md`.

No `stk` abbreviation; bare `kweebecs` never names the project. `Kweebecs`, `Trorks`, `Goblins`, `Ferans` and `Outlanders` are the in-game factions only (team names, the `SPAWN_KWEEBECS` region tag, the NPC role `Intelligent/Neutral/Kweebec`).

## Development

Enter the dev shell (JDK 25, kotlin-language-server, ktfmt):

```bash
direnv allow   # once; or: nix develop
```

Build the plugin jar (manifest included):

```bash
./gradlew jar
```

Run a dev server with the plugin loaded — first run downloads the Hytale
server files and authenticates via device-code login:

```bash
./gradlew runServer
```

## Tasks

| Task | Description |
|------|-------------|
| `jar` | Builds the plugin jar with the generated manifest |
| `generatePluginManifest` | Regenerates `manifest.json` from the `hytale { }` block |
| `provisionServer` | Downloads the Hytale server files into `run/` without starting |
| `runServer` | Deploys the plugin and starts a dev server in `run/` |

Plugin metadata lives in the `hytale { }` block in `build.gradle.kts`.

## Asset pack

The jar bundles an asset pack (items, sounds, UI and the four map instances
`Canyon`, `Circus`, `Runes` and `Goblins`): see `docs/ASSETS.md`.

## GamesUI integration

Matchmaking (the game selector, queues, parties and the lobby countdown) comes
from the Thankmas GamesUI plugin (`Melodic:ThankmasGames`). This plugin owns
everything after that: the round itself, from team assignment to sending
players home.

### How it works

1. A GamesUI queue fills and its countdown runs out. GamesUI spawns a fresh
   copy of the map's instance asset with the lobby as its return point and
   sends the queued players in.
2. GamesUI dispatches `com.melodic.thankmasgames.GameStartEvent`. When the
   map's `Instance` is one of ours (or its `Game` reads "Save the Kweebecs"),
   a round starts in that world: players are split into Kweebecs and the map's defenders
   (queue order, smaller team first, random tie-break) and placed on their
   team spawns. After a 10 second preparation the 7 minute round runs.
3. Players who arrive later (late GamesUI arrivals, cross-server transfers)
   join the smaller team. A player who reconnects rejoins their old team.
4. Ten seconds after the result, everyone is sent back through the
   instance's return point (the GamesUI lobby) and the instance is flagged
   for removal.

GamesUI is an **optional** dependency (`optDepends` in the `hytale { }`
block), and its event is looked up by class name at runtime, so this
public repository builds without GamesUI on the classpath (CI uses only
public dependencies). Without GamesUI installed the plugin still loads,
logs a warning, and rounds start only through `/stk start`.

### Deployment

Put these in `mods/`:

- this plugin jar,
- `kotlin-for-hytale-x.y.z.jar` (the Kotlin runtime carrier, a hard
  dependency),
- the GamesUI jar on every server that hosts or queues for games.

For `./gradlew runServer` the build deploys the carrier from the sibling
checkout `../kotlin-for-hytale`. `tools/devserver.sh` does the same and also
copies a GamesUI jar named by `GAMESUI_JAR`.

List the maps in GamesUI's `config.json`:

```json
"Maps": [
  { "Id": "stk-canyon", "Name": "Canyon", "Game": "Save the Kweebecs", "Color": "#7CB342",
    "Instance": "Canyon", "MinPlayers": 6, "MaxPlayers": 20 },
  { "Id": "stk-circus", "Name": "Circus", "Game": "Save the Kweebecs", "Color": "#C62828",
    "Instance": "Circus", "MinPlayers": 6, "MaxPlayers": 20 },
  { "Id": "stk-runes", "Name": "Runes", "Game": "Save the Kweebecs", "Color": "#5C6BC0",
    "Instance": "Runes", "MinPlayers": 6, "MaxPlayers": 20 },
  { "Id": "stk-goblins", "Name": "Goblins", "Game": "Save the Kweebecs", "Color": "#83B84D",
    "Instance": "Goblins", "MinPlayers": 6, "MaxPlayers": 20 }
]
```

The bundled instances set `RemovalConditions` to `WorldEmpty` (20 second
timeout). Keep a removal condition if you author a new map: the plugin only
flags a finished instance for removal once it is empty, and an instance whose
players all quit mid-round relies on that condition to go away.

### Admin commands

| Command | Effect |
|---|---|
| `/stk start` | Starts a round with everyone in the sender's map instance. Without GamesUI: `/instances spawn Canyon`, gather players there, then `/stk start`. |
| `/stk end` | Ends the round in the sender's world: a running round shows a forced ending, an ending round sends everyone home at once. |
| `/stk status` | Lists running rounds with phase, time left, connected and total players per team, and cages left. |
| `/shop` | Shows the sender's coins (any player). |
