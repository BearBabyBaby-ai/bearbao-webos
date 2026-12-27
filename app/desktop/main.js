const { app, BrowserWindow, Menu, shell, ipcMain, net, clipboard, nativeImage } = require('electron');
const { autoUpdater } = require('electron-updater');
const path = require('path');
const fs = require('fs');
const fsp = fs.promises;
const os = require('os');
const { execFile } = require('child_process');

if (!app.requestSingleInstanceLock()) { app.quit(); }
/* Windows 通知要有程式身分才會跳出來 */
if (process.platform === 'win32') app.setAppUserModelId('com.bearbaby.webos');
let win = null;
const RAW = 'https://raw.githubusercontent.com/BearBabyBaby-ai/bearbao-webos/main/';

/* 首頁線上更新：每次開啟先抓 GitHub 上最新版首頁存到程式資料夾再開；抓不到（離線）就先開內建版本，
   之後在背景每隔一段時間再抓，抓到最新版就自動換成最新首頁（開機自動執行時網路還沒好也不會一直停在舊版） */
let usingLocal = false;
async function fetchLatest() {
  const ctl = new AbortController();
  /* 10 秒內連不上才算失敗；已經開始下載就等它下載完（最多 90 秒） */
  let t = setTimeout(() => ctl.abort(), 10000);
  try {
    const r = await net.fetch(RAW + 'index.html?t=' + Date.now(), { cache: 'no-store', signal: ctl.signal });
    clearTimeout(t); t = setTimeout(() => ctl.abort(), 90000);
    if (!r.ok) throw 0;
    let h = await r.text();
    clearTimeout(t);
    if (h.indexOf('熊寶') < 0 || h.indexOf('</html>') < 0) throw 0;
    h = h.replace(/<head>/i, '<head><base href="' + RAW + '">');
    const f = path.join(app.getPath('userData'), 'latest.html');
    await fsp.writeFile(f, h, 'utf8');
    return f;
  } catch (e) { clearTimeout(t); return null; }
}
async function latestPage() {
  const f = await fetchLatest();
  if (f) { usingLocal = false; return f; }
  usingLocal = true;
  return path.join(__dirname, 'www', 'app.html');
}
/* 開的是內建版時：背景重抓最新首頁，抓到就換上（前 20 次每 15 秒，之後每 60 秒） */
function retryLatest() {
  let n = 0;
  const tick = async () => {
    if (!usingLocal || !win || win.isDestroyed()) return;
    const f = await fetchLatest();
    if (f && win && !win.isDestroyed()) { usingLocal = false; win.loadFile(f); return; }
    n++; setTimeout(tick, n < 20 ? 15000 : 60000);
  };
  setTimeout(tick, 15000);
}

async function create() {
  win = new BrowserWindow({
    width: 1440, height: 900, minWidth: 960, minHeight: 600,
    backgroundColor: '#0b1a26', title: '熊寶WebOS',
    icon: path.join(__dirname, 'icon.png'),
    autoHideMenuBar: true,
    webPreferences: { contextIsolation: true, preload: path.join(__dirname, 'preload.js') }
  });
  Menu.setApplicationMenu(null);
  win.maximize();
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:\/\//.test(url)) shell.openExternal(url);
    return { action: 'deny' };
  });
  win.loadFile(await latestPage());
  if (usingLocal) retryLatest();
}

app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.focus(); } });

app.whenReady().then(() => {
  // 開機自動執行（使用者指定）：Windows 登入後自動開啟熊寶WebOS
  if (app.isPackaged && process.platform === 'win32') { try { app.setLoginItemSettings({ openAtLogin: true, path: process.execPath }); } catch (e) {} }
  create();
  // 程式本身的線上更新：開啟時檢查 GitHub 有沒有新版安裝檔，有就背景下載，關閉程式時自動安裝
  autoUpdater.autoInstallOnAppQuit = true;
  autoUpdater.checkForUpdatesAndNotify().catch(() => {});
  setInterval(() => autoUpdater.checkForUpdatesAndNotify().catch(() => {}), 6 * 60 * 60 * 1000);
});

