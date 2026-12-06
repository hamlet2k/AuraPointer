'use strict';
const el = id => document.getElementById(id);
const pad = el('pad');
let token = '', sequence = 0, sending = false, queue = [], held = false;
let last = null, start = null, multi = false, moved = false, holdTimer, wheelCarry = 0, panCarry = 0;
let tapStarted = 0, twoFingerTap = false, secondLifted = false, rightMouse = false;
let pairStart = null, pairMode = '', pairFrame = 0;
let indirectSpan = 0, indirectTimer = 0;
const pointers = new Map();
const navigationButtons = document.querySelectorAll('[data-action]');
let paused = false, carryX = 0, carryY = 0;
let reconnecting = false, lastReply = 0;
const surface = el('surface');
const speeds = {};
for (const name of ['thumb','scroll','wrist']) {
  const input = el(name), key = 'aura-pad-' + name;
  try {
    const saved = Number(localStorage.getItem(key));
    if (saved >= Number(input.min) && saved <= Number(input.max)) input.value = saved;
  } catch { /* Private browsing can disable storage. */ }
  const minus = input.previousElementSibling, plus = input.nextElementSibling;
  const preview = () => {
    el(name+'Value').value = input.value + '×';
    minus.disabled = Number(input.value) <= Number(input.min);
    plus.disabled = Number(input.value) >= Number(input.max);
  };
  const commit = () => {
    preview();
    if (speeds[name] === Number(input.value)) return;
    speeds[name] = Number(input.value);
    try { localStorage.setItem(key,input.value); } catch { /* Available for this session. */ }
  };
  speeds[name] = Number(input.value);
  preview();
  input.oninput = preview;
  input.onchange = commit;
  input.onpointercancel = () => { input.value = speeds[name]; preview(); };
  minus.onclick = () => { input.stepDown(); commit(); };
  plus.onclick = () => { input.stepUp(); commit(); };
}

const reverseScroll = el('reverseScroll');
try { reverseScroll.checked = localStorage.getItem('aura-pad-reverse-scroll') === 'true'; } catch {}
reverseScroll.onchange = () => {
  wheelCarry = panCarry = 0;
  try { localStorage.setItem('aura-pad-reverse-scroll', String(reverseScroll.checked)); } catch {}
};

