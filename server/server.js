'use strict';
// Self-hosted relay for the Strength Phone mod. Node 22+, no dependencies.
const http = require('http');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');
const websocket = require('./ws');
const slither = require('./slither');
const storage = require('./store');

const env = process.env;
const PORT = Number(env.PORT || 8787);
const HOST = env.HOST || '127.0.0.1'; // keep it behind the HTTPS reverse proxy
const DATA_DIR = env.DATA_DIR || path.join(__dirname, 'data');
const SESSION_URL = env.MOJANG_SESSION_URL || 'https://sessionserver.mojang.com/session/minecraft/hasJoined';
const ALLOWED = new Set((env.ALLOWED_PLAYERS || '').split(',').map((s) => s.trim().toLowerCase()).filter(Boolean));
const ADMINS = new Set((env.ADMIN_PLAYERS || '').split(',').map((s) => s.trim().toLowerCase()).filter(Boolean));
const DAY = 86_400_000;
const SESSION_MS = 30 * DAY;
const MAX_STORAGE = Number(env.MAX_STORAGE_MB || 2048) * 1024 * 1024;

const store = storage.open(DATA_DIR);
const { db } = store;
const sockets = new Map(); // uuid -> WsConnection
const challenges = new Map(); // token -> {serverId, expires}
const groupCalls = new Map(); // callId -> {groupId, members:Set}
const limits = new Map();

class HttpError extends Error {
  constructor(status, message, extra) {
    super(message);
    this.status = status;
    this.extra = extra || {};
  }
}
const fail = (status, message, extra) => {
  throw new HttpError(status, message, extra);
};

function limit(key, max, windowMs) {
  const now = Date.now();
  let entry = limits.get(key);
  if (!entry || now > entry.reset) limits.set(key, (entry = { count: 0, reset: now + windowMs }));
  if (++entry.count > max) {
    const retryAfter = Math.ceil((entry.reset - now) / 1000);
    fail(429, 'Too many requests', { retryAfter });
  }
}

const newId = () => crypto.randomUUID();
const sha256 = (s) => crypto.createHash('sha256').update(s).digest('hex');
const isUuid = (s) => typeof s === 'string' && /^[0-9a-f]{32}$/.test(s);
const isMessageId = (s) => typeof s === 'string' && /^[\w-]{1,64}$/.test(s);
const isText = (s, max) => typeof s === 'string' && s.length > 0 && s.length <= max;
const user = (uuid) => (isUuid(uuid) && Object.hasOwn(db.users, uuid) ? db.users[uuid] : null);
const byName = (name) => Object.values(db.users).find((u) => u.username.toLowerCase() === String(name).toLowerCase());
const online = (uuid) => sockets.has(uuid);
const push = (uuid, event) => sockets.get(uuid)?.send(event);
const pair = (a, b) => [a, b].sort().join(':');
const areFriends = (a, b) => Object.hasOwn(db.friendships, pair(a, b));
const blocked = (a, b) => Object.hasOwn(db.blocks, `${a}:${b}`) || Object.hasOwn(db.blocks, `${b}:${a}`);
// Anyone on this server can be reached by username. Blocking (and Do Not Disturb for calls) still applies.
const canContact = (a, b) => a !== b && !blocked(a, b);
const publicUser = (uuid) => {
  const u = db.users[uuid];
  return { uuid, username: u.username, ed25519Pub: u.ed25519Pub, x25519Pub: u.x25519Pub, online: online(uuid) };
};

// ---------- auth ----------

function challenge(ip) {
  limit('challenge:' + ip, 30, 60_000);
  if (challenges.size > 2000) fail(429, 'Busy', { retryAfter: 60 });
  const nonce = crypto.randomBytes(24).toString('hex');
  const challengeToken = crypto.randomBytes(24).toString('hex');
  // The mod derives the same serverId itself, so a server can never make it sign in to something else.
  const serverId = crypto.createHash('sha1').update('strenthphone-selfhost-v1:' + nonce).digest('hex');
  challenges.set(challengeToken, { serverId, expires: Date.now() + 120_000 });
  return { nonce, serverId, challengeToken };
}

function validKey(b64, type) {
  try {
    const key = crypto.createPublicKey({ key: Buffer.from(b64, 'base64'), format: 'der', type: 'spki' });
    return key.asymmetricKeyType === type ? key : null;
  } catch {
    return null;
  }
}

