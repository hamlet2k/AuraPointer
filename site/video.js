const videoDemo = document.querySelector(".video-demo video");
const playDemo = document.querySelector(".play-demo");

videoDemo.controls = false;
playDemo.hidden = false;
playDemo.addEventListener("click", () => {
  playDemo.hidden = true;
  videoDemo.controls = true;
  videoDemo.focus();
  videoDemo.play().catch(() => {
    playDemo.hidden = false;
    playDemo.focus();
  });
});