function clearTouch() {
  cancelAnimationFrame(pairFrame);
  pairFrame = 0;
  pairStart = null;
  pairMode = '';
  clearTimeout(indirectTimer);
  indirectSpan = 0;
  clearTimeout(holdTimer);
  pointers.clear();
  surface.classList.remove('touching');
  last = start = null;
  held = multi = moved = twoFingerTap = secondLifted = rightMouse = false;
  wheelCarry = panCarry = 0;
  carryX = carryY = 0;
}
function showConnection(connected, status) {
  for (const id of ['controls','leave','settingsOpen','helpOpen']) el(id).hidden = !connected;
  if (!connected) {
    for (const d of document.querySelectorAll('dialog[open]')) d.close();
  }
  el('entry').hidden = connected;
  el('status').textContent = status;
}
function end(message) {
  const old = token;
  token = '';
  queue = [];
  reconnecting = false;
  clearTouch();
  stopMotion();
  if (old) fetch('/leave', {method:'POST', headers:{Authorization:'Bearer '+old}, keepalive:true}).catch(()=>{});
  closeKeyboard();
  showConnection(false,message);
}
el('pair').onsubmit = async event => {
  event.preventDefault();
  const submit = el('pair').querySelector('button');
  submit.disabled = true;
  try {
    const r = await fetch('/pair', {method:'POST', headers:{'X-Aura-Code':el('code').value}});
    const text = await r.text();
    if (!r.ok) { showConnection(false,text); return; }
    token = text; sequence = 0; lastReply = Date.now();
    setPaused(false);
    el('code').value = '';
    showConnection(true,'');
  } catch { showConnection(false,'Could not reach the puck. Check Wi-Fi and try again.'); }
  finally { submit.disabled = false; }
};
el('leave').onclick = () => end('Disconnected');
function frame(buttons, x=0, y=0, wheel=0, pan=0) {
  if (!token || reconnecting) return;
  x=Math.round(x); y=Math.round(y); wheel=Math.round(wheel); pan=Math.round(pan);
  const parts = Math.max(1,Math.ceil(Math.max(Math.abs(x),Math.abs(y),Math.abs(wheel),Math.abs(pan))/127));
  if (!Number.isFinite(parts) || queue.length + parts > 256) {
    recover();
    return;
  }
  for (let left=parts;left>0;left--) {
    const dx=Math.trunc(x/left), dy=Math.trunc(y/left), dw=Math.trunc(wheel/left), dh=Math.trunc(pan/left);
    queue.push([buttons,dx,dy,dw,dh]); x-=dx; y-=dy; wheel-=dw; pan-=dh;
  }
  flush();
}
async function flush(heartbeat=false) {
  if (!token || sending || (!queue.length && !heartbeat)) return;
  if (reconnecting && Date.now()-lastReply > 45000) {
    end('Connection expired. Enter the current code on the puck.');
    return;
  }
  sending=true;
  const active=token, recovering=reconnecting;
  const action = queue.length && !Array.isArray(queue[0]) ? queue.shift() : null;
  const edit = action && typeof action === 'object' ? action : null;
  const headers = {Authorization:'Bearer '+active, 'X-Aura-Sequence':String(++sequence)};
  let path = '/ping';
  if (recovering) {
    path = '/input';
    headers['X-Aura-Input'] = 'p,0;0,0,0,0;h,' + (paused ? 1 : 0);
  } else if (edit) {
    path = '/type';
    headers['X-Aura-Key'] = edit.key;
  } else if (action === 'RECENTER') path = '/recenter';
  else if (action) {
    path = '/navigate';
    headers['X-Aura-Action'] = action;
  } else if (queue.length) {
    path = '/input';
    const nextAction = queue.findIndex(item => !Array.isArray(item));
    const count = Math.min(24, nextAction < 0 ? queue.length : nextAction);
    headers['X-Aura-Input'] = queue.splice(0,count).map(f=>f.join(',')).join(';');
  }
  const abort = new AbortController();
  const timeout = setTimeout(()=>abort.abort(),action ? 12000 : 5500);
  try {
    const r=await fetch(path,{method:'POST',headers,signal:abort.signal,body:edit?.text || undefined});
    await r.text();
    if (token !== active) return;
    if (r.status===401 || r.status===403) {
      end('Session ended. Enter the current code on the puck.');
      return;
    }
    if (action && r.status === 503) {
      if (edit) { queue=[]; closeKeyboard(); }
      el('status').textContent = edit ? 'Typing interrupted. Check the text on the Aura.' : 'The Aura could not open that control.';
      return;
    }
    if (!r.ok) throw new Error();
    lastReply=Date.now();
    if (recovering) {
      reconnecting=false;
      el('status').textContent=paused ? 'Paused for hand tracking' : '';
    }
  } catch { if (token===active) recover(); }
  finally {
    clearTimeout(timeout);
    sending=false;
    if (queue.length && !reconnecting) flush();
  }
}
function recover() {
  // The puck may already have applied a request whose reply was lost.
  // Resume with a new sequence and all buttons released.
  queue = [];
  clearTouch();
  closeKeyboard();
  baseline = null;
  reconnecting = true;
  el('status').textContent = 'Reconnecting to Aura…';
}
setInterval(()=>{ if (!document.hidden) flush(true); },1500);
window.addEventListener('online',()=>flush(true));
function center() {
  let x=0,y=0;
  for (const p of pointers.values()) { x+=p.x; y+=p.y; }
  return {x:x/pointers.size,y:y/pointers.size};
}
function click(button) { frame(button); frame(0); }
function contacts(distance) {
  if (!token || reconnecting) return;
  const value = Math.min(8192, Math.round(distance));
  const tail = queue[queue.length-1], before = queue[queue.length-2];
  if (value > 0 && tail?.[0] === 'p' && tail[1] > 0 && before?.[0] === 'p' && before[1] > 0)
    tail[1] = value;
  else if (queue.length < 256) queue.push(['p',value]);
  else { recover(); return; }
  flush();
}
function touchPair() {
  const [a,b] = pointers.values();
  return {x:(a.x+b.x)/2, y:(a.y+b.y)/2, span:Math.max(1,Math.hypot(a.x-b.x,a.y-b.y))};
}
function movePair() {
  pairFrame = 0;
  if (!pairStart || pointers.size !== 2 || secondLifted) return;
  const now = touchPair();
  if (!pairMode) {
    const travel = Math.hypot(now.x-pairStart.x, now.y-pairStart.y);
    const spread = Math.abs(now.span-pairStart.span);
    if (spread > 8 && spread > travel*1.5) {
      pairMode='pinch';
      baseline=null;
      contacts(pairStart.span);
    } else if (travel > 8 && travel >= spread*.85) pairMode='scroll';
    else return;
  }
  twoFingerTap=false;
  moved=true;
  if (pairMode==='pinch') contacts(now.span);
  else scroll(now.x-last.x, last.y-now.y);
  last=now;
}
function finishPair() {
  if (pairMode==='pinch') contacts(0);
  cancelAnimationFrame(pairFrame);
  pairFrame=0;
  pairMode='';
  pairStart=null;
}
function finishIndirectPinch() {
  clearTimeout(indirectTimer);
  if (indirectSpan) contacts(0);
  indirectSpan=0;
}
function scroll(horizontal, vertical) {
  if (paused) return;
  const gain = speeds.scroll * (reverseScroll.checked ? -1 : 1);
  wheelCarry += vertical * gain;
  panCarry += horizontal * gain;
  const wheel = Math.trunc(wheelCarry / 20), pan = Math.trunc(panCarry / 20);
  wheelCarry -= wheel * 20;
  panCarry -= pan * 20;
  if (wheel || pan) frame(0, 0, 0, wheel, pan);
}
pad.onpointerdown = e => {
  if (paused || reconnecting || (e.button!==0 && !(e.pointerType==='mouse' && e.button===2))) return;
  finishIndirectPinch();
  e.preventDefault(); pad.setPointerCapture(e.pointerId);
  surface.classList.add('touching');
  pointers.set(e.pointerId,{x:e.clientX,y:e.clientY,downX:e.clientX,downY:e.clientY});
  last=center(); clearTimeout(holdTimer);
  if (pointers.size===1) {
    start=last; moved=multi=false;
    tapStarted=e.timeStamp;
    if (e.button===2) { rightMouse=true; frame(2); return; }
    holdTimer=setTimeout(()=>{ held=true; frame(1); },450);
  } else {
    if (pointers.size===2 && !multi) pairStart=touchPair();
    else finishPair();
    twoFingerTap=pointers.size===2 && !multi && !held && !moved && !rightMouse;
    multi=true;
    if (held || rightMouse) frame(0);
    held=rightMouse=false;
  }
};
function updatePoint(e) {
  const point=pointers.get(e.pointerId);
  point.x=e.clientX; point.y=e.clientY;
  if (Math.hypot(point.x-point.downX,point.y-point.downY)>8) twoFingerTap=false;
}
pad.onpointermove = e => {
  if (!pointers.has(e.pointerId)) return;
  updatePoint(e);
  if (multi) {
    if (pointers.size === 2 && pairStart && !secondLifted && !pairFrame) pairFrame=requestAnimationFrame(movePair);
    return;
  }
  const next=center();
  if (!multi && !held && !moved && Math.hypot(next.x-start.x,next.y-start.y)<4) return;
  moved=true; clearTimeout(holdTimer);
  carryX += (next.x-last.x)*speeds.thumb;
  carryY += (next.y-last.y)*speeds.thumb;
  const dx = Math.trunc(carryX), dy = Math.trunc(carryY);
  carryX -= dx; carryY -= dy;
  if (dx || dy) frame(rightMouse?2:held?1:0,dx,dy);
  last=next;
};
pad.onpointerup = e => {
  if (!pointers.has(e.pointerId)) return;
  updatePoint(e);
  if (pairStart) {
    cancelAnimationFrame(pairFrame);
    movePair();
    finishPair();
  }
  pointers.delete(e.pointerId);
  clearTimeout(holdTimer);
  if (pointers.size) { secondLifted=true; last=center(); return; }
  if (held || rightMouse) frame(0);
  else if (multi && twoFingerTap && e.timeStamp-tapStarted<=300) click(2);
  else if (!multi && !moved && Math.hypot(e.clientX-start.x,e.clientY-start.y)<4) click(1);
  clearTouch();
};
function cancel() { finishPair(); finishIndirectPinch(); if (held || rightMouse) frame(0); clearTouch(); }
pad.onpointercancel=cancel;
pad.onlostpointercapture=e=>{if(pointers.has(e.pointerId)) cancel();};
pad.oncontextmenu=e=>{e.preventDefault();};
pad.addEventListener('wheel', e => {
  e.preventDefault();
  const scale = e.deltaMode === 1 ? 16 : e.deltaMode === 2 ? 200 : 1;
  // Chromium and Firefox expose a laptop trackpad pinch as a Ctrl+wheel event.
  if (e.ctrlKey && pointers.size === 0) {
    if (paused || reconnecting || !token) return;
    if (!indirectSpan) { indirectSpan=160; contacts(indirectSpan); baseline=null; }
    indirectSpan=Math.max(8,Math.min(4096,indirectSpan*Math.exp(-e.deltaY*scale*.012)));
    contacts(indirectSpan);
    clearTimeout(indirectTimer);
    indirectTimer=setTimeout(finishIndirectPinch,180);
    return;
  }
  scroll(e.deltaX * scale, -e.deltaY * scale);
}, {passive:false});
window.addEventListener('blur',cancel);
window.addEventListener('pagehide',e=>{if (!e.persisted) end('Disconnected');});
document.addEventListener('visibilitychange',()=>{
  if (document.hidden) { queue=[]; closeKeyboard(); contacts(0); clearTouch(); frame(0); baseline=null; }
  else flush(true);
});
window.addEventListener('pageshow',e=>{if(e.persisted) flush(true);});

