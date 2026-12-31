// End-to-end: starts the real server on SQLite (or Postgres if TEST_DATABASE_URL is set)
// and walks through sign-up, sync of documents, conflicts, uni settings and access rules.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { startFakeSigarra } from './fake-sigarra.mjs';
import { syncSigarra } from '../sigarra.mjs';

const PORT = 18000 + Math.floor(Math.random() * 1000);
const BASE = `http://127.0.0.1:${PORT}`;
const dir = mkdtempSync(join(tmpdir(), 'pd-'));
let proc;
let fake;

before(async () => {
  fake = await startFakeSigarra({ user: 'up202300001', password: 'pw-123', code: '202300001' });
  const env = { ...process.env, PORT: String(PORT), APP_SECRET: 'x'.repeat(48), SIGNUP_CODE: 'letmein', CRON_SECRET: 'cron-key', SQLITE_PATH: join(dir, 'db.sqlite'), SIGARRA_BASE_URL: fake.base, RENDER_GIT_COMMIT: 'df9fa6d946c8936edc51a6c01154432744a4e4d0' };
  delete env.DATABASE_URL;
  if (process.env.TEST_DATABASE_URL) env.DATABASE_URL = process.env.TEST_DATABASE_URL;
  proc = spawn(process.execPath, ['--disable-warning=ExperimentalWarning', new URL('../server.mjs', import.meta.url).pathname], { env, stdio: ['ignore', 'pipe', 'inherit'] });
  await new Promise((resolve, reject) => {
    proc.stdout.on('data', (d) => { if (String(d).includes('http://localhost')) resolve(); });
    proc.on('exit', (c) => reject(new Error('server exited ' + c)));
  });
});
after(() => { proc?.kill(); fake?.close(); rmSync(dir, { recursive: true, force: true }); });

let cookie = '';
async function call(method, path, body, extra = {}) {
  const res = await fetch(BASE + path, {
    method, redirect: 'manual',
    headers: { ...(body ? { 'content-type': 'application/json' } : {}), ...(cookie ? { cookie } : {}), ...extra },
    body: body ? JSON.stringify(body) : undefined,
  });
  const set = res.headers.get('set-cookie');
  if (set) cookie = set.split(';')[0];
  const text = await res.text();
  let json = null; try { json = JSON.parse(text); } catch {}
  return { status: res.status, json, text, headers: res.headers };
}

test('signed-out visitors are sent to the sign-in page', async () => {
  const r = await call('GET', '/');
  assert.equal(r.status, 302);
  assert.equal(r.headers.get('location'), '/login');
  assert.equal((await call('GET', '/login')).status, 200);
  const csp = r.headers.get('content-security-policy');
  assert.match(csp, /script-src 'self';/, 'scripts only from this site');
  assert.equal((await call('GET', '/api/state')).status, 401);
  assert.deepEqual((await call('GET', '/api/auth')).json, { user: null, needsSetup: true, version: 'df9fa6d' });
  assert.equal((await call('GET', '/api/health')).json.version, 'df9fa6d', 'the deployed commit, to check an update is live');
});

test('sign-up needs the setup code and only works once', async () => {
  assert.equal((await call('POST', '/api/signup', { username: 'bernardo', password: 'long-password-1', code: 'nope' })).status, 403);
  const ok = await call('POST', '/api/signup', { username: 'Bernardo', password: 'long-password-1', code: 'letmein' });
  assert.equal(ok.status, 200);
  assert.match(ok.headers.get('set-cookie'), /HttpOnly; SameSite=Lax/);
  const saved = cookie; cookie = '';
  assert.equal((await call('POST', '/api/signup', { username: 'other', password: 'long-password-2', code: 'letmein' })).status, 403);
  // Once the account exists, the answer is the same whatever the code, so the route can't be used to guess it.
  const guess = await call('POST', '/api/signup', { username: 'other', password: 'long-password-2', code: 'nope' });
  assert.equal(guess.status, 403);
  assert.match(guess.json.error, /already exists/);
  assert.equal((await call('POST', '/api/login', { username: 'bernardo', password: 'wrong-password' })).status, 401);
  assert.equal((await call('POST', '/api/login', { username: 'bernardo', password: 'long-password-1' })).status, 200);
  assert.notEqual(cookie, saved);
  assert.equal((await call('GET', '/')).status, 200);
});

