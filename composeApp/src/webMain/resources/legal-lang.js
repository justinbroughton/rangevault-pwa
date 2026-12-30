(function () {
  var SUPPORTED = ["en", "es", "pt", "fr", "de", "it", "pl", "cs", "nl", "sv", "nb", "fi"];
  var STORAGE_KEY = "rv_legal_lang";
  var select = document.getElementById("langSelect");
  var table = window.RANGEVAULT_LEGAL_I18N || {};

  function normalizeLocale(raw) {
    if (!raw) return null;
    var code = String(raw).trim().toLowerCase().split(/[-_]/)[0];
    if (code === "no" || code === "nn") code = "nb";
    return SUPPORTED.indexOf(code) >= 0 ? code : null;
  }

  function detectInitialLocale() {
    try {
      var params = new URLSearchParams(window.location.search);
      var fromQuery = normalizeLocale(params.get("lang"));
      if (fromQuery) return fromQuery;
    } catch (_) {}
    try {
      var saved = normalizeLocale(window.localStorage.getItem(STORAGE_KEY));
      if (saved) return saved;
    } catch (_) {}
    var langs = (navigator.languages && navigator.languages.length) ? navigator.languages : [navigator.language];
    for (var i = 0; i < langs.length; i++) {
      var match = normalizeLocale(langs[i]);
      if (match) return match;
    }
    return "en";
  }

  function applyLocale(locale) {
    var loc = normalizeLocale(locale) || "en";
    var dict = table[loc] || table.en;
    if (!dict) return;

    document.documentElement.lang = loc;
    if (select) select.value = loc;

    var titleKey = document.body.getAttribute("data-title-key");
    if (titleKey && dict[titleKey]) {
      document.title = dict[titleKey];
    }

    var nodes = document.querySelectorAll("[data-i18n]");
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      var key = el.getAttribute("data-i18n");
      var val = dict[key] || (table.en && table.en[key]);
      if (typeof val === "string") {
        el.innerHTML = val;
      }
    }

    // Preserve ?lang= when navigating between /privacy, /terms, /support if query param was explicit
    var links = document.querySelectorAll("a[data-legal-link]");
    for (var j = 0; j < links.length; j++) {
      var href = links[j].getAttribute("href") || "";
      var base = href.split("?")[0];
      links[j].setAttribute("href", base);
    }
  }

  var current = detectInitialLocale();
  if (select) {
    select.addEventListener("change", function () {
      var chosen = normalizeLocale(select.value) || "en";
      try {
        window.localStorage.setItem(STORAGE_KEY, chosen);
      } catch (_) {}
      applyLocale(chosen);
    });
  }
  applyLocale(current);
})();
