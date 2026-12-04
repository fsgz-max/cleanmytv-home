#!/usr/bin/env node
// Copies how one TV box is set up onto another.
//
//   node scripts/sync.mjs FROM TO [--lampa] [--dry-run]
//
//   FROM, TO   the boxes' adb addresses (192.168.0.103 or 192.168.0.103:5555); scripts/deploy.sh --list finds them
//   Home       always: every CleanMyTV Home setting (theme, order of apps, hidden apps, rows, quick buttons,
//              weather, screen saver, living wallpaper...) and the wallpaper picture, through Home's own settings
//              provider, so no root is needed. Kept per box: wall_full (each box's graphics chip) and the app lock.
//   --lampa    also Lampa: its settings, plugins, bookmarks and history, which live in the WebView's
//              "Local Storage" folder. Needs root on both boxes (su, or adb root, which this asks for), Lampa
//              not on screen on either (it is closed on both while copying), and a WebView on TO at least as new
//              as on FROM. TO's old folder is kept as /data/local/tmp/lampa-local-storage-<time>.tar.
//              Lampa's own app settings (which video player) stay as they are on each box.
//   --dry-run  show what would change; change nothing
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const HOME = 'io.github.wingedpanther.cleanmytv.home';
const URI = `content://${HOME}.config`;
const LAMPA = 'top.rootu.lampa';
const LS = `/data/data/${LAMPA}/app_webview/Default/Local Storage`;
// What "get" adds about the box itself, and what must stay per box.
const NOT_SETTINGS = new Set(['has_wallpaper', 'configured', 'quick_available', 'lock_pin_set', 'themes_on_tv',
  'fire_on_tv', 'slides_on_tv', 'can_change_settings', 'wall_full']);
const PIECE = 24 * 1024; // raw bytes per upload call: 32 KB as base64; adbd closes on a 64 KB command line

const args = process.argv.slice(2);
const flags = new Set(args.filter(a => a.startsWith('--')));
const [fromArg, toArg] = args.filter(a => !a.startsWith('--'));
const dry = flags.has('--dry-run');
if (!fromArg || !toArg || [...flags].some(f => !['--lampa', '--dry-run'].includes(f))) {
  console.log(readFileSync(new URL(import.meta.url)).toString().split('\n').slice(1, 17).map(l => l.replace(/^\/\/ ?/, '')).join('\n'));
  process.exit(1);
}
const addr = a => (a.includes(':') ? a : `${a}:5555`);
const FROM = addr(fromArg), TO = addr(toArg);

function adb(dev, ...a) {
  return execFileSync('adb', ['-s', dev, ...a], { maxBuffer: 64 << 20, stdio: ['ignore', 'pipe', 'pipe'] });
}
const sh = (dev, cmd) => adb(dev, 'shell', cmd).toString().replace(/\r/g, '');
const call = (dev, method, arg) => sh(dev, `content call --uri ${URI} --method ${method}` + (arg === undefined ? '' : ` --arg '${arg}'`));
const fail = msg => { console.error(msg); process.exit(1); };

function connect(dev) {
  try { execFileSync('adb', ['connect', dev], { stdio: 'ignore' }); } catch {}
  let model = '';
  try { model = sh(dev, 'getprop ro.product.model').trim(); } catch {}
  if (!model) fail(`${dev}: no answer over adb`);
  if (!sh(dev, `pm path ${HOME}`).includes('package:')) fail(`${dev} (${model}): CleanMyTV Home is not installed`);
  return { model, serial: sh(dev, 'getprop ro.serialno').trim() };
}

