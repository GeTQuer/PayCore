import os
import psycopg

def connect(service):
    return psycopg.connect(dbname=os.environ[service + '_DB'], autocommit=True,
                           connect_timeout=3, options='-c default_transaction_read_only=on -c statement_timeout=3000')
