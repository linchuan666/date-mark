-- 在源 MySQL 上执行：创建 Canal 使用的复制账号
-- 把 CHANGE_ME 换成强密码，并与 deploy/canal 配置中的密码保持一致
CREATE USER IF NOT EXISTS 'cdc'@'%' IDENTIFIED BY 'CHANGE_ME';
GRANT REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'cdc'@'%';
FLUSH PRIVILEGES;

-- 验证：
-- SHOW GRANTS FOR 'cdc'@'%';
-- SHOW MASTER STATUS;