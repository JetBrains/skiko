import { awaitSkiko } from './skiko.mjs';
import { isSideModuleLoaded } from './skiko-ganesh.mjs';

const shellArguments = Array.from(arguments);

async function run() {
    await awaitSkiko;
    if (!isSideModuleLoaded()) {
        throw new Error('Skiko Ganesh side module did not load in d8.');
    }

    if (shellArguments.length === 0) {
        throw new Error('Usage: launcher.mjs -- (--discover [benchmark args...] | [benchmark args...])');
    }

    const benchmarkModule = await import('./SkikoBenchmarks.mjs');
    if (shellArguments[0] === '--discover') {
        const discovery = benchmarkModule.discoverD8BenchmarkCases(shellArguments.slice(1).join('\0'));
        if (discovery.startsWith('BENCHMARK_ERROR:')) {
            throw new Error(discovery.slice('BENCHMARK_ERROR:'.length));
        }
        const names = discovery.split('\n').filter(Boolean);
        console.log(`BENCHMARK_CASES:${JSON.stringify(names)}`);
    } else {
        benchmarkModule.runD8Benchmark(shellArguments.join('\0'));
    }
    console.log('BENCHMARK_COMPLETE');
}

await run().catch(error => {
    console.error(error?.stack ?? error);
    quit(1);
});