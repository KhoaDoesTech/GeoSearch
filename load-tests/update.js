// Searches while places are added and removed again, to show that changes do not slow down or block searches. It changes
// the places of the server, so run it against a test server only, with -e ALLOW_WRITES=true. See README.md.
import { check, fail, sleep } from 'k6';
import { SharedArray } from 'k6/data';
import exec from 'k6/execution';
import http from 'k6/http';
import { makeQueries } from './lib/queries.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const ADDED = Number(__ENV.ADDED || 10);
const HEADERS = { 'Content-Type': 'application/json', ...(__ENV.ADMIN_KEY ? { 'X-API-Key': __ENV.ADMIN_KEY } : {}) };

const queries = new SharedArray('queries', () =>
    makeQueries(open(__ENV.DATA || '../backend/import/samples/places-10000.csv')));

export const options = {
    scenarios: {
        searches: {
            executor: 'constant-arrival-rate', exec: 'search', rate: Number(__ENV.RATE || 100), timeUnit: '1s',
            duration: '1m', preAllocatedVUs: 50, maxVUs: 300,
        },
        changes: { executor: 'per-vu-iterations', exec: 'change', vus: 1, iterations: 12, maxDuration: '1m' },
    },
    thresholds: {
        http_req_failed: ['rate<0.001'],
        checks: ['rate>0.999'],
        // On their own, because the many searches would hide them.
        'checks{scenario:changes}': ['rate==1'],
        'http_req_failed{scenario:changes}': ['rate==0'],
        'http_req_duration{name:autocomplete}': ['p(95)<150'],
        'http_req_duration{name:add}': ['p(95)<3000'],
        'http_req_duration{name:remove}': ['p(95)<3000'],
    },
    summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

export function setup() {
    if (__ENV.ALLOW_WRITES !== 'true') {
        fail('update.js changes the places of the server: run it against a test server with -e ALLOW_WRITES=true');
    }
}

export function search() {
    const query = queries[exec.scenario.iterationInTest % queries.length];
    const url = `${BASE_URL}/api/v1/autocomplete?sources=dataset&text=${encodeURIComponent(query.text)}`;
    const response = http.get(url, { tags: { name: 'autocomplete' } });
    check(response, { 'status is 200': (r) => r.status === 200 });
}

export function change() {
    const run = `k6-${Date.now()}`;
    const places = [...Array(ADDED).keys()].map((i) => ({
        Id: `${run}-${i}`,
        Name: `Cửa Hàng Kiểm Thử ${run} ${i}`,
        Address: '1 Lê Lợi, Phường Bến Nghé, Thành phố Hồ Chí Minh',
        Point: '10.7731,106.7031',
    }));
    const added = http.post(`${BASE_URL}/api/v1/dataset/places`, JSON.stringify(places),
        { headers: HEADERS, tags: { name: 'add' } });
    check(added, { 'places are added': (r) => r.status === 200 });

    const found = http.get(`${BASE_URL}/api/v1/autocomplete?sources=dataset&text=${encodeURIComponent(places[0].Name)}`,
        { tags: { name: 'autocomplete' } });
    check(found, { 'a new place is found at once': (r) => r.json('results.0.ref_id') === places[0].Id });

    const ids = places.map((place) => `id=${encodeURIComponent(place.Id)}`).join('&');
    const removed = http.del(`${BASE_URL}/api/v1/dataset/places?${ids}`, null,
        { headers: HEADERS, tags: { name: 'remove' } });
    check(removed, { 'places are removed': (r) => r.status === 200 && r.json('removed') === ADDED });
    sleep(3);
}
