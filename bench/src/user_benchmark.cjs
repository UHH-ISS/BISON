'use strict';

const { webcrypto } = require('node:crypto');
const ristretto255 = require('../../extension/ristretto255.min.js');

const iterations = positiveInteger(process.env.ITERATIONS || '100000', 'ITERATIONS');
const warmup = process.env.WARMUP === undefined
    ? 10000
    : nonNegativeInteger(process.env.WARMUP, 'WARMUP');
const execution = process.env.BISON_EXECUTION || 'native';
const role = 'User';

function positiveInteger(value, name) {
    const parsed = nonNegativeInteger(value, name);
    if (parsed === 0) throw new Error(`${name} must be greater than zero`);
    return parsed;
}

function nonNegativeInteger(value, name) {
    if (!/^\d+$/.test(value)) throw new Error(`${name} must be a non-negative integer`);
    const parsed = Number(value);
    if (!Number.isSafeInteger(parsed)) throw new Error(`${name} is too large`);
    return parsed;
}

console.log(JSON.stringify({
    type: 'run', system: 'bison', phase: 'SSO', role,
    iterations, warmup, execution, runtime: `Node ${process.version}`,
}));

const b64url = ((bytes) =>
    btoa(Array.from(new Uint8Array(bytes)).map((c) => String.fromCharCode(c)).join('')).replace(/\+/g, '-').replace(/\//g, '_').replace(/\=+$/m, ''));
const sha512 = (async (str) => {
    const encoded = new TextEncoder().encode(str);
    const digest = await webcrypto.subtle.digest('SHA-512', encoded);
    return Array.from(new Uint8Array(digest));
});

const audienceId = 'grazing.website';
const origin = { origin: 'https://bison.grazing.website' };
const theirNonce = 'fixed-service-provider-nonce';
let referenceScope;
let referenceNonce;
let sink = 0;

async function once(measuredIteration) {
    // Identical operation order to extension/background.js, with Node WebCrypto.
    const started = process.hrtime.bigint();
    const audience = await sha512('HashToGroup' + audienceId);
    const encodedScope = ristretto255.fromHash(audience);
    const blind = ristretto255.scalar.getRandom();
    const blindedScope = ristretto255.scalarMult(blind, encodedScope);
    const newNonce = b64url(await sha512('BISON:' + origin.origin + ':' + theirNonce));
    const duration = process.hrtime.bigint() - started;

    if (encodedScope.length !== 32 || blind.length !== 32 || blindedScope.length !== 32) {
        throw new Error('Unexpected ristretto255 result length');
    }
    if (!/^[A-Za-z0-9_-]{86}$/.test(newNonce) || /[+/=]/.test(newNonce)) {
        throw new Error('Nonce encoding is not unpadded Base64URL');
    }
    if (referenceScope === undefined) {
        referenceScope = encodedScope.slice();
        referenceNonce = newNonce;
    } else if (newNonce !== referenceNonce ||
        encodedScope.some((value, index) => value !== referenceScope[index])) {
        throw new Error('Deterministic browser scope or nonce changed');
    }
    sink = (sink + encodedScope[0] + blind[0] + blindedScope[0] + newNonce.length) | 0;
    if (measuredIteration !== null) {
        console.log(JSON.stringify({
            type: 'sample', system: 'bison', phase: 'SSO', iteration: measuredIteration,
            role, duration_ns: Number(duration),
        }));
    }
}

(async () => {
    for (let i = 0; i < warmup + iterations; ++i) {
        await once(i < warmup ? null : i - warmup);
    }
    process.stderr.write(`Node correctness sink: ${sink}\n`);
})().catch((error) => {
    console.error(error);
    process.exitCode = 1;
});
