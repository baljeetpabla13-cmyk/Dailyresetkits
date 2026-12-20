# DailyResetKits

A Paper 1.21.11 plugin for scheduled player inventory resets, custom player kits and exact ender-chest templates.

## Requirements

- Paper 1.21.11
- Java 21

## Build

Run:

```bash
gradle build
```

The plugin JAR is created in `build/libs/`.

GitHub Actions builds the plugin on pushes and pull requests. Download the `DailyResetKits` artifact from the workflow run.

## Install

1. Download the built JAR.
2. Put it in the server's `plugins` folder.
3. Restart Paper.
4. Configure `plugins/DailyResetKits/config.yml`.

## Commands

All commands require `dailyresetkits.admin` (OP by default).

| Command | Description |
|---|---|
| `/kit create <name>` | Save your current player inventory as a kit |
| `/kit assign <player> <kit>` | Assign a kit to a player |
| `/kit reset <player>` | Immediately reset an online player; queue an offline player |
| `/kit resetall` | Reset online players and queue known offline players |
| `/kit setec <player>` | Save your current ender chest layout for a player, including empty slots |
| `/kit getec <player>` | Copy a player's saved ender chest layout into your own ender chest |
| `/kit edit <name>` | Load a saved kit into your inventory for editing |
| `/kit save <name>` | Save your current inventory over an existing kit |
| `/kit list` | List saved kits |
| `/kit reload` | Reload config and saved YAML data |

## First-time setup

1. Put the exact three filled shulker boxes you want into your own ender chest, arranged in the desired slots.
2. Run `/kit setec <player>` for each player whose ender chest should use that layout.
3. Build a kit in your inventory and run `/kit create <kitname>`.
4. Assign it with `/kit assign <player> <kitname>`.

Kits and ender-chest layouts are stored separately. Editing a kit does not change a player's saved ender chest.

## Reset behaviour

- Automatic resets use the configured timezone (default: `Europe/London`).
- Online players are reset at midnight.
- Offline players are reset when they next join.
- Manual resets update the player's last-reset date, so they will not receive a second reset at the next join.
- Player inventories and ender chests are cleared before their saved kit and ender-chest layout are restored.
- World chests and other placed containers are not modified.

## Important testing notes

This is an initial testing build. Back up the server and player data before installing it on a live world. Test with a spare account first.

The current implementation stores the exact 27-slot ender-chest layout. The three shulkers are supplied by the admin when creating the saved layout; the plugin does not invent their contents.

Mace-specific binding/protection and a configurable mixed-shulker generator are not included in this first build yet.
