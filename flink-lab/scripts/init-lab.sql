CREATE DATABASE IF NOT EXISTS mask_lab DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE mask_lab;

DROP TABLE IF EXISTS personal_info_masked;
DROP TABLE IF EXISTS personal_info;

CREATE TABLE personal_info (
  id BIGINT NOT NULL,
  name VARCHAR(64) DEFAULT NULL,
  phone VARCHAR(32) DEFAULT NULL,
  email VARCHAR(128) DEFAULT NULL,
  id_card VARCHAR(32) DEFAULT NULL,
  address VARCHAR(255) DEFAULT NULL,
  created_at DATETIME DEFAULT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE personal_info_masked LIKE personal_info;

INSERT INTO personal_info (id, name, phone, email, id_card, address, created_at) VALUES
 (1,'张三','13812345678','zhangsan@example.com','110101199001011234','北京市朝阳区',NOW()),
 (2,'李四','13987654321','lisi@example.com','310101199202022345','上海市浦东新区',NOW()),
 (3,'王五','13611112222','wangwu@example.com','440101199303033456','广州市天河区',NOW()),
 (4,'赵六','13733334444','zhaoliu@example.com','510101199404044567','成都市武侯区',NOW()),
 (5,'孙七','13555556666','sunqi@example.com','320101199505055678','南京市鼓楼区',NOW()),
 (6,'周八','13477778888','zhouba@example.com','330101199606066789','杭州市西湖区',NOW()),
 (7,'吴九','13399990000','wujiu@example.com','420101199707077890','武汉市洪山区',NOW()),
 (8,'郑十','13200001111','zhengshi@example.com','610101199808088901','西安市雁塔区',NOW()),
 (9,'钱十一','13122223333','qian11@example.com','370101199909099012','济南市历下区',NOW()),
 (10,'陈十二','13044445555','chen12@example.com','500101200001100123','重庆市渝中区',NOW());

CREATE USER IF NOT EXISTS 'flink'@'%' IDENTIFIED BY 'flink123';
GRANT SELECT, RELOAD, SHOW DATABASES, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'flink'@'%';
GRANT INSERT, UPDATE, DELETE, CREATE, ALTER, DROP ON mask_lab.* TO 'flink'@'%';
FLUSH PRIVILEGES;
