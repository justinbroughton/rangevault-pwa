/* RangeVault Offline-First Service Worker (Build-Stamped Cache + MIME-Guarded + Non-Intrusive Update Banner) */
const CACHE_NAME = "rangevault-shell-__BUILD_VERSION__";

const APP_SHELL_URLS = [
  "/",
  "/index.html",
  "/styles.css",
  "/boot.js",
  "/manifest.json",
  "/icon.svg",
  "/icon-maskable.svg"
];

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => {
      return Promise.allSettled(APP_SHELL_URLS.map((url) => cache.add(url)));
    })
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(
        keys
          .filter((key) => key !== CACHE_NAME)
          .map((key) => caches.delete(key))
      )
    ).then(() => self.clients.claim())
  );
});

self.addEventListener("message", (event) => {
  if (event.data && event.data.type === "SKIP_WAITING") {
    self.skipWaiting();
  }
});

function hasExpectedContentType(res, pathname) {
  const ct = (res.headers.get("content-type") || "").toLowerCase();
  if (pathname.endsWith(".wasm")) return ct.includes("application/wasm");
  if (pathname.endsWith(".js") || pathname.endsWith(".mjs")) return ct.includes("javascript");
  if (pathname.endsWith(".css")) return ct.includes("text/css");
  if (pathname.endsWith(".json")) return ct.includes("json");
  return true;
}

self.addEventListener("fetch", (event) => {
  const req = event.request;
  if (req.method !== "GET") return;

  const url = new URL(req.url);
  // Only cache same-origin app shell & static assets; never intercept Firebase/Google API or /__/auth traffic
  if (url.origin !== self.location.origin) return;
  if (url.pathname.startsWith("/__/")) return;
  if (url.pathname === "/privacy" || url.pathname === "/privacy.html" || url.pathname === "/terms" || url.pathname === "/terms.html" || url.pathname === "/support" || url.pathname === "/support.html" || url.pathname === "/legal-lang.js" || url.pathname === "/legal-data.js") return;

  // Navigation requests: network-first so updates land immediately, with offline index.html fallback
  if (req.mode === "navigate") {
    event.respondWith(
      fetch(req)
        .then((res) => {
          if (res.ok && (res.headers.get("content-type") || "").toLowerCase().includes("text/html")) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((c) => c.put("/index.html", copy));
          }
          return res;
        })
        .catch(() => caches.match("/index.html"))
    );
    return;
  }

  // Network-first (with instant offline cache fallback) for unhashed JS/CSS/config entrypoints
  const isUnhashedEntry =
    url.pathname.endsWith("/firebase-config.js") ||
    url.pathname.endsWith("/boot.js") ||
    url.pathname.endsWith("/styles.css") ||
    url.pathname.endsWith("/manifest.json") ||
    url.pathname.endsWith("/rangevault-wasm.js") ||
    url.pathname.endsWith("/rangevault-js.js");

  if (isUnhashedEntry) {
    event.respondWith(
      fetch(req)
        .then((res) => {
          if (res.ok && hasExpectedContentType(res, url.pathname)) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((c) => c.put(req, copy));
          }
          return res;
        })
        .catch(() => caches.match(req, { ignoreSearch: true }))
    );
    return;
  }

  // CacheFirst for immutable content-hashed .wasm binaries, fonts, and SVG/PNG icons
  const isImmutableAsset = /\.(wasm|mjs|svg|png|webp|woff2?|ttf)$/i.test(url.pathname);
  if (isImmutableAsset) {
    event.respondWith(
      caches.match(req).then((cached) => {
        if (cached && hasExpectedContentType(cached, url.pathname)) return cached;
        return fetch(req).then((res) => {
          if (res.ok && hasExpectedContentType(res, url.pathname)) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((c) => c.put(req, copy));
          }
          return res;
        });
      })
    );
  }
});
