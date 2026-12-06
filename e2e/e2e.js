// End-to-end test of the SentinelAC X-Ray honeypot on a real Paper server.
// Starts the server, joins two survival bots and records everything to ../out.
//  - XrayBot:    behaves like an X-Ray client: scans ITS OWN client world for ores and tunnels to the nearest one.
//                (The flat test world has no real ores, so whatever it finds can only be a honeypot fake.)
//  - LegitMiner: honest branch miner on its own level, ignores what is behind the walls.
const { spawn } = require('child_process');
const fs = require('fs');
const path = require('path');
const mineflayer = require('mineflayer');
const { pathfinder, Movements, goals } = require('mineflayer-pathfinder');

const ROOT = process.env.E2E_ROOT || path.resolve(__dirname, 'work');
const OUT = path.join(ROOT, 'out');
const DURATION_MS = Number(process.env.DURATION_MS || 240000);
const PORT = 25599;
fs.mkdirSync(OUT, { recursive: true });

const serverLog = fs.createWriteStream(path.join(OUT, 'server.log'));
const traps = new Map(); // key "player@x,y,z" -> trap
const alerts = [];
const consoleReplies = [];
let capture = null;

const server = spawn('java', ['-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', '-Xmx2G', '-jar', 'paper.jar', '--nogui'],
  { cwd: path.join(ROOT, 'server') });
