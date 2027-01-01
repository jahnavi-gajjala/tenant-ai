const API = '/api/v1';
const $ = (id) => document.getElementById(id);
const state = { widgetKey: sessionStorage.getItem('tenantbot_widget_key') || '', tenantId: '', tenantName: '', email: '', authenticated: false };
const isUnknown = (answer) => /^I don't know/i.test(String(answer));
function show(id, yes = true) { $(id).classList.toggle('hidden', !yes); }
function escapeHtml(value) { return String(value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])); }
async function request(url, options = {}) {
  const response = await fetch(url, { credentials:'same-origin', ...options });
  if (!response.ok) {
    let message = `Request failed (${response.status})`;
    try { const body = await response.json(); message = body.message || body.error || message; } catch {}
    throw new Error(message);
  }
  return response.status === 204 ? null : response.json();
}
function renderWorkspace() {
  show('hero', !state.authenticated); show('how', !state.authenticated); show('setupPanel', !state.authenticated); show('dashboardPanel', state.authenticated); show('disconnectBtn', state.authenticated);
  $('workspaceTitle').textContent = state.tenantName || 'your assistant'; $('workspaceTopName').textContent = state.tenantName || 'Your workspace';
  $('embedSnippet').textContent = state.widgetKey ? `<script src="${location.origin}/tenantbot-widget.js" data-api-url="${location.origin}" data-api-key="${state.widgetKey}"><\/script>` : 'The widget key is shown only once, when it is created. Choose "Rotate widget key" to generate a new one, then copy the snippet from here.';
  if (state.authenticated) refreshDashboard();
}
function setTab(reg){ $('showRegisterBtn').classList.toggle('active',reg); $('showLoginBtn').classList.toggle('active',!reg); }
function showRegister() { setTab(true); show('registerForm', true); show('loginForm', false); $('registerError').textContent=''; $('loginError').textContent=''; }
function showLogin() { setTab(false); show('registerForm', false); show('loginForm', true); $('registerError').textContent=''; $('loginError').textContent=''; }
$('showRegisterBtn').addEventListener('click', showRegister);
$('showLoginBtn').addEventListener('click', showLogin);
$('registerForm').addEventListener('submit', async (event) => {
  event.preventDefault(); $('registerError').textContent='';
  const data = Object.fromEntries(new FormData(event.currentTarget));
  try {
    const created = await request(`${API}/auth/register`, {method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data)});
    state.authenticated=true; state.tenantId=created.tenantId; state.tenantName=created.tenantName; state.email=created.email; state.widgetKey=created.widgetApiKey;
    sessionStorage.setItem('tenantbot_widget_key', state.widgetKey); sessionStorage.setItem('tenantbot_widget_key_tenant', state.tenantId);
    $('newApiKey').textContent=state.widgetKey; show('hero',false); show('how',false); show('setupPanel',false); show('keyPanel',true);
  } catch(error) { $('registerError').textContent=error.message; }
});
$('loginForm').addEventListener('submit', async (event) => {
  event.preventDefault(); $('loginError').textContent='';
  const data=Object.fromEntries(new FormData(event.currentTarget));
  try { const profile=await request(`${API}/auth/login`,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(data)}); state.authenticated=true; state.tenantId=profile.tenantId; state.tenantName=profile.tenantName; state.email=profile.email; if(sessionStorage.getItem('tenantbot_widget_key_tenant')!==state.tenantId){state.widgetKey='';sessionStorage.removeItem('tenantbot_widget_key');sessionStorage.removeItem('tenantbot_widget_key_tenant');} renderWorkspace(); }
  catch(error) { $('loginError').textContent=error.message; }
});
$('copyKeyBtn').addEventListener('click', async () => { await navigator.clipboard.writeText($('newApiKey').textContent); $('copyKeyBtn').textContent='Copied!'; });
$('continueBtn').addEventListener('click', () => { show('keyPanel',false); renderWorkspace(); });
$('disconnectBtn').addEventListener('click', async () => { try { await request(`${API}/auth/logout`,{method:'POST'}); } catch {} state.authenticated=false; state.tenantId=''; state.tenantName=''; sessionStorage.removeItem('tenantbot_widget_key'); sessionStorage.removeItem('tenantbot_widget_key_tenant'); state.widgetKey=''; renderWorkspace(); });
async function refreshDashboard() {
  try {
    const [summary, documents] = await Promise.all([request(`${API}/dashboard/summary`),request(`${API}/documents`)]);
    $('documentCount').textContent=summary.documentCount; $('chunkCount').textContent=summary.chunkCount; $('questionCount').textContent=summary.questionCount;
    const usage=summary.usage;
    const percent=usage.monthlyLimit ? Math.min(100,Math.round((usage.questionsUsed/usage.monthlyLimit)*100)) : 0;
    $('usageNumbers').textContent=`${usage.questionsUsed.toLocaleString()} / ${usage.monthlyLimit.toLocaleString()}`;
    $('usageBar').style.width=`${percent}%`;
    $('usagePlan').textContent=`${usage.plan} PLAN`;
    $('usageRemaining').textContent=`${usage.remaining.toLocaleString()} questions remaining`;
    $('usageCaption').textContent=`Usage for ${usage.periodStart}. Resets at the start of next month.`;
    document.querySelectorAll('.plan-pill').forEach(el=>el.textContent=`${usage.plan} PLAN`);
    await refreshBilling();
    $('documentsList').innerHTML=documents.length?documents.map(doc=>`<div class="document-row"><div class="file-icon">${doc.filename.toLowerCase().endsWith('.pdf')?'PDF':'TXT'}</div><div class="document-meta"><strong title="${escapeHtml(doc.filename)}">${escapeHtml(doc.filename)}</strong><span>${new Date(doc.createdAt).toLocaleString()}</span></div><span class="chunk-count">${doc.chunks} chunks</span><button class="text-button delete-document" data-document-id="${doc.id}" type="button" aria-label="Delete ${escapeHtml(doc.filename)}">Delete</button></div>`).join(''):'<div class="empty-state">No documents yet. Upload your first PDF or TXT file.</div>';
    $('documentsList').querySelectorAll('.delete-document').forEach(button=>button.addEventListener('click',async()=>{if(!confirm('Delete this document and all its indexed chunks?'))return;button.disabled=true;try{await request(`${API}/documents/${button.dataset.documentId}`,{method:'DELETE'});await refreshDashboard();}catch(error){button.disabled=false;alert(error.message);}}));
    const history = await request(`${API}/dashboard/chat-history`);
    $('questionCount').title = `${history.length} recent conversations shown below`;
    $('historyList').innerHTML = history.length ? history.map(item => `<article class="history-item${isUnknown(item.answer) ? ' is-unknown' : ''}"><div class="history-date">${new Date(item.createdAt).toLocaleString()}${isUnknown(item.answer) ? '<span class="tag-unknown">Not in your documents</span>' : ''}</div><strong>${escapeHtml(item.question)}</strong><p>${escapeHtml(item.answer)}</p></article>`).join('') : '<div class="empty-state">No conversations yet. Try your assistant in the playground.</div>';
  } catch(error) { $('documentsList').innerHTML=`<div class="empty-state">Could not load workspace: ${escapeHtml(error.message)}</div>`; }
}
$('refreshDocsBtn').addEventListener('click',refreshDashboard);
$('uploadForm').addEventListener('submit',async(event)=>{event.preventDefault();const file=$('fileInput').files[0];if(!file)return;$('uploadStatus').textContent='Uploading and indexing…';const body=new FormData();body.append('file',file);try{const result=await request(`${API}/documents`,{method:'POST',body});$('uploadStatus').textContent=`Added ${result.filename} (${result.chunksCreated} chunks).`;$('fileInput').value='';await refreshDashboard();}catch(error){$('uploadStatus').textContent=error.message;}});
function addMessage(text,who){const item=document.createElement('div');item.className=`message ${who}`;const bubble=document.createElement('div');bubble.className='bubble';bubble.textContent=text;item.appendChild(bubble);$('chatMessages').appendChild(item);$('chatMessages').scrollTop=$('chatMessages').scrollHeight;}
$('chatForm').addEventListener('submit',async(event)=>{event.preventDefault();const question=$('questionInput').value.trim();if(!question)return;$('questionInput').value='';addMessage(question,'user');const pending=document.createElement('div');pending.className='message';pending.innerHTML='<div class="bubble">Thinking…</div>';$('chatMessages').appendChild(pending);try{const result=await request(`${API}/dashboard/ask`,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({question})});pending.remove();addMessage(result.answer,'assistant');if(result.sources?.length)addMessage(`Sources: ${[...new Set(result.sources.map(s=>s.filename))].join(', ')}`,'assistant');await refreshDashboard();}catch(error){pending.remove();addMessage(`Sorry, something went wrong: ${error.message}`,'assistant');}});
$('copySnippetBtn').addEventListener('click',async()=>{await navigator.clipboard.writeText($('embedSnippet').textContent);$('copySnippetBtn').textContent='Copied!';});
$('rotateKeyBtn').addEventListener('click',async()=>{
  const confirmed=window.confirm('Rotate the widget API key? The old key will stop working immediately. Update your website embed after rotation.');
  if(!confirmed)return;
  $('keyStatus').textContent='Rotating key…'; $('rotateKeyBtn').disabled=true;
  try {
    const result=await request(`${API}/auth/widget-key/rotate`,{method:'POST'});
    state.widgetKey=result.widgetApiKey;
    sessionStorage.setItem('tenantbot_widget_key',state.widgetKey); sessionStorage.setItem('tenantbot_widget_key_tenant',state.tenantId);
    $('keyStatus').textContent='New key created. Update the embed snippet on your website.';
    renderWorkspace();
  } catch(error) { $('keyStatus').textContent=`Could not rotate key: ${error.message}`; }
  finally { $('rotateKeyBtn').disabled=false; }
});
async function bootstrap(){try{const profile=await request(`${API}/auth/me`);state.authenticated=true;state.tenantId=profile.tenantId;state.tenantName=profile.tenantName;state.email=profile.email;if(sessionStorage.getItem('tenantbot_widget_key_tenant')!==state.tenantId){state.widgetKey='';sessionStorage.removeItem('tenantbot_widget_key');sessionStorage.removeItem('tenantbot_widget_key_tenant');}}catch{state.authenticated=false;state.tenantId='';}renderWorkspace();}
bootstrap();


