# Soup

SoupPvP core for PvPTown. Java 21+, 1.7 - 1.8 (built for a 1.8.8 server that also lets 1.7 clients in).

- **Needs:** Bolt
- **Uses if installed:** Flare (rank / chat colours, rank info), Apollo-Bukkit (Lunar border and nametags)

## Build

`./gradlew build` -> `build/libs/Soup-1.0.0.jar`

## First setup

1. Stand at spawn and run `/setspawn`.
2. `/f wand`, left click one corner and right click the other, then `/f claimfor Spawn`.
3. Select the fighting area the same way and run `/f claimfor Warzone`.
4. Write `[Refill]` on a sign.

To build inside a claim you need creative mode and `soup.claim.bypass`.

## Commands

| Command | Permission | |
| --- | --- | --- |
| `/spawn` | | Teleport after 5 seconds, cancelled by moving |
| `/bounty`, `/bounty add <player> <amount>` | | Bounty List, or add one with credits |
| `/setspawn` | `soup.setspawn` (op) | |
| `/f show <faction>`, `/f list`, `/f map` | | Look at claimed land |
| `/f editor` | `soup.claim` (op) | Menu for everything below: create, rename, type, land, disband |
| `/f wand`, `/f createsystem <name> <SAFEZONE / WARZONE>`, `/f claimfor <faction>`, `/f unclaim`, `/f forcedisband <faction>` | `soup.claim` (op) | Edit land, same as in Mage. Also `/faction` `/t` `/team` `/fac` |
| `/claim wand / spawn / warzone / remove / list` | `soup.claim` (op) | `remove` removes the claim you stand in |
| `/soup reload` | `soup.admin` (op) | |
| `/soup kit create / delete <name>` | `soup.admin` | `create` saves your inventory, armor and effects |
| `/soup credits give / take / set <player> <amount>` | `soup.admin` | Works offline too |

## Files

`config.yml` `messages.yml` `scoreboard.yml` `tab.yml` `kits.yml` `perks.yml`. `claims.yml` and `spawn.yml` are written by the commands.

The profile panel uses the Montserrat font (SIL Open Font License, see `panel-font-LICENSE.txt`).
