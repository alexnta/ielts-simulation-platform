-- The modular monolith uses one database. Modules own separate table namespaces
-- and must access another module through an application contract, not its tables.
CREATE SCHEMA IF NOT EXISTS catalog;
CREATE SCHEMA IF NOT EXISTS attempt;
CREATE SCHEMA IF NOT EXISTS scoring;
CREATE SCHEMA IF NOT EXISTS report;

-- The Java host keeps its own database. Its schema is the same shape but spells
-- columns in snake_case, so the two hosts cannot share one — which is also what
-- lets them run side by side and have their responses compared.
SELECT 'CREATE DATABASE ielts_java_db'
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'ielts_java_db')\gexec
