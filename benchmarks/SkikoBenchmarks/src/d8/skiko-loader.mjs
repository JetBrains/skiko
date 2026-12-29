const runtimeDirectory = String(import.meta.url)
    .replace(/^file:\/\//, '')
    .replace(/\/[^/]+$/, '/');

export function resolveSkikoPath(path) {
    return path.startsWith('/') ? path : runtimeDirectory + path;
}

export const d8SkikoOptions = {
    locateFile: resolveSkikoPath,
    instantiateWasm(imports, receiveInstance) {
        const bytes = read(resolveSkikoPath('skiko.wasm'), 'binary');
        const module = new WebAssembly.Module(bytes);
        const instance = new WebAssembly.Instance(module, imports);
        receiveInstance(instance, module);
        return instance.exports;
    },
};