async function refreshBilling() {
  try {
    const billing = await request(`${API}/billing/status`);
    const pro = billing.plan === 'PRO';
    $('billingStatus').textContent = pro
      ? `PRO · ${billing.subscriptionStatus || 'active'}${billing.currentPeriodEnd ? ` · renews/ends ${new Date(billing.currentPeriodEnd).toLocaleDateString()}` : ''}`
      : (!billing.subscriptionStatus || billing.subscriptionStatus === 'none' ? 'No active subscription' : `FREE plan · ${billing.subscriptionStatus}`);
    $('billingDescription').textContent = pro
      ? 'Your PRO subscription is active. You can update payment details or cancel through the billing portal.'
      : 'Upgrade to PRO for 5,000 questions per month. Payments are handled securely by Stripe.';
    show('upgradeBtn', !pro);
    show('manageBillingBtn', billing.hasCustomer);
  } catch (error) {
    $('billingStatus').textContent = `Billing status unavailable: ${error.message}`;
  }
}

const plans = document.createElement('dialog');
plans.className = 'plans';
plans.innerHTML = `<h2>Choose your plan</h2>
<div class="plan-grid">
  <button type="button" data-plan="Free"><strong>Free</strong><span>100 questions a month</span></button>
  <button type="button" data-plan="Pro"><strong>Pro</strong><span>5,000 questions a month</span></button>
</div>
<p class="plan-note" role="status"></p>
<button type="button" class="btn btn-line btn-sm" data-close>Close</button>`;
document.body.append(plans);
plans.addEventListener('click', event => {
  const button = event.target.closest('button');
  if (!button) return;
  if (button.dataset.plan) plans.querySelector('.plan-note').textContent = `${button.dataset.plan} plan: coming soon`;
  else plans.close();
});
$('upgradeBtn').addEventListener('click', () => {
  plans.querySelector('.plan-note').textContent = '';
  plans.showModal();
});