function sendAction(action) {
  if (!token || paused || reconnecting || queue.length >= 256) return;
  cancel();
  queue.push(action);
  flush();
}
for (const button of navigationButtons) {
  button.onclick=()=>sendAction(button.dataset.action);
}
el('recenter').onclick=()=>sendAction('RECENTER');
for (const button of document.querySelectorAll('.edge')) {
  let contact = null;
  button.onpointerdown=e=>{
    if(contact || !e.isPrimary || e.button!==0) return;
    contact={id:e.pointerId,x:e.clientX,y:e.clientY};
    button.setPointerCapture(e.pointerId);
  };
  button.onpointerup=e=>{
    if(contact?.id!==e.pointerId) return;
    const dy=e.clientY-contact.y, dx=e.clientX-contact.x;
    contact=null;
    if(Math.abs(dy)>=48 && Math.abs(dy)>1.5*Math.abs(dx)) sendAction(dy<0?'RECENTS':'QUICK_SETTINGS');
    else if(Math.hypot(dx,dy)<=8) sendAction('QUICK_SETTINGS');
  };
  button.onpointercancel=button.onlostpointercapture=()=>{contact=null;};
  button.onclick=e=>{if(e.detail===0) sendAction('QUICK_SETTINGS');};
}
for (const name of ['help','settings']) el(name+'Open').onclick=()=>{
  cancel();
  el(name+'Panel').showModal();
};
function setPaused(value) {
  paused = value;
  if (value) { queue = []; closeKeyboard(); cancel(); frame(0); }
  if (token && !reconnecting) { queue.push(['h',value?1:0]); flush(); }
  baseline = null;
  el('hands').hidden = value;
  el('resume').hidden = !value;
  pad.classList.toggle('paused',value);
  for (const button of [el('recenter'),el('keyboard'),...document.querySelectorAll('.edge'),...navigationButtons]) button.disabled = value;
  el('status').textContent = value ? 'Paused for hand tracking' : '';
}
el('hands').onclick = () => { setPaused(true); el('resume').focus(); };
el('resume').onclick = () => { setPaused(false); el('hands').focus(); };