// The JSON object after "name=" in a Bundle printout (the JSON may hold commas, braces and "=").
function bundleJson(text, name) {
  const at = text.indexOf(`${name}=`);
  if (at < 0) throw new Error(`no ${name} in: ${text.slice(0, 200)}`);
  let i = at + name.length + 1, depth = 0, inStr = false;
  for (let j = i; j < text.length; j++) {
    const c = text[j];
    if (inStr) { if (c === '\\') j++; else if (c === '"') inStr = false; continue; }
    if (c === '"') inStr = true;
    else if (c === '{') depth++;
    else if (c === '}' && --depth === 0) return JSON.parse(text.slice(i, j + 1));
  }
  throw new Error(`unfinished ${name}`);
}
const bundleValue = (text, name) => (text.match(new RegExp(`[{ ]${name}=([^,}]*)`)) || [])[1];

function readWallpaper(dev) {
  const parts = [];
  let at = 0, size = 1;
  while (at < size) {
    const out = call(dev, 'wallpaper_read', at);
    size = Number(bundleValue(out, 'size') || 0);
    if (!size) return null;
    const piece = Buffer.from(bundleValue(out, 'data') || '', 'base64');
    if (!piece.length) throw new Error(`${dev}: empty piece of the wallpaper at ${at}`);
    parts.push(piece);
    at += piece.length;
  }
  return Buffer.concat(parts);
}
const md5 = b => createHash('md5').update(b).digest('hex');

// ---- Home ----------------------------------------------------------------------------------------------
const from = connect(FROM), to = connect(TO);
if (from.serial && from.serial === to.serial && !dry) fail('FROM and TO are the same box');
console.log(`From ${FROM} (${from.model}) to ${TO} (${to.model})${dry ? ', dry run' : ''}`);

const src = bundleJson(call(FROM, 'get'), 'config');
const dst = bundleJson(call(TO, 'get'), 'config');
const change = {};
for (const [k, v] of Object.entries(src)) {
  if (NOT_SETTINGS.has(k) || k.startsWith('lock_')) continue;
  if (JSON.stringify(v) !== JSON.stringify(dst[k])) change[k] = v;
}
const keys = Object.keys(change);
console.log(keys.length ? `Home: ${keys.length} settings differ: ${keys.join(', ')}` : 'Home: settings already the same');
if (change.live_wall && !sh(TO, `ls /sdcard/Android/data/${HOME}/files/live/${change.live_wall}.mp4 2>/dev/null`).trim())
  console.log(`  note: ${TO} has no ${change.live_wall}.mp4 yet; scripts/deploy.sh copies the loops`);
if (keys.length && !dry) {
  call(TO, 'set64', Buffer.from(JSON.stringify(change)).toString('base64'));
  console.log('  copied');
}

const wallFrom = readWallpaper(FROM), wallTo = readWallpaper(TO);
if (!wallFrom && !wallTo) console.log('Wallpaper: none on either');
else if (wallFrom && wallTo && md5(wallFrom) === md5(wallTo)) console.log('Wallpaper: already the same');
else if (!wallFrom) {
  console.log('Wallpaper: FROM has none, removing it on TO');
  if (!dry) call(TO, 'wallpaper_remove');
} else {
  console.log(`Wallpaper: copying ${Math.round(wallFrom.length / 1024)} KB`);
  if (!dry) {
    call(TO, 'wallpaper_begin');
    for (let i = 0; i < wallFrom.length; i += PIECE) call(TO, 'wallpaper_chunk', wallFrom.subarray(i, i + PIECE).toString('base64'));
    const out = call(TO, 'wallpaper_end', md5(wallFrom));
    if (/Exception|Error/.test(out)) fail(`  failed: ${out.trim()}`);
    console.log('  copied');
  }
}

// ---- Lampa ---------------------------------------------------------------------------------------------
if (flags.has('--lampa')) lampa();

