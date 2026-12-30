---
name: h4x-settings
description: Write a settings file for h4x, the Android keyboard and dictation app (OctavianTocan's fork of Hex). Use when someone wants to change, tune or set up h4x by message, such as its key press animation, fonts and letter weight, theme, layout, autocorrect, suggestions, sounds, vibration, dictation, vocabulary or word replacements, when they send an h4x-settings-guide.toml, or when a .toml for h4x was refused and needs fixing. Also use before changing how h4x reads these files. Not for desktop Hex, whose settings the hex skill covers.
license: MIT
---

# h4x settings files

h4x imports a small TOML file that changes **only the settings it names**. You
write it, they open it on their phone, look at every change and tap
**Make these changes**. Everything the file leaves out stays as it is.

## What to send back

```toml
format = 1

[press]
preset = "gboard"

[keyboard]
number_row = true
```

1. `format = 1` comes first, above any `[section]`. It is required.
2. Include only what they asked for. **Never** fill in other settings, usual
   values or a whole section "to be complete": each line you add changes
   something on their phone.
3. Take every name and value from
   [references/settings.md](references/settings.md), or from their own guide
   when they sent one. Don't guess: one unknown name or wrong value and h4x
   refuses the whole file.
4. Say in a sentence or two what will change and why you chose those values.
   Name the feeling, not only the number.

If they can receive files, send `h4x-settings.toml`. Otherwise put the whole
file in one fenced `toml` block: they can copy your entire answer and h4x finds
the block. Send one block, because h4x reads only the first.

## The TOML h4x reads

- `true` and `false`, whole numbers (`120`, never `1.2` or `"120"`), `"text"`,
  and lists of text (`["emoji", "undo"]`).
- `[section]` headings, or whole names: `press.speed = 120` above any heading
  is the same as `speed = 120` under `[press]`.
- `#` comments. They are welcome and change nothing.
- Names and values are lowercase with underscores: `"soft_spring"`.
- Not supported: dates, decimals, `{ inline = tables }`, `[[lists of tables]]`
  and text over several lines. A name or a `[section]` may appear once.

## Things that surprise people

- **Some settings need another one.** The Notes column says which. When you set
  `suggestion_motion.pause`, also set `wait_for_pause = true`, or it does
  nothing. Add the needed setting and say that you did.
- **Lists replace.** `top_bar.order`, `editing_toolbar.order` and
  `dictation.vocabulary` become exactly the list you write. In the two bars,
  tools you leave out are hidden. Ask for their vocabulary before you write
  one, or their old terms are gone.
- **`press.preset` sets the other `press` values**, except `popups`. A value you
  also name wins: `preset = "soft_spring"` with `speed = 90` is a slower spring.
- **"Usual" is the fresh install, not their phone.** To go back to normal, write
  the usual value. There is no way to say "reset", and you can't see what they
  have now unless they send the guide.
- **Models aren't downloaded by a file.** Choosing one that isn't on the phone
  leaves dictation without it until they download it in the app.
- **`look.smart_font`** isn't for the keys. It only shows dictations on h4x's home
  in a font that marks them up, such as `"slop_sans"`. For the keys use `look.font`.
- **`look.font_weight`** takes 100 to 900, but fonts differ. Google Sans has 400
  to 700; a weight it lacks falls back to its nearest.

## What a file can't do

Private typing, clipboard history, analytics, reading the text field or the
screen, live words at the cursor, connecting to Android's spell checker or other
apps, thumb practice, the dictionary, word replacements, a background photo and single sound
picks. These decide what is kept or read, or are personal data, so people change
them by hand. Say where to find it instead of inventing a name.

### Word replacements

"Write GitHub when it hears jet hub" is a word replacement. Those come in a
**words file**, a JSON file ending in `.hexwords`, not in the TOML file:

```json
{
  "format": "hex.words",
  "version": 1,
  "vocabulary": [{"term": "OpenCode"}],
  "replacements": [{"heard": "jet hub", "write": "GitHub"}]
}
```

They open it in **Settings › Vocabulary and replacements › Words file**, review
it and tap Add. It **adds** to their lists and never removes anything, so it is
also the safer way to add names when you don't know their present vocabulary.
Up to 8 words heard each, and `write` can't be empty on a phone. The whole
format is in [docs/specs/hex-words.md](../../docs/specs/hex-words.md).

For the dictionary and typing shortcuts such as omw, point them to
**Vocabulary and replacements › Dictionary and shortcuts**.

## When you need to know what they have

Ask them to open **Settings › Settings file › Share the guide for your agent**
and send you the file. It lists each setting with its present value, plus theme
and speech model ids, which are not in the reference. Every setting in it is a
comment, so never send it back as the answer. Their vocabulary and signature
are left out.

## Getting it onto the phone

Any of these shows the changes first:

- Open or share the `.toml` file and choose **Import h4x settings**.
- Share the text of your answer to **Import h4x settings**.
- In h4x, **Settings › Settings file**, then **Open a file…** or **Paste from
  the clipboard**.

**Undo these changes** is there until they leave that screen. An import is all or
nothing: if Android closes h4x midway, its next start puts everything back.

## If h4x refuses it

Nothing changed. h4x lists each mistake with its line. Fix exactly those lines,
check the names against the reference and send the whole file again.

| It says | Do this |
|---|---|
| The file needs format = 1 above its first section | Move it to the top |
| There is no setting "…". Did you mean "…"? | Use the suggested name if it is what they meant |
| … is outside 40 to 200 percent | Choose a value in the range |
| … isn't one of … | Copy a value from the list |
| … is here twice | Keep one |
| This file is for a newer h4x | They need to update h4x first |

## Examples

Softer keys that move, with calmer suggestions:

```toml
format = 1

[press]
preset = "soft_spring"

[suggestion_motion]
wait_for_pause = true   # stay still while typing
pause = 350             # milliseconds after the last key
style = "fade"
```

Bigger, bolder letters:

```toml
format = 1

[look]
font = "atkinson"
font_weight = 600
letter_size = 115
```

No motion at all:

```toml
format = 1

[press]
preset = "no_motion"

[suggestion_motion]
style = "none"
```

## Changing the app itself

`SettingsSchema.kt` in `android/app/src/main/java/ly/anoma/hex/own/config` is
the one list that import, its checks, the preview and the shared guide use. When
a setting is added, renamed or gets another range there:

1. Read the same preference key, file and default the app already uses. Never
   give a setting a second place to live.
2. Leave out anything that grants access to text, the screen or another app.
   The contract is `settings-file` in `android/CONTRACTS`.
3. Run `python3 scripts/own/settings-reference.py` to refresh the reference.
4. Keep `format = 1` while old files still mean the same. Raise it only when a
   name or value changes its meaning.
