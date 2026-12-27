# LumaGuilds Commands & Permissions Documentation

## 📋 Overview
LumaGuilds is a comprehensive guild management plugin with party chat, claim management, and war systems. This document provides a complete reference for all commands and their required permissions.

## 🔧 Plugin Configuration

### Default Permissions
- **Guild Creation**: `lumaguilds.guild.create` - Default: `true` (anyone can create guilds)
- **Guild Info**: `lumaguilds.guild.info` - Default: `true` (anyone can view guild info)
- **Guild Management**: `lumaguilds.guild.*` - Default: `true` (guild members can manage their guilds)
- **War Declarations**: `lumaguilds.guild.war` - Default: `true` (guild members can wage war)
- **Claim Management**: `lumaguilds.command.*` - Default: `op` (operators only)
- **Party Chat**: `lumaguilds.partychat.*` - Default: `op` (operators only)
- **Admin Commands**: `lumaguilds.admin` - Default: `op` (operators only)

---

## 🏰 Guild Management Commands

### Core Guild Commands
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/guild create <name> [banner]` | `lumaguilds.guild.create` | Create a new guild | `/guild create MyGuild diamond_banner` |
| `/guild rename <name>` | `lumaguilds.guild.rename` | Rename your guild | `/guild rename NewName` |
| `/guild disband` | `lumaguilds.guild.disband` | Disband your guild | `/guild disband` |
| `/guild menu` | `lumaguilds.guild.menu` | Open guild management menu | `/guild menu` |
| `/guild bank` (or `/g bank`) | `lumaguilds.guild.menu` | Open your guild bank without unrelated management permissions; bank actions retain their own permissions | `/g bank` |
| `/guild progression` | `lumaguilds.guild.menu` | View XP sources for your own guild | `/g progression` |
| `/gc [message]` and `/gac [message]` | `lumaguilds.guild.chat` | Toggle guild or ally chat. Include a message to send it once without switching. | `/gc` or `/gac Meet at spawn` |
| `/guild adminchat [quick]` | `lumaguilds.guild.chat` and guild admin chat access | Toggle the guild admin channel or open a one-message form. | `/g adminchat quick` |
| `/guild webhook` | `lumaguilds.guild.chat` and guild ownership | Open [private destination setup](docs/guild-discord-webhooks.md) when enabled. Never enter a URL in chat. | `/g webhook` |
| `/guild stall` (or `/g stall`, `/g stalls`) | `lumaguilds.guild.menu` | View guild stalls, rent, and guild-granted shop permissions | `/g stall` |
| `/guild info [guild]` | `lumaguilds.guild.info` | View guild information | `/guild info` or `/guild info OtherGuild` |
| `/guild list` | `lumaguilds.guild.list` | List all open/public guilds | `/guild list` |
| `/guild lfg` | `lumaguilds.guild.lfg` | Browse guilds looking for members (LFG system) | `/guild lfg` |

### Home & Teleportation
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/guild sethome [confirm]` | `lumaguilds.guild.sethome` | Set guild home location | `/guild sethome` or `/guild sethome confirm` |
| `/guild renamehome <old> <new>` | `lumaguilds.guild.sethome` and Manage Home | Rename an unlocked home. Quote a saved name with spaces and use a single word for the new name. | `/g renamehome "Old Mine" Quarry` |
| `/guild home` | `lumaguilds.guild.home` | Teleport to guild home | `/guild home` |

### Member Management
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/guild roster [page]` | Current member | View current and former guild members. Pages begin at 1. | `/g roster 2` |
| `/guild rosternote <membership-id> <text>` | Manage Members | Add a note to a specific kick or ban. Use 1–180 plain text characters. Commands may be logged. | `/g rosternote <membership-id> Reviewed by officers` |
| `/guild invite <player>` | `lumaguilds.guild.invite` | Invite a player for 24 hours. Resending refreshes the deadline without another leaderboard credit. | `/guild invite Notch` |
| `/guild kick <player>` | `lumaguilds.guild.kick` | Kick player from guild | `/guild kick BadPlayer` |
| `/guild block <player>` | `lumaguilds.guild.block` | Stop guild invites from a player and from any guild they are in, and hide their guild, ally and party chat from you (memberships are unchanged) | `/guild block Griefer` |
| `/guild unblock <player>` | `lumaguilds.guild.block` | Remove that block | `/guild unblock Griefer` |
| `/guild blocked` | `lumaguilds.guild.block` | List the players you blocked | `/guild blocked` |

### Guild Customization
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/guild emoji <emoji>` | `lumaguilds.guild.emoji` | Change guild emoji | `/guild emoji ⚔️` |
| `/guild tag <tag>` | `lumaguilds.guild.tag` | Change guild tag | `/guild tag [TAG]` |
| `/guild description <desc>` | `lumaguilds.guild.description` | Change guild description | `/guild description Welcome to our guild!` |
| `/guild mode <peaceful/hostile>` | `lumaguilds.guild.mode` | Change guild mode | `/guild mode peaceful` |
| `/guild ranks` | `lumaguilds.guild.ranks` | Manage guild ranks | `/guild ranks` |

