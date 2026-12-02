# exProtect

Logs blocks, containers, entities, chat and commands, and rolls griefing back with preview and undo.

## Requirements

- Paper or Folia 1.21.4 - 26.3
- Java 21
- MySQL or MariaDB (optional)
- Floodgate (optional, native forms for Bedrock players)
- WorldEdit or FastAsyncWorldEdit (optional, logs edits)

## Commands

| Command | Description | Permission |
| --- | --- | --- |
| `/inspect` | Toggle the block inspector | `exprotect.inspect` |
| `/lookup [filter]` | Browse logged changes | `exprotect.lookup` |
| `/rollback <filter>` | Roll back changes | `exprotect.rollback` |
| `/restore <filter>` | Restore rolled back changes | `exprotect.restore` |
| `/exprotect undo` | Revert your last rollback or restore | `exprotect.rollback` |
| `/exprotect status` | Show database and queue status | `exprotect.status` |
| `/exprotect purge t:30d [filter]` | Delete matching entries older than the given time | `exprotect.purge` |
| `/exprotect import coreprotect` | Import CoreProtect history, resumable | `exprotect.import` |
| `/exprotect reload` | Reload config and language | `exprotect.reload` |

Teleporting from the lookup menu requires `exprotect.teleport`.
Grief alerts go to `exprotect.alerts`; `exprotect.alerts.exempt` never triggers them.

## Filter

| Parameter | Example | Meaning |
| --- | --- | --- |
| `u:` | `u:Steve,#tnt` | Players or sources |
| `t:` | `t:1d12h` | Time span, required for rollbacks |
| `r:` | `r:20`, `r:#world`, `r:#world_nether`, `r:#global` | Area, global if `u:` is set |
| `a:` | `a:block`, `a:container`, `a:entity`, `a:chat` | Action |
| `b:` | `b:diamond_ore,villager` | Block, item or entity |
| `e:` | `e:tnt,Steve` | Exclude blocks or players |

Actions: `block`, `break`, `place`, `sign`, `container`, `add`, `remove`, `kill`, `entity`, `item`, `drop`, `pickup`, `click`, `chat`, `command`, `session`.

## API

```java
var api = Bukkit.getServicesManager().load(ExProtectApi.class);
api.history(block.getLocation(), 10).thenAccept(entries -> { });
api.logRemoval(Actor.of(player), block, block.getBlockData());
api.subscribe(this, batch -> { });
```
