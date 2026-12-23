from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.request import urlopen
import json
from db import connect

def jvm(service):
    name, port = service
    lines = []
    for metric, label in [('jvm.memory.used?tag=area:heap','heap_bytes'),
                          ('process.cpu.usage','cpu'), ('jvm.threads.live','threads'),
                          ('jvm.gc.pause','gc'), ('hikaricp.connections.active','connections')]:
        try:
            with urlopen(f'http://{name}-service:{port}/actuator/metrics/{metric}', timeout=0.5) as r:
                values = json.load(r)['measurements']
                for m in values:
                    lines.append(f'pc_{label}_{m["statistic"].lower()}{{service="{name}"}} {m["value"]}')
        except Exception as exc:
            print(name, metric, exc)
    return lines

class Metrics(BaseHTTPRequestHandler):
    def do_GET(self):
        with connect('TRANSFER') as t, connect('PAYMENT') as p:
            row = t.execute("""select count(*), count(*) filter(where status='SUCCESS'),
                count(*) filter(where status='FAILED'),count(*) filter(where status not in ('SUCCESS','FAILED')),
                (select count(*) from outbox_events where published_at is null),
                coalesce(percentile_cont(.95) within group(order by extract(epoch from updated_at-created_at))
                    filter(where status='SUCCESS' and updated_at>now()-interval '15 seconds'),0)
                from transfers where operation_type='TRANSFER'""").fetchone()
            data = dict(zip(['received','success','failed','pending','transfer_outbox','duration_p95'], row))
            data['payment_outbox'] = p.execute('select count(*) from outbox_events where published_at is null').fetchone()[0]
            data['blocked'] = p.execute("select count(*) from pg_stat_activity where wait_event_type='Lock'").fetchone()[0]
        lines = [f'pc_{key} {val}' for key,val in data.items()]
        with ThreadPoolExecutor(3) as pool:
            for metrics in pool.map(jvm, [('payment',8080),('transfer',8081),('notification',8082)]):
                lines.extend(metrics)
        self.send_response(200)
        self.send_header('Content-Type','text/plain; version=0.0.4')
        self.end_headers()
        self.wfile.write(('\n'.join(lines)+'\n').encode())

HTTPServer(('',9200), Metrics).serve_forever()