test('only the tutor’s worker may run WebAssembly and reach the model', async () => {
  const get = async (path, etag) => { const r = await call('GET', path, null, etag ? { 'if-none-match': etag } : {}); return { status: r.status, etag: r.headers.get('etag'), policy: r.headers.get('content-security-policy') }; };
  const worker = await get('/js/tutor-worker.js');
  assert.equal(worker.policy, "default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; connect-src 'self' https://huggingface.co https://*.hf.co");
  // From the second visit on the file has not changed, and the browser keeps the policy of this answer.
  assert.deepEqual(await get('/js/tutor-worker.js', worker.etag), { ...worker, status: 304 }, 'the same policy when the file has not changed');
  for (const path of ['/', '/js/tutor.js']) {
    const first = await get(path);
    assert.doesNotMatch(first.policy, /wasm|hf\.co/, path);
    if (first.etag) assert.deepEqual(await get(path, first.etag), { ...first, status: 304 }, path);
  }
});

test('the engine is stored compressed and arrives as WebAssembly', async () => {
  const path = '/vendor/litert-lm-0.21.0/litertlm_wasm_internal.wasm';
  const r = await fetch(BASE + path, { headers: { cookie } }); // fetch unpacks it, like a browser
  assert.deepEqual([r.status, r.headers.get('content-type'), r.headers.get('content-encoding')], [200, 'application/wasm', 'br']);
  assert.match(r.headers.get('cache-control'), /immutable/, 'the version is in the folder name');
  assert.equal(Buffer.from(await r.arrayBuffer()).subarray(0, 4).toString('latin1'), '\0asm');
  assert.equal((await call('GET', path + '.br')).status, 404);
});

test('documents save with versions and reject stale writes', async () => {
  const v1 = await call('PUT', '/api/state/personal-dashboard.v1', { value: '{"events":[1]}', baseVersion: 0 });
  assert.equal(v1.status, 200);
  assert.equal(v1.json.version, 1);
  const v2 = await call('PUT', '/api/state/personal-dashboard.v1', { value: '{"events":[1,2]}', baseVersion: 1 });
  assert.equal(v2.json.version, 2);
  const stale = await call('PUT', '/api/state/personal-dashboard.v1', { value: '{"events":[]}', baseVersion: 1 });
  assert.equal(stale.status, 409);
  assert.equal(stale.json.current.value, '{"events":[1,2]}');
  const all = await call('GET', '/api/state');
  assert.equal(all.json.docs['personal-dashboard.v1'].version, 2);
});

test('cross-site writes and non-JSON bodies are refused', async () => {
  assert.equal((await call('PUT', '/api/state/x', { value: '1', baseVersion: 0 }, { origin: 'https://evil.example' })).status, 403);
  const r = await fetch(BASE + '/api/state/x', { method: 'PUT', headers: { cookie, 'content-type': 'text/plain' }, body: '{"value":"1","baseVersion":0}' });
  assert.equal(r.status, 415);
});