async function login(body, ip) {
  limit('login:' + ip, 20, 60_000);
  const { username, uuid, serverId, challengeToken, ed25519Pub, x25519Pub, signature } = body;
  if (!/^\w{1,16}$/.test(username || '') || !isUuid(uuid)) fail(400, 'Bad identity');
  const issued = challenges.get(challengeToken);
  challenges.delete(challengeToken);
  if (!issued || issued.expires < Date.now() || issued.serverId !== serverId) fail(401, 'Challenge expired');
  const ed = validKey(ed25519Pub, 'ed25519');
  if (!ed || !validKey(x25519Pub, 'x25519')) fail(400, 'Bad keys');
  const signed = Buffer.from(`strenthphone:${serverId}:${uuid}:${x25519Pub}`);
  if (!crypto.verify(null, signed, ed, Buffer.from(String(signature), 'base64'))) fail(401, 'Bad signature');

  const res = await fetch(`${SESSION_URL}?username=${encodeURIComponent(username)}&serverId=${serverId}`,
    { signal: AbortSignal.timeout(8000) });
  if (res.status !== 200) fail(401, 'Mojang verification failed', { mojangStatus: res.status });
  const profile = await res.json();
  if (String(profile.id).replace(/-/g, '').toLowerCase() !== uuid) fail(401, 'Account mismatch');
  const name = profile.name;
  if (ALLOWED.size && !ALLOWED.has(name.toLowerCase())) fail(403, 'Not on the allow list');

  const previous = user(uuid);
  db.users[uuid] = {
    username: name, ed25519Pub, x25519Pub,
    privacyMode: previous?.privacyMode || 'FRIENDS_ONLY',
    allowFriendRequests: previous?.allowFriendRequests ?? true,
  };
  for (const [hash, s] of Object.entries(db.sessions)) if (s.expiresAt < Date.now()) delete db.sessions[hash];
  const accessToken = crypto.randomBytes(32).toString('base64url');
  const expiresAt = Date.now() + SESSION_MS;
  db.sessions[sha256(accessToken)] = { uuid, expiresAt };
  store.save();
  const { privacyMode, allowFriendRequests } = db.users[uuid];
  return { accessToken, expiresAt, uuid, username: name, privacyMode, allowFriendRequests };
}

function authenticate(token) {
  const session = token ? db.sessions[sha256(token)] : null;
  if (!session || session.expiresAt < Date.now() || !user(session.uuid)) return null;
  if (ALLOWED.size && !ALLOWED.has(db.users[session.uuid].username.toLowerCase())) return null;
  return session.uuid;
}

// ---------- friends ----------

function friends(me) {
  const list = (keys) => keys.filter((id) => user(id));
  const requests = Object.keys(db.requests).map((k) => k.split(':'));
  return {
    friends: list(Object.keys(db.friendships).map((k) => k.split(':'))
      .filter((p) => p.includes(me)).map((p) => (p[0] === me ? p[1] : p[0]))).map(publicUser),
    incomingRequests: list(requests.filter(([, to]) => to === me).map(([from]) => from)).map(publicUser),
    outgoingRequests: list(requests.filter(([from]) => from === me).map(([, to]) => to)).map(publicUser),
    blocked: list(Object.keys(db.blocks).map((k) => k.split(':')).filter(([by]) => by === me).map(([, t]) => t))
      .map(publicUser),
  };
}

function befriend(a, b) {
  delete db.requests[`${a}:${b}`];
  delete db.requests[`${b}:${a}`];
  db.friendships[pair(a, b)] = true;
  push(a, { type: 'FRIEND_ACCEPTED' });
  push(b, { type: 'FRIEND_ACCEPTED' });
}

function unfriend(a, b) {
  delete db.friendships[pair(a, b)];
  delete db.requests[`${a}:${b}`];
  delete db.requests[`${b}:${a}`];
  push(a, { type: 'FRIEND_REMOVED', uuid: b });
  push(b, { type: 'FRIEND_REMOVED', uuid: a });
}

function requestFriend(me, { username }) {
  limit('friend:' + me, 20, 60_000);
  const target = byName(username || '');
  if (!target) fail(404, 'Player has not used this server yet');
  const id = Object.keys(db.users).find((k) => db.users[k] === target);
  if (id === me) fail(400, "That's you");
  if (areFriends(me, id)) return { status: 'FRIEND', username: target.username };
  if (blocked(me, id) || !target.allowFriendRequests) fail(403, 'Player is not accepting requests');
  if (db.requests[`${id}:${me}`]) {
    befriend(me, id);
    return { status: 'FRIEND', username: target.username };
  }
  const existed = Boolean(db.requests[`${me}:${id}`]);
  db.requests[`${me}:${id}`] = true;
  if (!existed) push(id, { type: 'FRIEND_REQUEST' });
  return { status: 'PENDING', username: target.username, _status: existed ? 200 : 201 };
}

// ---------- messages ----------

function envelope(body) {
  const { ephemPub, nonce, ciphertext } = body;
  if (!isText(ephemPub, 200) || !isText(nonce, 64) || !isText(ciphertext, 24_000)) fail(400, 'Bad message');
  return { ephemPub, nonce, ciphertext };
}

function ownedPhotoKey(me, photoKey) {
  if (!photoKey) return null;
  if (db.blobs[photoKey]?.owner !== me) fail(403, 'Unknown attachment');
  return photoKey;
}

function sendMessage(me, body) {
  limit('message:' + me, 40, 30_000);
  const to = body.toUuid;
  if (!user(to) || !canContact(me, to)) fail(403, "Can't send to this player");
  if (!isMessageId(body.id)) fail(400, 'Bad id');
  if (db.messages.some((m) => m.id === body.id)) {
    if (db.messages.some((m) => m.id === body.id && m.from === me && m.to === to)) return { ok: true };
    fail(409, 'Duplicate id');
  }
  const message = {
    id: body.id, from: me, to, ...envelope(body), photoKey: ownedPhotoKey(me, body.photoKey),
    status: 'SENT', createdAt: Date.now(),
  };
  db.messages.push(message);
  if (db.messages.length > 20_000) db.messages.splice(0, db.messages.length - 20_000);
  push(to, {
    type: 'CHAT_MESSAGE',
    message: {
      id: message.id, fromUuid: me, fromUsername: db.users[me].username, toUuid: to, ephemPub: message.ephemPub,
      nonce: message.nonce, ciphertext: message.ciphertext, photoKey: message.photoKey, createdAt: message.createdAt,
    },
  });
  return { ok: true };
}

