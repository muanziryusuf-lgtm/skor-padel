/* Skor Padel - kode bersama untuk papan skor & remote HP */
(function () {
  // ---------- koneksi ke server ----------
  const SP = window.SP = window.SP || {};
  SP.esc = s => String(s).replace(/[&<>"']/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c]));
  SP.cmd = function (o) {
    const x = new XMLHttpRequest();
    x.open('POST', '/api/cmd');
    x.setRequestHeader('Content-Type', 'application/json');
    x.onerror = () => SP.toast('Server tidak tersambung. Pastikan program Skor Padel di laptop masih jalan.');
    x.send(JSON.stringify(o));
  };
  SP.connect = function (onMsg, onConn) {
    function handle(m) { try { onMsg(m); } catch (err) { console.error(err); } }
    if (window.EventSource) {
      const es = new EventSource('/api/events' + (SP.board ? '?board=1' : ''));
      es.onopen = () => onConn && onConn(true);
      es.onmessage = e => handle(JSON.parse(e.data));
      es.onerror = () => { onConn && onConn(false); };
      return;
    }
    // browser lama (mis. Microsoft Edge lama) tidak punya EventSource: pakai long-polling
    let since = -1;
    function poll() {
      const x = new XMLHttpRequest();
      x.open('GET', '/api/poll?since=' + since + '&t=' + Date.now());
      x.timeout = 30000;
      x.onload = () => {
        if (x.status === 200) {
          onConn && onConn(true);
          try { const m = JSON.parse(x.responseText); since = m.state.seq; handle(m); } catch (e) {}
          setTimeout(poll, 10);
        } else { onConn && onConn(false); setTimeout(poll, 1500); }
      };
      x.onerror = x.ontimeout = () => { onConn && onConn(false); setTimeout(poll, 1500); };
      x.send();
    }
    poll();
  };
  let toastT;
  SP.toast = function (t) {
    const el = document.getElementById('toast');
    if (!el) return;
    el.textContent = t; el.classList.add('show');
    clearTimeout(toastT); toastT = setTimeout(() => el.classList.remove('show'), 3500);
  };

  // ---------- dialog (bisa dipakai dengan keyboard / remote) ----------
  const Modal = window.Modal = {open: false, refresh: null};
  const box = () => document.getElementById('dialog');
  const wrap = () => document.getElementById('modal');
  function show(html, focusSel) {
    box().innerHTML = html;
    wrap().classList.add('show');
    Modal.open = true;
    const f = box().querySelector(focusSel || 'button, input');
    if (f) setTimeout(() => f.focus(), 30);
  }
  Modal.close = function () { wrap().classList.remove('show'); Modal.open = false; box().innerHTML = ''; };
  Modal.list = function (title, items) {
    show(`<h2>${SP.esc(title)}</h2><div class="items">${items.map((it, i) => `<button class="item" data-i="${i}">${SP.esc(it[0])}</button>`).join('')}</div>
      <div class="btns"><button class="ghost" data-close>Tutup (Esc)</button></div>`);
    box().querySelectorAll('.item').forEach(b => b.onclick = () => { Modal.close(); items[+b.dataset.i][1](); });
    box().querySelector('[data-close]').onclick = Modal.close;
  };
  Modal.choice = function (title, items, sel) {
    show(`<h2>${SP.esc(title)}</h2><div class="choices">${items.map((it, i) => `<button class="choice c${i}" data-i="${i}">${SP.esc(it[0])}</button>`).join('')}</div>`,
      `.choice[data-i="${sel >= 0 && sel < items.length ? sel : 0}"]`);
    box().querySelectorAll('.choice').forEach(b => b.onclick = () => { Modal.close(); items[+b.dataset.i][1](); });
  };
  Modal.form = function (title, html, onSave) {
    show(`<h2>${SP.esc(title)}</h2><form id="mform">${html}<div class="btns"><button type="button" class="ghost" data-close>Batal</button><button type="submit" class="primary">Simpan</button></div></form>`, 'input');
    box().querySelector('[data-close]').onclick = Modal.close;
    document.getElementById('mform').onsubmit = e => { e.preventDefault(); onSave(); Modal.close(); };
  };
  Modal.key = function (e) {
    if (e.key === 'Escape' || e.key === 'Backspace' && !(e.target && e.target.tagName === 'INPUT' && e.target.type !== 'radio' && e.target.type !== 'checkbox')) {
      e.preventDefault(); Modal.close(); return;
    }
    if (!['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight'].includes(e.key)) return;
    const t = e.target;
    if (t && t.tagName === 'INPUT' && t.type === 'text' && (e.key === 'ArrowLeft' || e.key === 'ArrowRight')) return;
    const els = Array.from(box().querySelectorAll('button, input'));
    if (!els.length) return;
    e.preventDefault();
    let i = els.indexOf(document.activeElement);
    i = (e.key === 'ArrowUp' || e.key === 'ArrowLeft') ? (i <= 0 ? els.length - 1 : i - 1) : (i + 1) % els.length;
    els[i].focus();
  };
  document.addEventListener('click', e => { if (e.target === wrap()) Modal.close(); });

  // ---------- suara: pembawa acara (rekaman), efek, & suara perangkat ----------
  const Voice = window.Voice = {};
  let AC = null, gen = 0, current = [];
  const cache = {};
  function buf(url) {
    if (!cache[url]) cache[url] = fetch(url).then(r => { if (!r.ok) throw new Error(url); return r.arrayBuffer(); })
      .then(b => new Promise((res, rej) => AC.decodeAudioData(b, res, rej)))
      .catch(e => { delete cache[url]; throw e; });
    return cache[url];
  }
  function playBuf(b, vol, track) {
    return new Promise(res => {
      const s = AC.createBufferSource(); s.buffer = b;
      const g = AC.createGain(); g.gain.value = vol;
      s.connect(g); g.connect(AC.destination);
      s.onended = res;
      if (track) current.push(s);
      s.start();
    });
  }
  const sleep = ms => new Promise(r => setTimeout(r, ms));
  function idVoice(lang) {
    const vs = speechSynthesis.getVoices();
    const want = lang === 1 ? 'en' : 'id';
    const list = vs.filter(v => v.lang.toLowerCase().replace('_', '-').startsWith(want) || (want === 'id' && v.lang.toLowerCase().startsWith('in')));
    return list.find(v => /google|natural|online/i.test(v.name)) || list[0] || null;
  }
  function say(text, lang, fast) {
    return new Promise(res => {
      if (!('speechSynthesis' in window) || !text) return res();
      const u = new SpeechSynthesisUtterance(text);
      u.lang = lang === 1 ? 'en-US' : 'id-ID';
      const v = idVoice(lang); if (v) u.voice = v;
      u.rate = fast ? 1.1 : 1.0; u.pitch = fast ? 1.15 : 1.0;
      let done = false; const fin = () => { if (!done) { done = true; res(); } };
      u.onend = fin; u.onerror = fin;
      setTimeout(fin, 2500 + text.length * 120);
      speechSynthesis.speak(u);
    });
  }
  let preloaded = false;
  Voice.unlock = function () {
    if (!AC) { try { AC = new (window.AudioContext || window.webkitAudioContext)(); } catch (e) { return; } }
    if (AC.state !== 'running' && AC.resume) AC.resume();
    if (preloaded) return;
    preloaded = true;
    if ('speechSynthesis' in window) speechSynthesis.getVoices();
    fetch('/audio/list.json').then(r => r.json()).then(l => l.forEach(n => buf('/audio/' + n).catch(() => {}))).catch(() => {});
  };
  Voice.stop = function () {
    gen++;
    current.forEach(s => { try { s.stop(); } catch (e) {} });
    current = [];
    if ('speechSynthesis' in window) speechSynthesis.cancel();
  };
  Voice.play = async function (cue, st) {
    if (!AC) return;
    Voice.stop();
    const my = gen, set = st.settings;
    if (set.fx && cue.fx) {
      const fx = n => buf('/audio/fx_' + n + '.mp3').then(b => playBuf(b, n === 'fanfare' ? 0.9 : n === 'cheer_big' ? 0.45 : n === 'cheer' ? 0.5 : 0.6)).catch(() => {});
      if (cue.fx === 'fanfare') { fx('fanfare'); fx('cheer_big'); } else fx(cue.fx);
    }
    if (set.voiceMode === 1) { if (cue.say) say(cue.say, set.lang); return; }
    if (set.voiceMode !== 0 || !cue.clips || !cue.clips.length) return;
    const delay = !set.fx || !cue.fx ? 0 : cue.fx === 'fanfare' ? 1500 : cue.fx === 'cheer' ? 350 : 120;
    // muat dulu semua klip supaya diputar tanpa jeda
    const items = cue.clips.map(c => {
      if (c.startsWith('#C')) {
        const k = +c[2];
        return st.commentAudio[k] ? {p: buf(st.commentAudio[k]).catch(() => null), name: st.comments[k], plain: true} : {name: st.comments[k], plain: true};
      }
      if (c.startsWith('#N')) {
        const t = +c[2];
        return st.nameAudio[t] ? {p: buf(st.nameAudio[t]).catch(() => null), name: st.names[t]} : {name: st.names[t]};
      }
      return {p: buf('/audio/' + c + '.mp3').catch(() => null)};
    });
    if (delay) await sleep(delay);
    for (const it of items) {
      if (my !== gen) return;
      const b = it.p ? await it.p : null;
      if (my !== gen) return;
      if (b) await playBuf(b, 1, true);
      else if (it.name) await say(it.plain ? it.name : it.name + '!', 0, true);
    }
  };
})();
