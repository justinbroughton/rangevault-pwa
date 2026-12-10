// Remove Kotlin's EvalSourceMapDevToolPlugin in development mode so strict CSP (no 'unsafe-eval') passes everywhere.
if (Array.isArray(config.plugins)) {
    config.plugins = config.plugins.filter(function (p) {
        return !(p && p.constructor && p.constructor.name === "EvalSourceMapDevToolPlugin");
    });
}
if (config.mode === "development" || (typeof config.devtool === "string" && config.devtool.indexOf("eval") !== -1)) {
    config.devtool = false;
}