test('uni settings encrypt secrets and the manual timetable syncs', async () => {
  const bad = await call('PUT', '/api/uni/settings', { moodleIcsUrl: 'http://169.254.169.254/latest' });
  assert.equal(bad.status, 400);
  const s = await call('PUT', '/api/uni/settings', {
    moodleIcsUrl: 'https://moodle.up.pt/calendar/export_execute.php?userid=1&authtoken=SECRET',
    sigarraUser: 'up202300001', sigarraPassword: 'pw-123', rememberPassword: true,
    scheduleCsv: 'day,start,end,course,type,room\nMon,08:30,10:30,ES,TP,B208',
  });
  assert.equal(s.status, 200);
  assert.equal(s.json.moodleConfigured, true);
  assert.equal(s.json.passwordRemembered, true);
  assert.ok(!JSON.stringify(s.json).includes('SECRET'));
  assert.ok(!JSON.stringify(s.json).includes('pw-123'));

  const sync = await call('POST', '/api/uni/sync', {});
  assert.equal(sync.status, 200);
  assert.ok(sync.json.data.classes.some((c) => c.source === 'manual'));
  assert.equal(sync.json.data.sources.manual.ok, true);
  // Moodle is unreachable from the test sandbox, so it reports an error but doesn't break the sync
  assert.equal(typeof sync.json.data.sources.moodle.ok, 'boolean');
  // SIGARRA is the fake one (SIGARRA_BASE_URL), signed in with the remembered password
  const d = sync.json.data;
  assert.equal(d.sources.sigarra.ok, true, d.sources.sigarra.error);
  assert.deepEqual(d.sources.sigarra.warnings, []);
  assert.equal(d.sources.sigarra.data, undefined, 'raw copies stay on the server');
  assert.ok(d.classes.some((c) => c.source === 'sigarra' && c.course === 'AMAT'));
  assert.deepEqual(d.exams.map((e) => e.course), ['AMAT', 'FIS']);
  assert.equal(d.profile.name, 'Bernardo Teste');
  assert.equal(d.finance.fees.balance, '-697,00 €');
  assert.equal(d.finance.print_balance, '2,35 €');
  assert.ok(!JSON.stringify(d).includes('pw-123'));

  const js = await call('GET', '/modules/uni/data/uni.js');
  assert.match(js.text, /^window\.UNI_DATA = /);
  assert.equal((await call('POST', '/api/uni/sync', { ifStale: true })).json.skipped, 'fresh');
});

test('a saved SIGARRA password that stops working is deleted, and old data stays', async () => {
  fake.opts.password = 'changed-on-sigarra';
  const logins = () => fake.log.filter((r) => r.key.startsWith('POST')).length;
  const before = logins();
  const r = await call('POST', '/api/uni/sync', {});
  assert.equal(r.status, 200);
  assert.equal(r.json.forgotPassword, true);
  assert.equal(r.json.data.sources.sigarra.ok, false);
  assert.match(r.json.data.sources.sigarra.error, /wrong.*saved password was removed/);
  assert.ok(r.json.data.classes.some((c) => c.source === 'sigarra'), 'last good timetable is kept');
  assert.equal((await call('GET', '/api/uni/settings')).json.passwordRemembered, false);
  const again = await call('POST', '/api/uni/sync', {});
  assert.equal(again.json.sigarraSkipped, true);
  assert.equal(logins(), before + 1, 'the bad password was tried once, not again');
  // Typing the new password works, and removing SIGARRA forgets its data.
  fake.opts.password = 'pw-123';
  assert.equal((await call('POST', '/api/uni/sync', { password: 'pw-123' })).json.data.sources.sigarra.ok, true);
  // A mistyped password saved with "Remember" is removed as soon as SIGARRA turns it down.
  assert.equal((await call('PUT', '/api/uni/settings', { rememberPassword: true, sigarraPassword: 'typo' })).json.passwordRemembered, true);
  const typo = await call('POST', '/api/uni/sync', { password: 'typo' });
  assert.equal(typo.json.forgotPassword, true);
  assert.equal((await call('GET', '/api/uni/settings')).json.passwordRemembered, false);
  // A bot screen (SIGARRA's front door turning the server away) is not a wrong password, so the
  // saved password is kept: retrying it can't lock the account, and the block may clear later.
  await call('PUT', '/api/uni/settings', { rememberPassword: true, sigarraPassword: 'pw-123' });
  assert.equal((await call('GET', '/api/uni/settings')).json.passwordRemembered, true);
  fake.opts.loginReply = 'forbidden';
  const away = await call('POST', '/api/uni/sync', {});
  fake.opts.loginReply = null;
  assert.equal(away.json.forgotPassword, false);
  assert.match(away.json.data.sources.sigarra.error, /refused the request from the server/);
  assert.ok(!/was removed/.test(away.json.data.sources.sigarra.error));
  assert.equal((await call('GET', '/api/uni/settings')).json.passwordRemembered, true, 'a bot screen keeps the password');
  const off = await call('PUT', '/api/uni/settings', { sigarraUser: '' });
  assert.equal(off.status, 200);
  const data = (await call('GET', '/api/uni')).json;
  assert.equal(data.sources.sigarra, undefined);
  assert.ok(!data.classes.some((c) => c.source === 'sigarra'));
  assert.equal(data.profile, null);
});

