(() => {
  if ('speechSynthesis' in window) return;
  const plugin = () => {
    const C = window.Capacitor;
    if (!C) return null;
    return (C.Plugins && (C.Plugins.Speech || C.Plugins.TextToSpeech)) || (C.registerPlugin ? C.registerPlugin('Speech') : null);
  };
  class Target {
    constructor() { this._l = {}; }
    addEventListener(t, f) { (this._l[t] ||= []).push(f); }
    removeEventListener(t, f) { this._l[t] = (this._l[t] || []).filter((x) => x !== f); }
    _emit(t, extra) {
      const e = Object.assign({ type: t, target: this }, extra);
      try { if (typeof this['on' + t] === 'function') this['on' + t](e); } catch (err) { console.error(err); }
      for (const f of this._l[t] || []) { try { f(e); } catch (err) { console.error(err); } }
    }
  }
  class SpeechSynthesisUtterance extends Target {
    constructor(text) {
      super();
      this.text = text || ''; this.lang = ''; this.voice = null;
      this.rate = 1; this.pitch = 1; this.volume = 1;
    }
  }
  let voices = [];
  let all = [];
  const queue = [];
  let current = null;
  let gen = 0;
  class Synth extends Target {
    get speaking() { return !!current; }
    get pending() { return queue.length > 0; }
    get paused() { return false; }
    getVoices() { return voices.slice(); }
    speak(u) { queue.push(u); if (!current) next(); }
    cancel() {
      gen++;
      const was = current;
      queue.length = 0;
      current = null;
      const p = plugin();
      if (p) p.stop().catch(() => {});
      if (was) was._emit('end', { utterance: was, charIndex: 0, elapsedTime: 0 });
    }
    pause() {}
    resume() {}
  }
  const synth = new Synth();
  function next() {
    const u = queue.shift();
    if (!u) { current = null; return; }
    current = u;
    const my = ++gen;
    const p = plugin();
    if (!p) { current = null; u._emit('error', { utterance: u, error: 'synthesis-unavailable' }); next(); return; }
    const idx = u.voice ? all.findIndex((v) => v.voiceURI === u.voice.voiceURI) : -1;
    const opts = { text: String(u.text), lang: u.lang || (u.voice && u.voice.lang) || 'el-GR', rate: u.rate || 1, pitch: u.pitch || 1, volume: u.volume == null ? 1 : u.volume };
    if (idx >= 0) opts.voice = idx;
    const t0 = Date.now();
    u._emit('start', { utterance: u, charIndex: 0, elapsedTime: 0 });
    p.speak(opts).then(() => {
      if (my !== gen) return;
      current = null;
      u._emit('end', { utterance: u, charIndex: 0, elapsedTime: Date.now() - t0 });
      next();
    }, (err) => {
      if (my !== gen) return;
      current = null;
      u._emit('error', { utterance: u, error: String((err && err.message) || err || 'synthesis-failed') });
      next();
    });
  }
  async function loadVoices(tries) {
    const p = plugin();
    if (!p) { if (tries < 100) setTimeout(() => loadVoices(tries + 1), 100); return; }
    try {
      const r = await p.getSupportedVoices();
      all = (r && r.voices) || [];
      const label = (v) => {
        const m = /-x-([a-z]+)-(local|network)$/i.exec(v.voiceURI);
        if (m) return `${v.name} · ${m[1]}`;
        if (/-language$/i.test(v.voiceURI)) return `${v.name} · по умолчанию`;
        return `${v.name} · ${v.voiceURI}`;
      };
      voices = all.map((v) => ({ voiceURI: v.voiceURI, name: label(v), lang: v.lang, localService: !!v.localService, default: !!v.default }));
      synth._emit('voiceschanged', {});
    } catch (e) {
      if (tries < 20) setTimeout(() => loadVoices(tries + 1), 500);
    }
  }
  Object.defineProperty(window, 'speechSynthesis', { value: synth, configurable: true });
  window.SpeechSynthesisUtterance = SpeechSynthesisUtterance;
  window.__nativeTtsShim = true;
  loadVoices(0);
})();
