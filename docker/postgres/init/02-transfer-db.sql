CREATE ROLE transfer_migrator WITH LOGIN PASSWORD 'migrator_local';
CREATE ROLE transfer_app WITH LOGIN PASSWORD 'app_local';

CREATE DATABASE transfer_db OWNER transfer_migrator;
REVOKE ALL ON DATABASE transfer_db FROM PUBLIC;
GRANT CONNECT ON DATABASE transfer_db TO transfer_app;

\connect transfer_db

CREATE SCHEMA transfer AUTHORIZATION transfer_migrator;
GRANT USAGE ON SCHEMA transfer TO transfer_app;