function root(dev) {
  // su on the box, or adbd itself as root (userdebug firmware: "adb root" restarts it as root).
  if (sh(dev, 'su -c id 2>/dev/null').includes('uid=0')) return cmd => sh(dev, `su -c "${cmd.replace(/"/g, '\\"')}"`);
  if (!sh(dev, 'id').includes('uid=0') && !dry) {
    try { adb(dev, 'root'); } catch {}
    execFileSync('sleep', ['3']);
    try { execFileSync('adb', ['connect', dev], { stdio: 'ignore' }); } catch {}
  }
  if (sh(dev, 'id').includes('uid=0')) return cmd => sh(dev, cmd);
  return null;
}

function webviewMajor(dev) {
  const m = sh(dev, 'dumpsys webviewupdate').match(/Current WebView package \(name, version\): \(([^,]+), (\d+)/);
  return m ? { pkg: m[1], major: Number(m[2]) } : null;
}

function lampa() {
  for (const dev of [FROM, TO]) {
    if (!sh(dev, `pm path ${LAMPA}`).includes('package:')) fail(`Lampa: not installed on ${dev}`);
    if (sh(dev, 'dumpsys window | grep mCurrentFocus').includes(LAMPA)) fail(`Lampa: it is on screen on ${dev}; close it first`);
  }
  const wf = webviewMajor(FROM), wt = webviewMajor(TO);
  console.log(`Lampa: WebView ${wf ? `${wf.pkg} ${wf.major}` : '?'} -> ${wt ? `${wt.pkg} ${wt.major}` : '?'}`);
  if (!wf || !wt) fail('Lampa: could not read the WebView versions');
  if (wt.major < wf.major) fail(`Lampa: TO's WebView (${wt.major}) is older than FROM's (${wf.major}); it may not read the newer storage. Update it first.`);
  const rf = root(FROM), rt = root(TO);
  if (!rf || !rt) fail(`Lampa: needs root on ${!rf ? FROM : TO}`);
  const size = rf(`du -sk "${LS}" 2>/dev/null`).trim().split(/\s/)[0];
  if (!size) fail(`Lampa: no Local Storage on ${FROM}`);
  console.log(`Lampa: settings, plugins, bookmarks and history, ${size} KB`);
  if (dry) return;

  const stamp = new Date().toISOString().replace(/[-:T]/g, '').slice(0, 12);
  const work = mkdtempSync(join(tmpdir(), 'lampa-sync-'));
  try {
    // Closed on both, so the files are whole on FROM and nothing writes over them on TO.
    rf(`am force-stop ${LAMPA}`);
    rt(`am force-stop ${LAMPA}`);
    execFileSync('sleep', ['2']);
    rf(`cd "${LS}/.." && tar cf /data/local/tmp/lampa-ls-out.tar "Local Storage" && chmod 644 /data/local/tmp/lampa-ls-out.tar`);
    adb(FROM, 'pull', '/data/local/tmp/lampa-ls-out.tar', join(work, 'ls.tar'));
    rf('rm -f /data/local/tmp/lampa-ls-out.tar');
    adb(TO, 'push', join(work, 'ls.tar'), '/data/local/tmp/lampa-ls-in.tar');
    const uid = rt(`stat -c %u /data/data/${LAMPA}`).trim();
    if (!/^\d+$/.test(uid)) fail(`Lampa: no data folder on ${TO}`);
    const out = rt(`cd "${LS}/.." && (tar cf /data/local/tmp/lampa-local-storage-${stamp}.tar "Local Storage" 2>/dev/null; true) && ` +
      `rm -rf "Local Storage" && tar xf /data/local/tmp/lampa-ls-in.tar && chown -R ${uid}:${uid} "Local Storage" && ` +
      `restorecon -R "Local Storage" && rm -f /data/local/tmp/lampa-ls-in.tar && echo copied-ok`);
    if (!out.includes('copied-ok')) fail(`Lampa: copying failed: ${out.trim()}`);
    console.log(`  copied; ${TO}'s old copy is /data/local/tmp/lampa-local-storage-${stamp}.tar. Lampa opens with it next time.`);
  } finally {
    rmSync(work, { recursive: true, force: true });
  }
}
