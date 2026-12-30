// Sends as many transfers as possible for 30 seconds and measures them.
//
//   k6 run -e FROM=system load-test/transfers.js    every transfer comes from the system account
//   k6 run -e FROM=spread load-test/transfers.js    transfers come from 100 different accounts

import http from 'k6/http';
import { check, fail } from 'k6';
import { Counter, Trend } from 'k6/metrics';
import exec from 'k6/execution';

const URL = __ENV.URL || 'http://localhost:8080';
const FROM = __ENV.FROM || 'spread';
const SYSTEM_ID = '00000000-0000-0000-0000-000000000001';
const ACCOUNTS = 100;
const USERS = 50;
const SECONDS = 30;

const transfers = new Counter('transfers');
const failures = new Counter('failures');
const transferTime = new Trend('transfer_time', true);

export const options = {
    scenarios: {
        // Java is slow for the first few seconds, so warm it up without measuring
        warmUp: {
            executor: 'constant-vus', exec: 'warmUp',
            vus: USERS, duration: '10s', gracefulStop: '2s',
        },
        measure: {
            executor: 'constant-vus', exec: 'measure',
            vus: USERS, duration: `${SECONDS}s`, startTime: '12s',
        },
    },
    summaryTrendStats: ['med', 'p(95)', 'max'],
};

// Runs once at the start: open the accounts and put money in each one
export function setup() {
    if (FROM !== 'system' && FROM !== 'spread') {
        fail('FROM must be system or spread');
    }
    const run = Date.now();
    const accounts = [];
    for (let i = 0; i < ACCOUNTS; i++) {
        const reply = post('/accounts', { ownerName: `Load test ${i}`, currency: 'GBP' });
        if (reply.status !== 201) {
            fail(`Could not open an account: ${reply.status} ${reply.body}`);
        }
        accounts.push(reply.json('id'));
        const funded = transfer(SYSTEM_ID, accounts[i], 1000000, `${run}-fund-${i}`);
        if (funded.status !== 201) {
            fail(`Could not fund an account: ${funded.status} ${funded.body}`);
        }
    }
    return { run, accounts };
}

export function warmUp(data) {
    sendOne(data);
}

export function measure(data) {
    const reply = sendOne(data);
    transferTime.add(reply.timings.duration);
    if (check(reply, { 'transfer saved (201)': (r) => r.status === 201 })) {
        transfers.add(1);
    } else {
        failures.add(1);
    }
}

function sendOne({ run, accounts }) {
    const to = Math.floor(Math.random() * ACCOUNTS);
    // Moving on by 1 to 99 places always lands on a different account
    const other = (to + 1 + Math.floor(Math.random() * (ACCOUNTS - 1))) % ACCOUNTS;
    const from = FROM === 'system' ? SYSTEM_ID : accounts[other];
    // A new key every time, otherwise the app would treat it as a repeat
    const key = `${run}-${exec.scenario.name}-${exec.scenario.iterationInTest}`;
    return transfer(from, accounts[to], 100, key);
}

function transfer(from, to, amount, key) {
    return post('/transfers',
        { fromAccountId: from, toAccountId: to, amountMinor: amount, currency: 'GBP' },
        { 'Idempotency-Key': key });
}

function post(path, body, headers = {}) {
    return http.post(URL + path, JSON.stringify(body),
        { headers: { 'Content-Type': 'application/json', ...headers } });
}

// Prints only the numbers that go in the README
export function handleSummary({ metrics }) {
    const count = (name) => (metrics[name] ? metrics[name].values.count : 0);
    const time = metrics.transfer_time ? metrics.transfer_time.values : {};
    const ms = (n) => (n === undefined ? 'none' : `${n.toFixed(1)} ms`);
    return {
        stdout: `
Money from:            ${FROM}
Users at once:         ${USERS}
Transfers per second:  ${(count('transfers') / SECONDS).toFixed(0)}
Typical time (median): ${ms(time.med)}
Slowest 5% (p95):      ${ms(time['p(95)'])}
Slowest of all:        ${ms(time.max)}
Failed:                ${count('failures')}
`,
    };
}
