CREATE ROLE account_migrator WITH LOGIN PASSWORD 'migrator_local';
CREATE ROLE account_app WITH LOGIN PASSWORD 'app_local';

CREATE DATABASE account_db OWNER account_migrator;
REVOKE ALL ON DATABASE account_db FROM PUBLIC;
GRANT CONNECT ON DATABASE account_db TO account_app;

\connect account_db

CREATE SCHEMA account AUTHORIZATION account_migrator;
GRANT USAGE ON SCHEMA account TO account_app;
