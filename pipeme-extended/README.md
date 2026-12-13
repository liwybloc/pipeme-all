# Pipe Me: Extended

Forge 1.20.1 add-on for Pipe Me that adds more resource types for pipes. This requires matching builds of Pipe Me and Pipe Me Core.

Extra resources added:

| Lane | Resource | Host mod                              | Base units/tick |
|---|---|---------------------------------------|---:|
| 4 | Source | Ars Nouveau 4.x                       | 32 |
| 5 | Compressed air | PneumaticCraft 6.x                    | 128 |
| 6 | Heat | Mekanism 10.4.x or PneumaticCraft 6.x | 64 |
| 7 | Mana | Botania for Forge 1.20.1              | 64 |

The rates increase by 4^x where x is the tier of the pipe (0 for basic pipes).

All four host mods are optional to use this mod, and use the installed mods' native interfaces. A missing or incompatible host API disables its adapter pipe type.