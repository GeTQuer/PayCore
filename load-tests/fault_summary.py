"""Inspect commits during each SIGKILL window on the dedicated load stack."""
from datetime import datetime
import csv
import sys
from pathlib import Path
from db import connect

events = {}
for line in Path(sys.argv[1]).read_text(encoding="utf-8-sig").splitlines():
    stamp, event = line.split(' ', 1)
    if event.startswith("k6 "):
        run = event.split()[1]
        events = {}
    events[event] = datetime.fromisoformat(stamp)

out = csv.writer(sys.stdout, lineterminator='\n')
out.writerow(['service','offline_s','created_offline','success_offline_cohort','retried_offline_cohort',
              'first_success_after_start_s','last_success_after_start_s','p95_ms','peak_pending','peak_unpublished'])
with connect('TRANSFER') as t:
    for service in ['kafka','payment-service']:
        start, end = events['offline '+service], events['start '+service]
        next_fault = events['kill payment-service'] if service == 'kafka' else events['verified']
        result = t.execute("""select count(*), count(*) filter(where t.status='SUCCESS'),
            count(*) filter(where o.attempt_count>1), extract(epoch from min(t.updated_at)-%s),
            extract(epoch from max(t.updated_at)-%s),
            round(percentile_cont(.95) within group(order by extract(epoch from t.updated_at-t.created_at)*1000)::numeric,2)
            from transfers t join outbox_events o using(operation_id)
            where t.idempotency_key::text like %s and t.created_at>= %s and t.created_at< %s""",
            (end,end,run+'-%',start,end)).fetchone()
        rows = t.execute("""select t.created_at,t.updated_at,o.published_at from transfers t
            join outbox_events o using(operation_id) where t.idempotency_key::text like %s
            and t.created_at < %s and t.updated_at >= %s""",(run+'-%',next_fault,events['kill '+service])).fetchall()
        def peak(column):
            count = high = 0
            for _, delta in sorted([(r[0],1) for r in rows] + [(r[column],-1) for r in rows]):
                count += delta
                high = max(high,count)
            return high
        out.writerow([service,round((end-start).total_seconds(),3),*result,peak(1),peak(2)])