### War & Diplomacy
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/guild war <guild>` | `lumaguilds.guild.war` | Declare war on another guild | `/guild war EnemyGuild` |

### Command Aliases
- `/g` - Alias for `/guild`
- `/guild` - Full command
- All subcommands support case-insensitive input

---

## 🏞️ Claim Management Commands

### Basic Claim Commands
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/claim` | `lumaguilds.command.claim` | Create claim at current location | `/claim` |
| `/claim info` | `lumaguilds.command.claim.info` | View claim information | `/claim info` |
| `/claim remove` | `lumaguilds.command.claim.remove` | Remove claim at location | `/claim remove` |
| `/claim rename <name>` | `lumaguilds.command.claim.rename` | Rename claim | `/claim rename MyHouse` |

### Trust Management
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/claim trust <player>` | `lumaguilds.command.claim.trust` | Trust player in claim | `/claim trust Friend` |
| `/claim trustall` | `lumaguilds.command.claim.trustall` | Trust all online players | `/claim trustall` |
| `/claim untrust <player>` | `lumaguilds.command.claim.untrust` | Untrust player | `/claim untrust Enemy` |
| `/claim untrustall` | `lumaguilds.command.claim.untrustall` | Untrust all players | `/claim untrustall` |
| `/claim trustlist` | `lumaguilds.command.claim.trustlist` | List trusted players | `/claim trustlist` |

### Claim Customization
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/claim description <desc>` | `lumaguilds.command.claim.description` | Set claim description | `/claim description My beautiful home` |
| `/claim addflag <flag>` | `lumaguilds.command.claim.addflag` | Add flag to claim | `/claim addflag keep_inventory` |
| `/claim removeflag <flag>` | `lumaguilds.command.claim.removeflag` | Remove flag from claim | `/claim removeflag keep_inventory` |

### Advanced Claim Management
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/claim partitions` | `lumaguilds.command.claim.partitions` | Manage claim partitions | `/claim partitions` |
| `/claimlist` | `lumaguilds.command.claimlist` | List all your claims | `/claimlist` |
| `/claimmenu` | `lumaguilds.command.claimmenu` | Open claim management menu | `/claimmenu` |
| `/claimoverride` | `lumaguilds.command.claimoverride` | Override claim permissions | `/claimoverride` |

---

## 💬 Party Chat Commands

### Basic Party Chat
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/pc` | `lumaguilds.partychat` | Send message to party | `/pc Hello party!` |
| `/pc toggle` | `lumaguilds.partychat` | Toggle party chat mode | `/pc toggle` |
| `/pc help` | `lumaguilds.partychat` | Show party chat help | `/pc help` |

