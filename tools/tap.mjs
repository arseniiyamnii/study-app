import { execFileSync } from 'child_process';
const port = process.env.CDP_PORT || 9333;
const list = await (await fetch(`http://localhost:${port}/json`)).json();
const page = list.find((t) => t.type === 'page');
const top = JSON.parse(page.description).screenY || 0;
const ws = new WebSocket(page.webSocketDebuggerUrl);
await new Promise((r) => ws.addEventListener('open', r));
const sel = process.argv[2];
const expr = `(async () => { const e = document.querySelector(${JSON.stringify(sel)}); if (!e) return null; e.scrollIntoView({ block: 'center' }); await new Promise(r => setTimeout(r, 250)); const r = e.getBoundingClientRect(); return [Math.round((r.left + r.width / 2) * devicePixelRatio), Math.round((r.top + r.height / 2) * devicePixelRatio)]; })()`;
const res = await new Promise((resolve) => {
  ws.addEventListener('message', (m) => resolve(JSON.parse(m.data)));
  ws.send(JSON.stringify({ id: 1, method: 'Runtime.evaluate', params: { expression: expr, awaitPromise: true, returnByValue: true } }));
});
ws.close();
const xy = res.result?.result?.value;
if (!xy) { console.log('not found:', sel); process.exit(1); }
execFileSync('adb', ['shell', 'input', 'tap', String(xy[0]), String(xy[1] + top)]);
console.log('tap', sel, xy[0], xy[1] + top);