const clampLimit = (q) => Math.max(1, Math.min(150, Number(q.get('limit')) || 150));

function listMessages(me, q) {
  const since = Number(q.get('since')) || 0;
  const rows = db.messages.filter((m) => (m.to === me || m.from === me) && m.createdAt > since).slice(-clampLimit(q));
  return {
    messages: rows.map((m) => ({
      id: m.id, from_uuid: m.from, to_uuid: m.to, ephem_pub: m.ephemPub, nonce: m.nonce, ciphertext: m.ciphertext,
      photo_key: m.photoKey, status: m.status, created_at: m.createdAt,
    })),
  };
}

function ackMessages(me, { messageIds, status }) {
  if (!Array.isArray(messageIds) || !['DELIVERED', 'READ'].includes(status)) fail(400, 'Bad ack');
  const wanted = new Set(messageIds.slice(0, 200));
  const bySender = new Map();
  for (const m of db.messages) {
    if (m.to !== me || !wanted.has(m.id) || m.status === 'READ') continue;
    m.status = status;
    bySender.set(m.from, [...(bySender.get(m.from) || []), m.id]);
  }
  for (const [sender, ids] of bySender) push(sender, { type: 'MESSAGE_STATUS', messageIds: ids, status });
  return { ok: true };
}

// ---------- groups ----------

const groupOf = (me, id) => {
  const g = Object.hasOwn(db.groups, id) ? db.groups[id] : null;
  if (!g || !g.members.includes(me)) fail(403, 'Not in this group');
  return g;
};
const groupView = (g) => ({ id: g.id, name: g.name, updatedAt: g.updatedAt, members: g.members.map(publicUser) });
const groupChanged = (ids) => ids.forEach((id) => push(id, { type: 'GROUP_UPDATED' }));

function addMembers(me, group, ids) {
  if (!Array.isArray(ids)) fail(400, 'Bad members');
  for (const id of ids.slice(0, 16)) {
    if (user(id) && canContact(me, id) && !group.members.includes(id) && group.members.length < 16) group.members.push(id);
  }
  group.updatedAt = Date.now();
}

function createGroup(me, body) {
  limit('group:' + me, 10, 60_000);
  const group = { id: newId(), name: String(body.name || 'Group Chat').slice(0, 40), members: [me], updatedAt: 0 };
  addMembers(me, group, body.memberUuids);
  if (group.members.length < 2) fail(400, 'Select at least one friend');
  db.groups[group.id] = group;
  groupChanged(group.members);
  return { group: groupView(group) };
}

function sendGroupMessage(me, groupId, body) {
  limit('message:' + me, 40, 30_000);
  const group = groupOf(me, groupId);
  if (!isMessageId(body.id) || !Array.isArray(body.envelopes)) fail(400, 'Bad message');
  if (db.groupMessages.some((m) => m.id === body.id)) return { ok: true };
  const photoKey = ownedPhotoKey(me, body.photoKey);
  if (photoKey && db.blobs[photoKey].groupId !== groupId) fail(403, 'Unknown attachment');
  const createdAt = Date.now();
  for (const item of body.envelopes.slice(0, 16)) {
    if (!group.members.includes(item.toUuid)) continue;
    const row = { id: body.id, groupId, from: me, to: item.toUuid, ...envelope(item), photoKey, createdAt };
    db.groupMessages.push(row);
    if (item.toUuid !== me) push(item.toUuid, { type: 'GROUP_CHAT_MESSAGE', ...groupRow(row) });
  }
  if (db.groupMessages.length > 40_000) db.groupMessages.splice(0, db.groupMessages.length - 40_000);
  return { ok: true };
}

const groupRow = (m) => ({
  id: m.id, groupId: m.groupId, fromUuid: m.from, fromUsername: db.users[m.from]?.username ?? null,
  ephemPub: m.ephemPub, nonce: m.nonce, ciphertext: m.ciphertext, photoKey: m.photoKey, createdAt: m.createdAt,
});

function listGroupMessages(me, q) {
  const since = Number(q.get('since')) || 0;
  return {
    messages: db.groupMessages
      .filter((m) => m.to === me && m.createdAt > since && db.groups[m.groupId]?.members.includes(me))
      .slice(-clampLimit(q)).map(groupRow),
  };
}

// ---------- blobs ----------

function saveBlob(me, bytes, info) {
  const used = Object.values(db.blobs).reduce((sum, b) => sum + b.size, 0);
  if (used + bytes.length > MAX_STORAGE) fail(507, 'Server storage is full');
  const key = crypto.randomBytes(20).toString('hex');
  store.writeBlob(key, bytes);
  db.blobs[key] = { owner: me, size: bytes.length, createdAt: Date.now(), ...info };
  return key;
}

function removeBlob(key) {
  delete db.blobs[key];
  store.deleteBlob(key);
}

function uploadPhoto(me, q, bytes) {
  limit('upload:' + me, 20, 60_000);
  const to = q.get('toUuid');
  const groupId = q.get('groupId');
  if (groupId) groupOf(me, groupId);
  else if (!user(to) || !canContact(me, to)) fail(403, "Can't send to this player");
  if (!bytes.length) fail(400, 'Empty upload');
  return { photoKey: saveBlob(me, bytes, groupId ? { groupId } : { to }) };
}

