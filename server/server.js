// xui-sub-server: backend for the 3x-ui subscription app. All state lives in DATA_DIR.
const express = require('express'), Database = require('better-sqlite3'), bcrypt = require('bcryptjs');
const jwt = require('jsonwebtoken'), multer = require('multer'), https = require('https'), http = require('http');
const fs = require('fs'), path = require('path'), crypto = require('crypto');

const DATA = process.env.DATA_DIR || path.join(__dirname, 'data');
fs.mkdirSync(path.join(DATA, 'uploads'), { recursive: true });
// a restored backup waits in restore-pending and is swapped in before the database opens
const pend = path.join(DATA, 'restore-pending');
if (fs.existsSync(pend)) {
  for (const f of ['app.db-wal', 'app.db-shm']) fs.rmSync(path.join(DATA, f), { force: true });
  for (const f of fs.readdirSync(pend)) { fs.rmSync(path.join(DATA, f), { recursive: true, force: true }); fs.renameSync(path.join(pend, f), path.join(DATA, f)); }
  fs.rmSync(pend, { recursive: true, force: true });
}
const secretFile = path.join(DATA, 'jwt.secret');
if (!fs.existsSync(secretFile)) fs.writeFileSync(secretFile, crypto.randomBytes(32).toString('hex'));
const SECRET = fs.readFileSync(secretFile, 'utf8');

const db = new Database(path.join(DATA, 'app.db'));
db.pragma('journal_mode = WAL');
db.exec(`
CREATE TABLE IF NOT EXISTS users(id INTEGER PRIMARY KEY, email TEXT UNIQUE, pass TEXT, role TEXT, client_email TEXT);
CREATE TABLE IF NOT EXISTS settings(k TEXT PRIMARY KEY, v TEXT);
CREATE TABLE IF NOT EXISTS cards(id INTEGER PRIMARY KEY, number TEXT, holder TEXT, note TEXT);
CREATE TABLE IF NOT EXISTS plans(id INTEGER PRIMARY KEY, title TEXT, gb REAL, days INTEGER, price INTEGER);
CREATE TABLE IF NOT EXISTS orders(id INTEGER PRIMARY KEY, user_id INTEGER, plan_id INTEGER, type TEXT,
  status TEXT DEFAULT 'pending', receipt TEXT, created INTEGER, target TEXT);
CREATE TABLE IF NOT EXISTS subs(user_id INTEGER, client_email TEXT, PRIMARY KEY(user_id, client_email));`);
try { db.exec('ALTER TABLE orders ADD COLUMN target TEXT'); } catch {}
db.exec('INSERT OR IGNORE INTO subs SELECT id, client_email FROM users WHERE client_email IS NOT NULL');
try { db.exec('ALTER TABLE users ADD COLUMN must_change INTEGER DEFAULT 0'); } catch {}
// fresh install: a default admin (admin/admin) that MUST change its credentials on first login
if (!db.prepare("SELECT 1 FROM users WHERE role='admin'").get())
  db.prepare("INSERT INTO users(email,pass,role,must_change) VALUES('admin',?,'admin',1)").run(bcrypt.hashSync('admin', 10));
// the panel token is stored encrypted (AES-256-GCM, key derived from jwt.secret)
const KEY = crypto.createHash('sha256').update(SECRET).digest();
const enc = t => { const iv = crypto.randomBytes(12), c = crypto.createCipheriv('aes-256-gcm', KEY, iv), b = Buffer.concat([c.update(t, 'utf8'), c.final()]); return 'e1:' + Buffer.concat([iv, c.getAuthTag(), b]).toString('base64'); };
const dec = t => { if (!t || !t.startsWith('e1:')) return t; const b = Buffer.from(t.slice(3), 'base64'), d = crypto.createDecipheriv('aes-256-gcm', KEY, b.subarray(0, 12)); d.setAuthTag(b.subarray(12, 28)); return Buffer.concat([d.update(b.subarray(28)), d.final()]).toString('utf8'); };
const getS = k => { const v = (db.prepare('SELECT v FROM settings WHERE k=?').get(k) || {}).v; return k === 'panel_token' ? dec(v) : v; };
const setS = (k, v) => db.prepare('INSERT INTO settings(k,v) VALUES(?,?) ON CONFLICT(k) DO UPDATE SET v=excluded.v').run(k, k === 'panel_token' ? enc(v) : v);

