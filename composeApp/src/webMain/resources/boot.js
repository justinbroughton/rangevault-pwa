(function () {
    "use strict";

    var appMounted = false;
    var recoveryShown = false;

    function setBootStatus(msg) {
        var el = document.getElementById("rv-boot-status");
        if (el) {
            el.textContent = msg;
        }
    }

    function resetCachesAndReload() {
        setBootStatus("Clearing stale cache and reloading...");
        var tasks = [];
        if ("serviceWorker" in navigator) {
            tasks.push(
                navigator.serviceWorker.getRegistrations().then(function (regs) {
                    return Promise.all(regs.map(function (r) { return r.unregister(); }));
                }).catch(function () {})
            );
        }
        if ("caches" in window) {
            tasks.push(
                caches.keys().then(function (keys) {
                    return Promise.all(keys.map(function (k) { return caches.delete(k); }));
                }).catch(function () {})
            );
        }
        Promise.all(tasks).finally(function () {
            window.location.reload();
        });
    }

    function showRecoveryButton(reason) {
        if (appMounted || recoveryShown) return;
        recoveryShown = true;
        setBootStatus(reason || "Startup is taking longer than expected.");
        var splash = document.getElementById("rangevault-splash");
        if (!splash) return;
        var btn = document.createElement("button");
        btn.type = "button";
        btn.textContent = "Reset Cache & Reload";
        btn.style.marginTop = "12px";
        btn.style.padding = "10px 18px";
        btn.style.borderRadius = "10px";
        btn.style.border = "1px solid #FF7043";
        btn.style.backgroundColor = "#FF7043";
        btn.style.color = "#140A07";
        btn.style.fontWeight = "700";
        btn.style.cursor = "pointer";
        btn.addEventListener("click", resetCachesAndReload);
        splash.appendChild(btn);
    }

    function hideSplashWhenCanvasReady() {
        var splash = document.getElementById("rangevault-splash");
        if (!splash) return;
        function isComposeMounted() {
            var target = document.getElementById("ComposeTarget");
            return Boolean(
                document.querySelector("canvas, compose-component") ||
                (target && target.children && target.children.length > 0)
            );
        }
        function dismiss() {
            appMounted = true;
            splash.classList.add("rv-hidden");
            setTimeout(function () {
                if (splash.parentNode) splash.parentNode.removeChild(splash);
            }, 300);
        }
        if (isComposeMounted()) {
            dismiss();
            return;
        }
        var observer = new MutationObserver(function () {
            if (isComposeMounted()) {
                dismiss();
                observer.disconnect();
            }
        });
        observer.observe(document.body, { childList: true, subtree: true });

        // Surface any uncaught boot error (e.g. stale Wasm hash returning HTML) instead of hanging silently
        window.addEventListener("error", function (ev) {
            if (!appMounted) {
                var msg = (ev && ev.message) ? String(ev.message) : "Unexpected startup error.";
                showRecoveryButton("Boot error: " + msg);
            }
        });
        window.addEventListener("unhandledrejection", function (ev) {
            if (!appMounted) {
                var msg = (ev && ev.reason && ev.reason.message) ? String(ev.reason.message) : "Failed to initialize engine.";
                showRecoveryButton("Boot error: " + msg);
            }
        });

        // Safety net if a stale Service Worker or slow network stalls boot
        setTimeout(function () {
            if (!appMounted) {
                showRecoveryButton("Still loading WebAssembly engine — tap below if stuck on a cached update.");
            }
        }, 20000);
    }

    function supportsWasmGC() {
        try {
            if (typeof WebAssembly !== "object" || typeof WebAssembly.validate !== "function") {
                return false;
            }
            // Minimal valid WasmGC module defining an empty struct type (section 1, len 3: 1 type, 0x5f struct, 0 fields)
            var wasmGcProbe = new Uint8Array([
                0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00,
                0x01, 0x03, 0x01, 0x5f, 0x00
            ]);
            return WebAssembly.validate(wasmGcProbe);
        } catch (_) {
            return false;
        }
    }

    function loadScript(src, onFail) {
        var script = document.createElement("script");
        script.src = src;
        script.async = true;
        script.onerror = function () {
            if (typeof onFail === "function") onFail();
        };
        document.body.appendChild(script);
    }

    function registerServiceWorker() {
        if (!("serviceWorker" in navigator)) return;
        navigator.serviceWorker.register("sw.js").then(function (reg) {
            globalThis.__RANGEVAULT_SW_REG__ = reg;

            function handleWaiting(worker) {
                if (!appMounted && worker) {
                    // Safe to activate immediately before the user has entered the app
                    worker.postMessage({ type: "SKIP_WAITING" });
                    return;
                }
                globalThis.__RANGEVAULT_SW_UPDATE_WAITING__ = true;
                window.dispatchEvent(new CustomEvent("rangevault-sw-update", { detail: reg }));
            }

            if (reg.waiting) {
                handleWaiting(reg.waiting);
            }

            reg.addEventListener("updatefound", function () {
                var newWorker = reg.installing;
                if (!newWorker) return;
                newWorker.addEventListener("statechange", function () {
                    if (newWorker.state === "installed" && navigator.serviceWorker.controller) {
                        handleWaiting(newWorker);
                    }
                });
            });

            var refreshing = false;
            navigator.serviceWorker.addEventListener("controllerchange", function () {
                if (refreshing) return;
                refreshing = true;
                window.location.reload();
            });
        }).catch(function () {
            // Service worker unavailable in restricted context; app still runs cleanly
        });
    }

    hideSplashWhenCanvasReady();
    registerServiceWorker();

    var buildQuery = "?v=__BUILD_VERSION__";
    if (supportsWasmGC()) {
        setBootStatus("Loading WebAssembly (WasmGC) engine...");
        loadScript("rangevault-wasm.js" + buildQuery, function () {
            setBootStatus("Switching to JavaScript fallback...");
            loadScript("js-fallback/rangevault-js.js" + buildQuery, function () {
                loadScript("rangevault-js.js" + buildQuery, function () {
                    showRecoveryButton("Failed to load application bundle.");
                });
            });
        });
    } else {
        setBootStatus("Loading JavaScript compatibility engine...");
        loadScript("js-fallback/rangevault-js.js" + buildQuery, function () {
            loadScript("rangevault-js.js" + buildQuery, function () {
                showRecoveryButton("Failed to load application bundle.");
            });
        });
    }
})();