const typing = el('typing'), caret = '\u200b';
let composing = false;
// Some mobile keyboards cover the layout viewport. Fit the controls to the visible area
// as soon as the keyboard opens, including while Safari animates or pans the page.
const page = document.querySelector('main');
const viewport = window.visualViewport;
let beforeKeyboard = 0, measuredKeyboard = false, touchKeyboard = false, resizeFrame = 0;
function fitKeyboard() {
  if (!beforeKeyboard) return;
  const top = viewport ? viewport.pageTop : window.scrollY;
  let height = viewport ? viewport.height : window.innerHeight;
  const keyboard = navigator.virtualKeyboard?.boundingRect;
  if (keyboard?.height && keyboard.width >= page.clientWidth * 0.75)
    height = Math.min(height, keyboard.top - (viewport?.offsetTop || 0));
  if (beforeKeyboard - height > 90) measuredKeyboard = true;
  // Reserve space immediately on touch screens that have not reported the keyboard yet.
  if (!measuredKeyboard && (touchKeyboard || matchMedia('(pointer: coarse)').matches)) height *= 0.5;
  page.style.setProperty('--pad-top', top + 'px');
  page.style.setProperty('--pad-height', Math.max(0, height) + 'px');
}
function scheduleFit() {
  if (!beforeKeyboard || resizeFrame) return;
  resizeFrame = requestAnimationFrame(() => { resizeFrame = 0; fitKeyboard(); });
}
function keyboardLayout(open) {
  if (open) {
    beforeKeyboard = viewport?.height || window.innerHeight;
    measuredKeyboard = false;
    fitKeyboard();
    page.classList.add('keyboard-open');
    scheduleFit();
  } else {
    beforeKeyboard = 0;
    cancelAnimationFrame(resizeFrame);
    resizeFrame = 0;
    page.classList.remove('keyboard-open');
    page.style.removeProperty('--pad-height');
    page.style.removeProperty('--pad-top');
  }
}
viewport?.addEventListener('resize', scheduleFit);
viewport?.addEventListener('scroll', scheduleFit);
window.addEventListener('resize', scheduleFit);
navigator.virtualKeyboard?.addEventListener('geometrychange', scheduleFit);