function downloadPhoto(me, q) {
  const key = q.get('key');
  const blob = Object.hasOwn(db.blobs, key) ? db.blobs[key] : null;
  const allowed = blob && !blob.video
    && (blob.owner === me || blob.to === me || db.groups[blob.groupId]?.members.includes(me));
  if (!allowed) fail(404, 'Not found');
  return store.readBlob(key);
}

// ---------- MineTok ----------

function videoView(me, v) {
  return {
    id: v.id, authorUuid: v.author, authorUsername: db.users[v.author]?.username ?? 'Player', caption: v.caption,
    videoKey: v.key, durationMs: v.durationMs, createdAt: v.createdAt, viewsCount: v.views,
    likesCount: v.likes.length, bookmarksCount: v.bookmarks.length,
    commentsCount: Object.values(db.comments).filter((c) => c.videoId === v.id).length,
    liked: v.likes.includes(me), bookmarked: v.bookmarks.includes(me),
    following: Boolean(db.follows[`${me}:${v.author}`]), isOwner: v.author === me,
  };
}

const videoOf = (id) => (Object.hasOwn(db.videos, id) ? db.videos[id] : fail(404, 'Video not found'));
const visibleVideos = (me) => Object.values(db.videos)
  .filter((v) => !blocked(me, v.author) && (v.reports.length < 3 || v.author === me))
  .sort((a, b) => b.createdAt - a.createdAt);

function feed(me, q) {
  const tab = (q.get('tab') || 'foryou').toLowerCase();
  const search = (q.get('q') || '').toLowerCase();
  let list = visibleVideos(me);
  if (tab === 'following') list = list.filter((v) => db.follows[`${me}:${v.author}`]);
  if (tab === 'friends') list = list.filter((v) => areFriends(me, v.author));
  if (tab === 'bookmarks' || tab === 'saved') list = list.filter((v) => v.bookmarks.includes(me));
  if (search) {
    list = list.filter((v) => `${v.caption} ${db.users[v.author]?.username}`.toLowerCase().includes(search));
  }
  return { videos: list.slice(0, clampLimit(q)).map((v) => videoView(me, v)) };
}

function profile(me, q) {
  const uuid = q.get('uuid') || me;
  if (!user(uuid)) fail(404, 'Unknown player');
  const videos = visibleVideos(me).filter((v) => v.author === uuid);
  const follows = Object.keys(db.follows).map((k) => k.split(':'));
  return {
    uuid, username: db.users[uuid].username, isSelf: uuid === me,
    followersCount: follows.filter(([, t]) => t === uuid).length,
    followingCount: follows.filter(([f]) => f === uuid).length,
    totalLikes: videos.reduce((sum, v) => sum + v.likes.length, 0),
    isFollowing: Boolean(db.follows[`${me}:${uuid}`]),
    videos: videos.map((v) => videoView(me, v)),
  };
}

function uploadVideo(me, q, bytes) {
  limit('video:' + me, 5, 600_000);
  if (bytes.length < 16 || bytes.subarray(0, 4).toString() !== 'MTK1') fail(400, 'Not a MineTok video');
  const v = {
    id: newId(), author: me, caption: (q.get('caption') || '').slice(0, 120),
    durationMs: Math.max(400, Math.min(15_000, Number(q.get('durationMs')) || 1000)),
    createdAt: Date.now(), views: 0, likes: [], bookmarks: [], reports: [],
  };
  v.key = saveBlob(me, bytes, { video: true });
  db.videos[v.id] = v;
  return { video: videoView(me, v) };
}

function toggle(list, me) {
  const at = list.indexOf(me);
  if (at >= 0) list.splice(at, 1);
  else list.push(me);
  return at < 0;
}

function deleteVideo(me, id) {
  const v = videoOf(id);
  if (v.author !== me && !ADMINS.has(db.users[me].username.toLowerCase())) fail(403, 'Not yours');
  removeBlob(v.key);
  delete db.videos[id];
  for (const [cid, c] of Object.entries(db.comments)) if (c.videoId === id) delete db.comments[cid];
  return { ok: true };
}

const commentView = (me, c) => ({
  id: c.id, videoId: c.videoId, authorUuid: c.author, authorUsername: db.users[c.author]?.username ?? 'Player',
  text: c.text, createdAt: c.createdAt,
  canDelete: c.author === me || db.videos[c.videoId]?.author === me || ADMINS.has(db.users[me].username.toLowerCase()),
});

function addComment(me, videoId, { text }) {
  limit('comment:' + me, 10, 60_000);
  videoOf(videoId);
  const clean = String(text || '').trim().slice(0, 200);
  if (!clean) fail(400, 'Empty comment');
  const c = { id: newId(), videoId, author: me, text: clean, createdAt: Date.now() };
  db.comments[c.id] = c;
  return { comment: commentView(me, c) };
}

// ---------- calls ----------

function turnCredentials(me) {
  limit('turn:' + me, 20, 60_000);
  if (!env.TURN_HOST || !env.TURN_SECRET) fail(503, 'Calls are not set up on this server');
  const ttl = 3600;
  const username = `${Math.floor(Date.now() / 1000) + ttl}:${me}`;
  const credential = crypto.createHmac('sha1', env.TURN_SECRET).update(username).digest('base64');
  const urls = [`turn:${env.TURN_HOST}:${env.TURN_PORT || 3478}?transport=udp`];
  if (env.TURN_TLS_PORT) urls.push(`turns:${env.TURN_HOST}:${env.TURN_TLS_PORT}?transport=tcp`);
  return { iceServers: [{ urls, username, credential }], ttl };
}

