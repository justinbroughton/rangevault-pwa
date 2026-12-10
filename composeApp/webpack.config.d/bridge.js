const fs = require("fs");
const path = require("path");

function findProjectRoot() {
    let dir = __dirname;
    for (let i = 0; i < 10; i++) {
        const candidate = path.join(dir, "composeApp", "src", "webMain", "js", "rangevault-bridge.mjs");
        if (fs.existsSync(candidate)) {
            return dir;
        }
        const parent = path.dirname(dir);
        if (parent === dir) break;
        dir = parent;
    }
    throw new Error("Could not locate project root from " + __dirname);
}

const projectRoot = findProjectRoot();
const bridgePath = path.join(projectRoot, "composeApp", "src", "webMain", "js", "rangevault-bridge.mjs");

// Ensure imports inside rangevault-bridge.mjs (e.g. firebase/app, firebase/firestore)
// resolve cleanly against Gradle's generated node_modules for both wasmJs and js targets.
const candidateNodeModules = [
    path.resolve(__dirname, "../../node_modules"),
    path.join(projectRoot, "build", "wasm", "node_modules"),
    path.join(projectRoot, "build", "js", "node_modules"),
    "node_modules"
];

config.resolve = config.resolve || {};
config.resolve.modules = Array.from(new Set([
    ...(config.resolve.modules || []),
    ...candidateNodeModules.filter((p) => p === "node_modules" || fs.existsSync(p))
]));
config.resolve.alias = Object.assign({}, config.resolve.alias, {
    "rangevault-bridge": bridgePath
});
