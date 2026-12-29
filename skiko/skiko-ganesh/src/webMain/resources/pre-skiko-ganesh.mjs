import {
    isSideModuleLoaded as isSkikoExtensionLoaded,
    registerSkikoWasmReadyCallback,
} from "./skiko-extensions.mjs";

const ganeshWasm = new URL("./skiko-ganesh.wasm", import.meta.url).href;

registerSkikoWasmReadyCallback(ganeshWasm);

export const isSideModuleLoaded = () => isSkikoExtensionLoaded(ganeshWasm);