test('local sync: a key pushes SIGARRA data, no server password, surviving settings changes', async () => {
  assert.equal((await call('POST', '/api/login', { username: 'bernardo', password: 'long-password-1' })).status, 200);
  // Local sync only: no SIGARRA username or password saved on the server (both stay on the device).
  await call('PUT', '/api/uni/settings', { sigarraUser: '', rememberPassword: false });
  const mk = await call('POST', '/api/uni/sync-key', {});
  assert.equal(mk.status, 200);
  assert.match(mk.json.key, /^[\w-]{20,}$/);
  assert.equal(mk.json.user, 'bernardo');
  const key = mk.json.key;
  assert.equal((await call('GET', '/api/uni/settings')).json.localSyncEnabled, true);

  // Build a real SIGARRA payload locally (as tools/local-sync.mjs does), then push it with NO cookie.
  const payload = await syncSigarra({ user: 'up202300001', password: 'pw-123', base: fake.base });
  const push = (k, u, data = payload) => fetch(BASE + '/api/uni/push', {
    method: 'POST', redirect: 'manual',
    headers: { 'content-type': 'application/json', authorization: 'Bearer ' + k },
    body: JSON.stringify({ user: u, data }),
  });
  // A wrong key or a wrong user is refused with the same message.
  assert.equal((await push('not-the-key', 'bernardo')).status, 401);
  assert.equal((await push(key, 'nobody')).status, 401);
  // The real key pushes, and the data shows up for the signed-in user.
  const ok = await push(key, 'bernardo');
  const okj = await ok.json();
  assert.equal(ok.status, 200, okj.error);
  assert.ok(okj.classes >= 1 && okj.exams >= 1);
  let uni = (await call('GET', '/api/uni')).json;
  assert.ok(uni.classes.some((c) => c.source === 'sigarra' && c.course === 'AMAT'));
  assert.deepEqual(uni.exams.map((e) => e.course), ['AMAT', 'FIS']);
  assert.equal(uni.sources.sigarra.ok, true);
  // The push never carried or stored the SIGARRA password.
  assert.equal((await call('GET', '/api/uni/settings')).json.passwordRemembered, false);
  assert.ok(!JSON.stringify(uni).includes('pw-123'));

  // An unrelated settings change must NOT drop locally-pushed data: a sync key keeps SIGARRA connected.
  assert.equal((await call('PUT', '/api/uni/settings', { weeksAhead: 3 })).status, 200);
  uni = (await call('GET', '/api/uni')).json;
  assert.ok(uni.classes.some((c) => c.source === 'sigarra'), 'pushed data survives a settings change');

  // Missing data is a 400; malformed data is accepted without a 500 and never breaks reads.
  const noData = await fetch(BASE + '/api/uni/push', { method: 'POST', redirect: 'manual',
    headers: { 'content-type': 'application/json', authorization: 'Bearer ' + key }, body: JSON.stringify({ user: 'bernardo' }) });
  assert.equal(noData.status, 400);
  assert.equal((await push(key, 'bernardo', { classes: [null], exams: 'x' })).status, 200);
  assert.equal((await call('GET', '/api/uni')).status, 200);

  // Turning off local sync stops the key and lets the data be forgotten on the next change.
  assert.equal((await call('DELETE', '/api/uni/sync-key', {})).status, 200);
  assert.equal((await call('GET', '/api/uni/settings')).json.localSyncEnabled, false);
  assert.equal((await push(key, 'bernardo')).status, 401);
  await call('PUT', '/api/uni/settings', { weeksAhead: 2 });
  uni = (await call('GET', '/api/uni')).json;
  assert.ok(!(uni.classes || []).some((c) => c.source === 'sigarra'), 'after turning off local sync, its data is dropped');
});

