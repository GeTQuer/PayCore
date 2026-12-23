"""Join k6, Transfer and Payment records for the runs recorded in phases.log."""
import csv
import json
import sys
from pathlib import Path
from statistics import mean, quantiles
from db import connect

def p95(values):
    return round(quantiles(values, n=100, method='inclusive')[94], 2)

lines = Path(sys.argv[1]).read_text(encoding='utf-8-sig').splitlines()
out = csv.writer(sys.stdout, lineterminator='\n')
out.writerow('run rate seconds requests dropped errors success api_p95_ms status_p50_ms status_p95_ms status_p99_ms tail_s transfer_outbox_p95_ms payment_after_processing_p95_ms prefix_0_mean_ms prefix_f_mean_ms retries'.split())
with connect('TRANSFER') as t, connect('PAYMENT') as p:
    payment = {op:(prefix,float(ms)) for op,prefix,ms in p.execute("""
        select o.operation_id,left(o.event_id::text,1),extract(epoch from o.published_at-i.processed_at)*1000
        from outbox_events o join inbox_events i using(operation_id)
        where o.published_at is not null and i.processed_at is not null""")}
    for line in range(0,len(lines),3):
        api, result = map(json.loads,lines[line:line+2])
        rows = t.execute("""select t.operation_id,extract(epoch from o.published_at-o.created_at)*1000,
            o.attempt_count from transfers t join outbox_events o using(operation_id)
            where t.idempotency_key::text like %s""",(api['run']+'-%',)).fetchall()
        waits = [payment[r[0]] for r in rows]
        out.writerow([api['run'],api['rate'],api['seconds'],api['requests'],api['dropped'],api['errors'],
                      result['success'],round(api['api']['p(95)'],2),*[round(result[key],3) for key in ('p50','p95','p99','tail')],
                      p95([float(r[1]) for r in rows]),p95([ms for _,ms in waits]),
                      *[round(mean(v),2) if (v:=[ms for key,ms in waits if key==x]) else '' for x in ('0','f')],
                      sum(r[2]>1 for r in rows)])
