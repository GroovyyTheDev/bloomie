# Configuration

Bloomie has three files in `plugins/Bloomie`, and a folder with the menus. After a change, use `/bloomie reload`. It lists misspelled settings and values that do not work in the chat and in the console, with the file and the setting. When a file cannot be read at all, it says in which line, and everything stays as it was.

## styles.yml

Every style works for messages and for names. The shortest way to write one is a single line:

```yaml
mint: "#7dffc4"                       # one colour
sunset: ["#ff512f", "#ffd200"]        # a gradient, through as many colours as you like
rainbow: rainbow
frame: "<gold>[ <red>{text}<gold> ]"  # MiniMessage, {text} is the message or the name
```

Colours are written as `"#ff7aa8"`, with quotes, because YAML takes everything behind a `#` without them for a comment, or as a name such as `red`, `dark_aqua` or `hotpink`. The [colour names of HTML](https://developer.mozilla.org/en-US/docs/Web/CSS/named-color) work, and where Minecraft has the same name, that one counts.

For more, write it out:

```yaml
candy:
  colors: ["#ff9ac1", "#ffffff"]
  pattern: repeat
  bold: true
```

| Setting | What it does |
| --- | --- |
| `colors` | One colour, a list of them, or `rainbow` |
| `pattern` | `fade` is a gradient, `repeat` uses the colours in turn, `random` gives every letter one of them |
| `glow` | White letters with a shadow in the colours |
| `bold`, `italic`, `underlined`, `strikethrough`, `obfuscated` | `true` to turn it on |
| `format` | MiniMessage with `{text}` in it, instead of `colors` |
| `name` | What the menu calls it. Without this, `ruby_glow` is "Ruby Glow" |
| `icon` | Its item in the menu. Without this, a bottle in its colour |
| `for` | `chat` or `name`, if it should not be used for both |

In the game, `/bloomie create candy #ff9ac1 #ffffff repeat bold` adds a style at the end of this file, and it works right away. It takes colours, `rainbow`, `fade`, `repeat`, `random`, `glow` and looks such as `bold`. Everything that is already in the file stays as it is.

The name of a style is part of its permission, so renaming one takes it away from the players who had it.

## config.yml

### Who can use what

A style is locked until a player has its permission: `bloomie.chat.<style>` for messages and `bloomie.name.<style>` for names. The menu shows which ones are locked, and players cannot use them, not even with a command. With LuckPerms:

```
/lp group default permission set bloomie.chat.mint true      everyone has mint for messages
/lp group vip permission set bloomie.name.* true             VIPs have every style for names
```

If every player should have every style, turn it off:

```yaml
need-permission: false
```

`/bloomie give Steve name sunset` gives a style to a player, for example from a crate. It runs the command under `commands.give`, which is made for LuckPerms. With another permission plugin, change that command. A single style that is set to `false` for a player stays locked, even if they have `bloomie.chat.*`. When a permission runs out, the style comes off within a second, and it is back when the player gets the permission again.

### Messages

Colours of messages need no setup. They also work with plugins that format the chat or send it by themselves, so a chat format needs no placeholder for them. If you would rather have one, put `%bloomie_chat_color%` right in front of the message; nothing is coloured twice. Ranks and names keep the look that plugin gives them, and links and mentions in a message keep a colour of their own.

### Names

A coloured name shows in chat, in the player list and above the player's head. For chat, the plugin that formats your messages has to use the **display name** of a player, as the game itself does. If it shows plain names, put a [placeholder](#placeholders) where it has the name.

Ranks in front of a name stay as they are, and so do nicknames that have colours of their own. A nickname without colours gets the colours of the style.

Above a head the game only knows 16 plain colours, so a gradient becomes the one of them that is nearest. Players who are already in a scoreboard team stay in it and keep the colour of that team. Folia has no teams, so there it needs a plugin such as TAB.

**With TAB**, let it show the colours. In its `groups.yml`:

```yaml
_DEFAULT_:
  tabprefix: "%luckperms-prefix%"
  tagprefix: "%luckperms-prefix%%bloomie_name_color%"
  customtabname: "%bloomie_name%"
```

Then turn off `names.tab` and `names.head`.

### Default styles

```yaml
default:
  chat: none
  name: none

groups:
  vip:             # players with bloomie.group.vip
    name: sunset
```

Players have these until they pick something. They need no permission for them. `/namecolor off` turns them off, and players can pick them again.

### Several servers

Colours are saved with the player, on the server where they picked them. To have the same ones on every server of a network, give all of them the same MySQL or MariaDB database:

```yaml
database:
  enabled: true
  host: localhost
  port: 3306
  name: minecraft
  user: bloomie
  password: "..."
```

Bloomie makes its table by itself. Use the same `styles.yml` everywhere, because only the name of a style is shared. What players picked before is kept, and goes into the database when they join. Servers with an older version of Bloomie can use the same database.

Bloomie does not check who it is talking to, so keep the database on the same machine or in a private network.

The server never waits for the database. If it is away, players keep what they had on that server, and what they pick is saved when it is back. If the server stops before that, the picks wait in `unsaved-picks.txt` for the next start. After a crash they are lost.

## Menus

Every file in `plugins/Bloomie/menus` is a menu. `chat.yml` opens with `/chatcolor` and `name.yml` with `/namecolor`. Add as many as you like: `vip.yml` opens with `[menu] vip` on an item, or with `/bloomie menu vip <player>`.

They are written like the menus of DeluxeMenus, so most items can be copied over.

```yaml
menu_title: "<gradient:hotpink:gold>Chat colours"
size: 45          # 9, 18, 27, 36, 45 or 54
type: chat        # what the styles in it are for: chat or name

styles:
  slots: ["10-16", "19-25"]
  unlocked:
    display_name: "&a✔ {title}"
    lore: ["{sample}", "", "&7Click to use"]
    click_commands: "[pick]"
  picked:
    glow: true
  locked:
    material: gray_dye
    display_name: "&c✖ {title}"
    lore: ["{sample}", "", "&cLocked. &7You need &f{permission}"]
    click_commands:
      - "[message] &cYou get {title}&c with the rank VIP."
      - "[sound] entity.villager.no 0.5"

items:
  previous: { material: arrow, slot: 39, display_name: "Back", click_commands: "[previous]" }
  next: { material: arrow, slot: 41, display_name: "More", click_commands: "[next]" }
  filler: { material: black_stained_glass_pane, slots: 0-44, display_name: " " }   # the last one
```

If two items want the same slot, the one higher up in the file gets it, so an item that fills the menu has to stay at the end. The console names items that never show because of another one.

An open menu follows what changes, such as a new permission or a placeholder, once a second.

### Styles and pages

The styles of `styles.yml` fill the `slots` one after the other, first the ones the player can use. A slot is a number, counted from 0 at the top left. Write one (`13`), some of them (`0-8`) or a list (`["10-16", "19-25", 31]`).

When all the slots are full, the menu gets another page by itself, so it needs an item with `[next]` and one with `[previous]`. They only show when there is a page to go to.

`unlocked`, `picked` and `locked` say how a style looks for a player who can use it, uses it, or doesn't have it. What `picked` and `locked` leave out is the same as in `unlocked`. Without a `material`, a style is a bottle in its colour, or its `icon` from `styles.yml`. Bottles and leather always get the colour of the style. Which ones are locked is up to their [permissions](#who-can-use-what).

To give one style its own place or look, make an item for it. It is then not in the other slots:

```yaml
items:
  best:
    style: rainbow
    slot: 31
    material: nether_star
    locked: { material: iron_bars, display_name: "<red>Only for VIP" }
```

### Items

| Setting | What it does |
| --- | --- |
| `material` | An item, `head-<player>`, or `basehead-<texture>` for a head from a website |
| `slot`, `slots` | Where it is |
| `page` | Only on this page. Without this, on all of them |
| `priority` | If several items want a slot, the one with the lowest number that can be seen gets it. Those without a number come last, in the order of the file. Styles come before all of them |
| `display_name`, `lore`, `amount`, `glow` | How it looks |
| `model_data`, `item_model` | For resource packs |
| `view_requirement` | Who can see it |
| `click_requirement` | Who can click it, with `deny_commands` for the others |
| `click_commands` | What every click does. Also `left_`, `right_`, `shift_left_`, `shift_right_` and `middle_click_commands` |

### Clicks

| Click | What it does |
| --- | --- |
| `[player] <command>`, `[console] <command>` | Runs a command as the player or the console |
| `[message] <text>`, `[broadcast] <text>` | Writes to the player or to everyone |
| `[sound] <sound> <volume> <pitch>` | Such as `ui.button.click 0.5 1` |
| `[menu] <menu>`, `[close]` | Opens another menu, or closes this one |
| `[next]`, `[previous]` | Goes to another page |
| `[pick]` | Uses the style, or turns it off if it is in use |
| `[off]` | Turns off the style in use. The item only shows when there is one |

The next click counts when the commands of the last one have run, so something for one use cannot be taken twice. That does not cover a `[console]` command that finishes its work later, for example after asking a database.

In commands, do not use placeholders that players can choose, such as a nickname. One with spaces in it changes the command. `{player}` is safe.

### Requirements

```yaml
view_requirement:
  requirements:
    rank: { type: has permission, permission: group.vip }
    level: { type: ">=", input: "%player_level%", output: "10" }
```

All of them have to be met. The types are `has permission`, `string equals`, `string equals ignorecase`, `string contains`, `==`, `!=`, `>`, `>=`, `<` and `<=`. With a `!` in front, the ones in words are the other way around.

### Values

| Value | |
| --- | --- |
| `{title}` | The name of the style in its colours |
| `{sample}` | An example in the style: the text from `messages.yml`, or the name of the player |
| `{id}`, `{permission}` | The name of the style in the file, and its permission |
| `{player}`, `{name}` | The name of the player, and their nickname |
| `{page}`, `{pages}` | This page, and how many there are. Not in `menu_title` |

Placeholders of PlaceholderAPI work everywhere too. In commands and requirements, use `{id}`, `{permission}`, `{player}`, `{page}` and `{pages}`.

## Colours in texts

In menus and messages, and for players with `bloomie.codes`, all of these work and can be mixed:

| | |
| --- | --- |
| [MiniMessage](https://docs.papermc.io/adventure/minimessage/format) | `<red>`, `<#ff7aa8>`, `<gradient:red:gold>`, `<rainbow>`, `<bold>` |
| HTML names | `<hotpink>`, `<gradient:hotpink:gold>` |
| Codes | `&c`, `&l`, `§c` |
| Hex codes | `&#ff7aa8`, `{#ff7aa8}`, `#ff7aa8Hello`, `&x&f&f&7&a&a&8` |

## messages.yml

Every text that Bloomie writes in chat. Leave one empty to not send it.

## Permissions

| Permission | What for | Who has it |
| --- | --- | --- |
| `bloomie.use` | `/chatcolor` and `/namecolor` | everyone |
| `bloomie.chat.<style>`, `bloomie.name.<style>` | One style | nobody |
| `bloomie.chat.*`, `bloomie.name.*` | All of them | operators |
| `bloomie.custom.chat`, `bloomie.custom.name` | Own colours: `/chatcolor #ff7aa8 #7cc7ff bold` | operators |
| `bloomie.codes` | Codes in messages: `&chello` or `<rainbow>hello`. A chat filter can miss a word with codes in it | operators |
| `bloomie.group.<name>` | The default styles of a group | nobody |
| `bloomie.admin` | `/bloomie` | operators |

Codes in messages only change how text looks. Clicks, hover texts and everything else in MiniMessage stay plain text.

## Placeholders

With [PlaceholderAPI](https://modrinth.com/plugin/placeholderapi):

| Placeholder | Value |
| --- | --- |
| `%bloomie_name%` | The name or nickname in its colours, with codes such as `&#ff7aa8` |
| `%bloomie_name_mini%` | The same in MiniMessage. Glowing names only glow with this one |
| `%bloomie_name_color%` | The plain colour nearest to it, such as `&3`, for the name above a head |
| `%bloomie_chat_color%` | For chat formats: how a message starts in the colours of the player, such as `&#ff7aa8&l`. Empty without a style. The rest of a gradient comes by itself |
| `%bloomie_chat_color_mini%` | The same in MiniMessage, such as `<#ff7aa8><bold>` |
| `%bloomie_chat_style%`, `%bloomie_name_style%` | The style a player uses, or `none` |
| `%bloomie_chat_has_<style>%`, `%bloomie_name_has_<style>%` | `true` or `false` |
| `%bloomie_chat_preview_<style>%`, `%bloomie_name_preview_<style>%` | What a style looks like |

The [menus](#menus) of Bloomie can do all of this by themselves. If you would rather have the colours in a menu of another plugin, use the last three rows, for example in DeluxeMenus:

```yaml
ocean:
  material: LIGHT_BLUE_DYE
  slot: 10
  display_name: "%bloomie_chat_preview_ocean%"
  left_click_commands:
    - "[player] chatcolor ocean"
```
