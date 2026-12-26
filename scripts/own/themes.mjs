#!/usr/bin/env node
// Turns OpenCode's themes into Hex's colours, in android/app/src/main/assets/themes. Give it one input or both:
//
//   node scripts/own/themes.mjs openCodeThemes.data.ts   the desktop app's, into opencode.txt
//   node scripts/own/themes.mjs themes.json              the command line's, into opencode-cli.txt
//   node scripts/own/themes.mjs schemes/base16           the popular ones below, into popular.txt
//
// The first is T3 Code Reader's packages/shared/src/reader/openCodeThemes.data.ts, which its own script makes with
// OpenCode's resolver. The second is OpenCode's own packages/cli-rs/crates/ui/src/theme/generated/themes.json.
// The third is the folder of that name in github.com/tinted-theming/schemes (MIT, in assets/licenses).
// Every line of the output is one theme: id, name, its light colours and its dark ones.
import fs from "node:fs";

const sources = process.argv.slice(2);
if (!sources.length) throw new Error("Say where openCodeThemes.data.ts or themes.json is.");

const channels = (hex) => [0, 2, 4].map((at) => parseInt(hex.slice(at, at + 2), 16));
const hex = (rgb) => rgb.map((one) => Math.round(one).toString(16).padStart(2, "0")).join("");
const mix = (from, to, share) => hex(channels(from).map((one, at) => one + (channels(to)[at] - one) * share));
const light = (one) => {
  const [r, g, b] = channels(one).map((c) => (c / 255 <= 0.04045 ? c / 255 / 12.92 : ((c / 255 + 0.055) / 1.055) ** 2.4));
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
const contrast = (a, b) => (Math.max(light(a), light(b)) + 0.05) / (Math.min(light(a), light(b)) + 0.05);
/** `one`, moved towards `to` until it stands out from each of `others` this much. */
const apart = (one, to, others, much) => {
  for (let share = 0; share <= 1; share += 0.02) {
    const moved = mix(one, to, share);
    if (others.every((other) => contrast(moved, other) >= much)) return moved;
  }
  return to;
};

export const NAMES = ["page", "sheet", "ink", "quiet", "rule", "keyboard", "key", "modifier", "pressed", "accent", "accentInk"];

/** Hex's colours from a theme's, which `role` gives by OpenCode Desktop's names. */
function colours(role, dark) {
  const page = role("canvas");
  const ink = role("text");
  const sheet = apart(role("muted"), ink, [page], dark ? 1.12 : 1.07);
  // Light keys lie on a darker keyboard, dark ones on a darker one too: Hex's own two looks do the same.
  const key = dark ? apart(role("accentSurface"), ink, [page], 1.3) : role("surfaceRaised");
  const keyboard = dark ? page : apart(role("accentSurface"), ink, [key], 1.2);
  const modifier = dark ? apart(key, ink, [key], 1.28) : apart(keyboard, ink, [keyboard], 1.2);
  const pressed = apart(modifier, ink, [modifier], 1.25);
  const quiet = apart(role("textMuted"), ink, [page, sheet, keyboard, key], 4.5);
  const accent = role("accent");
  const accentInk = [role("accentForeground"), "ffffff", "000000"].find((one) => contrast(one, accent) >= 4.5) ?? role("accentForeground");
  return [page, sheet, ink, quiet, role("border"), keyboard, key, modifier, pressed, accent, accentInk].join(" ");
}

function write(name, themes) {
  const lines = themes.map((theme) => theme.join("\t")).join("\n");
  fs.writeFileSync(new URL(`../../android/app/src/main/assets/themes/${name}`, import.meta.url), `${lines}\n`);
  console.log(`${name}: ${themes.length} themes`);
}

function desktop(words) {
  const data = new Function(`return ${words.slice(words.indexOf("{"), words.lastIndexOf("}") + 1)}`)();
  const look = (joined, dark) => colours((name) => joined.slice(data.roles.indexOf(name) * 6, data.roles.indexOf(name) * 6 + 6), dark);
  // Hex's own colours come first, read from its resources: they are needed when they are to stay light or dark.
  const own = (folder) => {
    const xml = fs.readFileSync(new URL(`../../android/app/src/main/res/${folder}/colors.xml`, import.meta.url), "utf8");
    const colour = (name) => xml.match(new RegExp(`name="${name}">#([0-9A-Fa-f]{6})<`))[1].toLowerCase();
    return NAMES.map((name) => colour({ accent: "ink", accentInk: "page" }[name] ?? name)).join(" ");
  };
  write("opencode.txt", [["hex", "Hex", own("values"), own("values-night")],
    ...data.themes.map(([id, name, day, night]) => [id, name, look(day, false), look(night, true)])]);
}

/** Names that are more than the theme's file name with capitals. */
const CALLED = {
  github: "GitHub", nightowl: "Night Owl", opencode: "OpenCode", "opencode-classic": "OpenCode Classic",
  rosepine: "Rosé Pine", synthwave84: "SynthWave '84", tokyonight: "Tokyo Night",
};
const called = (id) => CALLED[id] ?? id.split("-").map((word) => word[0].toUpperCase() + word.slice(1)).join(" ");

const branch = (one) => one !== null && typeof one === "object" && !Array.isArray(one);
const merged = (a, b) => {
  if (!branch(a) || !branch(b)) return b;
  const both = { ...a };
  for (const key of Object.keys(b)) both[key] = key in a ? merged(a[key], b[key]) : b[key];
  return both;
};

/** What `$hue.neutral.100` stands for in a theme. A name on the way there may stand for another. */
function found(theme, value) {
  while (typeof value === "string" && value.startsWith("$")) {
    value = value.slice(1).split(".").reduce((at, key) => found(theme, at)?.[key], theme);
  }
  return value;
}

function cli({ themes }) {
  const look = (theme, dark) => {
    const neutral = (step) => found(theme, `$hue.neutral.${step}`).slice(1, 7).toLowerCase();
    /** A colour as it is seen over `under`: some are clear, so that the terminal's own background shows. */
    const seen = (path, under) => {
      const value = found(theme, `$${path}`);
      if (typeof value !== "string" || !value.startsWith("#")) return under;
      const share = value.length === 9 ? parseInt(value.slice(7), 16) / 255 : 1;
      return mix(under, value.slice(1, 7).toLowerCase(), share);
    };
    const canvas = seen("background.base", seen("@dialog.background.base", neutral(900)));
    const raised = seen("background.raised.base", canvas);
    const roles = {
      canvas,
      text: seen("text.base", neutral(100)),
      textMuted: seen("text.muted", neutral(200)),
      muted: raised,
      accentSurface: seen("background.raised.high", raised),
      surfaceRaised: canvas,
      border: seen("border.base", raised),
      accent: seen("text.action.primary.$selected", neutral(100)),
      accentForeground: seen("text.action.destructive.base", canvas),
    };
    return colours((name) => roles[name], dark);
  };
  write("opencode-cli.txt", themes.map(({ name, document: { base, light: day, dark: night } }) => {
    const dark = look(merged(base, night), true);
    // Some have only a dark look, which OpenCode shows by day too.
    return [`cli-${name}`, called(name), day ? look(merged(base, day), false) : dark, dark];
  }));
}

/** The well-known themes OpenCode has none of: name, the schemes by day and by night (one alone is both), and which of the
 * scheme's colours marks Enter. */
const POPULAR = [
  ["Apprentice", "apprentice", "apprentice", "0D"], ["Ashes", "ashes", "ashes", "0B"],
  ["Atelier Dune", "atelier-dune-light", "atelier-dune", "08"], ["Atelier Forest", "atelier-forest-light", "atelier-forest", "09"],
  ["Atelier Seaside", "atelier-seaside-light", "atelier-seaside", "0B"], ["Ayu Mirage", "ayu-light", "ayu-mirage", "09"],
  ["Black Metal", "black-metal", "black-metal", "0A"], ["Blueish", "blueish", "blueish", "0D"],
  ["Brush Trees", "brushtrees", "brushtrees-dark", "0D"], ["Chalk", "chalk", "chalk", "0E"],
  ["Chinoiserie", "chinoiserie", "chinoiserie-night", "08"], ["Cupcake", "cupcake", "cupcake", "0E"],
  ["Cupertino", "cupertino", "xcode-dusk", "0D"], ["Cyberpunk", "cyberpunk", "cyberpunk", "0A"],
  ["Danqing", "danqing-light", "danqing", "0B"], ["Darcula", "darcula", "darcula", "09"],
  ["Dawnfox", "dawnfox", "duskfox", "0E"], ["Dayfox", "dayfox", "nightfox", "0D"], ["Decaf", "decaf", "decaf", "0A"],
  ["Edge", "edge-light", "edge-dark", "0E"], ["Eighties", "eighties", "eighties", "0C"], ["Eldritch", "eldritch", "eldritch", "0B"],
  ["Embers", "embers-light", "embers", "08"], ["Equilibrium", "equilibrium-light", "equilibrium-dark", "09"],
  ["Eva", "eva", "eva", "0B"], ["Framer", "framer", "framer", "0D"], ["Gotham", "gotham", "gotham", "0C"],
  ["Greenscreen", "greenscreen", "greenscreen", "0B"], ["Grayscale", "grayscale-light", "grayscale-dark", "05"],
  ["Gruvbox Material", "gruvbox-material-light-medium", "gruvbox-material-dark-medium", "0B"],
  ["Hard Hacker", "hardhacker", "hardhacker", "0E"], ["Harmonic", "harmonic16-light", "harmonic16-dark", "0D"],
  ["Heetch", "heetch-light", "heetch", "08"], ["Hopscotch", "hopscotch", "hopscotch", "08"],
  ["Horizon", "horizon-light", "horizon-dark", "08"], ["Humanoid", "humanoid-light", "humanoid-dark", "0D"],
  ["iA Writer", "ia-light", "ia-dark", "0D"], ["Jellybeans", "jellybeans", "jellybeans", "0D"],
  ["Kanagawa Dragon", "kanagawa-dragon", "kanagawa-dragon", "08"], ["Kimber", "kimber", "kimber", "08"],
  ["London Underground", "tube", "tube", "08"], ["Macintosh", "macintosh", "macintosh", "09"],
  ["Material Darker", "material-lighter", "material-darker", "0D"], ["Mellow Purple", "mellow-purple", "mellow-purple", "0E"],
  ["Mocha", "mocha", "mocha", "0A"], ["Moonlight", "moonlight", "moonlight", "0E"], ["Mountain", "mountain", "mountain", "0E"],
  ["Nebula", "nebula", "nebula", "0C"], ["Nordfox", "nord-light", "nordfox", "0D"], ["Nova", "nova", "nova", "0C"],
  ["Ocean", "ocean", "ocean", "0D"], ["Oceanic Next", "oceanicnext", "oceanicnext", "0C"], ["Outrun", "outrun-dark", "outrun-dark", "08"],
  ["PaperColor", "papercolor-light", "papercolor-dark", "08"], ["Paraiso", "paraiso", "paraiso", "0E"],
  ["Penumbra", "penumbra-light", "penumbra-dark", "09"], ["PICO-8", "pico", "pico", "08"], ["Pop", "pop", "pop", "0E"],
  ["Precious", "precious-light-warm", "precious-dark-fifteen", "0E"], ["Primer", "primer-light", "primer-dark-dimmed", "0B"],
  ["Rebecca", "rebecca", "rebecca", "0E"], ["Rosé Pine Moon", "rose-pine-dawn", "rose-pine-moon", "0A"],
  ["Sandcastle", "sandcastle", "sandcastle", "0B"], ["Selenized", "selenized-light", "selenized-dark", "0D"],
  ["Selenized Black", "selenized-white", "selenized-black", "0B"], ["Serendipity", "serendipity-morning", "serendipity-midnight", "0E"],
  ["Seti", "seti", "seti", "0C"], ["Silk", "silk-light", "silk-dark", "0C"], ["Snazzy", "snazzy", "snazzy", "0E"],
  ["Solar Flare", "solarflare-light", "solarflare", "09"], ["Spaceduck", "spaceduck", "spaceduck", "0B"],
  ["Spacemacs", "spacemacs", "spacemacs", "0E"], ["Stella", "stella", "stella", "0E"],
  ["Summerfruit", "summerfruit-light", "summerfruit-dark", "08"], ["Tango", "tango", "tango", "0B"], ["Tender", "tender", "tender", "0A"],
  ["Terafox", "dayfox", "terafox", "09"], ["Terracotta", "terracotta", "terracotta-dark", "08"],
  ["Tokyo Dark", "tokyodark", "tokyodark", "08"], ["Tokyo Night Moon", "tokyo-night-light", "tokyo-night-moon", "0E"],
  ["Tokyo Night Storm", "tokyo-night-light", "tokyo-night-storm", "0D"], ["Tomorrow", "tomorrow", "tomorrow-night", "0D"],
  ["Twilight", "twilight", "twilight", "0A"], ["Unikitty", "unikitty-light", "unikitty-dark", "0E"],
  ["Uwunicorn", "uwunicorn", "uwunicorn", "0E"], ["Vice", "vice", "vice", "0E"], ["Vulcan", "vulcan", "vulcan", "0D"],
  ["Windows 95", "windows-95-light", "windows-95", "0D"], ["Woodland", "woodland", "woodland", "0B"], ["Zenbones", "zenbones", "zenbones", "0B"],
];

function schemes(folder) {
  const read = (name) => {
    const file = [`${name}.yaml`, `${name}.yml`].map((one) => `${folder}/${one}`).find(fs.existsSync);
    if (!file) throw new Error(`There is no scheme ${name}`);
    const words = fs.readFileSync(file, "utf8");
    return (at) => words.match(new RegExp(`base${at}:\\s*"?#?([0-9A-Fa-f]{6})`))[1].toLowerCase();
  };
  write("popular.txt", POPULAR.map(([name, day, night, mark]) => {
    const look = (scheme) => {
      const base = read(scheme);
      const dark = light(base("00")) < 0.2;
      const roles = { canvas: base("00"), text: base("05"), textMuted: base("04"), muted: base("01"), accentSurface: base(dark ? "02" : "01"),
        surfaceRaised: base("00"), border: base("02"), accent: base(mark), accentForeground: base("00") };
      return colours((role) => roles[role], dark);
    };
    return [`pop-${name.toLowerCase().normalize("NFD").replace(/[^a-z0-9]+/g, "")}`, name, look(day), look(night)];
  }));
}

for (const source of sources) {
  if (fs.statSync(source).isDirectory()) { schemes(source); continue; }
  const words = fs.readFileSync(source, "utf8");
  if (source.endsWith(".json")) cli(JSON.parse(words));
  else desktop(words);
}
