English | [日本語](../ja/README.md)

# Puffishs Simple Levels

Adds the concept of levels to Puffish's Skills.
A skill that could normally be unlocked only once can instead be taken repeatedly on the same node to raise its level.

- Minecraft versions: 1.21.3 – 1.21.11
- Loaders: Fabric / NeoForge
- Required mod: Puffish's Skills

## How to use

This mod does not add any skill trees by itself.
It works when you write a dedicated `metadata` block in the `definitions.json` of a Puffish's Skills datapack (or mod).

Files go in the usual Puffish's Skills locations:

```text
data/<namespace>/puffish_skills/categories/<category>/definitions.json
data/<namespace>/puffish_skills/categories/<category>/skills.json
```

## Making a leveled skill

Add `metadata` to a skill definition in `definitions.json`:

```json
{
  "skills": {
    "health_up": {
      "title": "Health Up",
      "description": "+2 max health per level.",
      "icon": {
        "type": "item",
        "data": { "item": "minecraft:apple" }
      },
      "cost": 1,
      "rewards": [
        {
          "type": "attribute",
          "data": {
            "attribute": "minecraft:max_health",
            "operation": "addition",
            "value": 2.0
          }
        }
      ],
      "metadata": {
        "simplelevel": true,
        "max_level": 10
      }
    }
  }
}
```

### metadata fields

| Field | Type | Required | Description |
|---|---|---|---|
| `simplelevel` | boolean | Yes | Set to `true` to make the skill leveled. The strings `"true"`, `"simplelevel"`, and `"repeatable"` also work |
| `max_level` | number / string | No | Maximum level. Defaults to the category default, or 1 if none is set. `"max"`, `"inf"`, or `"infinity"` makes it effectively unlimited |
| `refund_mode` | string | No | `"FINITE"` (default) or `"INFINITY"`. See below |

A skill without `simplelevel`, or with it set to `false`, is unlocked only once as usual.
A `max_level` of 0 or less also makes it a normal skill.

Note that making a skill infinitely unlockable by setting `max_level` to `"max"`, `"inf"`, or `"infinity"` has not been verified by the author. Please check it yourself if you use it.

## How rewards apply

Each level gained stacks the attribute rewards in `rewards` one more time.
In the example above, level 10 gives +20 max health.

Supported `operation` values are the same three as in Puffish's Skills:

- `addition` (default when omitted): Verified by the author.
- `multiply_base`: Not verified by the author.
- `multiply_total`: Not verified by the author.

If you use `multiply_base` or `multiply_total`, please check yourself that the values stack as intended at each level.

Non-attribute rewards (such as giving items) are not level-scaled. Put those on a separate normal skill.

## Point cost and refund_mode

A leveled skill costs `cost` points every time you take a level (default 1).

`refund_mode` decides whether the points spent count as spent points:

- `FINITE` (default): Points spent on levels count as spent, and are refunded on reset.
- `INFINITY`: Spent points do not count as spent. Meant for infinite sinks such as gacha-style or endlessly unlockable nodes that absorb leftover points.

Writing `"INFINITE"` or `"FREE"` is also treated as `INFINITY`.

## Category-wide defaults

Putting `metadata` at the root of `definitions.json` sets defaults for the whole category.
A value set on an individual skill takes priority.

```json
{
  "metadata": {
    "max_level": 5,
    "refund_mode": "FINITE"
  },
  "skills": {
    "...": {}
  }
}
```

## Connections (prerequisites)

A skill connected after a leveled skill cannot be unlocked until that leveled skill reaches its maximum level.
If you want players to move on partway through, adjust how the nodes are connected.

## Reset

Resetting through Puffish's Skills also resets levels, and points spent on `FINITE` skills are refunded.

## Known issues

- **Fabric (legacy world upgrade):** When opening a pre-update world on Fabric for the first time, skill levels may temporarily appear as `0` or fail to re-unlock due to join-time sync timing. Running the reset command once resyncs the state, and it persists across rejoins and reloads afterwards. This does not occur on new worlds.

## License

MIT License

---

Last updated: 2026-12-31
