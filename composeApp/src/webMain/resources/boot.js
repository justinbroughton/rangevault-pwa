(function () {
    "use strict";

    function setBootStatus(msg) {
        var el = document.getElementById("rv-boot-status");
        if (el) {
            el.textContent = msg;
        }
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
        // Skip SW registration in webpack-dev-server if desired, or register cleanly on HTTPS/localhost
        navigator.serviceWorker.register("sw.js").then(function (reg) {
            globalThis.__RANGEVAULT_SW_REG__ = reg;

            function notifyWaiting() {
                globalThis.__RANGEVAULT_SW_UPDATE_WAITING__ = true;
                window.dispatchEvent(new CustomEvent("rangevault-sw-update", { detail: reg }));
            }

            if (reg.waiting) {
                notifyWaiting();
            }

            reg.addEventListener("updatefound", function () {
                var newWorker = reg.installing;
                if (!newWorker) return;
                newWorker.addEventListener("statechange", function () {
                    if (newWorker.state === "installed" && navigator.serviceWorker.controller) {
                        notifyWaiting();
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
                    setBootStatus("Failed to load application bundle.");
                });
            });
        });
    } else {
        setBootStatus("Loading JavaScript compatibility engine...");
        loadScript("js-fallback/rangevault-js.js" + buildQuery, function () {
            loadScript("rangevault-js.js" + buildQuery, function () {
                setBootStatus("Failed to load application bundle.");
            });
        });
    }
})();
