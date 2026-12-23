# Bucketlist — Design

A standalone client-side mod for Fabric 1.21.4 — **not a datapack**. It lets you collect all
3,072 tropical fish variants on any server with nothing installed server-side. This document
records the decisions and the staged plan.

## 1. The core constraint

A client-only mod **cannot grant real Minecraft advancements** — advancements are
server-authoritative (the server owns the tree, the criteria, and the toasts). So "the same
effect as the TropicalFish datapack" is re-implemented entirely client-side as a **personal
collection tracker**: the mod watches what you collect locally, stores progress in a client
file, and renders its own collection screen and toasts. No reliance on server
advancements at all.

## 2. Decisions (from the design interview)

| # | Decision |
| --- | --- |
| Target | Client-side personal collection tracker that *looks/feels* like advancement tabs but owns 100% of its data. |
| Platform | **Fabric, MC 1.21.4** (matches the author's stack and live servers). Single-version, no Stonecutter. |
| Catch trigger | **Bucketing** — a *Bucket of Tropical Fish* (mirrors the datapack's `filled_bucket`/`inventory_changed` semantics). |
| Detection fidelity | **(A) inventory scan** — "variants collected" (any bucket that passes through), not strict "personally caught". Robust on laggy servers. |
| Persistence scope | **Per-server** (see §3 "Which file"), mirroring the datapack's per-world nature. First-collected timestamp stamped per variant. |
| Completion | **Dual goal**: 22 named varieties **and** the full 3,072. Organized by the 12 types (2 shapes x 6 patterns), each a 16x16 base/pattern-color grid. |
| UI | **Overview of the 12 types + a checklist of the 22 named varieties + a 16×16 color grid per type**, with **live-rendered fish** (no shipped textures). *Revised*: the original plan was a clone of the vanilla advancement screen (dirt background, frames, connecting lines), but 256 leaves per type read far better as a base × pattern color matrix than as a tree. |
| Content format | **Generated in code** (`FishCatalog`), no data files. *Revised 2026-06-26*: the original plan was a generic advancement-JSON engine (so packs could be authored in an advancement editor), but a datapack-shaped format on a *client* mod caused confusion and a real footgun (see §6), and the fish set is purely combinatorial so it needs no authoring. Bucketlist is a standalone client mod, not a datapack engine. Any "import an advancement-editor pack" feature, if ever wanted, becomes a clearly-separate optional extra the mod parses itself — never a server datapack. |
| Inventory scope | **(B) deep scan** — player inventory **+** any open container screen **+** the contents of any shulker box or bundle in either (no need to open it). Stash-hunter friendly. |
| Entry + feedback | **Configurable keybind** to open (bound in vanilla Controls; unbound by default) **+ tiered/coalesced toasts** (single new variant → one toast; bulk scan → one "+N" summary; plus one toast for the biggest goal completed: everything > named > type > row). |
| Settings | **Auto-generated** settings file with sane defaults (`config/bucketlist.json`: toasts, diagnostics, and the screen's two view toggles); editable but never required. Plug-and-play: install jar → press keybind → works. The user never authors any file. |
| Naming / license | **`Bucketlist`** (modid `bucketlist`), **GPL-3.0-or-later**, public repo under `Blizzen`, crediting the MIT original. Strict semver, `0.MINOR.PATCH`, no `-alpha`/`-beta` suffixes. |

## 3. Architecture

```
online.blizzen.bucketlist
  Bucketlist            constants (MOD_ID, LOGGER)
  BucketlistClient      ClientModInitializer: keybind, game events, which place we are in
  CollectionTracker     scan→store→toast: saves finds at once, announces them in batches
  Settings              config/bucketlist.json
  variant/
    TropicalFishVariant pack/unpack the variant int; type indexing; vanilla's type and color names
    NamedVarieties      the 22 named varieties (from TropicalFishEntity.COMMON_VARIANTS)
  fish/
    FishCatalog         the 3072-variant collection, BUILT IN CODE (12 types × 16 × 16)
  detect/
    CollectionScanner   deep-scan → ScanResult (set of packed variant ints)
    ScanResult
    Diagnostics         JSONL scan events for debugging (off by default)
  store/
    CollectionStore     the active collection and its counts; places still to be saved
    SaveFile            one place on disk: merges its files, saves, retries
    SaveData            the content of a save file, and how two are merged
    ServerKey           which server/world this is, and its file name
    JsonFiles           atomic, flushed writes; tells damaged files from unreadable ones
  toast/
    Milestones          which rows/types/goals a batch of finds completed
    ToastQueue          tiered + coalesced toast feedback (vanilla SystemToast)
  ui/
    BucketlistScreen    overview, Named checklist, tabs, color grid and preview panel (renders FishCatalog)
    FishPreview         draws the live fish: the one place that renders an entity
    ScreenLayout        positions for a given window size, down to 320×240
```

Data flow, once a second and whenever a container screen closes (so a chest opened for less
than a second still counts):
`CollectionScanner.scan()` → `ScanResult` → `CollectionTracker` records newly-collected
variants in the `CollectionStore` → once a scan finds nothing new, `ToastQueue` announces them → `BucketlistScreen` renders `FishCatalog`
against the store's collected set.

Everything runs on the client thread. Fabric may raise the `DISCONNECT` event on the network
thread, and the game drops tasks queued from there while disconnecting, so leaving a server is
noticed in the client tick instead (the active connection is no longer the one that opened the
store).

### Which file

| Where you are | Identity | Why |
| --- | --- | --- |
| Multiplayer | host and port as the game parses them, lower-case, without the default port | `Example.com` and `example.com:25565` are one server. |
| Singleplayer | save **folder** + short hash of the seed | Two worlds can share a display name, and a new world can reuse a deleted world's folder name. |
| Realm | realm name | A realm's address changes between sessions. |
| LAN | advertised "Owner - World" name | The port is random each time. |

The file is `config/bucketlist/<identity>.json`. When the identity has characters that are not
safe in a file name they become `_` and a short hash is added, so two places never share a file.

Accepted limits: realms or LAN worlds with the same name share a file, because the game tells the
mod nothing better. When a server transfers the player to another one, the entry they chose in the
server list keeps counting: a network is one place.

### Saving

A collection only grows and every entry has a first-caught time, so files of one place can always
be **merged** (all variants, earliest time) and the mod never has to choose between them:

- **Reading** merges the file and its `.bak`, and happens again before every write, so two clients
  on one game folder keep each other's catches. If both save in the same instant, one can still
  replace the other's file, so each looks again until a second later and repeats a save that is
  gone. A catch can still be lost if its client stops before that, or if the other one's disk
  stalls for a second in the middle of saving.
- **Damaged** content is set aside as `.corrupt`. A file that merely cannot be read right now (a
  lock, permissions) is left alone and never written over; catches wait in memory.
- **Writing** flushes a temporary file to disk, renames the current file to `.bak`, and renames the
  temporary file into place. The backup is not a fresh copy, so a power cut cannot hit both.
- **Whatever fails is retried** every second, also after leaving the place, and once more when the
  game stops.
- **Files of v0.1.0** (named after the raw address or the world's display name) are merged into the
  new file and left as they are, so going back to v0.1.0 works. The new file remembers their hash,
  to merge them again only if they change. v0.1.0 gave worlds of the same name one file, so all of
  them get it, except a world less than a minute old.
- **Format.** `"format": 2`; v0.1.0 wrote none. Unknown members are kept. A file with a
  higher format, or one that is not a number, is shown but never written.

All of this runs on the client thread. With a full collection (100 KB) a save took about 8 ms on
the development machine, and 25 ms the first time.

### The fish collection (mirrors AntoninHuaut/TropicalFish), generated in code

`FishCatalog` builds 12 types (2 sizes × 6 patterns), each a 16×16 base/pattern-color grid =
3072 variants, flagging the 22 named ones. The screen presents an overview, the Named checklist
and one tab per type; "collected" is read from the per-server store. No JSON, no datapack, no files.

## 4. What each version has, and what's deferred

**v0.1.0** (released 2026-06-27):
- `FishCatalog`: the 3072-variant collection generated in code.
- Deep-scan detector: player inventory + open container + shulker boxes in them.
- Per-server persistence JSON.
- Debounced toasts: a new variant, a "+N" summary, all 22 named, all 3,072.
- Collection screen: overview, tabs, color grid, Named checklist, live fish.

**v0.2.0:**
- Save files that survive crashes and damage, and one identity per place (§3).
- Fish in bundles and in chests opened for less than a second.
- Toasts for named varieties, completed rows and completed types.
- Type and color names in the player's language.
- The whole screen fits every GUI scale and remembers its two view toggles. **Show: Missing** works in
  the Named checklist too.
- Fish are never cut off, and fill the room they have.
- Settings file.

**Deferred / dropped:**
- ~~Generic advancement-JSON engine + advancement-editor packs~~ — dropped from the core
  (see §2 "Content format"); could return later as an optional, clearly-separate extra.
- Entity-sighting "seen" tier; stricter "personally caught" sub-stat.
- Modrinth/CurseForge distribution; multi-version / other loaders. `fabric.mod.json` therefore
  accepts exactly Minecraft 1.21.4: a mod built for it does not run on later 1.21.x versions.

## 5. Implementation notes

- **Mixin-free.** Detection (`ClientTickEvents`/`ScreenEvents`), toasts (`ToastManager`),
  screen (`Screen`), keybind (`KeyBindingHelper`), persistence (file IO) all use Fabric API
  + client hooks. Nothing in the fragile-`@Inject` risk class. Add a mixin later only if
  needed, and runtime-test it.
- **Overlay flush.** The screen draws entities over GUI content, which needs a `context.draw()`
  flush before and after each one; z-test alone is unreliable across 1.21.4 GUI render layers.
  `InventoryScreen.drawEntity` does this, so all fish go through it.
- **Small windows.** 1080p at the default GUI scale is only 480×270 scaled pixels, and the
  minimum is 320×240. All positions come from `ScreenLayout`, whose test checks every size from
  320×240 to 1000×600 for overflow and overlap.
- **Names are vanilla's.** Types, colors and named varieties are shown through the game's own
  translation keys, so they follow the player's language; the sentences around them are in
  `en_us.json`. Names can be much longer than in English: the screen scales them down to fit, and the
  second line of a toast wraps if it would not fit the window.
- **Item data is untrusted.** It comes from the server, so variants outside the 3,072 are ignored
  and nested containers are read to a fixed depth.
- **No required files; no data files at all.** The mod writes only its own settings +
  per-server save data (with defaults). It ships **no** advancement/datapack content — the
  fish collection is `FishCatalog` in code.
- **Never put advancement content at jar-root `data/`** (the reason the format went
  code-only). A Fabric mod's jar-root `data/` directory is auto-loaded as a real datapack by
  the integrated/singleplayer server. When the fish advancements briefly lived there, the
  server granted them for real — and because each leaf's vanilla criterion was the loose
  "have any tropical fish bucket," picking up one bucket granted *every* leaf at once, firing
  a storm of vanilla "Advancement Made!" toasts (the v0.1 "5 toasts from one catch" bug).
  Generating in code removes this entire failure class: there is nothing for any server to
  load.

## 6. Verifications — CLOSED against decompiled 1.21.4 source

All three were confirmed by reading `net.minecraft.entity.passive.TropicalFishEntity`
(yarn 1.21.4+build.8, via `gradlew genSources`):

- **Variant packing** ✅ — `getVariantId` is
  `variety.getId() & 65535 | baseColor.getId()<<16 | patternColor.getId()<<24`, and
  `Variety.id = size.id | pattern<<8`. That is exactly
  `size | pattern<<8 | base<<16 | patternColor<<24` — matches `TropicalFishVariant.pack`
  and the generator. The bucket stores it in `BUCKET_ENTITY_DATA` under
  `"BucketVariantTag"` (`copyDataToStack`, `BUCKET_VARIANT_TAG_KEY`).
- **Type ordering** ✅ — `Variety` enum is KOB,SUNSTREAK,SNOOPER,DASHER,BRINELY,SPOTTY
  (SMALL 0–5), then FLOPPER,STRIPEY,GLITTER,BLOCKFISH,BETTY,CLAYFISH (LARGE 0–5) — exactly
  the order of `typeIndex = size*6 + pattern`.
- **The 22 named varieties** ✅ — `COMMON_VARIANTS` gives the exact set; baked into
  `online.blizzen.bucketlist.variant.NamedVarieties`.

`VanillaParityTest` keeps all three checked against the game on every build, and that the game has
every name the mod asks it for.
