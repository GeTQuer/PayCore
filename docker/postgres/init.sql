\getenv payment PAYMENT_DB_NAME
\getenv transfer TRANSFER_DB_NAME
\getenv notification NOTIFICATION_DB_NAME

SELECT format('CREATE DATABASE %I', name)
FROM (VALUES (:'payment'), (:'transfer'), (:'notification')) AS required(name)
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = name)
\gexec
