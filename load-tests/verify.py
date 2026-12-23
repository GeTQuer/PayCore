import sys, time, json
from db import connect

run, expected = sys.argv[1], int(sys.argv[2])
with connect('TRANSFER') as t, connect('PAYMENT') as p, connect('NOTIFICATION') as n:
    deadline = time.monotonic() + 120
    while True:
        pending, total = t.execute("""select count(*) filter(where status not in ('SUCCESS','FAILED')),
            sum(case when operation_type='TRANSFER' then 2 else 1 end) filter(where status='SUCCESS')
            from transfers""").fetchone()
        notices, = n.execute('select count(*) from notifications').fetchone()
        if not pending and notices >= total:
            break
        if time.monotonic() > deadline:
            raise TimeoutError((pending, total, notices))
        time.sleep(.5)

    stats = t.execute("""with phase as (select *,extract(epoch from updated_at-created_at)*1000 ms
        from transfers where idempotency_key::text like %s)
        select count(*), count(*) filter(where status='SUCCESS'),
        percentile_cont(.5) within group(order by ms),percentile_cont(.95) within group(order by ms),
        percentile_cont(.99) within group(order by ms),max(ms)::float,
        extract(epoch from max(updated_at)-min(created_at))::float,
        extract(epoch from max(updated_at)-max(created_at))::float
        from phase""",(run+'-%',)).fetchone()
    print(json.dumps(dict(zip(['received','success','p50','p95','p99','max','window','tail'],stats))), flush=True)
    if stats[0] != expected or stats[1] != expected:
        raise ValueError('Missing or unsuccessful transfers')
    fields = 'operation_id, operation_type, sender_uuid, recipient_uuid, amount, currency'
    transfers = t.execute(f"select {fields} from transfers order by operation_id").fetchall()
    if transfers != p.execute(f"select {fields} from payment_operations order by operation_id").fetchall():
        raise ValueError('Transfer / Payment mismatch')
    for conn in [p,t]:
        if conn.execute("select count(*) from outbox_events where published_at is null").fetchone()[0]:
            raise ValueError('Unpublished messages')
    accounts = p.execute('select uuid,owner_id,balance from accounts').fetchall()
    owners = {a:o for a,o,b in accounts}
    balances = {a:0 for a in owners}
    notifications = []
    for op,kind,src,dst,amount,currency in transfers:
        if currency != 'RUB' or kind not in ('TRANSFER','DEPOSIT'):
            raise ValueError('Unexpected fixture')
        if src:
            balances[src] -= amount
            notifications.append((op,owners[src],'TRANSFER_OUT'))
        balances[dst] += amount
        notifications.append((op,owners[dst],'TRANSFER_IN' if src else 'DEPOSIT'))
    if any(b != balances[a] or b < 0 for a,o,b in accounts):
        raise ValueError('Account balance mismatch')
    if sorted(notifications) != n.execute('select operation_id,owner_id,notification_type from notifications order by 1,2,3').fetchall():
        raise ValueError('Notifications mismatch')
    print(f'OK operations={len(transfers)} accounts={len(accounts)} RUB={sum(balances.values())} notifications={len(notifications)}')
