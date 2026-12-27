# Changelog

## 1.2.0

- `/bloomie create <name> <colours>` makes a style in the game, for example `/bloomie create candy #ff9ac1 #ffffff bold`
- `/bloomie reload` lists every mistake in the files in the chat, with the line if a file cannot be read

## 1.1.0

Colours
- After a while on the death screen, colours no longer followed the permissions and nickname of a player
- Names had no colours in chat with EssentialsXChat
- Links and mentions keep their colour in coloured messages
- Whoever turned off a default style can pick it again
- `/chatcolor off` and `/namecolor off` say that they worked
- Players with the same name colour could see each other while invisible

Menus
- Items that look the same for everyone are only made once, so menus open faster
- Many fast clicks could run the commands of an item several times
- The console names items that never show, menus that do not exist and colours without quotes

Several servers
- Picking a chat colour could delete a name colour that was picked on another server, and the other way round
- Colours picked while the database is away are kept when the server restarts
- One value that the database refuses no longer turns it off for everyone

Files
- `/bloomie reload` says how many mistakes there are, follows every change under `names`, only sends names that changed, and never waits for the database
- `/bloomie give` and `take` use LuckPerms if `commands` is not in config.yml, instead of doing nothing
- `bloomie.chat.<style>: false` locks a style for a player who has `bloomie.chat.*`

New
- [Statistics](README.md#statistics) for the website. `stats: false` turns them off

## 1.0.1

- Chat colours show up by themselves with plugins that format or send the chat on their own, and nothing has to be added to their formats
- `%bloomie_chat_color%` and `%bloomie_chat_color_mini%`, for those who want a placeholder in their chat format anyway

## 1.0.0

The first public release.

- `/chatcolor` and `/namecolor` open a menu with every style in its own colours
- A permission for each style: the menu shows which ones are locked and unlocked
- Menus you can change completely, written like those of DeluxeMenus: looks for locked and unlocked styles, slots, pages, your own items, click commands and requirements
- MiniMessage, `&` codes, hex codes and HTML colour names in every text
- One colour, gradients, rainbows, repeating and random colours, glowing letters and MiniMessage, one line for each in `styles.yml`
- Gradients that stay bright in the middle
- Your own colours: `/chatcolor #ff7aa8 #7cc7ff bold`
- Coloured names in chat, in the player list and above heads, together with ranks and nicknames of other plugins
- Standard styles for everyone and for groups
- One MySQL or MariaDB database for all servers of a network, if you want that
- PlaceholderAPI and Folia support
