// Requests microphone access for the extension origin (granted once, reused by the side panel).
const result = document.getElementById("result");
navigator.mediaDevices.getUserMedia({ audio: true })
  .then((stream) => {
    stream.getTracks().forEach((t) => t.stop());
    result.textContent = "Permission granted ✓ — you can close this tab.";
    result.className = "ok";
  })
  .catch((err) => {
    result.textContent = "Permission denied: " + err.message;
    result.className = "err";
  });
