SET 'execution.runtime-mode' = 'streaming';
SET 'pipeline.name' = 'mask-lab-flink-sql';

CREATE TABLE source_personal_info (
  id BIGINT,
  name STRING,
  phone STRING,
  email STRING,
  id_card STRING,
  address STRING,
  created_at TIMESTAMP(3),
  PRIMARY KEY (id) NOT ENFORCED
) WITH (
  'connector' = 'mysql-cdc',
  'hostname' = '127.0.0.1',
  'port' = '3307',
  'username' = 'flink',
  'password' = 'flink123',
  'database-name' = 'mask_lab',
  'table-name' = 'personal_info',
  'server-id' = '5401-5404',
  'scan.startup.mode' = 'initial',
  'server-time-zone' = 'Asia/Shanghai',
  'jdbc.properties.allowPublicKeyRetrieval' = 'true',
  'jdbc.properties.useSSL' = 'false'
);

CREATE TABLE sink_personal_info (
  id BIGINT,
  name STRING,
  phone STRING,
  email STRING,
  id_card STRING,
  address STRING,
  created_at TIMESTAMP(3),
  PRIMARY KEY (id) NOT ENFORCED
) WITH (
  'connector' = 'jdbc',
  'url' = 'jdbc:mysql://127.0.0.1:3307/mask_lab?allowPublicKeyRetrieval=true&useSSL=false',
  'table-name' = 'personal_info_masked',
  'username' = 'flink',
  'password' = 'flink123'
);

INSERT INTO sink_personal_info
SELECT
  id,
  CONCAT(SUBSTRING(name, 1, 1), '*') AS name,
  CONCAT(SUBSTRING(phone, 1, 3), '****', SUBSTRING(phone, 8, 4)) AS phone,
  REGEXP_REPLACE(email, '^[^@]*', '*****') AS email,
  CONCAT(SUBSTRING(id_card, 1, 6), '********', SUBSTRING(id_card, 15, 4)) AS id_card,
  address,
  created_at
FROM source_personal_info;
