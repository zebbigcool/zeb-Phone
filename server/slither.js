'use strict';
// Multiplayer MineSlither. Constants match MineSlitherState.java.
const RADIUS = 2000;
const SPEED = 205;
const BOOST_SPEED = 420;
const START_MASS = 16;
const DRAIN = 10.5;
const TURN_RATE = 4.4;
const FOOD_TARGET = 260;
const MAX_FOOD = 560;
const VIEW = 1160;
const TICK_MS = 66;

const players = new Map(); // connection -> player
let food = [];
let nextFood = 1;
let nextSnake = 1;
let timer = null;

const radiusOf = (m) => 13 + Math.min(18, Math.log1p(Math.max(0, m - 10) * 0.08) * 4.5);
const lengthOf = (m) => 76 + m * 2.55;
const wrap = (a) => Math.atan2(Math.sin(a), Math.cos(a));
const round = (n) => Math.round(n * 10) / 10;

function addFood(x, y, value) {
  if (food.length < MAX_FOOD) {
    food.push({ id: nextFood++, x, y, value, color: Math.floor(Math.random() * 8) });
  }
}

function randomPoint(max) {
  const a = Math.random() * Math.PI * 2;
  const r = Math.sqrt(Math.random()) * max;
  return [Math.cos(a) * r, Math.sin(a) * r];
}

function spawn(player, skin) {
  let best = [0, 0];
  let bestDist = -1;
  for (let i = 0; i < 20; i++) {
    const point = randomPoint(RADIUS - 360);
    let nearest = Infinity;
    for (const other of players.values()) {
      if (!other.snake) continue;
      for (const [px, py] of other.snake.path) nearest = Math.min(nearest, Math.hypot(point[0] - px, point[1] - py));
    }
    if (nearest > bestDist) {
      best = point;
      bestDist = nearest;
    }
  }
  const angle = Math.atan2(-best[1], -best[0]);
  player.killer = '';
  player.camera = best.slice();
  player.snake = {
    id: 's' + nextSnake++, x: best[0], y: best[1], angle, target: angle, mass: START_MASS,
    skin: Math.max(0, Math.min(5, skin | 0)), boost: false, invulnerable: 1.5, path: [[best[0], best[1]]],
  };
}

function move(s, dt) {
  s.invulnerable = Math.max(0, s.invulnerable - dt);
  const turn = Math.max(-TURN_RATE * dt, Math.min(TURN_RATE * dt, wrap(s.target - s.angle)));
  s.angle = wrap(s.angle + turn);
  const boosting = s.boost && s.mass > START_MASS;
  if (boosting) {
    s.mass = Math.max(START_MASS, s.mass - DRAIN * dt);
    if (Math.random() < dt * 5) {
      const tail = s.path[s.path.length - 1];
      addFood(tail[0], tail[1], 1);
    }
  }
  const step = (boosting ? BOOST_SPEED : SPEED) * dt;
  s.x += Math.cos(s.angle) * step;
  s.y += Math.sin(s.angle) * step;
  s.path.unshift([s.x, s.y]);
  let total = 0;
  for (let i = 1; i < s.path.length; i++) {
    total += Math.hypot(s.path[i][0] - s.path[i - 1][0], s.path[i][1] - s.path[i - 1][1]);
    if (total > lengthOf(s.mass)) {
      s.path.length = i + 1;
      break;
    }
  }
}

function kill(player, killer) {
  const s = player.snake;
  for (let i = 0; i < s.path.length; i += 3) addFood(s.path[i][0], s.path[i][1], 3);
  player.killer = killer;
  player.snake = null;
}

