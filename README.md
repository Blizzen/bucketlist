# Bucketlist

A **standalone client-side mod** for Minecraft (Fabric 1.21.4).

Bucketlist tracks your collection of all **3,072 tropical fish variants** on *any* server —
including vanilla servers — with **nothing installed server-side**. It watches what you
collect locally, stores your progress per-server, and shows it in its own collection
screen with its own toasts.

It is **not a datapack** and does not use one. The whole fish collection is generated in
plain Java inside the mod; the mod reads *your* client inventory and tracks *your* progress
locally. The server is never involved, never sees the mod's data, and needs nothing
installed. That is the entire point — it works on multiplayer servers you don't control.

> Inspired by [AntoninHuaut/TropicalFish](https://github.com/AntoninHuaut/TropicalFish)
> (a server-side datapack). Bucketlist re-implements the *experience* as a standalone,
> client-only mod so it works on servers you don't control. See
> [ACKNOWLEDGEMENTS.md](ACKNOWLEDGEMENTS.md).

## Status

Playable. Jars are on the [releases page](https://github.com/Blizzen/bucketlist/releases); see
[docs/DESIGN.md](docs/DESIGN.md) for the design, what each version added, and what is deferred.

## Using it

1. Put the jar and [Fabric API](https://modrinth.com/mod/fabric-api) in your `mods` folder.
2. Bind **Open Bucketlist** under Options → Controls → Bucketlist (it is unbound by default).
3. Bucket a tropical fish, or open a chest that has some.

The screen opens on an overview of the 12 fish types. Pick one to see its 16×16 grid: rows are
base colors, columns are pattern colors, dimmed cells are missing, and a gold corner marks one
of the 22 named varieties. Hover a cell to see that fish.

**Named** lists those 22 (Clownfish, Queen Angelfish, Yellow Tang, …) as a checklist. **Show:
Missing** hides what you already have, and **Side** shows the fish broadside instead of facing
your cursor.

Settings are in `config/bucketlist.json`, created on first start. You never need to edit it:

| Setting | Default | Meaning |
| --- | --- | --- |
| `toasts` | `true` | Show toasts for new variants and completed rows, types and goals. |
| `diagnostics` | `false` | Log every find to `config/bucketlist/diagnostic/scan.jsonl`. |
| `missingOnly`, `sideView` | `false` | The two buttons on the screen, remembered. |

## How it works (the short version)

| Concern | Approach |
| --- | --- |
| Getting "the same effect" client-side | A self-owned collection tracker that owns 100% of its data — no server advancements, no datapack. |
| What counts as "caught" | Collecting a **Bucket of Tropical Fish** (its variant is read from the item's `bucket_entity_data`). |
| Where it looks | Deep scan: player inventory **+** any open container (great for stash hunting) **+** the contents of shulker boxes and bundles in either. |
| Progress storage | One JSON file per server or world, managed by the mod in `config/bucketlist/`. The previous version is kept as `.bak`, and a damaged file is set aside as `.corrupt`, never overwritten. To start over somewhere, close the game and delete both its `.json` and its `.json.bak`, and the file v0.1.0 left for it, if any: they are all merged. Worlds with the same name share that old file, so open the others once first. |
| The UI | An overview of the 12 types, a checklist of the 22 named varieties and a color grid per type, with **live rendered fish** — no shipped textures. |
| The fish data | Generated in code (`FishCatalog`): 12 types × 16 × 16 = 3,072 variants. No JSON, no data files. |

## Building

Requires JDK 21.

```sh
./gradlew build
```

The built jar lands in `build/libs/`. `build` also runs the unit tests.
`./gradlew runClientGameTest` starts the real client, plays through collecting fish, and leaves
screenshots in `build/run/clientGameTest/screenshots/`. It also starts a server that only this
machine can reach, so running it means accepting the [Minecraft EULA](https://aka.ms/MinecraftEULA).

### Releasing

Release the jar that CI built, never a local build, so that the release matches its source:

1. Set `mod_version` in `gradle.properties`, push to `main`, and wait for that commit's Build run to pass.
2. Download the run's `bucketlist-<version>-<commit>` artifact (GitHub keeps it for 90 days) and unzip it.
3. `unzip -p bucketlist-<version>.jar META-INF/MANIFEST.MF` must show `Git-Commit:` with that commit and
   no `-dirty`.
4. Create the release with a new tag `v<version>` on exactly that commit, and attach the jar.

## License

[GPL-3.0-or-later](LICENSE).
