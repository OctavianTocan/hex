#!/usr/bin/env node
// Turns OpenCode Desktop's themes into Hex's colours: android/app/src/main/assets/themes/opencode.txt.
//
//   node scripts/own/themes.mjs <openCodeThemes.data.ts>
//
// The input is T3 Code Reader's packages/shared/src/reader/openCodeThemes.data.ts, which its own script makes with
// OpenCode's resolver. Every line of the output is one theme: id, name, its light colours and its dark ones.
import fs from "node:fs";

const [source] = process.argv.slice(2);
if (!source) throw new Error("Say where openCodeThemes.data.ts is.");
const words = fs.readFileSync(source, "utf8");
const data = new Function(`return ${words.slice(words.indexOf("{"), words.lastIndexOf("}") + 1)}`)();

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

function colours(joined, dark) {
  const role = (name) => joined.slice(data.roles.indexOf(name) * 6, data.roles.indexOf(name) * 6 + 6);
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
  return [page, sheet, ink, quiet, role("border"), keyboard, key, modifier, pressed, accent, accentInk];
}

// Hex's own colours come first, read from its resources: they are needed when they are to stay light or dark.
const resources = new URL("../../android/app/src/main/res/", import.meta.url);
const own = (folder) => {
  const xml = fs.readFileSync(new URL(`${folder}/colors.xml`, resources), "utf8");
  const colour = (name) => xml.match(new RegExp(`name="${name}">#([0-9A-Fa-f]{6})<`))[1].toLowerCase();
  return NAMES.map((name) => colour({ accent: "ink", accentInk: "page" }[name] ?? name)).join(" ");
};
const lines = [["hex", "Hex", own("values"), own("values-night")].join("\t")];
lines.push(...data.themes.map(([id, name, day, night]) => [id, name, colours(day, false).join(" "), colours(night, true).join(" ")].join("\t")));
const out = new URL("../../android/app/src/main/assets/themes/opencode.txt", import.meta.url);
fs.writeFileSync(out, `${lines.join("\n")}\n`);
console.log(`${lines.length - 1} themes`);
