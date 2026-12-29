#!/usr/bin/env node
/**
 * After `ng build` (T187): tells the browser at once every file the first page needs. Angular names ten of them, the browser found the others one after
 * the other, and on slow 4G each discovery costs a round trip. The files of the frame and of the home page follow, at low priority: who signs in goes there.
 */
import { readFileSync, rmSync, writeFileSync } from 'node:fs';

const DIST = 'dist/hydra-web', NEXT = ['src/app/features/login/login.component.ts', 'src/app/features/shell/shell.component.ts', 'src/app/app.pages.ts', 'src/app/core/theme-parts.ts', 'src/app/features/home/home.component.ts'];
const { outputs } = JSON.parse(readFileSync(`${DIST}/stats.json`, 'utf8'));
const chunk = entry => Object.keys(outputs).find(k => outputs[k].entryPoint === entry) ?? fail(`${entry} is no longer a file of its own: correct tools/preload.mjs`);
function fail(why) { console.error(why); process.exit(1); }
function needs(file, seen) {
  if (seen.has(file) || !outputs[file]) return seen;
  seen.add(file);
  outputs[file].imports.filter(i => i.kind === 'import-statement').forEach(i => needs(i.path, seen));
  return seen;
}
const first = needs(chunk('src/main.ts'), new Set()), next = new Set(first);
NEXT.forEach(e => needs(chunk(e), next));

const page = `${DIST}/browser/index.html`, html = readFileSync(page, 'utf8');
const link = (file, low) => `<link rel="modulepreload" href="${file}"${low ? ' fetchpriority="low"' : ''}>`;
// It runs before every other file and stands at the end of the page: without its name here it came last, and the whole application waited for it.
const before = html.match(/<script src="(polyfills-[^"]+\.js)"/)?.[1];
const links = (before ? link(before, false) : '') + [...next].map(f => link(f, !first.has(f))).join('');
const bare = html.replace(/<link rel="modulepreload"[^>]*>/g, '');
if (!bare.includes('</head>')) fail('index.html has no </head>');
writeFileSync(page, bare.replace('</head>', `${links}</head>`));
rmSync(`${DIST}/stats.json`);
const size = set => Math.round([...set].reduce((s, f) => s + outputs[f].bytes, 0) / 1000);
console.log(`preload: ${first.size} files first (${size(first)} kB), ${next.size - first.size} after (${size(next) - size(first)} kB)`);