test('sign out everywhere ends every session', async () => {
  const first = cookie;
  assert.equal((await call('POST', '/api/login', { username: 'bernardo', password: 'long-password-1' })).status, 200);
  const second = cookie;
  assert.notEqual(first, second);
  assert.equal((await call('POST', '/api/logout-all', {})).status, 200);
  for (const c of [first, second]) {
    cookie = c;
    assert.equal((await call('GET', '/api/state')).status, 401);
  }
  cookie = '';
  assert.equal((await call('POST', '/api/login', { username: 'bernardo', password: 'long-password-1' })).status, 200);
});

test('server files and private data are never served', async () => {
  for (const p of ['/server/server.mjs', '/server/db.mjs', '/modules/uni/sync_uni.py', '/modules/news/server.mjs',
    '/modules/uni/config.json', '/server/data/dashboard.db', '/../etc/passwd', '/%2e%2e/server/db.mjs', '/server/package.json']) {
    const r = await call('GET', p);
    assert.equal(r.status, 404, p);
  }
  assert.equal((await call('GET', '/js/online.js')).status, 200);
  assert.equal((await call('GET', '/modules/uni/panel.js')).status, 200);
  const page = await call('GET', '/index.html');
  assert.match(page.headers.get('content-security-policy'), /default-src 'self'/);
});

test('other sites cannot load anything from here, and a document can have any name', async () => {
  for (const p of ['/index.html', '/js/online.js', '/api/state', '/modules/uni/data/uni.js', '/api/health']) {
    const r = await call('GET', p);
    assert.equal(r.headers.get('cross-origin-resource-policy'), 'same-origin', p);
    assert.equal(r.headers.get('cross-origin-opener-policy'), 'same-origin', p);
  }
  assert.equal((await call('PUT', '/api/state/__proto__', { value: '1', baseVersion: 0 })).status, 200);
  const all = await call('GET', '/api/state');
  assert.ok(Object.hasOwn(all.json.docs, '__proto__'), 'it is listed like any other document');
  assert.equal(all.json.docs['personal-dashboard.v1'].version, 2);
});

test('cron needs its key; sign-out ends the session', async () => {
  assert.equal((await call('POST', '/api/cron', {})).status, 401);
  assert.equal((await call('POST', '/api/cron?key=cron-key', {})).status, 401, 'the key is only accepted in the header');
  assert.equal((await call('POST', '/api/logout', {})).status, 200);
  assert.equal((await call('GET', '/api/state')).status, 401);
});

test('wrong passwords from a stranger do not lock the owner out', async () => {
  cookie = '';
  const login = (password, from) => call('POST', '/api/login', { username: 'bernardo', password }, { 'x-forwarded-for': from });
  for (let i = 0; i < 10; i++) assert.equal((await login('wrong-password', '198.51.100.1')).status, 401);
  assert.equal((await login('wrong-password', '198.51.100.1')).status, 429, 'the stranger is stopped');
  assert.equal((await login('long-password-1', '198.51.100.2')).status, 200, 'the owner still gets in');
});
