"""Per-run timeline using the service timestamps and the payment inbox receipt."""
import csv
from collections import defaultdict
from statistics import median
import sys
from db import connect

groups = defaultdict(list)
with connect('TRANSFER') as t, connect('PAYMENT') as p:
    completed = t.execute("""select operation_id, idempotency_key, created_at, updated_at
            from transfers where operation_type='TRANSFER' and status='SUCCESS' order by created_at""").fetchall()
    inbox = dict(p.execute('select operation_id, min(received_at) from inbox_events group by 1').fetchall())
    published = dict(p.execute('select operation_id, published_at from outbox_events').fetchall())
    for op, key, created, updated in completed:
        if '-0000-4000-8000-' in str(key):
            groups[str(key)[:8]].append((created, inbox[op], published[op], updated))

out = csv.writer(sys.stdout,lineterminator='\n')
out.writerow(['run','start_utc','end_utc','n','inbox_p50_ms','inbox_p95_ms','payment_p95_ms','status_p95_ms','peak_pending','success_by_last_create'])
for run, rows in groups.items():
    peak = pending = 0
    for _, delta in sorted([(r[0],1) for r in rows]+[(r[3],-1) for r in rows]):
        pending += delta
        peak = max(peak,pending)
    intervals = [sorted((r[i]-r[i-1]).total_seconds()*1000 for r in rows) for i in range(1,4)]
    out.writerow([run, rows[0][0].isoformat(), max(r[3] for r in rows).isoformat(), len(rows),
                  round(median(intervals[0]),2), *[round(values[int(.95*(len(values)-1))],2) for values in intervals],
                  peak,sum(r[3]<=rows[-1][0] for r in rows)])
