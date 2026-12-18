// Mostek: TikTok LIVE (tiktok-live-connector) -> WebSocket -> mod Minecrafta + nakladka (overlay) w przegladarce.
// Uruchom: npm install && npm start   (Node.js 18+)
// Opcjonalnie bez Minecrafta:  TIKTOK_USER=twoj_nick npm start
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { WebSocketServer } from 'ws';
import { TikTokLiveConnection, WebcastEvent } from 'tiktok-live-connector';

const PORT = Number(process.env.PORT || 8765);
const HOST = '127.0.0.1'; // tylko lokalnie - nie wystawiaj do internetu
const ROOT = path.join(path.dirname(fileURLToPath(import.meta.url)), 'overlay');

const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css',
  '.json': 'application/json', '.png': 'image/png', '.gif': 'image/gif', '.webp': 'image/webp',
  '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.svg': 'image/svg+xml',
  '.mp3': 'audio/mpeg', '.ogg': 'audio/ogg', '.wav': 'audio/wav',
  '.mp4': 'video/mp4', '.webm': 'video/webm',
};

// ---- HTTP: serwuje folder overlay/ (z ochrona przed wychodzeniem poza folder) ----
const server = http.createServer((req, res) => {
  try {
    let urlPath = decodeURIComponent(new URL(req.url, 'http://x').pathname);
    if (urlPath === '/') urlPath = '/index.html';
    const file = path.normalize(path.join(ROOT, urlPath));
    if (!file.startsWith(ROOT + path.sep) && file !== ROOT) { res.writeHead(403).end('Forbidden'); return; }
    fs.readFile(file, (err, data) => {
      if (err) { res.writeHead(404).end('Not found'); return; }
      res.writeHead(200, { 'Content-Type': MIME[path.extname(file).toLowerCase()] || 'application/octet-stream', 'Cache-Control': 'no-cache' });
      res.end(data);
    });
  } catch { res.writeHead(400).end('Bad request'); }
});

const wss = new WebSocketServer({ server });
const clients = new Set();
const broadcast = (obj) => {
  const s = JSON.stringify(obj);
  for (const c of clients) if (c.readyState === 1) c.send(s);
};
const status = (message) => { console.log(message); broadcast({ type: 'status', message }); };

// ---- jedno polaczenie z TikTokiem, wspoldzielone przez wszystkich klientow ----
let conn = null;
let currentUser = '';
let connected = false;

const who = (d) => ({
  user: d?.user?.uniqueId ?? d?.uniqueId ?? 'ktos',
  nickname: d?.user?.nickname ?? d?.nickname ?? d?.user?.uniqueId ?? 'ktos',
});

async function start(username) {
  username = username.replace(/^@/, '');
  if (conn && connected && currentUser.toLowerCase() === username.toLowerCase()) {
    status(`Juz polaczono z @${username}`);
    return;
  }
  stop();
  currentUser = username;
  const c = new TikTokLiveConnection(username);
  conn = c;

  c.on(WebcastEvent.CHAT, (d) => broadcast({ type: 'chat', ...who(d), comment: d.comment ?? '' }));
  c.on(WebcastEvent.GIFT, (d) => {
    // Prezenty "combo" (giftType 1) liczymy dopiero na koncu serii, inaczej beda zdublowane.
    if (d.giftType === 1 && !d.repeatEnd) return;
    const count = d.repeatCount ?? 1;
    const diamonds = d.diamondCount ?? d.giftDetails?.diamondCount ?? 0;
    broadcast({
      type: 'gift', ...who(d),
      gift: d.giftName ?? d.giftDetails?.giftName ?? 'Gift',
      count, coins: diamonds * count,
      image: d.giftPictureUrl ?? d.giftDetails?.giftImage?.urlList?.[0] ?? d.giftDetails?.giftImage?.giftPictureUrl ?? '',
    });
  });
  c.on(WebcastEvent.LIKE, (d) => broadcast({ type: 'like', ...who(d), count: d.likeCount ?? 1 }));
  c.on(WebcastEvent.FOLLOW, (d) => broadcast({ type: 'follow', ...who(d) }));
  c.on(WebcastEvent.SHARE, (d) => broadcast({ type: 'share', ...who(d) }));
  c.on(WebcastEvent.DISCONNECTED, () => { connected = false; status('Rozlaczono z TikTok LIVE.'); });
  c.on(WebcastEvent.ERROR, (e) => console.error('Blad TikTok:', e?.message ?? e));

  try {
    const state = await c.connect();
    connected = true;
    status(`Polaczono z live @${username} (room ${state.roomId})`);
  } catch (e) {
    connected = false;
    status(`Nie moge polaczyc z @${username}: ${e?.message ?? e}. Czy to konto jest teraz na zywo?`);
  }
}

function stop() {
  if (conn) { try { conn.disconnect(); } catch {} }
  conn = null; connected = false;
}

wss.on('connection', (ws) => {
  clients.add(ws);
  ws.on('message', (raw) => {
    try {
      const m = JSON.parse(raw.toString());
      if (m.type === 'connect' && m.username) start(String(m.username));
      if (m.type === 'disconnect') stop();
    } catch (e) { console.error('Zly komunikat:', e); }
  });
  ws.on('close', () => clients.delete(ws));
});

server.listen(PORT, HOST, () => {
  console.log(`Mostek: ws://${HOST}:${PORT}   Nakladka: http://${HOST}:${PORT}/`);
  if (process.env.TIKTOK_USER) start(process.env.TIKTOK_USER);
});
