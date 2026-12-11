const K = { apps: 'study.apps', last: 'study.last', hub: 'study.hub', status: 'study.status' };
const HUB = new URL('./', location.href).href;
const load = (k, d) => { try { return JSON.parse(localStorage.getItem(k)) ?? d; } catch { return d; } };
const save = (k, v) => localStorage.setItem(k, JSON.stringify(v));
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);
const isApp = () => !!globalThis.Capacitor?.isNativePlatform?.();
const $ = s => document.querySelector(s);

const DEFAULT = [{ url: new URL('/greek-trainer/', location.origin).href, name: 'Ελληνικά', icon: new URL('/greek-trainer/icons/icon-192.png', location.origin).href }];

localStorage.setItem(K.hub, HUB);
let apps = load(K.apps, null);
if (!Array.isArray(apps)) { apps = DEFAULT; save(K.apps, apps); }
let editing = false;

function launch() {
  const home = new URLSearchParams(location.search).has('home');
  const first = !sessionStorage.getItem('hub.started');
  sessionStorage.setItem('hub.started', '1');
  if (home || !first || !isApp()) return false;
  const last = localStorage.getItem(K.last) || apps[0]?.url;
  if (!last || !apps.some(a => a.url === last)) return false;
  location.replace(last);
  return true;
}

const sameDay = (a, b) => a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();

function statusHtml(url) {
  const s = load(K.status, {})[url];
  if (!s || !s.at) return '';
  const at = new Date(s.at), now = new Date(), y = new Date(); y.setDate(y.getDate() - 1);
  const today = sameDay(at, now), parts = [];
  if (today && s.goal) parts.push(s.done >= s.goal ? `<span class="ok">норма ✓ ${s.done}</span>` : `сегодня ${s.done}/${s.goal}`);
  else if (s.goal) parts.push('сегодня ещё не занимался');
  if ((today || sameDay(at, y)) && s.streak) parts.push(`🔥 ${s.streak}`);
  if (today && s.anki != null) parts.push(s.anki ? `Anki: ${s.anki}` : '<span class="ok">Anki ✓</span>');
  return parts.length ? `<small class="st">${parts.join(' · ')}</small>` : '';
}

function render() {
  const last = localStorage.getItem(K.last);
  $('#list').innerHTML = apps.length ? apps.map((a, i) => `
    <div class="app${a.url === last ? ' last' : ''}">
      <button class="open" data-i="${i}">
        ${a.icon ? `<img src="${esc(a.icon)}" alt="" onerror="this.replaceWith(Object.assign(document.createElement('span'),{className:'noicon',textContent:'📘'}))">` : '<span class="noicon">📘</span>'}
        <span class="txt"><b>${esc(a.name || a.url)}</b>${statusHtml(a.url)}<small class="url">${esc(a.url.replace(/^https?:\/\//, ''))}</small></span>
      </button>
      ${editing ? `<span class="ctl"><button data-up="${i}" ${i ? '' : 'disabled'} aria-label="Выше">↑</button><button data-down="${i}" ${i < apps.length - 1 ? '' : 'disabled'} aria-label="Ниже">↓</button><button data-del="${i}" class="del" aria-label="Удалить">✕</button></span>` : ''}
    </div>`).join('') : '<p class="hint">Список пуст. Добавь ссылку на учебное приложение ниже.</p>';
  $('#edit').textContent = editing ? 'Готово' : 'Изменить';
  $('#add').hidden = !editing && apps.length > 0;
}

async function meta(url) {
  const out = { name: '', icon: '' };
  const r = await fetch(url, { cache: 'no-cache' });
  const doc = new DOMParser().parseFromString(await r.text(), 'text/html');
  out.name = doc.querySelector('title')?.textContent?.trim() || '';
  const ic = doc.querySelector('link[rel~="icon"], link[rel="apple-touch-icon"]')?.getAttribute('href');
  if (ic) out.icon = new URL(ic, url).href;
  const m = doc.querySelector('link[rel="manifest"]')?.getAttribute('href');
  if (m) {
    const mu = new URL(m, url);
    const j = await (await fetch(mu, { cache: 'no-cache' })).json();
    out.name = j.short_name || j.name || out.name;
    const icons = j.icons || [];
    const best = icons.find(x => /\b192x192\b/.test(x.sizes || '')) || icons[0];
    if (best) out.icon = new URL(best.src, mu).href;
  }
  return out;
}

async function add(raw) {
  const msg = $('#addMsg');
  let url;
  try { url = new URL(/^https?:\/\//.test(raw) ? raw : `https://${raw}`).href; } catch { msg.textContent = 'Это не похоже на ссылку.'; return; }
  if (apps.some(a => a.url === url)) { msg.textContent = 'Это приложение уже в списке.'; return; }
  msg.textContent = 'Загружаю…';
  let m = { name: '', icon: '' };
  try { m = await meta(url); } catch {}
  apps.push({ url, name: m.name || new URL(url).pathname.replace(/\//g, ' ').trim() || new URL(url).host, icon: m.icon });
  save(K.apps, apps);
  msg.textContent = '';
  $('#addUrl').value = '';
  render();
}

function open(i) {
  const a = apps[i];
  if (!a) return;
  localStorage.setItem(K.last, a.url);
  location.href = a.url;
}

document.addEventListener('click', e => {
  const b = e.target.closest('button');
  if (!b) return;
  if (b.id === 'edit') { editing = !editing; render(); return; }
  if (b.dataset.i != null) return open(+b.dataset.i);
  const swap = (i, j) => { [apps[i], apps[j]] = [apps[j], apps[i]]; save(K.apps, apps); render(); };
  if (b.dataset.up != null) return swap(+b.dataset.up, +b.dataset.up - 1);
  if (b.dataset.down != null) return swap(+b.dataset.down, +b.dataset.down + 1);
  if (b.dataset.del != null) {
    const a = apps[+b.dataset.del];
    if (!confirm(`Убрать «${a.name}» из списка? Его прогресс не удалится.`)) return;
    apps.splice(+b.dataset.del, 1);
    if (localStorage.getItem(K.last) === a.url) localStorage.removeItem(K.last);
    save(K.apps, apps);
    render();
  }
});
$('#add').addEventListener('submit', e => { e.preventDefault(); const v = $('#addUrl').value.trim(); if (v) add(v); });
addEventListener('storage', e => { if (e.key === K.status || e.key === K.apps) { apps = load(K.apps, apps); render(); } });
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') render(); });
addEventListener('pageshow', () => render());

window.onNativeBack = () => {
  const last = localStorage.getItem(K.last);
  if (!last || !apps.some(a => a.url === last)) return false;
  if (document.referrer && document.referrer.startsWith(last) && history.length > 1) history.back();
  else location.href = last;
  return true;
};

if (!launch()) {
  render();
  if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
}
