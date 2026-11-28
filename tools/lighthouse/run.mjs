// Lighthouse (mobile profile, simulated throttling) on the sign-in page, the award form and the award list.
// Every run measures twice, each in a new browser: "no worker" (the service worker blocked, as on a first visit
// before it is installed) and "worker" (signed in, the service worker installed, as on every later visit).
// --runs n measures n times and prints the median of every category (scores swing between runs);
// --worker off|on measures only one of the two.
import { mkdirSync, writeFileSync } from 'node:fs';
import { startFlow } from 'lighthouse';

import { base, launch, signIn } from './browser.mjs';

const PASSING = 0.9;
const option = (name, fallback) => {
    const index = process.argv.indexOf(name);
    return index > 0 ? process.argv[index + 1] : fallback;
};
const runs = Number(option('--runs', '1'));
const MODES = { both: ['no worker', 'worker'], off: ['no worker'], on: ['worker'] };
const modes = MODES[option('--worker', 'both')];
if (!modes) {
    console.error('--worker takes off or on (both when left out)');
    process.exit(2);
}
const scores = new Map();
const reports = new Map();
let version;

// True once the worker is active and its shell cache holds every script the page loaded (runs in the page).
async function shellCached() {
    const registration = await navigator.serviceWorker.getRegistration();
    if (!registration?.active) {
        return false;
    }
    const names = (await caches.keys()).filter((name) => name.includes(':assets:shell:'));
    const cached = new Set();
    for (const name of names) {
        for (const request of await (await caches.open(name)).keys()) {
            cached.add(new URL(request.url).pathname);
        }
    }
    const scripts = [...document.scripts].map((script) => script.src).filter(Boolean);
    return scripts.length > 0 && scripts.every((src) => cached.has(new URL(src).pathname));
}

async function measure(mode, last) {
    const browser = await launch();
    const page = await browser.newPage();
    if (mode === 'no worker') {
        await page.evaluateOnNewDocument(() => {
            delete Navigator.prototype.serviceWorker;
        });
    }
    const flow = await startFlow(page, {
        name: `Phone, ${mode}`,
        config: {
            extends: 'lighthouse:default',
            settings: {
                onlyCategories: ['performance', 'accessibility', 'best-practices'],
                disableStorageReset: true,
            },
        },
    });

    if (mode === 'no worker') {
        await flow.navigate(`${base}/login`, { name: '/login' });
    } else {
        await page.goto(`${base}/login`);
    }
    await signIn(page);
    if (mode === 'worker') {
        await page.waitForFunction(shellCached, { polling: 1000, timeout: 120000 });
    }
    await flow.navigate(`${base}/awards/new`, { name: `/awards/new (${mode})` });
    await flow.navigate(`${base}/awards`, { name: `/awards (${mode})` });

    const result = await flow.createFlowResult();
    version = result.steps[0].lhr.lighthouseVersion;
    for (const step of result.steps) {
        if (step.lhr.runtimeError) {
            console.log(`${step.name} not measured: ${step.lhr.runtimeError.code}; run again`);
            continue;
        }
        for (const category of Object.values(step.lhr.categories)) {
            const key = `${step.name} ${category.id}`;
            scores.set(key, [...(scores.get(key) ?? []), Math.round(category.score * 100)]);
        }
        const line = Object.values(step.lhr.categories)
            .map((category) => `${category.id}=${Math.round(category.score * 100)}`)
            .join(' ');
        const failing = Object.values(step.lhr.audits)
            .filter(
                (audit) =>
                    audit.score !== null &&
                    audit.score < PASSING &&
                    !['informative', 'manual'].includes(audit.scoreDisplayMode),
            )
            .map((audit) => `${audit.id}:${audit.score}`);
        console.log(`${step.name} ${line} (${step.lhr.finalDisplayedUrl})`);
        console.log(`  below ${PASSING}: ${failing.join(', ') || 'none'}`);
    }
    if (last) {
        reports.set(mode, await flow.generateReport());
    }
    await browser.close();
}

for (let run = 1; run <= runs; run++) {
    for (const mode of modes) {
        await measure(mode, run === runs);
    }
    if (runs > 1) {
        console.log(`run ${run}/${runs}`);
    }
}

if (runs > 1) {
    console.log(`median of ${runs}`);
    for (const [key, values] of scores) {
        const sorted = [...values].sort((a, b) => a - b);
        console.log(
            `  ${key} ${sorted[Math.floor((sorted.length - 1) / 2)]} (${values.join(', ')})`,
        );
    }
}
console.log(`lighthouse ${version}`);
const out = new URL('../../build/lighthouse/', import.meta.url);
mkdirSync(out, { recursive: true });
for (const [mode, report] of reports) {
    const name = `report-${mode.replace(' ', '-')}.html`;
    writeFileSync(new URL(name, out), report);
    console.log(`report: build/lighthouse/${name}${runs > 1 ? ' (last run)' : ''}`);
}
