CREATE ROLE abflow_registry LOGIN PASSWORD :'registry_password';
CREATE ROLE abflow_runtime LOGIN PASSWORD :'runtime_password';
CREATE ROLE abflow_publisher LOGIN PASSWORD :'publisher_password';

REVOKE TEMPORARY ON DATABASE :"db_name" FROM PUBLIC;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
