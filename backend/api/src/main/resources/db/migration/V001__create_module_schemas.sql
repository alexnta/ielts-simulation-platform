-- One PostgreSQL database, one schema per bounded module. Each module owns the
-- tables in its own schema and reaches other modules only through integration
-- events, never across a schema boundary.
CREATE SCHEMA IF NOT EXISTS catalog;
CREATE SCHEMA IF NOT EXISTS attempt;
CREATE SCHEMA IF NOT EXISTS scoring;
CREATE SCHEMA IF NOT EXISTS report;
CREATE SCHEMA IF NOT EXISTS admin;
