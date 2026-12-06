'use strict';
const el = id => document.getElementById(id);
const pad = el('pad');
let token = '', sequence = 0, sending = false, queue = [], held = false;
let last = null, start = null, multi = false, moved = false, holdTimer, wheelCarry = 0;
const pointers = new Map();

function clearTouch() {
  clearTimeout(holdTimer);
  pointers.clear();
  last = start = null;
  held = multi = moved = false;
  wheelCarry = 0;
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
  const active=token, rows=queue.splice(0,24);
  try {
    const r=await fetch('/input',{method:'POST',headers:{Authorization:'Bearer '+active,
      'X-Aura-Sequence':String(++sequence),'X-Aura-Input':rows.map(f=>f.join(',')).join(';')}});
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
  wheelCarry+=distance;
  const steps=Math.trunc(wheelCarry/20);
  if (steps) { wheelCarry-=steps*20; frame(0,0,0,steps); }
}
pad.onpointerdown = e => {
  if (e.button!==0) return;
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
  else if (!multi) frame(held?1:0,next.x-last.x,next.y-last.y);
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
document.addEventListener('visibilitychange',()=>{if(document.hidden) cancel();});