### Party Management
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/pc clear` | `lumaguilds.partychat` | Clear party chat | `/pc clear` |

### Command Aliases
- `/pc` - Primary command
- `/pchat` - Alias
- `/partychat` - Full alias

---

## ⚙️ Administrative Commands

### LumaGuilds Admin
| Command | Permission | Description | Usage |
|---------|------------|-------------|-------|
| `/lumaguilds download <exportId>` | `lumaguilds.admin` | Download exported data | `/lumaguilds download abc123` |
| `/lumaguilds exports` | `lumaguilds.admin` | List available exports | `/lumaguilds exports` |
| `/lumaguilds cancel <exportId>` | `lumaguilds.admin` | Cancel export | `/lumaguilds cancel abc123` |
| `/lumaguilds override` | `bellclaims.admin` | Toggle admin override mode | `/lumaguilds override` |
| `lumaguilds bank preview <guild name> <amount> <reference>` | Server console only | Check a proposed raw gold credit without paying it. | `lumaguilds bank preview Red Fox 50 event-42` |
| `lumaguilds bank credit <guild name> <amount> <reference>` | Server console only | Credit an unfrozen guild within its policy and capacity limits. | `lumaguilds bank credit Red Fox 50 event-42` |
| `lumaguilds owner transfer <guild name> <current owner> <successor>` | Server console only | Transfer ownership between distinct members by Minecraft username. Both can be offline. | `lumaguilds owner transfer Red Fox Alice Bob` |
| `/lumaguilds owner recover <guild-uuid> <member-uuid>` | `lumaguilds.admin` and `lumaguilds.admin.owner.recover` | Preview ownership recovery for an ownerless guild | Use an existing guild member's UUID; supports offline members and console. |
| `/lumaguilds owner recover <guild-uuid> <member-uuid> confirm <token>` | `lumaguilds.admin` and `lumaguilds.admin.owner.recover` | Confirm the reviewed recovery within 60 seconds | Use the exact command and single-use token returned by the preview. |
| `/lumaguilds help` | `lumaguilds.admin` | Show admin help | `/lumaguilds help` |

For console credits and transfers, enter the exact guild name without quotes.
Credits require a positive whole amount and a globally unique, case-insensitive
reference of 4–48 characters. Start with a letter or digit and use only ASCII
letters, digits, underscores and hyphens. If the result is uncertain, check the
ledger and reuse the same reference for any retry, even after a restart.

**Admin Override Mode**: When enabled, grants the administrator owner-level
permissions for guild management checks. Override mode is automatically cleared
on logout. It cannot assign the Owner rank or directly demote or remove an
Owner.

**Owner recovery** appoints an existing member only when the guild has no
current Owner and exactly one valid Owner rank. The preview makes no changes.
Confirmation is bound to the sender, guild, and member and rechecks current
state before committing. Recovery changes only the target's rank, preserves
guild progress, and records an audit entry in the server log. The specialist
permission defaults to operators and is not granted by base admin access or
override. For ordinary succession, use `/g transfer` or the Owner's `/g leave`
flow. See the
[recovery guide](wiki/docs/admins/override.md#recovering-an-ownerless-guild).

### Command Aliases
- `/lumaguilds` - Primary command
- `/bellclaims` - Legacy alias (for backward compatibility)

---

## 🔐 Permission Hierarchy

### Guild Permissions
```
lumaguilds.guild.*
├── lumaguilds.guild.create      (default: true)
├── lumaguilds.guild.rename      (default: op)
├── lumaguilds.guild.sethome     (default: op)
├── lumaguilds.guild.home        (default: op)
├── lumaguilds.guild.ranks       (default: op)
├── lumaguilds.guild.emoji       (default: op)
├── lumaguilds.guild.mode        (default: op)
├── lumaguilds.guild.disband     (default: op)
├── lumaguilds.guild.menu        (default: op)
├── lumaguilds.guild.invite      (default: op)
├── lumaguilds.guild.kick        (default: op)
├── lumaguilds.guild.tag         (default: op)
├── lumaguilds.guild.description (default: op)
├── lumaguilds.guild.war         (default: op)
├── lumaguilds.guild.info        (default: true)
├── lumaguilds.guild.list        (default: true)
└── lumaguilds.guild.lfg         (default: true)
```

### Claim Permissions
```
lumaguilds.command.*
├── lumaguilds.command.claim
├── lumaguilds.command.claim.addflag
├── lumaguilds.command.claim.description
├── lumaguilds.command.claim.info
├── lumaguilds.command.claim.partitions
├── lumaguilds.command.claim.remove
├── lumaguilds.command.claim.rename
├── lumaguilds.command.claim.trust
├── lumaguilds.command.claim.trustall
├── lumaguilds.command.claim.trustlist
├── lumaguilds.command.claim.untrust
├── lumaguilds.command.claim.untrustall
├── lumaguilds.command.claim.removeflag
├── lumaguilds.command.claimlist
├── lumaguilds.command.claimmenu
└── lumaguilds.command.claimoverride
```

### Other Permissions
```
lumaguilds.partychat.*     (default: op)
lumaguilds.admin          (default: op)
lumaguilds.admin.owner.recover (default: op; separate specialist permission)
```

---

## 🎯 Quick Permission Setup

### For Regular Players (Allow Guild Creation & Info)
```yaml
lumaguilds.guild.create: true
lumaguilds.guild.info: true
```

### For Guild Members (Basic Guild Management)
```yaml
lumaguilds.guild.*: true
```

### For Server Operators (Full Access)
```yaml
lumaguilds.*: true
```

### For Minimal Setup (Claims Disabled)
```yaml
lumaguilds.guild.*: true
lumaguilds.partychat.*: true
lumaguilds.admin: true
```

---

## 📝 Configuration Notes

### Claims System
- All claim commands require `lumaguilds.command.*` permissions
- Claims can be disabled in config without affecting guild functionality
- Claim-related progression messages are automatically hidden when claims disabled

### Party System
- Party chat requires `lumaguilds.partychat` permission
- Parties can be disabled in config
- Party invitations show in dedicated GUI menu

### War System
- Wars require `lumaguilds.guild.war` permission
- Peace agreements replace instant war ending
- Daily war costs configurable (EXP and money loss)
- War farming prevention via cooldown system

### Permission Defaults
- **Guild creation and info viewing**: Available to all players by default
- **Guild management**: OP-only by default for security
- **Claim management**: OP-only by default (resource intensive)
- **Party chat**: OP-only by default (spam prevention)
- **Admin commands**: OP-only by default (server management)

---

## 🚀 Getting Started

1. **Install Plugin**: Place LumaGuilds.jar in your plugins folder
2. **Configure Permissions**: Use the permissions above based on your server needs
3. **Set Defaults**: Guild creation is enabled by default for all players
4. **Test Commands**: Use `/lumaguilds help` for admin commands
5. **GUI Access**: Most features available through `/guild menu`

---

## ❓ Troubleshooting

### "You don't have permission" Errors
- Check if claims are enabled in config (affects claim permissions)
- Verify permission nodes are correctly set in your permission plugin
- Some features require OP status by default

### Commands Not Working
- Ensure ACF (Aikar Commands Framework) is properly loaded
- Check server logs for any plugin loading errors
- Verify command aliases aren't conflicting with other plugins

### Tab Completion Not Working
- ACF provides built-in tab completion for all registered commands
- Some completions require specific permissions
- Case-insensitive completion is enabled by default

---

*Last updated: December 15, 2025*
*Plugin Version: 0.5.3*
