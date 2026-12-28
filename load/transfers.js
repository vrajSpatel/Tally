import http from 'k6/http';
import { check, fail } from 'k6';
import { Counter } from 'k6/metrics';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.6.0/index.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const WALLETS = 100;
const OPENING_CENTS = 10_000;

const posted = new Counter('transfers_posted');
const declined = new Counter('transfers_declined');
const replayed = new Counter('retries_replayed');

export const options = {
  scenarios: {
    transfers: { executor: 'shared-iterations', vus: 20, iterations: 10_000 },
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
  thresholds: {
    checks: ['rate==1'],
    'http_req_duration{name:transfer}': ['p(95)<500'],
  },
};

// 422 is the right answer when a wallet runs out of money, so k6 should not count it as an error.
http.setResponseCallback(http.expectedStatuses(200, 201, 422));

function post(path, body, name, key = uuidv4()) {
  return http.post(`${BASE_URL}${path}`, JSON.stringify(body), {
    headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key },
    tags: { name },
  });
}

function createAccount(account) {
  const response = post('/accounts', { currency: 'CAD', ...account }, 'setup');
  if (response.status !== 201) fail(`could not create account: ${response.body}`);
  return response.json('id');
}

function transfer(from, to, amountCents) {
  return {
    description: 'load test',
    lines: [
      { accountId: from, direction: 'DEBIT', amountCents },
      { accountId: to, direction: 'CREDIT', amountCents },
    ],
  };
}

export function setup() {
  const bank = createAccount({ name: 'Bank', type: 'ASSET' });
  const wallets = [];
  for (let i = 0; i < WALLETS; i++) {
    const wallet = createAccount({ name: `Wallet ${i}`, type: 'LIABILITY', wallet: true });
    post('/transfers', transfer(bank, wallet, OPENING_CENTS), 'setup');
    wallets.push(wallet);
  }
  return wallets;
}

export default function (wallets) {
  const from = Math.floor(Math.random() * WALLETS);
  const to = (from + 1 + Math.floor(Math.random() * (WALLETS - 1))) % WALLETS;
  const body = transfer(wallets[from], wallets[to], 1 + Math.floor(Math.random() * 5000));
  const key = uuidv4();

  const response = post('/transfers', body, 'transfer', key);
  check(response, { 'posted or declined': (r) => r.status === 201 || r.status === 422 });
  if (response.status !== 201) {
    declined.add(1);
    return;
  }
  posted.add(1);

  // Every tenth client pretends it never got the response and sends the request again.
  if (__ITER % 10 === 0) {
    const retry = post('/transfers', body, 'retry', key);
    check(retry, { 'retry returns the first result': (r) => r.body === response.body });
    if (retry.headers['Idempotent-Replayed'] === 'true') replayed.add(1);
  }
}

export function teardown(wallets) {
  const balances = wallets.map((id) => http.get(`${BASE_URL}/accounts/${id}/balance`).json('balanceCents'));
  const report = post('/reconciliation', null, 'reconciliation').json();
  check(null, {
    'no wallet is negative': () => balances.every((cents) => cents >= 0),
    'no money appeared or vanished': () =>
      balances.reduce((sum, cents) => sum + cents, 0) === WALLETS * OPENING_CENTS,
    'reconciliation passes': () => report.passed,
  });
}