// ---------- WebSocket relay ----------

const CALL = ['CALL_OFFER', 'CALL_ACCEPT', 'CALL_DECLINE', 'CALL_END', 'CALL_TURN_ALLOC'];
const TTT = ['TTT_INVITE', 'TTT_ACCEPT', 'TTT_DECLINE', 'TTT_MOVE', 'TTT_REMATCH', 'TTT_LEAVE'];

function onFrame(me, conn, text) {
  if (text === 'ping') return conn.send('pong');
  const f = JSON.parse(text);
  limit('ws:' + me, 600, 10_000);
  // Sender identity always comes from the session, never from the frame.
  const out = { ...f, fromUuid: me, fromUsername: db.users[me].username };
  delete out.toUuid;
  delete out.toUuids;

  if (f.type === 'RANDOM_AUDIO') {
    // Forwarded with nothing about the sender, so random chat stays anonymous.
    const room = randomSeats.get(me)?.room;
    if (!room || room.closed || !Array.isArray(f.a) || f.a.length > 10) return;
    if (!f.a.every((x) => typeof x === 'string' && x.length <= 600)) return;
    push(room.ids.find((id) => id !== me), { type: 'RANDOM_AUDIO', a: f.a });
    return;
  }

  if (f.type === 'PHONE_STATE') {
    if (!Array.isArray(f.toUuids)) return;
    for (const to of f.toUuids.slice(0, 24)) if (user(to) && !blocked(me, to)) push(to, out);
  } else if (CALL.includes(f.type)) {
    const to = f.toUuid;
    if (!user(to) || !canContact(me, to)) return;
    const refuse = (reason) => conn.send({ type: 'CALL_DECLINE', callId: f.callId, fromUuid: to, reason });
    if (f.type === 'CALL_OFFER') {
      limit('call:' + me, 10, 60_000);
      if (!online(to)) return refuse('OFFLINE');
      if (db.users[to].privacyMode === 'DND') return refuse('DND');
    }
    push(to, out);
    if (f.type === 'CALL_OFFER') conn.send({ type: 'CALL_RINGING', callId: f.callId });
  } else if (TTT.includes(f.type)) {
    const to = f.toUuid;
    if (!user(to) || !canContact(me, to)) return;
    if (f.type === 'TTT_INVITE') {
      const reason = !online(to) ? 'OFFLINE' : db.users[to].privacyMode === 'DND' ? 'DND' : null;
      if (reason) return conn.send({ type: 'TTT_DECLINE', inviteId: f.inviteId, fromUuid: to, reason });
    }
    push(to, out);
  } else if (String(f.type).startsWith('GROUP_CALL_')) {
    groupFrame(me, f, out);
  }
}

function groupFrame(me, f, out) {
  const group = groupOf(me, f.groupId);
  const others = group.members.filter((id) => id !== me && !blocked(me, id));
  let call = groupCalls.get(f.callId);
  if (call && call.groupId !== f.groupId) return;
  if (f.type === 'GROUP_CALL_OFFER') {
    others.filter((id) => db.users[id].privacyMode !== 'DND').forEach((id) => push(id, out));
  } else if (f.type === 'GROUP_CALL_JOIN') {
    if (!call) groupCalls.set(f.callId, (call = { groupId: f.groupId, members: new Set() }));
    for (const id of call.members) {
      if (id === me || !others.includes(id)) continue;
      push(id, out);
      push(me, { ...out, fromUuid: id, fromUsername: db.users[id].username });
    }
    call.members.add(me);
  } else if (f.type === 'GROUP_CALL_LEAVE') {
    leaveCall(me, f.callId);
  } else if (f.type === 'GROUP_CALL_TURN_ALLOC') {
    if (f.toUuid) {
      if (others.includes(f.toUuid)) push(f.toUuid, out);
    } else {
      others.filter((id) => call?.members.has(id)).forEach((id) => push(id, out));
    }
  }
}

function leaveCall(me, callId) {
  const call = groupCalls.get(callId);
  if (!call || !call.members.delete(me)) return;
  const event = { type: 'GROUP_CALL_LEAVE', groupId: call.groupId, callId, fromUuid: me };
  call.members.forEach((id) => push(id, event));
  if (!call.members.size) groupCalls.delete(callId);
}

// ---------- HTTP ----------

const ID = '([\\w-]{1,64})';
const routes = [];
const route = (method, pattern, handler, maxBody = 64 * 1024, raw = false) =>
  routes.push({ method, regex: new RegExp(`^${pattern}$`), handler, maxBody, raw });

route('GET', '/v1/auth/me', (c) => publicMe(c.me));
route('PATCH', '/v1/auth/me', (c) => {
  if (['DND', 'FRIENDS_ONLY'].includes(c.body.privacyMode)) db.users[c.me].privacyMode = c.body.privacyMode;
  if (typeof c.body.allowFriendRequests === 'boolean') db.users[c.me].allowFriendRequests = c.body.allowFriendRequests;
  return publicMe(c.me);
});
const publicMe = (me) => ({
  ...publicUser(me), privacyMode: db.users[me].privacyMode, allowFriendRequests: db.users[me].allowFriendRequests,
});
route('GET', '/v1/users/lookup', (c) => {
  limit('lookup:' + c.me, 60, 60_000);
  const target = c.q.get('uuid') || Object.keys(db.users)
    .find((id) => db.users[id].username.toLowerCase() === String(c.q.get('username')).toLowerCase());
  if (!user(target) || blocked(c.me, target)) fail(404, 'Unknown player');
  return publicUser(target);
});

