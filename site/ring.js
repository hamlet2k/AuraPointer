const target = document.querySelector(".target");
const score = document.querySelector("#score");
const positions = [[72, 50], [28, 50], [50, 25], [50, 75]];
let hits = 0;
let timer;

function cancelHold() {
  clearTimeout(timer);
  target.classList.remove("holding");
}

function hit() {
  cancelHold();
  hits += 1;
  const [x, y] = positions[hits % positions.length];
  target.style.left = x + "%";
  target.style.top = y + "%";
  score.textContent = hits + (hits === 1 ? " hit" : " hits");
}

target.addEventListener("pointerenter", event => {
  if (event.pointerType === "touch") return;
  cancelHold();
  target.classList.add("holding");
  timer = setTimeout(hit, 550);
});
target.addEventListener("pointerleave", cancelHold);
target.addEventListener("pointercancel", cancelHold);
target.addEventListener("click", hit);
window.addEventListener("blur", cancelHold);
