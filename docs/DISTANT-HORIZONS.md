# Distant Horizons settings for exploration

These are the nine changes tested on the House of Doodles dedicated server with Distant Horizons 3.5.0. They reduce simultaneous background work while players move into new terrain. Distant terrain may fill in more slowly and show less detail, especially trees, until players get closer.

Stop Minecraft and edit the **existing keys** in `config/DistantHorizons.toml` under the indicated sections. Keep the server identifier and unrelated settings intact. Start Minecraft again after editing. Abandoned Mines leaves this file alone.

| Section | Key | Previous server value | Tuned value |
| --- | --- | ---: | ---: |
| `[server]` | `realTimeUpdateDistanceRadiusInChunks` | 256 | 96 |
| `[server]` | `maxSyncOnLoadRequestDistance` | 4096 | 256 |
| `[server]` | `maxGenerationRequestDistance` | 4096 | 128 |
| `[server]` | `generationRequestRateLimit` | 20 | 4 |
| `[server]` | `syncOnLoadRateLimit` | 50 | 12 |
| `[server]` | `enableAdaptiveTransferSpeed` | false | true |
| `[common.multiThreading]` | `numberOfThreads` | 6 | 2 |
| `[common.multiThreading]` | `threadRunTimeRatio` | `"1.0"` | `"0.5"` |
| `[common.worldGenerator]` | `generatorPlan` | `"SURFACE_THEN_CHUNKS"` | `"SURFACE_ONLY"` |

Keep both quoted values as strings. The distance limits are in chunks. Clients can request previously generated terrain farther away than the server will generate new distant terrain. The server retains `limitIfServerUnhealthy = true` and `pauseIfMovingQuickly = true`. Minecraft's normal view distance, simulation distance and terrain preset stayed unchanged.

To undo the tuning on this server, stop Minecraft, restore the previous column and restart. Other servers should restore their own original values. The [rail guard](RAIL-GUARD.md) works independently.