route('GET', '/v1/friends', (c) => friends(c.me));
route('POST', '/v1/friends/request', (c) => requestFriend(c.me, c.body));
route('POST', '/v1/friends/respond', (c) => {
  const { targetUuid, accept } = c.body;
  if (!db.requests[`${targetUuid}:${c.me}`]) fail(404, 'No such request');
  if (accept === true) befriend(c.me, targetUuid);
  else {
    delete db.requests[`${targetUuid}:${c.me}`];
    push(targetUuid, { type: 'FRIEND_DECLINED' });
  }
  return { ok: true };
});
route('POST', '/v1/friends/block', (c) => {
  const id = c.body.targetUuid || Object.keys(db.users)
    .find((k) => db.users[k].username.toLowerCase() === String(c.body.username).toLowerCase());
  if (!user(id) || id === c.me) fail(404, 'Unknown player');
  unfriend(c.me, id);
  db.blocks[`${c.me}:${id}`] = true;
  return { ok: true };
});
route('DELETE', `/v1/friends/block/${ID}`, (c) => {
  delete db.blocks[`${c.me}:${c.params[0]}`];
  push(c.me, { type: 'FRIENDS_CHANGED' });
  return { ok: true };
});
route('DELETE', `/v1/friends/${ID}`, (c) => {
  if (!user(c.params[0])) fail(404, 'Unknown player');
  unfriend(c.me, c.params[0]);
  return { ok: true };
});

route('POST', '/v1/messages/send', (c) => sendMessage(c.me, c.body));
route('GET', '/v1/messages', (c) => listMessages(c.me, c.q));
route('POST', '/v1/messages/ack', (c) => ackMessages(c.me, c.body));

route('PUT', '/v1/photos/upload', (c) => uploadPhoto(c.me, c.q, c.body), 3_600_000, true);
route('GET', '/v1/photos/blob', (c) => downloadPhoto(c.me, c.q));
// Kept until it expires: the sender's other devices and group members may still need it.
route('POST', '/v1/photos/ack', () => ({ ok: true }));

route('GET', '/v1/groups', (c) => ({
  groups: Object.values(db.groups).filter((g) => g.members.includes(c.me)).map(groupView),
}));
route('POST', '/v1/groups', (c) => createGroup(c.me, c.body));
route('GET', '/v1/groups/messages', (c) => listGroupMessages(c.me, c.q));
route('POST', `/v1/groups/${ID}/members`, (c) => {
  const group = groupOf(c.me, c.params[0]);
  addMembers(c.me, group, c.body.memberUuids);
  groupChanged(group.members);
  return { group: groupView(group) };
});
route('DELETE', `/v1/groups/${ID}/leave`, (c) => {
  const group = groupOf(c.me, c.params[0]);
  group.members = group.members.filter((id) => id !== c.me);
  group.updatedAt = Date.now();
  if (!group.members.length) delete db.groups[group.id];
  groupChanged(group.members);
  return { ok: true };
});
route('POST', `/v1/groups/${ID}/messages/send`, (c) => sendGroupMessage(c.me, c.params[0], c.body), 512 * 1024);

route('GET', '/v1/minetok/feed', (c) => feed(c.me, c.q));
route('GET', '/v1/minetok/profile', (c) => profile(c.me, c.q));
route('PUT', '/v1/minetok/videos/upload', (c) => uploadVideo(c.me, c.q, c.body), 3_450_000, true);
route('GET', '/v1/minetok/videos/blob', (c) => {
  const key = c.q.get('key');
  if (!Object.hasOwn(db.blobs, key) || !db.blobs[key].video) fail(404, 'Not found');
  return store.readBlob(key);
});
route('POST', `/v1/minetok/videos/${ID}/view`, (c) => ({ views: ++videoOf(c.params[0]).views }));
route('POST', `/v1/minetok/videos/${ID}/like`, (c) => {
  const v = videoOf(c.params[0]);
  return { liked: toggle(v.likes, c.me), likesCount: v.likes.length };
});
route('POST', `/v1/minetok/videos/${ID}/bookmark`, (c) => {
  const v = videoOf(c.params[0]);
  return { bookmarked: toggle(v.bookmarks, c.me), bookmarksCount: v.bookmarks.length };
});
route('POST', `/v1/minetok/videos/${ID}/report`, (c) => {
  const v = videoOf(c.params[0]);
  if (!v.reports.includes(c.me)) v.reports.push(c.me);
  console.log(`Report: video ${v.id} by ${db.users[v.author]?.username} from ${db.users[c.me].username}`);
  return { ok: true };
});
route('DELETE', `/v1/minetok/videos/${ID}`, (c) => deleteVideo(c.me, c.params[0]));
route('GET', `/v1/minetok/videos/${ID}/comments`, (c) => ({
  comments: Object.values(db.comments).filter((x) => x.videoId === c.params[0] && !blocked(c.me, x.author))
    .slice(-100).map((x) => commentView(c.me, x)),
}));
route('POST', `/v1/minetok/videos/${ID}/comments`, (c) => addComment(c.me, c.params[0], c.body));
route('DELETE', `/v1/minetok/comments/${ID}`, (c) => {
  const comment = Object.hasOwn(db.comments, c.params[0]) ? db.comments[c.params[0]] : fail(404, 'Not found');
  if (!commentView(c.me, comment).canDelete) fail(403, 'Not yours');
  delete db.comments[comment.id];
  return { ok: true };
});
route('POST', `/v1/minetok/users/${ID}/follow`, (c) => {
  const target = c.params[0];
  if (!user(target) || target === c.me) fail(400, 'Cannot follow');
  const key = `${c.me}:${target}`;
  const following = !db.follows[key];
  if (following) db.follows[key] = true;
  else delete db.follows[key];
  return { following, followersCount: Object.keys(db.follows).filter((k) => k.endsWith(':' + target)).length };
});

