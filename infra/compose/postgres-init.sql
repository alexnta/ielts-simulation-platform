-- The application database. It is created here rather than through POSTGRES_DB
-- because that variable already names the cluster's default database, and this
-- one has to exist alongside it.
--
-- Flyway owns everything inside: modules own separate schemas and reach another
-- module through an application contract, never its tables.
SELECT 'CREATE DATABASE ielts_java_db'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'ielts_java_db')\gexec
