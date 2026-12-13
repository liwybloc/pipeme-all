# Pipe Me: Extended

Optional Forge 1.20.1 add-on. Requires matching builds of Pipe Me and Pipe Me Core. Neither base module requires Extended. Install the add-on on both client and server if using multiplayer.

| Lane | Resource | Optional host mod | Base units/tick |
|---|---|---|---:|
| 4 | Source | Ars Nouveau 4.x | 32 |
| 5 | Compressed air | PneumaticCraft 6.x | 128 |
| 6 | Heat | Mekanism 10.4.x or PneumaticCraft 6.x | 64 |
| 7 | Mana | Botania for Forge 1.20.1 | 64 |

Higher pipe tiers multiply these rates by four per tier. Infinity uses the existing infinity transfer policy, subject to native storage limits. Heat is transferred as native heat quantity, not as a temperature reading. Mekanism and PneumaticCraft heat are not interchangeable; extraction retains a 300 K floor and insertion is capped at 2000 K. Compressed air insertion is bounded below the native danger and maximum pressure. Source and Mana operate on compatible storage endpoints. Extended resources use the existing universal pipes, wireless network, wrench and channel settings; no duplicate pipe blocks are registered. Enable the relevant resources in the wrench and endpoint settings. Previously configured masks keep their original resource choices and may need enabling for new lanes.

All four adapters are optional and use the installed mods' native interfaces. A missing or incompatible host API disables its adapter. Native third-party conduit capability bridging is not extended by this release.

Copy the archive's source trees into the corresponding modules, replacing the old source trees rather than merging stale Java files. Preserve the existing pipeme and pipeme-core module Gradle files and Gradle wrapper; the archive includes the new extension build file and updated root build and settings. Build with `./gradlew :pipeme-extended:build`. Run with `./gradlew :pipeme-extended:runClient`; to test optional integrations, add the appropriate host mods to the development runtime using ForgeGradle deobfuscated runtime dependencies. Install matching Forge 1.20.1 host jars when testing the built mod in a normal Minecraft instance. Back up existing worlds before testing the new save format. New saves and network packets are not backward compatible with older builds.

The extended resource registry lives in `pipeme-core` and exposes `ResourceExtensions.register(kind, adapter, available, baseRate)`. Lane IDs 0–3 are reserved for the original resources; the four extension IDs are fixed at 4–7. Resource IDs must be dense. This implementation supports eight resource lanes and sixteen channel colors per lane.
