// This file is merged with skiko.mjs by emcc

import { loadedSkikoExtensions, registeredSkikoExtensions, skikoGlueModules } from "./skiko-extensions.mjs";

let skikoGl = null;

const extensionLoadPromises = new Map();

const loadSkikoExtension = (extensionPath, mainModule) => {
    if (extensionLoadPromises.has(extensionPath)) return extensionLoadPromises.get(extensionPath);
    const compilePromise = registeredSkikoExtensions.get(extensionPath);
    if (!compilePromise) throw new Error(`Skiko extension was not registered: ${extensionPath}`);
    const loadPromise = compilePromise.then(async (compiledModule) => {
        const flags = {
            loadAsync: true,
            global: true,
            nodelete: true,
            nodeJS: false
        };
        mainModule.preloadedWasm[extensionPath] = await mainModule.loadWebAssemblyModule(compiledModule, flags, extensionPath);
        try {
            // Let Emscripten register the preloaded exports and merge their symbols as usual.
            await mainModule.loadDynamicLibrary(extensionPath, flags);
        } finally {
            delete mainModule.preloadedWasm[extensionPath];
        }

        const sideModuleExports = mainModule.LDSO.loadedLibsByName[extensionPath].exports;
        for (const [name, value] of Object.entries(sideModuleExports)) {
            const resolvedNamed = "_" + name;
            if (!(resolvedNamed in mainModule)) mainModule[resolvedNamed] = value;
        }
        loadedSkikoExtensions.add(extensionPath);
    }).catch((error) => {
        extensionLoadPromises.delete(extensionPath);
        throw error;
    });
    extensionLoadPromises.set(extensionPath, loadPromise);
    return loadPromise;
};

export const awaitSkiko = loadSkikoWASM().then(async (module) => {
    skikoGl = module.GL;
    const originalLocateFile = module.locateFile;
    module.locateFile = (path, prefix) => {
        // If path is already an absolute URL, don't prepend scriptDirectory
        if (path.startsWith("http://") || path.startsWith("https://") || path.startsWith("blob:")) {
            return path;
        }
        return originalLocateFile(path, prefix);
    };
    if (!module.wasmExports.memory) {
        module.wasmExports.memory = {
            get buffer() {
                return module.HEAPU8.buffer;
            }
        };
    }

    return Promise.all([...registeredSkikoExtensions.keys()].map((extensionPath) => loadSkikoExtension(extensionPath, module))).then(() => module)
});

const importsSkikoGlue = (importObject) => {
    if (!importObject) return false;
    for (const key of skikoGlueModules) {
        if (importObject[key]) return true;
    }
    return false;
};

if (typeof WebAssembly.instantiateStreaming === "function") {
    const origInstantiateStreaming = WebAssembly.instantiateStreaming;
    WebAssembly.instantiateStreaming = function (source, importObject, compileOptions) {
        if (importsSkikoGlue(importObject)) {
            return awaitSkiko.then(() => origInstantiateStreaming.call(WebAssembly, source, importObject, compileOptions));
        }
        return origInstantiateStreaming.call(WebAssembly, source, importObject, compileOptions);
    };
}

globalThis.__SKIKO__ = Object.create(null);

// the rest of exports is generated in org.jetbrains.skiko.ImportGeneratorExtension.generate
export const GL = new Proxy({}, {
    get(object, propName) {
        return skikoGl[propName];
    }
})