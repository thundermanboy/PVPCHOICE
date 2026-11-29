# PvPChoice (Spigot 26.2)

Features: GUI first-join choice, persistent PvP preferences, PvP damage protection, `/pvp` self toggle/status, admin preference commands, 60-second combat tag, action-bar timer, combat-log death penalty, and server-wide Purge override with weather/title/broadcast.

## Build
Requires JDK 25 and Maven. Run `mvn clean package`. The plugin jar is `target/PvPChoice.jar`.

## Commands
- `/pvp [on|off|status]`
- `/pvpchoice`
- `/pvpadmin <on|off|status|reset> <player>`
- `/purge [off|status]` (`/pure` alias)

Admin permission: `pvpchoice.admin` (default OP).

## Notes
- Purge overrides all saved preferences without changing them. Ending Purge restores them.
- Combat-tagged players can drop items and otherwise use normal inventory interactions.
- Red sky color isn't directly controllable through the standard Spigot API. Purge uses red title/broadcast and optional storm/thunder as atmosphere.
- Combat logging penalty is enabled by default in config.
