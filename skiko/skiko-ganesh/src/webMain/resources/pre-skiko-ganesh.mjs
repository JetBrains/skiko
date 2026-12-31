import {
    GL,
    loadedWasm,
    loadSkikoExtension,
    registerSkikoWasmReadyCallback,
} from "./skiko.mjs";

let ganeshLoadPromise = null;
let ganeshLoaded = false;
const ganeshWasm = new URL("./skiko-ganesh.wasm", import.meta.url).href;

const ensureGaneshLoaded = () => {
    if (!ganeshLoadPromise) {
        ganeshLoadPromise = loadSkikoExtension(ganeshWasm).then(() => {
            ganeshLoaded = true;
        });
    }
    return ganeshLoadPromise;
};

// Start loading at module import. The ready callback below observes any loading failure.
ensureGaneshLoaded().catch(() => {});
registerSkikoWasmReadyCallback(() => ensureGaneshLoaded());

const isSideModuleLoaded = () => ganeshLoaded;

export { GL, isSideModuleLoaded };