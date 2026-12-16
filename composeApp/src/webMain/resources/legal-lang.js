(function () {
  var en = document.getElementById("en-content");
  var es = document.getElementById("es-content");
  var btn = document.getElementById("langToggle");
  if (!en || !es || !btn) return;
  var isEs = (navigator.language || "").toLowerCase().startsWith("es");
  function render() {
    en.classList.toggle("hidden", isEs);
    es.classList.toggle("hidden", !isEs);
    btn.textContent = isEs ? "English" : "Español";
  }
  btn.addEventListener("click", function () {
    isEs = !isEs;
    render();
  });
  render();
})();
