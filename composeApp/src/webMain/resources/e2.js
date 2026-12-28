(function () {
  const iosBtn = document.getElementById("iosBtn");
  const androidBtn = document.getElementById("androidBtn");
  const copyBtn = document.getElementById("copyCodeBtn");
  const code = "E2VAULT";

  const ua = (navigator.userAgent || "").toLowerCase();
  if (ua.includes("android") && iosBtn && androidBtn) {
    iosBtn.classList.remove("btn-primary");
    androidBtn.classList.add("btn-primary");
    androidBtn.parentNode.insertBefore(androidBtn, iosBtn);
  }

  if (copyBtn) {
    copyBtn.addEventListener("click", async function () {
      try {
        if (navigator.clipboard && navigator.clipboard.writeText) {
          await navigator.clipboard.writeText(code);
        } else {
          const tmp = document.createElement("textarea");
          tmp.value = code;
          document.body.appendChild(tmp);
          tmp.select();
          document.execCommand("copy");
          document.body.removeChild(tmp);
        }
        copyBtn.textContent = "Copied E2VAULT ✓";
        setTimeout(function () {
          copyBtn.textContent = "Copy Code";
        }, 2000);
      } catch (_) {
        copyBtn.textContent = "Code: E2VAULT";
      }
    });
  }
})();