// ---- 3x-ui panel client (token auth) ----
function panel(p, method = 'GET', form, json) {
  return new Promise((resolve, reject) => {
    const base = getS('panel_url'), token = getS('panel_token');
    if (!base || !token) return reject(new Error('panel not configured'));
    const u = new URL(base.replace(/\/+$/, '') + p), lib = u.protocol === 'https:' ? https : http;
    const body = json ? JSON.stringify(json) : form ? new URLSearchParams(form).toString() : null;
    const req = lib.request(u, { method, rejectUnauthorized: false, headers: { Authorization: 'Bearer ' + token,
      Accept: 'application/json', ...(body && { 'Content-Type': json ? 'application/json' : 'application/x-www-form-urlencoded', 'Content-Length': Buffer.byteLength(body) }) } },
      r => { let d = ''; r.on('data', c => d += c); r.on('end', () => { try { const j = JSON.parse(d);
        j.success === false ? reject(new Error(j.msg || 'panel error')) : r.statusCode >= 400 ? reject(new Error('bad panel response ' + r.statusCode)) : resolve(j.obj); } catch { reject(new Error('bad panel response ' + r.statusCode)); } }); });
    req.on('error', reject); req.setTimeout(15000, () => req.destroy(new Error('panel timeout')));
    body && req.write(body); req.end();
  });
}
let cache = { t: 0, v: null }; // short cache: fast screens, fewer panel calls
async function allClients(force, ttl = 8000) {
  if (!force && cache.v && Date.now() - cache.t < ttl) return cache.v;
  const out = await loadClients(); cache = { t: Date.now(), v: out }; return out;
}
// online = in the panel's online list, or seen in lastOnline, or traffic moved in the last 25s
const seen = new Map();
const moved = (e, tot, now) => { const p = seen.get(e); if (!p) { seen.set(e, { tot, at: 0 }); return false; } if (tot > p.tot) { p.tot = tot; p.at = now; } return !!p.at && now - p.at < 25000; };
async function onlineEmails() {
  for (const [m, p] of [['POST', '/panel/api/clients/onlines'], ['POST', '/panel/api/inbounds/onlines'], ['GET', '/panel/api/inbounds/onlines']]) {
    try { const r = await panel(p, m); if (Array.isArray(r)) return r; } catch {}
  }
  return [];
}
async function loadClients() {
  const [inbounds, onl, lo] = await Promise.all([panel('/panel/api/inbounds/list'), onlineEmails(), panel('/panel/api/clients/lastOnline', 'POST').catch(() => panel('/panel/api/inbounds/lastOnline', 'POST')).catch(() => null)]);
  const online = new Set(onl || []), out = [], now = Date.now();
  const lastOn = e => { let v = lo && lo[e]; if (!v) return false; if (v < 1e12) v *= 1000; return now - v < 30000; };
  for (const ib of inbounds || []) {
    const stats = Object.fromEntries((ib.clientStats || []).map(s => [s.email, s]));
    for (const c of (typeof ib.settings === 'string' ? JSON.parse(ib.settings || '{}') : (ib.settings || {})).clients || []) {
      const s = stats[c.email] || {}, up = s.up || 0, down = s.down || 0, total = c.totalGB || 0, exp = c.expiryTime || 0;
      const expired = (exp > 0 && exp < now) || (total > 0 && up + down >= total);
      out.push({ inboundId: ib.id, inboundRemark: ib.remark, uuid: c.id || c.password, email: c.email, subId: c.subId, up, down, total,
        expiry: exp, created: c.created_at || 0, enable: c.enable !== false, online: online.has(c.email) || lastOn(c.email) || moved(c.email, up + down, now),
        status: !c.enable ? 'disabled' : expired ? 'expired' : 'active', raw: c });
    }
  }
  return out;
}
// accepts a subscription id, uuid, email, a full config link (vless://...) or a subscription URL
const findClient = (list, input) => {
  const t = String(input || '').trim(); if (!t) return;
  const cands = [t], b64 = x => { try { return Buffer.from(x.replace(/-/g, '+').replace(/_/g, '/'), 'base64').toString('utf8'); } catch { return ''; } };
  const vm = t.match(/^vmess:\/\/([A-Za-z0-9+\/_=-]+)/i), dj = vm ? b64(vm[1]) : '';   // vmess links are base64 JSON
  if (dj) { try { const j = JSON.parse(dj); if (j.id) cands.push(String(j.id)); if (j.ps) cands.push(String(j.ps)); } catch {} }
  const u = (t + ' ' + dj).match(/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i);
  if (u) cands.push(u[0]);
  try { const x = new URL(t), seg = x.pathname.split('/').filter(Boolean).pop();
    if (seg) cands.push(decodeURIComponent(seg)); if (x.username) cands.push(decodeURIComponent(x.username));
    if (x.hash.length > 1) cands.push(decodeURIComponent(x.hash.slice(1))); } catch {}
  for (const k of cands) { const c = list.find(c => c.subId === k || c.email === k || (c.uuid || '').toLowerCase() === k.toLowerCase()); if (c) return c; }
  return cands.slice(1).map(k => list.filter(c => c.email && c.email.length >= 3 && k.includes(c.email)).sort((x, y) => y.email.length - x.email.length)[0]).find(Boolean);
};
const strip = ({ raw, ...c }) => c;

