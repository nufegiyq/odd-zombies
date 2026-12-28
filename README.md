# Odd Zombies

**Beta.** Eleven new zombies for Minecraft servers: four ordinary ones, three babies, and four with a trick. They
work for Java and Bedrock players on the same server.

| | | |
|---|---|---|
| ![The Neighbors](cards/neighbors.png) | ![The Little Ones](cards/little-ones.png) | ![Half Gone](cards/half-gone.png) |
| ![Head in Hand](cards/head-in-hand.png) | ![The Sleeper](cards/sleeper.png) | ![The Rooted](cards/rooted.png) |

## Who's who

**The ordinary ones** fight like any zombie. They just look better doing it.

- **The Neighbors:** Torn Tee, Overalls, Undershirt and Checked Shirt.
- **The Little Ones:** Big Shirt, Rolled Overalls and Outgrown. Small and quick, like any baby zombie.

**The odd ones:**

- **Half Gone** falls apart as you hit him: first his jaw, then an arm, then both legs. After that he crawls, and he
  fits through a one-block gap. He has 26 health (a normal zombie has 20).
- **Head in Hand** carries his own head, and it's asleep. Get within about 10 blocks or hit him and it wakes up. Lose him for
  three seconds and he nods off again.
- **The Sleeper** is just a hand sticking out of the ground. Come within about 4 blocks and he climbs out. It takes him two
  seconds, so you can still run.
- **The Rooted** stands there like a dead tree until you come within about 5 blocks. Then he tears his feet loose. He's slower than
  a normal zombie, but has 30 health and is hard to push around.

Good to know:

- **They only appear when an operator types a command.** Nothing changes in your world until then.
- They don't burn in daylight, and they don't turn into drowned.
- They ignore players in creative, but the Sleeper and the Rooted still get up to look.

## Installing

Made for Paper 26.3 and Geyser 2.12.2. Download these from the
[releases page](https://github.com/nufegiyq/odd-zombies/releases) and put them in your server folder:

| File | Goes in |
|---|---|
| `OddZombies.jar` | `plugins/` |
| `OddZombiesBedrock.jar` | `plugins/Geyser-Spigot/extensions/` |
| `oddzombies.mcpack` | `plugins/Geyser-Spigot/packs/` |

Restart the server. Java players are offered the look when they join, straight from the release. Anyone who says
no sees plain zombies, but the tricks still work. If you don't have Bedrock players, you only need `OddZombies.jar`.

You don't need to download `oddzombies-java.zip`. That's the file Java players get by themselves.

## Commands

For operators:

| Command | What it does |
|---|---|
| `/zombies` | Brings one ordinary zombie, picked at random |
| `/zombies come overalls` | Brings that one: `torntee`, `overalls`, `undershirt`, `checkedshirt`, `bigshirt`, `rolledoveralls` or `outgrown` |
| `/zombies crowd 10` | Brings that many, up to 30. You can add a name |
| `/zombies show` | Lines up all seven, standing still, just to look at |
| `/zombies stay`, `/zombies walk` | Makes them stand still, or lets them go |
| `/zombies remove` | Removes the ordinary ones |
| `/zombies pack` | Reads the settings again and checks the Java download address |
| `/halfgone`, `/headinhand`, `/sleeper`, `/rooted` | Brings one of the odd ones. Each has its own `crowd`, `stay`, `walk` and `remove` |
| `/halfgone stage 3` | Knocks pieces off him, from 1 (jaw) to 3 (legs) |

There can be 40 at once, all kinds together.

## What's been tested, and what hasn't

This is version 0.5.0, a beta. Try it on a test server first, and keep backups.

- **Tested with pretend players:** every zombie biting, getting hurt and being beaten; every trick above; daylight and
  real fire; and that nothing is left behind after a restart. Thirty ordinary ones at once took about 4 of the
  50 milliseconds a server has for each tick.
- **Tested in a real Java game:** the four odd ones.
- **Not tried by a real player yet:** the seven ordinary ones. How they look has only been checked in drawings made from
  the finished files.
- **Not tested on a real Bedrock device:** any of them.
- **Known limit:** a Java player without the look can't see the Sleeper's hand, so he comes as a surprise.

Something odd? Please open an issue.

## Building them yourself

Needs Python 3, Java 25, and a Paper server that has been started once with Geyser installed.

    bash build.sh /path/to/your/paper-server

| Folder or file | What it is |
|---|---|
| `plug/` | The Paper plugin: the tricks, and the moving pieces Java players see |
| `ext/` | A small Geyser extension, so Bedrock players see the zombies' own bodies |
| `models/` | The eleven bodies: every box, the paint, and how each one holds himself |
| `export.py` | Turns the models into the Java and Bedrock packs |

If you change how they look, your `oddzombies-java.zip` will be different, so host your own and set `java-pack-url`.

## Lookalikes

If you think one of them looks like someone's work, please open an issue here. I'll credit the artist and
reach out to ask their permission.

## Credits

Designed by nufegiyq, built with Claude Code.

## License

Free to use, change and share under the [MIT License](LICENSE), artwork included. Not affiliated with Mojang,
Microsoft, PaperMC or GeyserMC, whose work they run on.
