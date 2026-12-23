import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 1,
  iterations: 1,
  thresholds: { checks: ['rate==1'], http_req_failed: ['rate==0'] },
};

export default function () {
  for (const [service, port] of Object.entries({
    payment: 8080,
    transfer: 8081,
    notification: 8082,
  })) {
    const response = http.get(`http://${service}-service:${port}/actuator/health`, {
      timeout: '5s',
      tags: { service },
    });
    check(response, {
      [`${service} is UP`]: (r) => r.status === 200 && r.json('status') === 'UP',
    });
  }
}