// 3x-ui v3 removed the old client routes: use /panel/api/clients/*, fall back to the old ones on 404
async function modernAdd(c) {
  const inbounds = await panel('/panel/api/inbounds/list');
  const ids = (inbounds || []).map(i => i.id); // one client on ALL inbounds, same subId
  try { await panel('/panel/api/clients/add', 'POST', null, { inboundIds: ids, client: { ...c, tgId: 0, password: crypto.randomBytes(9).toString('base64url') } }); }
  catch (e) {
    if (!/404/.test(e.message)) throw e;
    await panel('/panel/api/inbounds/addClient', 'POST', { id: getS('inbound_id') || 1, settings: JSON.stringify({ clients: [c] }) });
  }
}
async function modernUpdate(cur, c) {
  try {
    const g = await panel('/panel/api/clients/get/' + encodeURIComponent(cur.email));
    await panel('/panel/api/clients/update/' + encodeURIComponent(cur.email), 'POST', null, { ...((g && g.client) || cur.raw), totalGB: c.totalGB, expiryTime: c.expiryTime, enable: true });
  } catch (e) {
    if (!/404/.test(e.message)) throw e;
    await panel('/panel/api/inbounds/updateClient/' + cur.uuid, 'POST', { id: cur.inboundId, settings: JSON.stringify({ clients: [c] }) });
  }
}
const flat = v => typeof v === 'string' ? v.split(/\r?\n/).map(x => x.trim()).filter(Boolean) : Array.isArray(v) ? v.flatMap(flat) : v && typeof v === 'object' ? Object.values(v).flatMap(flat) : [];

