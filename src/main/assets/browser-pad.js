'use strict';
const el = id => document.getElementById(id);
const pad = el('pad');
let token = '', sequence = 0, sending = false, queue = [], held = false;
let last = null, start = null, multi = false, moved = false, holdTimer, wheelCarry = 0;
const pointers = new Map();
const navigationButtons = document.querySelectorAll('[data-action]');
let paused = false, carryX = 0, carryY = 0;
const speeds = {};
for (const name of ['thumb','scroll','wrist']) {
  const input = el(name), key = 'aura-pad-' + name;
  try {
    const saved = Number(localStorage.getItem(key));
    if (saved >= Number(input.min) && saved <= Number(input.max)) input.value = saved;
  } catch { /* Private browsing can disable storage. */ }
  const update = () => {
    speeds[name] = Number(input.value);
    el(name+'Value').value = input.value + '×';
  };
  update();
  input.oninput = () => {
    update();
    try { localStorage.setItem(key,input.value); } catch { /* Available for this session. */ }
  };
}

function clearTouch() {
  clearTimeout(holdTimer);
  pointers.clear();
  last = start = null;
  held = multi = moved = false;
  wheelCarry = 0;
  carryX = carryY = 0;
}
function screen(connected, status) {
  el('controls').hidden = el('leave').hidden = !connected;
  el('entry').hidden = connected;
  el('status').textContent = status;
}
function end(message) {
  const old = token;
  token = '';
  queue = [];
  clearTouch();
  stopMotion();
  if (old) fetch('/leave', {method:'POST', headers:{Authorization:'Bearer '+old}, keepalive:true}).catch(()=>{});
  screen(false,message);
}
el('pair').onsubmit = async event => {
  event.preventDefault();
  const submit = el('pair').querySelector('button');
  submit.disabled = true;
  try {
    const r = await fetch('/pair', {method:'POST', headers:{'X-Aura-Code':el('code').value}});
    const text = await r.text();
    if (!r.ok) { screen(false,text); return; }
    token = text; sequence = 0;
    setPaused(false);
    el('code').value = '';
    screen(true,'Connected to Aura');
  } catch { screen(false,'Could not reach the puck. Check Wi-Fi and try again.'); }
  finally { submit.disabled = false; }
};
el('leave').onclick = () => end('Disconnected');
function frame(buttons, x=0, y=0, wheel=0) {
  if (!token) return;
  x=Math.round(x); y=Math.round(y); wheel=Math.round(wheel);
  const parts = Math.max(1,Math.ceil(Math.max(Math.abs(x),Math.abs(y),Math.abs(wheel))/127));
  if (!Number.isFinite(parts) || queue.length + parts > 256) {
    end('Connection too slow. Reconnect to continue.');
    return;
  }
  for (let left=parts;left>0;left--) {
    const dx=Math.trunc(x/left), dy=Math.trunc(y/left), dw=Math.trunc(wheel/left);
    queue.push([buttons,dx,dy,dw]); x-=dx; y-=dy; wheel-=dw;
  }
  flush();
}
async function flush(heartbeat=false) {
  if (!token || sending || (!queue.length && !heartbeat)) return;
  sending=true;
  const active=token;
  const action = typeof queue[0] === 'string' ? queue.shift() : null;
  const headers = {Authorization:'Bearer '+active, 'X-Aura-Sequence':String(++sequence)};
  if (action) headers['X-Aura-Action'] = action;
  else {
    const nextAction = queue.findIndex(item => typeof item === 'string');
    const count = Math.min(24, nextAction < 0 ? queue.length : nextAction);
    headers['X-Aura-Input'] = queue.splice(0,count).map(f=>f.join(',')).join(';');
  }
  try {
    const r=await fetch(action ? '/navigate' : '/input',{method:'POST',headers});
    if (action && r.status === 503) {
      if (token === active) el('status').textContent = 'The Aura could not open that control.';
      return;
    }
    if (!r.ok) throw new Error();
  } catch { if (token===active) end('Session ended. Enter the current code on the puck.'); }
  finally { sending=false; if (queue.length) flush(); }
}
setInterval(()=>flush(true),1500);
function center() {
  let x=0,y=0;
  for (const p of pointers.values()) { x+=p.x; y+=p.y; }
  return {x:x/pointers.size,y:y/pointers.size};
}
function click(button) { frame(button); frame(0); }
function scroll(distance) {
  if (paused) return;
  wheelCarry+=distance*speeds.scroll;
  const steps=Math.trunc(wheelCarry/20);
  if (steps) { wheelCarry-=steps*20; frame(0,0,0,steps); }
}
pad.onpointerdown = e => {
  if (paused || e.button!==0) return;
  e.preventDefault(); pad.setPointerCapture(e.pointerId);
  pointers.set(e.pointerId,{x:e.clientX,y:e.clientY});
  last=center(); clearTimeout(holdTimer);
  if (pointers.size===1) {
    start=last; moved=multi=false;
    holdTimer=setTimeout(()=>{ held=true; frame(1); },450);
  } else { multi=true; if (held) frame(0); held=false; }
};
pad.onpointermove = e => {
  if (!pointers.has(e.pointerId)) return;
  pointers.set(e.pointerId,{x:e.clientX,y:e.clientY});
  const next=center();
  if (!multi && !held && !moved && Math.hypot(next.x-start.x,next.y-start.y)<4) return;
  moved=true; clearTimeout(holdTimer);
  if (pointers.size>=2) scroll(last.y-next.y);
  else if (!multi) {
    carryX += (next.x-last.x)*speeds.thumb;
    carryY += (next.y-last.y)*speeds.thumb;
    const dx = Math.trunc(carryX), dy = Math.trunc(carryY);
    carryX -= dx; carryY -= dy;
    if (dx || dy) frame(held?1:0,dx,dy);
  }
  last=next;
};
pad.onpointerup = e => {
  if (!pointers.delete(e.pointerId)) return;
  clearTimeout(holdTimer);
  if (pointers.size) { last=center(); return; }
  if (held) frame(0); else if (!multi && !moved) click(1);
  clearTouch();
};
function cancel() { if (held) frame(0); clearTouch(); }
pad.onpointercancel=cancel;
pad.onlostpointercapture=e=>{if(pointers.has(e.pointerId)) cancel();};
pad.oncontextmenu=e=>{e.preventDefault();};
pad.addEventListener('wheel',e=>{e.preventDefault();scroll(-e.deltaY*(e.deltaMode===1?16:e.deltaMode===2?200:1));},{passive:false});
el('left').onclick=()=>click(1); el('right').onclick=()=>click(2);
window.addEventListener('blur',cancel);
window.addEventListener('pagehide',()=>end('Disconnected'));
document.addEventListener('visibilitychange',()=>{if(document.hidden) { cancel(); baseline = null; }});

for (const button of navigationButtons) {
  button.onclick = () => {
    if (!token || paused || queue.length >= 256) return;
    cancel();
    queue.push(button.dataset.action);
    flush();
  };
}
function setPaused(value) {
  paused = value;
  if (value) { queue = []; clearTouch(); frame(0); }
  baseline = null;
  el('hands').hidden = el('padLabel').hidden = value;
  el('resume').hidden = !value;
  pad.classList.toggle('paused',value);
  for (const button of [el('left'),el('right'),...navigationButtons]) button.disabled = value;
  el('status').textContent = value ? 'Paused for hand tracking' : 'Connected to Aura';
}
el('hands').onclick = () => { setPaused(true); el('resume').focus(); };
el('resume').onclick = () => { setPaused(false); el('hands').focus(); };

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
  if (!token || paused || document.hidden) { baseline = null; return; }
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