let ready;
const serverReady = new Promise(r => { ready = r; });
let buf = '';
server.stdout.on('data', d => {
  buf += d.toString('utf8');
  let i;
  while ((i = buf.indexOf('\n')) >= 0) {
    const line = buf.slice(0, i).replace(/\x1b\[[0-9;]*m/g, '');
    buf = buf.slice(i + 1);
    onServerLine(line);
  }
});
server.stderr.on('data', d => serverLog.write(d));

function onServerLine(line) {
  serverLog.write(line + '\n');
  if (/Done \(.*\)! For help/.test(line)) ready();
  let m = line.match(/\[honeypot\] planted (\w+)@(-?\d+),(-?\d+),(-?\d+)\[ACTIVE\] exposed=(\w+) for (\w+)/);
  if (m) {
    traps.set(`${m[6]}@${m[2]},${m[3]},${m[4]}`, {
      player: m[6], ore: m[1], x: +m[2], y: +m[3], z: +m[4], exposed: m[5] === 'true',
      planted: Date.now() - t0, state: 'ACTIVE'
    });
  }
  m = line.match(/\[honeypot\] (\w+) (\w+)@(-?\d+),(-?\d+),(-?\d+)\[\w+\] -> (\w+)/);
  if (m) {
    const t = traps.get(`${m[1]}@${m[3]},${m[4]},${m[5]}`);
    if (t) { t.state = m[6]; t.resolved = Date.now() - t0; }
  }
  if (/\[Sentinel\]/.test(line)) alerts.push({ t: Date.now() - t0, line: line.replace(/^\[[\d:]+ \w+\]: /, '') });
  if (capture) capture.push(line.replace(/^\[[\d:]+ \w+\]: /, ''));
}

function cmd(c) { server.stdin.write(c + '\n'); }
const sleep = ms => new Promise(r => setTimeout(r, ms));
let t0 = Date.now();

const ORE_NAMES = ['diamond_ore', 'deepslate_diamond_ore', 'gold_ore', 'deepslate_gold_ore', 'iron_ore',
  'deepslate_iron_ore', 'ancient_debris', 'nether_gold_ore'];

function makeBot(username) {
  const bot = mineflayer.createBot({ host: '127.0.0.1', port: PORT, username, version: '1.21.4', auth: 'offline' });
  bot.loadPlugin(pathfinder);
  bot.track = { path: [], dug: [], kicked: null };
  bot.on('kicked', r => { bot.track.kicked = JSON.stringify(r); console.log(username, 'kicked', bot.track.kicked); });
  bot.on('error', e => console.log(username, 'error', e.message));
  // Pathfinder digs do not emit diggingCompleted, so record every nearby solid->air change in the bot's world.
  bot.on('blockUpdate', (oldB, newB) => {
    if (!oldB || !newB || !bot.entity) return;
    if (oldB.type !== newB.type && newB.name === 'air' && oldB.name !== 'air' && oldB.name !== 'cave_air'
        && newB.position.distanceTo(bot.entity.position) < 7) {
      bot.track.dug.push([newB.position.x, newB.position.y, newB.position.z, Date.now() - t0]);
    }
  });
  return new Promise(res => bot.once('spawn', () => res(bot)));
}

async function prepare(bot, x, z) {
  const n = bot.username;
  // Underground start room at y=-31..-29 inside deepslate (flat world: deepslate -63..0, stone 1..40).
  cmd(`forceload add ${x - 32} ${z - 32} ${x + 64} ${z + 32}`);
  await sleep(1500);
  cmd(`fill ${x - 1} -31 ${z - 1} ${x + 1} -29 ${z + 1} air`);
  cmd(`tp ${n} ${x + 0.5} -31 ${z + 0.5} -90 0`);
  cmd(`gamemode survival ${n}`);
  cmd(`clear ${n}`);
  // No enchantments: mineflayer 4.39 cannot parse the 1.21.4 enchantment component (digTime throws). Haste V instead.
  cmd(`give ${n} minecraft:diamond_pickaxe`);
  cmd(`effect give ${n} minecraft:haste infinite 4 true`);
  cmd(`effect give ${n} minecraft:saturation infinite 0 true`);
  cmd(`effect give ${n} minecraft:resistance infinite 4 true`);
  await sleep(2500);
  const mv = new Movements(bot);
  mv.canDig = true;
  mv.allowParkour = false;
  mv.allowSprinting = false;
  // No pillar-jumping: mineflayer places blocks under itself while looking up, which SentinelAC's own
  // Scaffold check (correctly) flags and kicks. Climb by digging stairs like a normal miner instead.
  mv.scafoldingBlocks = [];
  mv.allow1by1towers = false;
  bot.pathfinder.setMovements(mv);
  setInterval(() => {
    const p = bot.entity && bot.entity.position;
    if (p) bot.track.path.push([+p.x.toFixed(2), +p.y.toFixed(2), +p.z.toFixed(2), Date.now() - t0]);
  }, 500);
}

async function goTo(bot, goal, timeoutMs) {
  let timer;
  try {
    await Promise.race([
      bot.pathfinder.goto(goal),
      new Promise((_, rej) => { timer = setTimeout(() => rej(new Error('timeout')), timeoutMs); })
    ]);
    return true;
  } catch (e) {
    bot.pathfinder.stop();
    return false;
  } finally {
    clearTimeout(timer);
  }
}

async function xrayLoop(bot, until) {
  const ids = ORE_NAMES.map(n => bot.registry.blocksByName[n]).filter(Boolean).map(b => b.id);
  bot.track.targets = [];
  while (Date.now() < until && !bot.track.kicked) {
    // This is the whole "cheat": read hidden blocks from the client's own world copy.
    const found = bot.findBlocks({ matching: ids, maxDistance: 32, count: 20 });
    if (found.length === 0) { await sleep(500); continue; }
    const target = found[0];
    bot.track.targets.push([target.x, target.y, target.z, Date.now() - t0]);
    const ok = await goTo(bot, new goals.GoalGetToBlock(target.x, target.y, target.z), 45000);
    const block = bot.blockAt(target);
    if (ok && block && ids.includes(block.type)) {
      try { await bot.dig(block); } catch (_) { /* already reverted to deepslate */ }
    }
    await sleep(300);
  }
}

async function legitLoop(bot, until) {
  // Branch mining: main tunnel along +X, 10-block side branches every 3 blocks, always on the same level.
  const start = bot.entity.position.floored();
  let x = start.x, side = 1;
  while (Date.now() < until && !bot.track.kicked) {
    x += 3;
    await goTo(bot, new goals.GoalBlock(x, start.y, start.z), 30000);
    await goTo(bot, new goals.GoalBlock(x, start.y, start.z + 10 * side), 40000);
    await goTo(bot, new goals.GoalBlock(x, start.y, start.z), 30000);
    side = -side;
  }
}

(async () => {
  await serverReady;
  t0 = Date.now();
  console.log('server ready');
  cmd('gamerule sendCommandFeedback false');
  const [xray, legit] = await Promise.all([makeBot('XrayBot'), makeBot('LegitMiner')]);
  await prepare(xray, 0, 0);
  await prepare(legit, 400, 0);
  console.log('bots prepared, running for', DURATION_MS / 1000, 's');
  const until = Date.now() + DURATION_MS;
  await Promise.all([xrayLoop(xray, until), legitLoop(legit, until)]);

  capture = [];
  cmd('sentinel honeypot XrayBot');
  cmd('sentinel honeypot LegitMiner');
  cmd('sentinel profile XrayBot');
  cmd('sentinel profile LegitMiner');
  await sleep(2000);
  consoleReplies.push(...capture);
  capture = null;

  const result = {
    durationMs: DURATION_MS,
    traps: [...traps.values()],
    alerts,
    consoleReplies,
    bots: Object.fromEntries([xray, legit].map(b => [b.username, b.track]))
  };
  fs.writeFileSync(path.join(OUT, 'e2e-result.json'), JSON.stringify(result, null, 1));
  for (const b of [xray, legit]) {
    const mine = result.traps.filter(t => t.player === b.username);
    const by = s => mine.filter(t => t.state === s).length;
    console.log(`${b.username}: placed=${mine.length} triggered=${by('TRIGGERED')} revealed=${by('REVEALED')} ` +
      `expired=${by('EXPIRED')} active=${by('ACTIVE')} dug=${b.track.dug.length} kicked=${b.track.kicked}`);
  }
  console.log('alerts:', alerts.length);
  alerts.slice(0, 5).forEach(a => console.log('  ', a.line));
  consoleReplies.forEach(l => console.log(' >', l));
  xray.quit(); legit.quit();
  cmd('stop');
  await new Promise(r => server.on('exit', r));
  process.exit(0);
})().catch(e => { console.error(e); cmd('stop'); process.exit(1); });