route('POST', '/v1/calls/turn-credentials', (c) => turnCredentials(c.me));

// ---------- Find My ----------

// Held in memory only: positions are never written to disk.
const locations = new Map(); // uuid -> {world, dimension, x, y, z, at}

function findMy(me, q) {
  const world = String(q.get('world') || '').slice(0, 64);
  const now = Date.now();
  const [x, y, z] = ['x', 'y', 'z'].map((k) => Math.round(Number(q.get(k))));
  if (q.get('share') === '1' && world && [x, y, z].every(Number.isFinite)) {
    locations.set(me, { world, dimension: String(q.get('dimension') || '').slice(0, 80), x, y, z, at: now });
  } else {
    locations.delete(me);
  }
  const players = [];
  for (const [id, l] of locations) {
    if (now - l.at > 15_000 || !user(id)) locations.delete(id);
    else if (id !== me && world && l.world === world && !blocked(me, id)) {
      players.push({ uuid: id, username: db.users[id].username, dimension: l.dimension, x: l.x, y: l.y, z: l.z });
    }
  }
  return { players };
}

function reportUser(me, id) {
  limit('report:' + me, 5, 600_000);
  if (!user(id) || id === me) fail(404, 'Unknown player');
  console.log(`Report: player ${db.users[id].username} from ${db.users[me].username}`);
  return { ok: true };
}

// ---------- random chat ----------

const randomSeats = new Map(); // uuid -> {room, seen}
const randomBans = new Map(); // uuid -> {by: Set, until}

function leaveRandom(me) {
  const seat = randomSeats.get(me);
  randomSeats.delete(me);
  const room = seat?.room;
  if (room) room.closed = true;
}

function random(me, q) {
  const action = q.get('action');
  const now = Date.now();
  for (const [id, seat] of randomSeats) if (now - seat.seen > 10_000) leaveRandom(id);
  if ((randomBans.get(me)?.until || 0) > now) return { state: 'banned' };
  if (action === 'leave') {
    leaveRandom(me);
    return { state: 'idle' };
  }
  if (action === 'next') {
    limit('randomnext:' + me, 20, 60_000);
    leaveRandom(me);
  }
  let seat = randomSeats.get(me);
  if (!seat) {
    if (action !== 'join' && action !== 'next') return { state: 'idle' };
    seat = { room: null, seen: now, since: now };
    randomSeats.set(me, seat);
  }
  seat.seen = now;
  if (!seat.room) {
    for (const [id, other] of randomSeats) {
      if (id === me || other.room || blocked(me, id)) continue;
      const room = { ids: [me, id], messages: [], revealed: new Set(), closed: false };
      seat.room = room;
      other.room = room;
      break;
    }
  }
  const room = seat.room;
  if (!room) return { state: 'searching' };
  const stranger = room.ids.find((id) => id !== me);
  if (action === 'say' && !room.closed) {
    limit('randomsay:' + me, 20, 30_000);
    const text = String(q.get('text') || '').trim().slice(0, 200);
    if (text) room.messages.push({ from: me, text });
    if (room.messages.length > 100) room.messages.shift();
  }
  if (action === 'reveal') room.revealed.add(me);
  if (action === 'report') {
    limit('report:' + me, 5, 600_000);
    const record = randomBans.get(stranger) || { by: new Set(), until: 0 };
    record.by.add(me);
    if (record.by.size >= 3) record.until = now + DAY;
    randomBans.set(stranger, record);
    console.log(`Report: random chat ${db.users[stranger]?.username} from ${db.users[me].username}: `
      + JSON.stringify(room.messages.slice(-10).map((m) => [db.users[m.from]?.username, m.text])));
    leaveRandom(me);
    return { state: 'idle' };
  }
  return {
    state: room.closed ? 'left' : 'chatting',
    messages: room.messages.map((m) => ({ you: m.from === me, text: m.text })),
    youRevealed: room.revealed.has(me),
    strangerName: room.revealed.has(stranger) ? db.users[stranger]?.username : null,
  };
}

route('GET', '/v1/findmy', (c) => findMy(c.me, c.q));
route('POST', `/v1/users/${ID}/report`, (c) => reportUser(c.me, c.params[0]));
route('GET', '/v1/random', (c) => random(c.me, c.q));