$('manageBillingBtn').addEventListener('click', async () => {
  $('manageBillingBtn').disabled = true; $('manageBillingBtn').textContent = 'Opening portal…';
  try {
    const result = await request(`${API}/billing/portal`, {method:'POST'});
    if (!result.url || !result.url.startsWith('https://billing.stripe.com/')) throw new Error('Stripe returned an unexpected billing portal URL.');
    window.location.assign(result.url);
  } catch (error) {
    $('billingStatus').textContent = error.message;
    $('manageBillingBtn').disabled = false; $('manageBillingBtn').textContent = 'Manage subscription';
  }
});

const billingReturn = new URLSearchParams(location.search).get('billing');
if (billingReturn === 'success') history.replaceState({}, '', location.pathname);
if (billingReturn === 'cancelled') history.replaceState({}, '', location.pathname);

// Landing links choose the right tab: "Sign in" opens the sign-in form, "Create workspace" the sign-up form.
document.querySelectorAll('[data-auth-tab]').forEach(link => link.addEventListener('click', () => (link.dataset.authTab === 'login' ? showLogin() : showRegister())));

// One dashboard section at a time, chosen from the sidebar.
(() => {
  const dash = document.querySelector('.dash');
  const links = [...dash.querySelectorAll('.side-nav a')];
  const open = view => {
    dash.dataset.view = view;
    links.forEach(a => a.hash === `#${view}` ? a.setAttribute('aria-current', 'page') : a.removeAttribute('aria-current'));
    window.scrollTo(0, 0);
  };
  links.forEach(a => a.addEventListener('click', e => { e.preventDefault(); open(a.hash.slice(1)); }));
  open('dashboardPanel');
})();
