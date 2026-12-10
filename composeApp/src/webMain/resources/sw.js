/* RangeVault Offline-First Service Worker (CacheFirst App Shell + Non-Intrusive Update Banner) */
const CACHE_NAME = "rangevault-shell-v3";

const APP_SHELL_URLS = [
  "/",
  "/index.html",
  "/styles.css",
  "/boot.js",
  "/manifest.json",
  "/icon.svg",
  "/icon-maskable.svg",
  "/rangevault-wasm.js"
];

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => {
      // Best-effort precache so optional fallback bundles don't abort install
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

self.addEventListener("fetch", (event) => {
  const req = event.request;
  if (req.method !== "GET") return;

  const url = new URL(req.url);
  // Only cache same-origin app shell & static assets; never intercept Firebase/Google API traffic
  if (url.origin !== self.location.origin) return;

  // Network-first for dynamic runtime firebase-config.js, boot.js, and styles.css (with offline cache fallback)
  if (
    url.pathname.endsWith("/firebase-config.js") ||
    url.pathname.endsWith("/boot.js") ||
    url.pathname.endsWith("/styles.css")
  ) {
    event.respondWith(
      fetch(req)
        .then((res) => {
          if (res.ok) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((c) => c.put(req, copy));
          }
          return res;
        })
        .catch(() => caches.match(req))
    );
    return;
  }

  // Navigation requests: serve cached index.html offline
  if (req.mode === "navigate") {
    event.respondWith(
      fetch(req)
        .then((res) => {
          if (res.ok) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((c) => c.put("/index.html", copy));
          }
          return res;
        })
        .catch(() => caches.match("/index.html"))
    );
    return;
  }

  // CacheFirst for .wasm, .js, .mjs, fonts, CSS, and icons so RangeVault boots with zero signal
  const isStaticAsset = /\.(wasm|js|mjs|css|svg|png|webp|woff2?|ttf)$/i.test(url.pathname) ||
    url.pathname.endsWith("/manifest.json");

  if (isStaticAsset) {
    event.respondWith(
      caches.match(req).then((cached) => {
        if (cached) return cached;
        return fetch(req).then((res) => {
          if (res.ok) {
            const copy = res.clone();
            caches.open(CACHE_NAME).then((c) => c.put(req, copy));
          }
          return res;
        });
      })
    );
  }
});
