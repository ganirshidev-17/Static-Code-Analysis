(() => {
  const $ = id => document.getElementById(id);
  let latest = null, history = [], mode = 'paste', selectedFile = null, toastTimer;
  const esc = value => String(value ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const date = value => new Date(value).toLocaleString([], {month:'short',day:'numeric',hour:'2-digit',minute:'2-digit'});
  function toast(message, error=false) { const el=$('toast'); el.textContent=message; el.className='toast show'+(error?' error':''); clearTimeout(toastTimer); toastTimer=setTimeout(()=>el.className='toast',3500); }
  function setMode(next) { mode=next; $('pasteTab').classList.toggle('active',mode==='paste'); $('uploadTab').classList.toggle('active',mode==='upload'); $('sourceCode').classList.toggle('hidden',mode!=='paste'); $('uploadPane').classList.toggle('hidden',mode!=='upload'); }
  $('pasteTab').addEventListener('click',()=>setMode('paste')); $('uploadTab').addEventListener('click',()=>setMode('upload'));
  $('sourceCode').addEventListener('input',()=>{$('lineCount').textContent=`${$('sourceCode').value ? $('sourceCode').value.split(/\r?\n/).length : 0} lines`;});
  $('fileInput').addEventListener('change', async e=>{selectedFile=e.target.files[0]||null; if(!selectedFile)return; $('fileLabel').textContent=selectedFile.name; $('fileName').value=selectedFile.name; $('formError').textContent='';});
  const drop=$('uploadPane'); drop.addEventListener('dragover',e=>{e.preventDefault();}); drop.addEventListener('drop',e=>{e.preventDefault();const f=e.dataTransfer.files[0]; if(f){$('fileInput').files=e.dataTransfer.files; $('fileInput').dispatchEvent(new Event('change'));}});
  async function analyze() {
    $('formError').textContent=''; const button=$('analyzeBtn'); button.disabled=true; button.innerHTML='<span>◌</span> Analyzing…';
    try {
      let response;
      if(mode==='upload') {
        if(!selectedFile) throw new Error('Choose a .java file first.');
        if(!selectedFile.name.toLowerCase().endsWith('.java')) throw new Error('Only .java source files are supported.');
        const form=new FormData(); form.append('file',selectedFile); form.append('projectName',$('projectName').value);
        response=await fetch('/api/upload',{method:'POST',body:form});
      } else {
        const code=$('sourceCode').value; if(!code.trim()) throw new Error('Paste Java source code to analyze.');
        response=await fetch('/api/analyze',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({projectName:$('projectName').value,fileName:$('fileName').value,code})});
      }
      const data=await response.json(); if(!response.ok) throw new Error(data.detail||data.message||'Analysis could not be completed.');
      latest=data; renderResult(data); await loadHistory(); toast(`Analysis complete · ${data.issues.length} finding${data.issues.length===1?'':'s'}`); $('results').scrollIntoView({behavior:'smooth',block:'start'});
    } catch(err) { $('formError').textContent=err.message; toast(err.message,true); }
    finally {button.disabled=false;button.innerHTML='<span>⌁</span> Analyze code <b>→</b>';}
  }
  $('analyzeBtn').addEventListener('click',analyze);
  function renderResult(r) {
    $('issuesStat').textContent=r.issues.length; $('criticalStat').textContent=r.critical; $('filesStat').textContent=history.length || 1; $('scoreStat').textContent=r.score; $('scoreCaption').textContent=r.score>=85?'Strong code health':r.score>=65?'Room to improve':'Needs attention'; $('resultBadge').textContent=r.issues.length; $('sideCount').textContent=r.issues.length;
    $('downloadBtn').disabled=false; $('resultSummary').textContent=`${r.fileName} · ${r.lines} lines · analyzed ${date(r.analyzedAt)} · ${r.critical} critical, ${r.high} high, ${r.medium} medium, ${r.low} low`;
    const passed=r.passedChecks.map(x=>`<span class="passed-pill">✓ ${esc(x)}</span>`).join('');
    $('issueList').innerHTML=passed?`<div class="passed-list">${passed}</div>`:'';
    if(!r.issues.length) $('issueList').innerHTML+=`<div class="empty-state"><span style="color:var(--green)">✓</span><b>No issues detected</b><small>All available checks passed for this source.</small></div>`;
    r.issues.forEach((i,index)=>{const card=document.createElement('article');card.className='issue-card';card.dataset.severity=i.severity;card.dataset.search=(i.rule+' '+i.description+' '+i.recommendation+' '+i.snippet).toLowerCase();card.innerHTML=`<span class="severity-bar ${esc(i.severity)}"></span><div><div class="issue-title">${esc(i.rule)}<span class="severity-tag ${esc(i.severity)}">${esc(i.severity)}</span></div><div class="issue-desc">${esc(i.description)}</div><div class="issue-rec">↳ ${esc(i.recommendation)}</div>${i.snippet?`<code class="issue-snippet">${esc(i.snippet)}</code>`:''}</div><span class="issue-meta">Line ${i.line}</span>`;$('issueList').appendChild(card);});
    filterIssues();
  }
  function filterIssues(){const q=$('searchIssues').value.toLowerCase(),sev=$('severityFilter').value;document.querySelectorAll('.issue-card').forEach(c=>c.classList.toggle('hidden',(!c.dataset.search.includes(q))||(sev!=='all'&&c.dataset.severity!==sev)));}
  $('searchIssues').addEventListener('input',filterIssues); $('severityFilter').addEventListener('change',filterIssues);
  $('downloadBtn').addEventListener('click',()=>{if(latest)location.href=`/api/report/${encodeURIComponent(latest.id)}.csv`;});
  async function loadHistory(){try{const res=await fetch('/api/history');if(!res.ok)return;history=await res.json();renderHistory();$('filesStat').textContent=history.length;if(latest)$('scoreStat').textContent=latest.score;}catch(_){}}
  function renderHistory(){if(!history.length){$('historyList').innerHTML='<div class="history-empty">Your completed analyses will appear here.</div>';return;}$('historyList').innerHTML=history.slice(0,8).map(r=>`<div class="history-row"><div><span class="history-file">${esc(r.fileName)}</span><small>${esc(r.projectName)}</small></div><span class="history-issues">${r.issues.length} finding${r.issues.length===1?'':'s'}</span><span class="history-score">${r.score}/100</span><span class="history-when">${date(r.analyzedAt)}</span></div>`).join('');}
  loadHistory();
})();
