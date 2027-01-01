/*
 * TenantBot chat widget. Usage:
 * <script src="https://YOUR-HOST/tenantbot-widget.js" data-api-url="https://YOUR-HOST" data-api-key="tb_live_..." data-title="Ask us anything"></script>
 * The widget key is public by design: it can only ask questions, never read or change documents.
 */
(() => {
  const script = document.currentScript;
  if (!script) return;
  const api = (script.dataset.apiUrl || '').replace(/\/$/, '');
  const key = script.dataset.apiKey || '';
  const title = script.dataset.title || 'Ask us anything';
  if (!api || !key) { console.error('TenantBot requires data-api-url and data-api-key'); return; }

  // Shadow DOM keeps the host page's CSS from breaking the widget (and the other way round).
  const host = document.createElement('div');
  const root = host.attachShadow({ mode: 'open' });
  root.innerHTML = `
<style>
  :host{all:initial}
  *{box-sizing:border-box}
  .launch{position:fixed;right:20px;bottom:20px;z-index:2147483000;display:flex;align-items:center;gap:9px;border:1.5px solid #10152b;border-radius:8px;padding:12px 16px;background:#10152b;color:#f7f8f3;font:600 15px system-ui,-apple-system,'Segoe UI',sans-serif;cursor:pointer}
  .launch:hover{box-shadow:3px 3px 0 #ffd23f}
  .launch i{width:14px;height:6px;background:#ffd23f;display:block}
  .panel{position:fixed;right:20px;bottom:76px;z-index:2147483000;width:360px;max-width:calc(100vw - 32px);height:480px;max-height:calc(100vh - 100px);display:none;flex-direction:column;background:#fff;border:1.5px solid #10152b;border-radius:8px;box-shadow:6px 6px 0 #10152b;overflow:hidden;font:15px/1.45 system-ui,-apple-system,'Segoe UI',sans-serif;color:#10152b}
  .panel.open{display:flex}
  .head{display:flex;justify-content:space-between;align-items:center;padding:13px 14px;background:#10152b;color:#f7f8f3;font-weight:700}
  .head button{background:none;border:0;color:#f7f8f3;font-size:22px;line-height:1;cursor:pointer;padding:0 4px}
  .msgs{flex:1;overflow:auto;padding:14px;display:flex;flex-direction:column;gap:9px;background:#f7f8f3}
  .m{max-width:88%;padding:9px 12px;border:1.5px solid #10152b;border-radius:6px;white-space:pre-wrap;overflow-wrap:anywhere}
  .bot{align-self:flex-start;background:#fff}
  .user{align-self:flex-end;background:#10152b;color:#f7f8f3}
  .err{align-self:flex-start;background:#fde8e8;border-color:#b4242b;color:#5b1a1d}
  .src{display:block;margin-top:7px;font-size:12.5px;font-weight:600}
  .src span{background:#ffd23f;padding:1px 6px;border-radius:3px}
  form{display:flex;gap:8px;padding:10px;border-top:1.5px solid #10152b;background:#fff}
  input{flex:1;min-width:0;min-height:40px;padding:0 11px;border:1.5px solid #10152b;border-radius:6px;font:15px system-ui,sans-serif;color:#10152b}
  form button{min-height:40px;padding:0 14px;border:1.5px solid #10152b;border-radius:6px;background:#10152b;color:#f7f8f3;font:600 14px system-ui,sans-serif;cursor:pointer}
  form button:disabled{opacity:.5;cursor:wait}
  .foot{padding:0 10px 8px;background:#fff;text-align:center;font-size:11.5px;color:#7c8299}
  :focus-visible{outline:3px solid #3d4bff;outline-offset:2px}
  @media (prefers-reduced-motion:reduce){*{transition:none!important}}
</style>
<button class="launch" type="button" aria-expanded="false"><i></i>Chat with us</button>
<section class="panel" role="dialog" aria-label="${title.replace(/"/g, '&quot;')}">
  <div class="head"><span></span><button type="button" aria-label="Close chat">&times;</button></div>
  <div class="msgs" role="log" aria-live="polite"><div class="m bot">Hi! Ask me a question and I will answer from our documents.</div></div>
  <form><input required maxlength="4000" placeholder="Type your question" aria-label="Your question"><button>Send</button></form>
  <div class="foot">Answers come from uploaded documents. Powered by TenantBot.</div>
</section>`;
  root.querySelector('.head span').textContent = title;
  document.body.append(host);

  const launch = root.querySelector('.launch');
  const panel = root.querySelector('.panel');
  const msgs = root.querySelector('.msgs');
  const form = root.querySelector('form');
  const input = form.querySelector('input');
  const send = form.querySelector('button');

  function setOpen(open) {
    panel.classList.toggle('open', open);
    launch.setAttribute('aria-expanded', String(open));
    if (open) input.focus(); else launch.focus();
  }
  launch.addEventListener('click', () => setOpen(!panel.classList.contains('open')));
  root.querySelector('.head button').addEventListener('click', () => setOpen(false));
  panel.addEventListener('keydown', (e) => { if (e.key === 'Escape') setOpen(false); });

  function add(text, cls, sources) {
    const node = document.createElement('div');
    node.className = 'm ' + cls;
    node.textContent = text;
    if (sources && sources.length) {
      const line = document.createElement('span');
      line.className = 'src';
      line.append('Source: ');
      const tag = document.createElement('span');
      tag.textContent = sources.join(', ');
      line.append(tag);
      node.append(line);
    }
    msgs.append(node);
    msgs.scrollTop = msgs.scrollHeight;
    return node;
  }

  form.addEventListener('submit', async (event) => {
    event.preventDefault();
    const question = input.value.trim();
    if (!question) return;
    input.value = '';
    send.disabled = true;
    add(question, 'user');
    const pending = add('Thinking...', 'bot');
    try {
      const response = await fetch(api + '/api/v1/chat', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-API-Key': key },
        body: JSON.stringify({ question })
      });
      let data = {};
      try { data = await response.json(); } catch (_) { /* non-JSON error body */ }
      if (response.ok) {
        const files = [...new Set((data.sources || []).map((s) => s.filename))];
        pending.remove();
        add(data.answer, 'bot', files);
      } else {
        pending.remove();
        add(data.error || data.message || 'Something went wrong. Please try again.', 'err');
      }
    } catch (_) {
      pending.remove();
      add('Unable to connect. Please check your connection and try again.', 'err');
    } finally {
      send.disabled = false;
      input.focus();
    }
  });
})();