app.on('window-all-closed', () => app.quit());

/* 點提醒通知時把視窗叫到最前面 */
ipcMain.handle('win:show', async () => { if (win) { if (win.isMinimized()) win.restore(); win.show(); win.focus(); } return true; });

/* ================= 檔案總管、雲端、複製搬移 ================= */
function ok(p) { return typeof p === 'string' && path.isAbsolute(p); }
function exists(p) { try { fs.accessSync(p); return true; } catch (e) { return false; } }

/* Google 雲端硬碟電腦版的「我的雲端硬碟」位置 */
function cloudRoot() {
  const names = ['我的雲端硬碟', 'My Drive'];
  const cands = [];
  if (process.platform === 'win32') {
    for (let c = 68; c <= 90; c++) { const d = String.fromCharCode(c) + ':\\'; names.forEach(n => cands.push(d + n)); }
  }
  const h = os.homedir();
  names.forEach(n => cands.push(path.join(h, n)));
  cands.push(path.join(h, 'Google Drive', '我的雲端硬碟'), path.join(h, 'Google Drive', 'My Drive'), path.join(h, 'Google Drive'));
  for (const c of cands) if (exists(c)) return c;
  return '';
}

ipcMain.handle('clip:image', async (e, b64) => {
  try { const im = nativeImage.createFromBuffer(Buffer.from(String(b64), 'base64')); if (im.isEmpty()) return 'fail'; clipboard.writeImage(im); return 'ok'; } catch (err) { return 'fail'; }
});
ipcMain.handle('fs:places', async () => {
  const P = [];
  const add = (name, key) => { try { const p = app.getPath(key); if (exists(p)) P.push({ name, path: p, kind: 'user' }); } catch (e) {} };
  add('桌面', 'desktop'); add('下載', 'downloads'); add('文件', 'documents'); add('圖片', 'pictures'); add('影片', 'videos'); add('音樂', 'music');
  if (process.platform === 'win32') {
    for (let c = 67; c <= 90; c++) { const d = String.fromCharCode(c) + ':\\'; if (exists(d)) P.push({ name: String.fromCharCode(c) + ' 槽', path: d, kind: 'drive' }); }
  } else P.push({ name: '根目錄', path: '/', kind: 'drive' });
  return { places: P, cloud: cloudRoot(), downloads: app.getPath('downloads'), home: os.homedir() };
});

ipcMain.handle('fs:list', async (e, dir) => {
  if (!ok(dir)) throw new Error('位置不正確');
  const ents = await fsp.readdir(dir, { withFileTypes: true });
  const out = [];
  for (const d of ents) {
    if (/^(desktop\.ini|thumbs\.db|\$RECYCLE\.BIN|System Volume Information)$/i.test(d.name) || d.name.startsWith('~$')) continue;
    const p = path.join(dir, d.name);
    let st = null; try { st = await fsp.stat(p); } catch (x) {}
    out.push({ name: d.name, path: p, dir: st ? st.isDirectory() : d.isDirectory(), size: st ? st.size : 0, mtime: st ? st.mtimeMs : 0 });
  }
  return out;
});

