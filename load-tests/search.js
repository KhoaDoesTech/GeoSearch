// Load test of GET /api/v1/autocomplete, see README.md. It searches your places only unless SOURCES says otherwise, so
// that a load test never sends thousands of requests to VietMap.
import { check, fail } from 'k6';
import { SharedArray } from 'k6/data';
import exec from 'k6/execution';
import http from 'k6/http';
import { makeQueries } from './lib/queries.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const SOURCES = __ENV.SOURCES || 'dataset';
const PROFILE = __ENV.PROFILE || 'smoke';

const queries = new SharedArray('queries', () =>
    makeQueries(open(__ENV.DATA || '../backend/import/samples/places-10000.csv')));

const profiles = {
    // Does it work at all.
    smoke: { executor: 'constant-vus', vus: 2, duration: '15s' },
    // A steady number of searches per second, as expected in production. Change it with RATE.
    load: {
        executor: 'constant-arrival-rate', rate: Number(__ENV.RATE || 300), timeUnit: '1s', duration: '1m',
        preAllocatedVUs: 50, maxVUs: 500,
    },
    // More and more searches, to find where the server slows down.
    stress: {
        executor: 'ramping-arrival-rate', startRate: 100, timeUnit: '1s', preAllocatedVUs: 100, maxVUs: 1000,
        stages: [
            { target: 500, duration: '30s' },
            { target: 1000, duration: '30s' },
            { target: 2000, duration: '30s' },
            { target: 3000, duration: '30s' },
        ],
    },
    // As many searches as the server can answer, one after the other from VUS users.
    max: { executor: 'constant-vus', vus: Number(__ENV.VUS || 32), duration: '30s' },
};

if (!profiles[PROFILE]) {
    throw new Error(`PROFILE must be one of ${Object.keys(profiles).join(', ')}`);
}

// Response times only have to hold at loads the server is meant for, not at the most it can do.
const latency = PROFILE === 'smoke' || PROFILE === 'load' ? { http_req_duration: ['p(95)<100', 'p(99)<250'] } : {};

export const options = {
    scenarios: { autocomplete: profiles[PROFILE] },
    thresholds: { http_req_failed: ['rate<0.001'], checks: ['rate>0.999'], ...latency },
    summaryTrendStats: ['avg', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

export function setup() {
    const status = http.get(`${BASE_URL}/api/v1/dataset`);
    if (status.status !== 200) {
        fail(`No GeoSearch server at ${BASE_URL}: HTTP ${status.status}`);
    }
    console.log(`Places on the server: ${status.json('places')}`);
}

export default function () {
    const query = queries[exec.scenario.iterationInTest % queries.length];
    let url = `${BASE_URL}/api/v1/autocomplete?sources=${SOURCES}&text=${encodeURIComponent(query.text)}`;
    if (query.focus) {
        url += `&focus=${query.focus}`;
    }
    const response = http.get(url, { tags: { name: 'autocomplete' } });
    const answered = check(response, { 'status is 200': (r) => r.status === 200 });
    if (answered && query.expected) {
        check(response, { 'the searched place comes first': (r) => r.json('results.0.name') === query.expected });
    }
}