// ---- app ----
const { spawn, spawnSync } = require('child_process');
const app = express(); app.disable('x-powered-by'); app.use(express.json({ limit: '100kb' }));
app.use(express.static(path.join(__dirname, 'public'), { maxAge: '1h' }));
app.use((q, s, n) => { s.set({ 'X-Content-Type-Options': 'nosniff', 'X-Frame-Options': 'DENY', 'Referrer-Policy': 'no-referrer' }); n(); });
const hits = new Map(); // simple brute-force protection per IP
const limit = (n, ms) => (q, s, nx) => { const t = Date.now(), a = (hits.get(q.ip) || []).filter(x => t - x < ms); if (a.length >= n) return s.status(429).json({ error: 'too many attempts' }); a.push(t); hits.set(q.ip, a); nx(); };
const upload = multer({ dest: path.join(DATA, 'uploads'), limits: { fileSize: 8e6 }, fileFilter: (q, f, cb) => cb(null, /^image\//.test(f.mimetype)) });
const wrap = f => (q, s, n) => Promise.resolve(f(q, s, n)).catch(e => s.status(502).json({ error: e.message }));
const auth = role => (q, s, n) => { try { q.user = jwt.verify((q.headers.authorization || '').slice(7), SECRET);
  if (role && q.user.role !== role) return s.status(403).json({ error: 'forbidden' }); n(); } catch { s.status(401).json({ error: 'unauthorized' }); } };
const token = u => ({ token: jwt.sign({ id: u.id, role: u.role }, SECRET, { expiresIn: '60d' }), role: u.role, linked: !!u.client_email, mustChange: !!u.must_change });

const digits = x => String(x || '').trim().replace(/[۰-۹]/g, d => '۰۱۲۳۴۵۶۷۸۹'.indexOf(d)).replace(/[٠-٩]/g, d => '٠١٢٣٤٥٦٧٨٩'.indexOf(d));
app.post('/auth/register', limit(10, 600000), (q, s) => {
  const b = q.body || {}, phone = digits(b.phone ?? b.email), pw = String(b.password || '');
  if (!/^0\d{10}$/.test(phone)) return s.status(400).json({ error: 'invalid phone' }); // starts with 0, exactly 11 digits
  if (pw.length < 6) return s.status(400).json({ error: 'short password' });
  try { const r = db.prepare("INSERT INTO users(email,pass,role) VALUES(?,?,'user')").run(phone, bcrypt.hashSync(pw, 10)); s.json(token({ id: r.lastInsertRowid, role: 'user' })); }
  catch { s.status(409).json({ error: 'email exists' }); }
});
app.post('/auth/login', limit(10, 60000), (q, s) => {
  const u = db.prepare('SELECT * FROM users WHERE email=?').get(digits((q.body || {}).email).toLowerCase());
  u && bcrypt.compareSync((q.body || {}).password || '', u.pass) ? s.json(token(u)) : s.status(401).json({ error: 'wrong credentials' });
});

// public-for-logged-in
app.get('/logo', (q, s) => { const f = getS('logo'); f && fs.existsSync(f) ? s.type(getS('logo_type') || 'image/png').sendFile(path.resolve(f)) : s.status(404).end(); });
app.get('/plans', auth(), (q, s) => s.json(db.prepare('SELECT * FROM plans ORDER BY price').all()));
app.get('/cards', auth(), (q, s) => s.json(db.prepare('SELECT * FROM cards').all()));

// admin
const A = (q, s, n) => auth('admin')(q, s, () => {
  const r = db.prepare('SELECT must_change m FROM users WHERE id=?').get(q.user.id);
  r && r.m ? s.status(403).json({ error: 'change password first' }) : n();
});
app.get('/setup/info', (q, s) => s.json({ fresh: !!db.prepare("SELECT 1 FROM users WHERE role='admin' AND must_change=1").get() }));
app.get('/admin/setup', auth('admin'), (q, s) => s.json({
  mustChange: !!db.prepare('SELECT must_change m FROM users WHERE id=?').get(q.user.id).m,
  panelConnected: !!(getS('panel_url') && getS('panel_token')) }));
app.post('/admin/credentials', auth('admin'), (q, s) => {
  const u = String((q.body || {}).username || '').trim().toLowerCase(), p = String((q.body || {}).password || '');
  if (u.length < 3 || /\s/.test(u)) return s.status(400).json({ error: 'invalid username' });
  if (p.length < 4 || p.toLowerCase() === 'admin') return s.status(400).json({ error: 'weak password' });
  try { db.prepare('UPDATE users SET email=?, pass=?, must_change=0 WHERE id=?').run(u, bcrypt.hashSync(p, 10), q.user.id); }
  catch { return s.status(409).json({ error: 'email exists' }); }
  s.json(token({ id: q.user.id, role: 'admin' }));
});
const norm = u => /^https?:\/\//i.test(u.trim()) ? u.trim() : 'http://' + u.trim();
const swap = u => u.startsWith('https://') ? 'http://' + u.slice(8) : 'https://' + u.slice(7);
app.put('/admin/panel', A, wrap(async (q, s) => {
  const t = String(q.body.token || '').trim(), url = norm(String(q.body.url || ''));
  const prev = [getS('panel_url'), getS('panel_token'), getS('inbound_id')];
  setS('panel_token', t); setS('inbound_id', String(q.body.inboundId || 1));
  let err;
  for (const u of [url, swap(url)]) { // tries http and https automatically
    setS('panel_url', u);
    try { const l = await allClients(true); return s.json({ ok: true, clients: l.length, url: u }); }
    catch (e) { err = e; if (/401|403/.test(e.message)) break; }
  }
  setS('panel_url', prev[0] || ''); setS('panel_token', prev[1] || ''); setS('inbound_id', prev[2] || '1'); cache.v = null;
  throw err;
}));
app.get('/admin/clients', A, wrap(async (q, s) => {
  const { filter = 'all', q: term = '' } = q.query; let l = await allClients();
  if (filter === 'online') l = l.filter(c => c.online); else if (filter !== 'all') l = l.filter(c => c.status === filter);
  if (term) l = l.filter(c => (c.email + (c.subId || '')).toLowerCase().includes(term.toLowerCase()));
  s.json(l.map(strip)); }));
app.get('/admin/cards', A, (q, s) => s.json(db.prepare('SELECT * FROM cards').all()));
app.post('/admin/cards', A, (q, s) => { const { number, holder, note } = q.body;
  s.json({ id: db.prepare('INSERT INTO cards(number,holder,note) VALUES(?,?,?)').run(number, holder, note || '').lastInsertRowid }); });
app.delete('/admin/cards/:id', A, (q, s) => { db.prepare('DELETE FROM cards WHERE id=?').run(q.params.id); s.json({ ok: true }); });
app.post('/admin/plans', A, (q, s) => { const { title, gb, days, price } = q.body; // gb=0 unlimited, days=0 no expiry
  s.json({ id: db.prepare('INSERT INTO plans(title,gb,days,price) VALUES(?,?,?,?)').run(title, gb, days, price).lastInsertRowid }); });
app.delete('/admin/plans/:id', A, (q, s) => { db.prepare('DELETE FROM plans WHERE id=?').run(q.params.id); s.json({ ok: true }); });
app.put('/admin/logo', A, upload.single('logo'), (q, s) => {
  if (!q.file) return s.status(400).json({ error: 'no image selected' });
  if (!/^image\/(png|jpe?g|webp|gif)$/.test(q.file.mimetype)) { fs.rmSync(q.file.path, { force: true }); return s.status(400).json({ error: 'logo must be png, jpg, webp or gif' }); }
  setS('logo', q.file.path); setS('logo_type', q.file.mimetype); s.json({ ok: true });
});
app.get('/admin/orders', A, (q, s) => s.json(db.prepare(`SELECT o.*, u.email user_email, p.title, p.gb, p.days, p.price FROM orders o
  JOIN users u ON u.id=o.user_id JOIN plans p ON p.id=o.plan_id ORDER BY o.id DESC`).all()));
app.get('/admin/receipt/:id', A, (q, s) => { const o = db.prepare('SELECT receipt FROM orders WHERE id=?').get(q.params.id);
  o && o.receipt ? s.sendFile(path.resolve(o.receipt)) : s.status(404).end(); });
app.post('/admin/orders/:id/reject', A, (q, s) => { db.prepare("UPDATE orders SET status='rejected' WHERE id=? AND status='pending'").run(q.params.id); s.json({ ok: true }); });
app.post('/admin/orders/:id/approve', A, wrap(async (q, s) => {
  const o = db.prepare("SELECT * FROM orders WHERE id=? AND status='pending'").get(q.params.id);
  if (!o) return s.status(404).json({ error: 'order not found' });
  const p = db.prepare('SELECT * FROM plans WHERE id=?').get(o.plan_id), u = db.prepare('SELECT * FROM users WHERE id=?').get(o.user_id);
  const GB = 1024 ** 3, now = Date.now(), list = await allClients(true), tgt = o.target || u.client_email, cur = tgt && list.find(c => c.email === tgt);
  if (o.type === 'renew') {
    if (!cur) return s.status(400).json({ error: 'user has no linked subscription' });
    const c = { ...cur.raw, enable: true, totalGB: p.gb > 0 ? (cur.total > 0 ? cur.total : 0) + p.gb * GB : 0,
      expiryTime: p.days > 0 ? Math.max(now, cur.expiry) + p.days * 864e5 : 0 };
    await modernUpdate(cur, c);
  } else {
    const email = u.email.replace(/[^a-z0-9]/gi, '_') + '_' + crypto.randomBytes(2).toString('hex');
    const c = { id: crypto.randomUUID(), email, enable: true, flow: '', limitIp: 0, tgId: '', reset: 0, comment: '',
      totalGB: p.gb > 0 ? p.gb * GB : 0, expiryTime: p.days > 0 ? now + p.days * 864e5 : 0, subId: crypto.randomBytes(8).toString('hex') };
    await modernAdd(c);
    db.prepare('UPDATE users SET client_email=? WHERE id=?').run(email, u.id);
    db.prepare('INSERT OR IGNORE INTO subs(user_id,client_email) VALUES(?,?)').run(u.id, email);
  }
  cache.v = null; db.prepare("UPDATE orders SET status='approved' WHERE id=?").run(o.id); s.json({ ok: true }); }));

app.get('/admin/backup', A, (q, s) => {
  db.pragma('wal_checkpoint(TRUNCATE)');
  s.set({ 'Content-Type': 'application/gzip', 'Content-Disposition': `attachment; filename="technovpn-backup-${new Date().toISOString().slice(0, 10)}.tar.gz"` });
  const t = spawn('tar', ['czf', '-', '-C', DATA, '--exclude=./tmp', '--exclude=./restore-pending', '.']);
  t.stdout.pipe(s); t.on('error', () => s.end());
});
const up2 = multer({ dest: path.join(DATA, 'tmp'), limits: { fileSize: 2e9 } });
app.post('/admin/restore', A, up2.single('file'), (q, s) => {
  if (!q.file) return s.status(400).json({ error: 'no file' });
  fs.rmSync(pend, { recursive: true, force: true }); fs.mkdirSync(pend, { recursive: true });
  const r = spawnSync('tar', ['xzf', q.file.path, '-C', pend]); fs.rmSync(q.file.path, { force: true });
  if (r.status !== 0 || !fs.existsSync(path.join(pend, 'app.db'))) { fs.rmSync(pend, { recursive: true, force: true }); return s.status(400).json({ error: 'invalid backup' }); }
  s.json({ ok: true }); setTimeout(() => process.exit(0), 600); // docker restarts the server and the swap happens
});

// user
const U = auth('user');
app.post('/user/link', U, wrap(async (q, s) => { const c = findClient(await allClients(), String(q.body.code || '').trim());
  if (!c) return s.status(404).json({ error: 'subscription not found' });
  db.prepare('UPDATE users SET client_email=? WHERE id=?').run(c.email, q.user.id);
  db.prepare('INSERT OR IGNORE INTO subs(user_id,client_email) VALUES(?,?)').run(q.user.id, c.email); s.json(strip(c)); }));
app.get('/user/links', U, wrap(async (q, s) => {
  const e = String(q.query.email || '');
  if (!db.prepare('SELECT 1 FROM subs WHERE user_id=? AND client_email=?').get(q.user.id, e)) return s.status(404).json({ error: 'subscription not found' });
  let links = [];
  try { links = flat(await panel('/panel/api/clients/links/' + encodeURIComponent(e))); } catch {}
  s.json({ email: e, links });
}));
app.get('/user/qr', auth(), wrap(async (q, s) => {
  const t = String(q.query.t || '');
  if (!t || t.length > 3000) return s.status(400).json({ error: 'bad text' });
  s.type('png').send(await require('qrcode').toBuffer(t, { width: 380, margin: 2 }));
}));
app.get('/user/usage', U, wrap(async (q, s) => { const u = db.prepare('SELECT client_email FROM users WHERE id=?').get(q.user.id);
  const c = u.client_email && (await allClients()).find(x => x.email === u.client_email);
  c ? s.json(strip(c)) : s.status(404).json({ error: 'not linked' }); }));
app.get('/user/subs', U, wrap(async (q, s) => {
  const rows = db.prepare('SELECT client_email e FROM subs WHERE user_id=?').all(q.user.id);
  if (!rows.length) return s.json([]);
  const list = await allClients(false, 2500); // fresher data for live speed
  s.json(rows.map(r => { const c = list.find(x => x.email === r.e); return c ? strip(c) : { email: r.e, missing: true }; })); }));
app.delete('/user/subs/:email', U, (q, s) => {
  db.prepare('DELETE FROM subs WHERE user_id=? AND client_email=?').run(q.user.id, q.params.email);
  const nx = db.prepare('SELECT client_email e FROM subs WHERE user_id=? LIMIT 1').get(q.user.id);
  db.prepare('UPDATE users SET client_email=? WHERE id=?').run(nx ? nx.e : null, q.user.id); s.json({ ok: true }); });
app.post('/user/orders', U, upload.single('receipt'), (q, s) => { const { planId, type } = q.body;
  if (!['buy', 'renew'].includes(type)) return s.status(400).json({ error: 'invalid type' });
  if (type === 'renew' && !db.prepare('SELECT 1 FROM subs WHERE user_id=?').get(q.user.id))
    return s.status(400).json({ error: 'renew needs an existing subscription' });
  s.json({ id: db.prepare('INSERT INTO orders(user_id,plan_id,type,receipt,created,target) VALUES(?,?,?,?,?,?)')
    .run(q.user.id, planId, type, q.file ? q.file.path : null, Date.now(), db.prepare('SELECT 1 FROM subs WHERE user_id=? AND client_email=?').get(q.user.id, q.body.target || '') ? q.body.target : null).lastInsertRowid }); });
app.get('/user/orders', U, (q, s) => s.json(db.prepare('SELECT o.id,o.type,o.status,o.created,p.title FROM orders o JOIN plans p ON p.id=o.plan_id WHERE user_id=? ORDER BY o.id DESC').all(q.user.id)));

app.use((e, q, s, n) => s.status(e.status || 500).json({ error: String((e && e.message) || e) })); // never leak stack traces
app.listen(process.env.PORT || 8080, () => console.log('listening, data in', DATA));
