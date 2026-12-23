import json, time, uuid
from urllib.request import Request, urlopen

payment = 'http://payment-service:8080/api/v1/accounts'
transfer = 'http://transfer-service:8081/api/v1/transfers'

def post(url, body, key=None):
    headers = {'Content-Type':'application/json'}
    if key:
        headers['Idempotency-Key'] = key
    with urlopen(Request(url, json.dumps(body).encode(), headers), timeout=10) as r:
        return json.load(r)

def wait(operation):
    for _ in range(120):
        with urlopen(transfer+'/'+operation, timeout=5) as r:
            status = json.load(r)['status']
        if status == 'SUCCESS':
            return
        if status == 'FAILED':
            raise ValueError(operation)
        time.sleep(.25)
    raise TimeoutError(operation)

accounts = [post(payment, dict(ownerId=str(uuid.uuid4()),currency='RUB'))['uuid'] for _ in range(32)]
deposits = [post(transfer+'/deposit', dict(recipientUuid=a,currency='RUB',amount=10000),
                 str(uuid.uuid4()))['operationId'] for a in accounts]
for operation in deposits:
    wait(operation)
key = str(uuid.uuid4())
body = dict(senderUuid=accounts[0],recipientUuid=accounts[1],currency='RUB',amount=1)
operation = post(transfer+'/transfer',body,key)['operationId']
wait(operation)
if post(transfer+'/transfer',body,key)['operationId'] != operation:
    raise ValueError('Idempotency failure')
print(','.join(accounts))
