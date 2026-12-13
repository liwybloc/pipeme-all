# Pipe Me

A Minecraft Forge mod that pipes resources between blocks and dimensions. Supports items, fluids, energy, and gas. Supports wired and wireless connections.

## Features

- **Multi-resource support** - Items, fluids, energy, and gas (Mekanism)
- **Cross-mod connectivity** - Connects directly to Pipez, Integrated Tunnels, and Mekanism
- **Wireless links** - Transport resources across dimensions with matching channel keys
- **Wrench Me** - Configure pipe types, connections, and behavior from a simple menu
- **Visual feedback** - Arrows and icons show what's flowing through each pipe
- **Water-safe** - Pipes work submerged

## Structure

| Module | Purpose |
|--------|---------|
| `pipeme-core` | Pipe blocks, graph, routing, transfer engine, saved state, visuals, wrench and wireless UI, and common configuration |
| `pipeme` | Item, fluid, energy, and gas protocols; resource rates; mod registration and optional integrations |

## Dependencies

- **MC Versions + Loader**: Forge 1.20.1+
- **Optional**: Mekanism (gas), FTB Teams (wireless teams), JEI
- Requires at least pipeme-core, but it won't do anything so you should get PipeMe as well and some other mods!!

## How to Build

### Cloning
```bash
git clone https://github.com/liwybloc/pipeme-all.git
```

### Build

```bash
./gradlew build
```

### Jar
```bash
./gradlew jar
```

## License

GNU GPL 3.0