function tick() {
  const dt = TICK_MS / 1000;
  const alive = [...players.values()].filter((p) => p.snake);
  for (const p of alive) move(p.snake, dt);

  while (food.length < FOOD_TARGET) {
    const [x, y] = randomPoint(RADIUS - 90);
    addFood(x, y, Math.random() < 0.14 ? 3 : Math.random() < 0.36 ? 2 : 1);
  }
  for (const p of alive) {
    const s = p.snake;
    const reach = radiusOf(s.mass) + 12;
    food = food.filter((f) => {
      if (Math.hypot(f.x - s.x, f.y - s.y) > reach) return true;
      s.mass += f.value;
      return false;
    });
  }

  const dead = [];
  for (const p of alive) {
    const s = p.snake;
    if (Math.hypot(s.x, s.y) + radiusOf(s.mass) >= RADIUS) {
      dead.push([p, 'Arena Wall']);
      continue;
    }
    if (s.invulnerable > 0) continue;
    const hit = alive.find((o) => {
      if (o === p || o.snake.invulnerable > 0) return false;
      const distance = radiusOf(s.mass) * 0.72 + radiusOf(o.snake.mass) * 0.82;
      return o.snake.path.some(([x, y]) => Math.hypot(s.x - x, s.y - y) < distance);
    });
    if (hit) dead.push([p, hit.name]);
  }
  for (const [p, killer] of dead) kill(p, killer);
  broadcast();
}

function broadcast() {
  const ranked = [...players.values()].filter((p) => p.snake).sort((a, b) => b.snake.mass - a.snake.mass);
  const lb = ranked.slice(0, 5).map((p) => [p.name, Math.floor(p.snake.mass)]);
  for (const [conn, me] of players) {
    const s = me.snake;
    if (s) me.camera = [s.x, s.y];
    const [cx, cy] = me.camera;
    const near = (x, y) => Math.hypot(x - cx, y - cy) <= VIEW;
    const snakes = ranked.filter((p) => p.snake.path.some(([x, y]) => near(x, y))).map((p) => {
      const o = p.snake;
      const count = Math.min(64, o.path.length);
      const points = [];
      for (let i = 0; i < count; i++) {
        const point = o.path[count === 1 ? 0 : Math.round((i * (o.path.length - 1)) / (count - 1))];
        points.push(round(point[0]), round(point[1]));
      }
      return {
        id: o.id, n: p.name, sk: o.skin, b: o.boost, inv: o.invulnerable > 0,
        r: round(radiusOf(o.mass)), a: Math.round(o.angle * 1000) / 1000, p: points,
      };
    });
    conn.send({
      t: 's',
      you: {
        id: s ? s.id : '', alive: Boolean(s), len: s ? Math.floor(s.mass) : 16,
        rank: s ? ranked.indexOf(me) + 1 : 1, total: Math.max(1, ranked.length),
        x: round(cx), y: round(cy), a: s ? s.angle : 0, killer: me.killer, inv: Boolean(s && s.invulnerable > 0),
      },
      snakes,
      foods: food.filter((f) => near(f.x, f.y)).map((f) => [f.id, round(f.x), round(f.y), f.value, f.color]),
      lb,
      mm: ranked.filter((p) => p !== me).map((p) => [p.snake.x / RADIUS, p.snake.y / RADIUS]),
    });
  }
}

function connect(conn, name) {
  const player = { name, snake: null, killer: '', camera: [0, 0] };
  players.set(conn, player);
  conn.on('message', (text) => {
    let m;
    try {
      m = JSON.parse(text);
    } catch {
      return;
    }
    if (!m) return;
    if (m.t === 'join' && !player.snake) spawn(player, m.skin);
    else if (m.t === 'in' && player.snake && Number.isFinite(m.a)) {
      player.snake.target = wrap(m.a);
      player.snake.boost = m.b === true;
    } else if (m.t === 'leave') player.snake = null;
  });
  conn.on('close', () => {
    players.delete(conn);
    if (!players.size) {
      clearInterval(timer);
      timer = null;
      food = [];
    }
  });
  if (!timer) timer = setInterval(tick, TICK_MS);
}

module.exports = { connect };
