-- The modular monolith uses one database. Modules own separate table namespaces
-- and must access another module through an application contract, not its tables.
CREATE SCHEMA IF NOT EXISTS catalog;
CREATE SCHEMA IF NOT EXISTS attempt;
CREATE SCHEMA IF NOT EXISTS scoring;
CREATE SCHEMA IF NOT EXISTS report;
