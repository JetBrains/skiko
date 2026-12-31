// This file is merged with skiko.mjs by emcc

export const loadedWasm = {
    _: {}
}

let skikoGl = null;
const wasmReadyCallbacks = [];

export const registerSkikoWasmReadyCallback = (callback) => {
    wasmReadyCallbacks.push(callback);
};

const extensionLoadPromises = new Map();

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

export const loadSkikoExtension = (extensionPath) => {
    if (extensionLoadPromises.has(extensionPath)) return extensionLoadPromises.get(extensionPath);
    // Fetch and compile in parallel with the core; only linking needs its memory and imports.
    const loadPromise = Promise.all([awaitSkikoCore, compileSkikoExtension(extensionPath)]).then(async ([module, compiledModule]) => {
        const flags = {
            loadAsync: true,
            global: true,
            nodelete: true,
            nodeJS: false
        };
        module.preloadedWasm[extensionPath] = await module.loadWebAssemblyModule(compiledModule, flags, extensionPath);
        try {
            // Let Emscripten register the preloaded exports and merge their symbols as usual.
            await module.loadDynamicLibrary(extensionPath, flags);
        } finally {
            delete module.preloadedWasm[extensionPath];
        }

        const sideModuleExports = module.LDSO.loadedLibsByName[extensionPath].exports;
        Object.assign(loadedWasm._, sideModuleExports);

    }).catch((error) => {
        extensionLoadPromises.delete(extensionPath);
        throw error;
    });

    extensionLoadPromises.set(extensionPath, loadPromise);
    return loadPromise;
};

const awaitSkikoCore = loadSkikoWASM().then((module) => {
    const originalLocateFile = module.locateFile;

    module.locateFile = (path, prefix) => {
        // If path is already an absolute URL, don't prepend scriptDirectory
        if (path.startsWith("http://") || path.startsWith("https://") || path.startsWith("blob:")) {
            return path;
        }
        return originalLocateFile(path, prefix);
    };
    loadedWasm._ = module.wasmExports;
    if (!module.wasmExports.memory) {
        module.wasmExports.memory = {
            get buffer() {
                return module.HEAPU8.buffer;
            }
        };
    }
    skikoGl = module.GL;
    return module;
});

export const awaitSkiko = awaitSkikoCore.then(async (module) => {
    await Promise.allSettled(
        wasmReadyCallbacks.map(callback => callback(module))
    );

    return module
});

export const GL = new Proxy({}, {
    get(object, propName) {
        return skikoGl[propName];
    }
})