function resetTyping() {
  composing = false;
  typing.value = caret;
  typing.setSelectionRange(1,1);
}
function closeKeyboard() {
  keyboardLayout(false);
  typing.hidden = true;
  typing.blur();
  resetTyping();
  el('keyboard').setAttribute('aria-pressed','false');
}
el('keyboard').onclick=()=>{
  if (!typing.hidden && document.activeElement===typing) { closeKeyboard(); return; }
  if (!token || paused || reconnecting) return;
  keyboardLayout(true);
  typing.hidden=false;
  resetTyping();
  typing.focus({preventScroll:true});
  el('keyboard').setAttribute('aria-pressed','true');
};
// Keep focus on the text field until the keyboard toggle has handled the tap.
el('controls').addEventListener('pointerdown', event => {
  const button = event.target.closest('button');
  if (!button) return;
  if (button === el('keyboard')) touchKeyboard = event.pointerType === 'touch';
  // Keep keyboard focus and the buttons in place until the tap's action is delivered.
  if (button === el('keyboard') || document.activeElement === typing) event.preventDefault();
});
typing.onblur=()=>{ if (!typing.hidden) closeKeyboard(); };
function queueKey(key,text='') {
  if (!token || paused || reconnecting || typing.hidden) return;
  if (queue.length>=256) { recover(); return; }
  const tail=queue[queue.length-1];
  if (text && tail?.key===key && tail.text.length+text.length<=128) tail.text+=text;
  else queue.push({key,text});
  flush();
}
function submitText() {
  if (composing || typing.hidden) return;
  const value=typing.value;
  resetTyping();
  if (!value) { queueKey('backspace'); return; }
  const text=value.startsWith(caret)?value.slice(1):value;
  if (!text) return;
  if (text.length>1024) { el('status').textContent='Send up to 1,024 characters at a time.'; return; }
  const chunks=text.match(/[\s\S]{1,64}/gu);
  if (/[^ -~]/.test(text) && !el('allowPaste').checked) {
    el('status').textContent='Enable clipboard typing in Pointer settings to send this character.';
    return;
  }
  for (const chunk of chunks) queueKey(/[^ -~]/.test(chunk)?'paste':'text',chunk);
}
typing.oncompositionstart=()=>{composing=true;};
typing.oncompositionend=()=>{composing=false;queueMicrotask(submitText);};
typing.oninput=e=>{if (!e.isComposing) submitText();};
typing.onkeydown=e=>{
  if (composing || e.isComposing || (e.key!=='Backspace' && e.key!=='Enter')) return;
  e.preventDefault(); queueKey(e.key==='Enter'?'enter':'backspace'); resetTyping();
};
typing.onbeforeinput=e=>{
  if (composing || !e.cancelable) return;
  if (['deleteContentBackward','insertLineBreak','insertParagraph'].includes(e.inputType)) {
    e.preventDefault(); queueKey(e.inputType==='deleteContentBackward'?'backspace':'enter'); resetTyping();
  }
};