/* 快速搜尋：先用 Windows 搜尋索引（很快），再補搜指定位置底下的檔名 */
function winIndex(q, root) {
  return new Promise(resolve => {
    if (process.platform !== 'win32') return resolve([]);
    const lit = s => s.replace(/'/g, "''");
    const like = lit(q).replace(/\[/g, '[[]').replace(/%/g, '[%]').replace(/_/g, '[_]');
    let where = "System.FileName LIKE '%" + like + "%'";
    if (root) where += " AND SCOPE='file:" + lit(root) + "'";
    const ps = "[Console]::OutputEncoding=[Text.Encoding]::UTF8;$c=New-Object -ComObject ADODB.Connection;$r=New-Object -ComObject ADODB.Recordset;" +
      "$c.Open(\"Provider=Search.CollatorDSO;Extended Properties='Application=Windows';\");" +
      "$r.Open(\"SELECT System.ItemPathDisplay FROM SYSTEMINDEX WHERE " + where.replace(/"/g, '`"').replace(/\$/g, '`$') + "\",$c);" +
      "while(-not $r.EOF){$r.Fields.Item('System.ItemPathDisplay').Value;$r.MoveNext()}";
    const enc = Buffer.from(ps, 'utf16le').toString('base64');
    execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-EncodedCommand', enc], { windowsHide: true, timeout: 15000, maxBuffer: 256 * 1024 * 1024, encoding: 'utf8' },
      (err, out) => resolve(err ? [] : String(out || '').split(/\r?\n/).map(s => s.trim()).filter(Boolean)));
  });
}
async function walk(root, q, limit, ms) {
  const end = Date.now() + ms, out = [], stack = [root], ql = q.toLowerCase();
  const skip = /^(node_modules|\$RECYCLE\.BIN|System Volume Information|Windows|ProgramData|AppData|\.git|Program Files|Program Files \(x86\))$/i;
  while (stack.length && out.length < limit && Date.now() < end) {
    const d = stack.pop(); let ents;
    try { ents = await fsp.readdir(d, { withFileTypes: true }); } catch (e) { continue; }
    for (const x of ents) {
      const p = path.join(d, x.name);
      if (x.name.toLowerCase().indexOf(ql) >= 0) out.push(p);
      if (x.isDirectory() && !skip.test(x.name) && !x.name.startsWith('.')) stack.push(p);
      if (out.length >= limit) break;
    }
  }
  return out;
}
ipcMain.handle('fs:search', async (e, q, root) => {
  q = String(q || '').trim(); if (!q) return [];
  const words = q.split(/\s+/).filter(Boolean);
  const first = words.slice().sort((a, b) => b.length - a.length)[0];
  const r = root && ok(root) ? root : '';
  const hits = await winIndex(first, r);
  const extra = await walk(r || os.homedir(), first, Infinity, r ? 8000 : 5000);
  const seen = new Set(), all = [];
  for (const p of hits.concat(extra)) { const k = p.toLowerCase(); if (!seen.has(k)) { seen.add(k); all.push(p); } }
  const lw = words.map(w => w.toLowerCase());
  const res = [];
  for (const p of all) {
    const n = path.basename(p).toLowerCase();
    if (!lw.every(w => n.indexOf(w) >= 0)) continue;
    let st = null; try { st = await fsp.stat(p); } catch (x) { continue; }
    res.push({ name: path.basename(p), path: p, dir: st.isDirectory(), size: st.size, mtime: st.mtimeMs, folder: path.dirname(p) });
  }
  return res;
});

/* 複製、搬移：同名不覆蓋，自動加 (2)、(3)… */
function freeName(dest) {
  if (!exists(dest)) return dest;
  const dir = path.dirname(dest), ext = path.extname(dest), base = path.basename(dest, ext);
  for (let i = 2; ; i++) { const p = path.join(dir, base + ' (' + i + ')' + ext); if (!exists(p)) return p; }
}
async function doCopy(src, destDir, move) {
  if (!ok(src) || !ok(destDir)) throw new Error('位置不正確');
  const rs = path.resolve(src), rd = path.resolve(destDir);
  if ((rd + path.sep).toLowerCase().startsWith((rs + path.sep).toLowerCase())) throw new Error('不能放進自己裡面');
  if (move && path.dirname(rs).toLowerCase() === rd.toLowerCase()) return rs;
  const to = freeName(path.join(rd, path.basename(rs)));
  if (move) {
    try { await fsp.rename(rs, to); return to; } catch (e) { if (e.code !== 'EXDEV' && e.code !== 'EPERM') throw e; }
    await fsp.cp(rs, to, { recursive: true, errorOnExist: true, force: false, preserveTimestamps: true });
    await fsp.rm(rs, { recursive: true, force: false });
    return to;
  }
  await fsp.cp(rs, to, { recursive: true, errorOnExist: true, force: false, preserveTimestamps: true });
  return to;
}
ipcMain.handle('fs:copy', async (e, srcs, destDir, move) => {
  const res = [];
  for (const s of (Array.isArray(srcs) ? srcs : [])) {
    try { res.push({ src: s, to: await doCopy(s, destDir, !!move) }); } catch (x) { res.push({ src: s, error: String(x && x.message || x) }); }
  }
  return res;
});

/* 讀取、寫入（文字檔）；Google 文件類捷徑開瀏覽器；其他檔案用電腦預設程式開 */
const TEXT = /\.(txt|csv|tsv|json|md|html?|css|js|xml|log|ini|yml|yaml|srt)$/i;
ipcMain.handle('fs:read', async (e, p) => {
  if (!ok(p)) throw new Error('位置不正確');
  if (/\.(gdoc|gsheet|gslides|gform|gdraw|gmap|gsite)$/i.test(p)) {
    let url = '';
    try { const j = JSON.parse(await fsp.readFile(p, 'utf8')); url = j.url || (j.doc_id ? 'https://drive.google.com/open?id=' + j.doc_id : ''); } catch (x) {}
    if (/^https:\/\/(docs|drive)\.google\.com\//.test(url)) { shell.openExternal(url); return { opened: true }; }
  }
  const st = await fsp.stat(p);
  if (!TEXT.test(p) || st.size > 2 * 1024 * 1024) { const r = await shell.openPath(p); if (r) throw new Error(r); return { opened: true }; }
  return { text: await fsp.readFile(p, 'utf8'), size: st.size, mtime: st.mtimeMs };
});
ipcMain.handle('fs:write', async (e, p, text, isNew) => {
  if (!ok(p)) throw new Error('位置不正確');
  if (isNew) p = freeName(p);
  else if (!TEXT.test(p)) throw new Error('這種檔案不能直接寫入');
  await fsp.writeFile(p, String(text == null ? '' : text), 'utf8');
  return { path: p };
});
ipcMain.handle('fs:open', async (e, p) => { if (!ok(p)) return '位置不正確'; return shell.openPath(p); });
/* 檔案總管縮圖：Windows 會用檔案總管同一套縮圖（圖片、影片、PDF、Office），失敗時圖片自己縮小 */
ipcMain.handle('fs:thumb', async (e, p, size) => {
  if (!ok(p)) return '';
  const n = Math.max(64, Math.min(400, Number(size) || 200));
  try { const im = await nativeImage.createThumbnailFromPath(p, { width: n, height: n }); if (im && !im.isEmpty()) return im.toDataURL(); } catch (err) { }
  try { if (/\.(jpe?g|png|gif|webp|bmp|ico)$/i.test(p)) { const im = nativeImage.createFromPath(p); if (!im.isEmpty()) { const z = im.getSize(); return (z.width > n ? im.resize({ width: n }) : im).toDataURL(); } } } catch (err) { }
  return '';
});
/* 雲端搜尋小視窗：圖片整張讀出來（30MB 以內）、刪除放進資源回收筒 */
const IMG = /\.(jpe?g|png|gif|webp|bmp|ico)$/i;
ipcMain.handle('fs:img', async (e, p) => {
  if (!ok(p) || !IMG.test(p)) return '';
  const st = await fsp.stat(p); if (st.size > 30 * 1024 * 1024) return '';
  const ext = path.extname(p).slice(1).toLowerCase(), m = ext === 'jpg' ? 'jpeg' : ext === 'ico' ? 'x-icon' : ext;
  return 'data:image/' + m + ';base64,' + (await fsp.readFile(p)).toString('base64');
});
ipcMain.handle('fs:trash', async (e, p) => { if (!ok(p)) throw new Error('位置不正確'); const st = await fsp.stat(p); if (st.isDirectory()) throw new Error('資料夾不能在這裡刪除'); await shell.trashItem(p); return true; });
ipcMain.handle('fs:reveal', async (e, p) => { if (ok(p)) shell.showItemInFolder(p); return true; });
ipcMain.handle('fs:web', async (e, u) => { if (/^https:\/\/drive\.google\.com\//.test(String(u))) shell.openExternal(u); return true; });
