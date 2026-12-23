import http from 'k6/http';
import exec from 'k6/execution';
import { check } from 'k6';
import { Trend } from 'k6/metrics';

const accounts = __ENV.ACCOUNTS.split(',');
const accepted = new Trend('accept_ms', true);
export const options = {
  scenarios: { payments: {
    executor: 'constant-arrival-rate', rate: Number(__ENV.RATE), timeUnit: '1s',
    duration: __ENV.SECONDS + 's', preAllocatedVUs: 48, maxVUs: 80, gracefulStop: '6s',
  }},
  summaryTrendStats: ['avg','med','p(95)','p(99)','max'],
  thresholds: { checks: [{threshold: 'rate>0.98',abortOnFail:true,delayAbortEval:'5s'}] },
};
export default function () {
  const i = exec.scenario.iterationInTest;
  const from = i % accounts.length;
  const to = (from + 1 + Math.floor(i/accounts.length) % (accounts.length-1)) % accounts.length;
  const res = http.post('http://transfer-service:8081/api/v1/transfers/transfer',
    JSON.stringify({senderUuid:accounts[from],recipientUuid:accounts[to],amount:1,currency:'RUB'}),
    {timeout:'5s',headers:{'Content-Type':'application/json',
      'Idempotency-Key': __ENV.RUN + '-0000-4000-8000-' + String(i).padStart(12,'0')}});
  if (check(res, {'accepted': r => r.status === 202 && !!r.json('operationId')}))
    accepted.add(res.timings.duration);
}
export function handleSummary(data) {
  const m = data.metrics;
  return {stdout: JSON.stringify({run: __ENV.RUN, rate:Number(__ENV.RATE), seconds:Number(__ENV.SECONDS),
    requests:m.http_reqs?.values.count, errors:m.checks?.values.fails, dropped:m.dropped_iterations?.values.count || 0,
    api:m.accept_ms?.values})+'\n'};
}