function readBody(req, max) {
  return new Promise((resolve, reject) => {
    const parts = [];
    let size = 0;
    req.on('data', (d) => {
      size += d.length;
      // Keep draining so the client can still read the 413.
      if (size <= max) parts.push(d);
    });
    req.on('end', () => (size > max ? reject(new HttpError(413, 'Too large')) : resolve(Buffer.concat(parts))));
    req.on('error', reject);
  });
}

function json(buffer) {
  if (!buffer.length) return {};
  let value;
  try {
    value = JSON.parse(buffer.toString('utf8'));
  } catch {
    fail(400, 'Bad JSON');
  }
  return value && typeof value === 'object' ? value : fail(400, 'Bad JSON');
}

const clientIp = (req) => (env.TRUST_PROXY === '1' && String(req.headers['x-forwarded-for'] || '').split(',').pop().trim())
  || req.socket.remoteAddress;
const bearer = (req) => /^Bearer (\S+)$/.exec(req.headers.authorization || '')?.[1];

async function handle(req) {
  const url = new URL(req.url, 'http://localhost');
  if (req.method === 'GET' && url.pathname === '/health') return { ok: true };
  if (req.method === 'GET' && url.pathname === '/v1/auth/challenge') return challenge(clientIp(req));
  if (req.method === 'POST' && url.pathname === '/v1/auth/mojang') {
    return login(json(await readBody(req, 16 * 1024)), clientIp(req));
  }
  for (const r of routes) {
    const match = r.method === req.method && r.regex.exec(url.pathname);
    if (!match) continue;
    const me = authenticate(bearer(req));
    if (!me) fail(401, 'Sign in again');
    limit('http:' + me, 300, 60_000);
    const data = await readBody(req, r.maxBody);
    const result = r.handler({ me, q: url.searchParams, params: match.slice(1), body: r.raw ? data : json(data) });
    if (req.method !== 'GET') store.save();
    return result;
  }
  return fail(404, 'Not found');
}

const server = http.createServer(async (req, res) => {
  let status = 200;
  let result;
  try {
    result = await handle(req);
    if (result?._status) ({ _status: status, ...result } = result);
  } catch (error) {
    status = error.status || 500;
    if (status === 500) console.error(error);
    result = { error: status === 500 ? 'Server error' : error.message, ...error.extra };
    if (error.extra?.retryAfter) res.setHeader('Retry-After', String(error.extra.retryAfter));
  }
  const bytes = Buffer.isBuffer(result) ? result : Buffer.from(JSON.stringify(result));
  res.writeHead(status, {
    'Content-Type': Buffer.isBuffer(result) ? 'application/octet-stream' : 'application/json',
    'Content-Length': bytes.length,
  });
  res.end(bytes);
});

server.on('upgrade', (req, socket) => {
  socket.on('error', () => socket.destroy());
  const url = new URL(req.url, 'http://localhost');
  const me = authenticate(url.searchParams.get('token') || bearer(req));
  const refuse = (line) => socket.end(`HTTP/1.1 ${line}\r\nConnection: close\r\n\r\n`);
  if (!me) return refuse('401 Unauthorized');
  if (url.pathname === '/v1/slither/ws') {
    const conn = websocket.accept(req, socket);
    if (conn) slither.connect(conn, db.users[me].username);
    return;
  }
  if (url.pathname !== '/v1/ws') return refuse('404 Not Found');
  const conn = websocket.accept(req, socket);
  if (!conn) return;
  sockets.get(me)?.close(1000);
  sockets.set(me, conn);
  const tellFriends = () => friends(me).friends.forEach((f) => push(f.uuid, { type: 'FRIENDS_CHANGED' }));
  conn.on('message', (text) => {
    try {
      onFrame(me, conn, text);
    } catch (error) {
      if (!error.status && !(error instanceof SyntaxError)) console.error(error);
    }
  });
  conn.on('close', () => {
    if (sockets.get(me) !== conn) return;
    sockets.delete(me);
    for (const callId of groupCalls.keys()) leaveCall(me, callId);
    tellFriends();
  });
  tellFriends();
});

// Photos, voice notes and offline messages are kept for 30 days.
function cleanup() {
  const now = Date.now();
  const old = now - 30 * DAY;
  for (const [key, blob] of Object.entries(db.blobs)) if (!blob.video && blob.createdAt < old) removeBlob(key);
  db.messages = db.messages.filter((m) => m.createdAt > old);
  db.groupMessages = db.groupMessages.filter((m) => m.createdAt > old);
  for (const [token, c] of challenges) if (c.expires < now) challenges.delete(token);
  for (const [key, l] of limits) if (l.reset < now) limits.delete(key);
  store.save();
}

setInterval(cleanup, 60_000).unref();
// The mod pings every 30s; anything silent for 100s is gone.
setInterval(() => {
  for (const conn of sockets.values()) if (Date.now() - conn.lastSeen > 100_000) conn.destroy();
}, 20_000).unref();

for (const signal of ['SIGINT', 'SIGTERM']) {
  process.on(signal, () => {
    store.flush();
    process.exit(0);
  });
}

server.listen(PORT, HOST, () => {
  console.log(`Zeb Phone relay on ${HOST}:${server.address().port}, data in ${DATA_DIR}`);
  if (!ALLOWED.size) console.log('ALLOWED_PLAYERS is empty: any Minecraft account can sign in.');
  if (!env.TURN_HOST || !env.TURN_SECRET) console.log('TURN_HOST/TURN_SECRET not set: calls are disabled.');
});