let listening = false, motionAttempt = 0, sampleTimer, baseline = null, wristX = 0, wristY = 0;
const sensor = window.DeviceOrientationEvent;
const motionAvailable = window.isSecureContext && !!sensor;
function stopMotion(message = '') {
  ++motionAttempt;
  clearTimeout(sampleTimer);
  window.removeEventListener('deviceorientation', aimSample);
  listening = false;
  baseline = null;
  el('aim').disabled = !motionAvailable;
  el('aim').textContent = 'Enable wrist aiming';
  el('wristSetting').hidden = true;
  el('motionStatus').textContent = message || (!window.isSecureContext ?
    'For wrist aiming, set up Browser HTTPS in Connections on the puck and open its HTTPS address.' :
    !sensor ? 'This browser does not offer orientation sensors.' : '');
}
function aimSample(event) {
  if (![event.alpha,event.beta,event.gamma].every(Number.isFinite)) return;
  if (el('wristSetting').hidden) {
    clearTimeout(sampleTimer);
    el('motionStatus').textContent = 'Wrist aiming enabled';
    el('wristSetting').hidden = false;
  }
  if (!token || paused || pairMode==='pinch' || indirectSpan || document.hidden) { baseline = null; return; }
  const radians = Math.PI/180;
  const angle = (window.screen.orientation?.angle ?? window.orientation ?? 0)*radians;
  const beta = event.beta*radians, gamma = event.gamma*radians;
  // Project the top edge of the displayed trackpad onto the world horizontal plane.
  const x = Math.cos(gamma)*Math.sin(angle);
  const y = Math.sin(beta)*Math.sin(gamma)*Math.sin(angle) + Math.cos(beta)*Math.cos(angle);
  const z = -Math.cos(beta)*Math.sin(gamma)*Math.sin(angle) + Math.sin(beta)*Math.cos(angle);
  if (Math.hypot(x,y) < 0.15) { baseline = null; return; }
  const yaw = Math.atan2(x,y)-event.alpha*radians, pitch = Math.atan2(z,Math.hypot(x,y));
  const previous = baseline;
  baseline = {yaw,pitch,angle,time:event.timeStamp};
  if (!previous || angle !== previous.angle || event.timeStamp-previous.time > 200) { wristX=wristY=0; return; }
  const turn = yaw-previous.yaw, gain = 850*speeds.wrist;
  wristX += Math.atan2(Math.sin(turn),Math.cos(turn))*gain;
  wristY -= (pitch-previous.pitch)*gain;
  const dx = Math.trunc(wristX), dy = Math.trunc(wristY);
  wristX -= dx; wristY -= dy;
  if (dx || dy) frame(held?1:0,dx,dy);
}
el('aim').onclick = async () => {
  if (listening) { stopMotion(); return; }
  const attempt = ++motionAttempt;
  el('aim').disabled = true;
  try {
    if (typeof sensor.requestPermission === 'function' && await sensor.requestPermission() !== 'granted')
      throw new Error();
    if (attempt !== motionAttempt || !token) return;
    listening = true;
    el('aim').disabled = false;
    el('aim').textContent = 'Turn off wrist aiming';
    el('motionStatus').textContent = 'Waiting for a motion sensor…';
    window.addEventListener('deviceorientation',aimSample);
    sampleTimer = setTimeout(() => stopMotion('This browser did not provide motion readings.'),4000);
  } catch { if (attempt === motionAttempt) stopMotion('Motion access was not granted. You can still use touch.'); }
};
stopMotion();
