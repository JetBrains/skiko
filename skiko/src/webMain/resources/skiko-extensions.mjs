export const registeredSkikoExtensions = new Map();
export const loadedSkikoExtensions = new Set();
export const skikoGlueModules = new Set(["./skiko.mjs"]);

export const isSideModuleLoaded = (extensionPath) => loadedSkikoExtensions.has(extensionPath);

const compileSkikoExtension = async (extensionPath) => {
    // The D8 shell uses file readers instead of fetch, just like Emscripten's loader.
    if (typeof fetch !== "function") {
        const binary = typeof readbuffer === "function" ? readbuffer(extensionPath) : read(extensionPath, "binary");
        return WebAssembly.compile(binary);
    }
    const response = await fetch(extensionPath, { credentials: "same-origin" });
    if (!response.ok) {
        throw new Error(`Failed to load Skiko extension ${extensionPath}: ${response.status}`);
    }
    if (typeof WebAssembly.compileStreaming === "function") {
        try {
            return await WebAssembly.compileStreaming(response.clone());
        } catch (_) {
            // Some servers do not serve Wasm with the application/wasm MIME type.
        }
    }
    return WebAssembly.compile(await response.arrayBuffer());
};

export const registerSkikoWasmReadyCallback = (extensionPath) => {
    if (!registeredSkikoExtensions.has(extensionPath)) {
        const compilePromise = compileSkikoExtension(extensionPath);
        // The core module observes this rejection when it awaits the extension load.
        compilePromise.catch(() => {});
        registeredSkikoExtensions.set(extensionPath, compilePromise);
    }
};