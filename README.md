# Bloomie

[![Build](https://github.com/GroovyyTheDev/bloomie/actions/workflows/build.yml/badge.svg)](https://github.com/GroovyyTheDev/bloomie/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Chat colours and name gradients for Paper and Folia, picked from a menu.

Put the jar in `plugins`, start the server, and players pick theirs with `/chatcolor` and `/namecolor`. Every style is locked until a player has its permission, see step 3 below. Operators have all of them.

![Some of the styles Bloomie comes with](docs/styles.png)

- Gradients fade the way eyes see colour, so red to green does not turn brown in the middle.
- A style is one line: `sunset: ["#ff512f", "#ffd200"]`. It works for messages and for names, and it is in the menu right away.
- Every item of the [menus](docs/CONFIGURATION.md#menus) can be changed: looks for locked and unlocked styles, slots, pages, and what a click does. They are written like those of DeluxeMenus.
- Ranks, nicknames, links and hover texts of other plugins stay as they are.
- Letters that look the same share a colour, so messages stay small.

![The menu, with the mouse on a style](docs/menu.png)

## Install

1. Download `Bloomie-<version>.jar` from the [releases](https://github.com/GroovyyTheDev/bloomie/releases) and put it in `plugins`.
2. Restart the server.
3. Give players the styles they should have, for example with LuckPerms: `/lp group default permission set bloomie.chat.mint true`. The others are locked in the menu.

One jar for Paper, Purpur and Folia, from 1.21.4 to the newest 26.x. Needs Java 21 or newer. Tested with players on Paper 1.21.4, 1.21.11 and 26.3 and on Folia 1.21.11 and 26.3. PlaceholderAPI and LuckPerms are used when they are installed.

If everyone should have everything, set `need-permission: false` in `config.yml`.

To have the same colours on every server of a network, give them [one MySQL or MariaDB database](docs/CONFIGURATION.md#several-servers).

## Commands

| Command | What it does | Permission |
| --- | --- | --- |
| `/chatcolor`, `/namecolor` | Open the menu | `bloomie.use` (everyone) |
| `/chatcolor <style>` | Use a style, or `off` for none | `bloomie.use` and `bloomie.chat.<style>` |
| `/chatcolor #ff7aa8 #7cc7ff bold` | Make your own, with up to 6 colours | `bloomie.custom.chat` (operators) |
| `/bloomie create <name> <colours>` | Make a style, for example `/bloomie create candy #ff9ac1 #ffffff bold` | `bloomie.admin` (operators) |
| `/bloomie give <player> <chat\|name> <style>` | Give someone a style, for example from a crate. `take` takes it away | `bloomie.admin` |
| `/bloomie reset <player>` | Remove the colours someone picked. They have to be online | `bloomie.admin` |
| `/bloomie menu <menu> [player]` | Open one of your own menus | `bloomie.admin` |
| `/bloomie reload` | Read the files again, and see what is wrong in them | `bloomie.admin` |

`/namecolor` (or `/namegradient`) works the same, with `name` in the permissions instead of `chat`. With `bloomie.codes` (operators), players can write `&chello` and `<rainbow>hello` in messages.

## Configure

```yaml
# styles.yml
mint: "#7dffc4"
sunset: ["#ff512f", "#f09819", "#ffd200"]
rainbow: rainbow
candy: { colors: ["#ff9ac1", "#ffffff"], pattern: repeat }
ruby_glow: { colors: "#f13a3a", glow: true }
```

See [Configuration](docs/CONFIGURATION.md) for everything: menus, permissions, styles for groups, where a coloured name shows, several servers, and placeholders. Texts can have colours in [MiniMessage](https://docs.papermc.io/adventure/minimessage/format), `&` codes, hex codes and the colour names of HTML.

**PlaceholderAPI:** `%bloomie_name%` and `%bloomie_name_mini%` for the name in its colours, and [more for menus](docs/CONFIGURATION.md#placeholders).

## Performance

Every letter of a gradient that gets its own colour makes a message bigger, and the server sends it to everyone. Bloomie only changes the colour when the difference can be seen:

| A message in a gradient of three colours | 24 letters | 97 letters |
| --- | --- | --- |
| Colours in it | 11 | 18 |
| Size for each player who gets it | 420 bytes | 755 bytes |
| The same after compression | 221 bytes | 350 bytes |
| Time for the server to handle it | 0.12 ms | 0.15 ms |
| The same message without Bloomie | 0.04 ms | 0.02 ms |

The server handles chat next to the game, so none of this holds up a tick. Once a second Bloomie looks whether a player's permissions or nickname changed, which takes 0.2 µs for each of them. Opening a menu takes 0.05 ms. The placeholders for names only read the result, in less than 0.1 µs.

<sub>Median of three rounds of 2000 messages with two players on Paper 1.21.11, 1.5 GB heap, on a cloud server with 4 cores. The times come from `bench`: build it with `./gradlew :bench:jar`, put it next to Bloomie and use `/bloomiebench <player>`.</sub>

## Statistics

Every 30 minutes Bloomie sends its version and those of Minecraft and Java, the server software, how many players are online, whether PlaceholderAPI, LuckPerms, Essentials, a database, `need-permission: false` and menus of your own are in use, and a random-looking number that tells servers apart. No names of players or worlds, and the address of the server is not stored. It shows how many servers use Bloomie and what is worth working on. `stats: false` in `config.yml` turns it off, and so does turning off bStats for the whole server.

Where to send it is in [`docs/stats-address.txt`](docs/stats-address.txt), which Bloomie reads once a day. While that file is empty, nothing is sent.

## For developers

```
./gradlew build        # the jar is in build/libs
./gradlew runServer    # a test server with Bloomie on it
```

Found a bug? Open an [issue](https://github.com/GroovyyTheDev/bloomie/issues) with your `styles.yml` and `config.yml`. Pull requests are welcome; `./gradlew build` has to pass.

## License

[MIT](LICENSE)
