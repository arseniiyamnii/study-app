const CACHE = 'hub-1.0.0';
const FILES = ['./', 'index.html', 'style.css', 'hub.js', 'manifest.webmanifest', 'icons/icon-192.png', 'icons/icon-512.png'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(FILES)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', e => {
  e.waitUntil(
    caches.keys().then(keys => Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k)))).then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', e => {
  if (e.request.method !== 'GET' || new URL(e.request.url).origin !== location.origin) return;
  e.respondWith((async () => {
    const cached = await caches.match(e.request, { ignoreSearch: true });
    const ctrl = new AbortController();
    const net = fetch(e.request.url, { cache: 'no-cache', signal: ctrl.signal }).then(r => {
      if (r.ok) {
        const copy = r.clone();
        caches.open(CACHE).then(c => c.put(e.request, copy));
      }
      return r;
    });
    if (!cached) return net;
    const timer = new Promise(res => setTimeout(() => res(null), 2500));
    const r = await Promise.race([net.catch(() => null), timer]);
    if (r) return r;
    net.catch(() => {});
    return cached;
  })());
});
