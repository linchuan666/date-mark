package com.datamask.service;

import com.datamask.common.ResultCode;
import com.datamask.domain.po.DsDatasource;
import com.datamask.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * 根据数据源配置动态建立外部数据库连接（JDBC）。
 * <p>
 * 目前先支持 MySQL（含 StarRocks 的 MySQL 协议）；Oracle / Hive 需要额外驱动 jar。
 */
@Component
public class JdbcConnectionFactory {

    /**
     * 建立连接。密码由调用方先解密后以明文传入。
     */
    public Connection connect(DsDatasource ds, String plainPassword) throws SQLException {
        return DriverManager.getConnection(buildJdbcUrl(ds), ds.getUsername(), plainPassword);
    }

    /** 组装 JDBC URL */
    public String buildJdbcUrl(DsDatasource ds) {
        String type = ds.getType() == null ? "MySQL" : ds.getType();
        String host = ds.getHost();
        Integer port = ds.getPort();
        String db = ds.getDbName();
        if (host == null || host.isEmpty() || port == null || db == null || db.isEmpty()) {
            throw new BusinessException(ResultCode.VALIDATE_FAILED, "主机、端口、数据库名不能为空");
        }
        switch (type) {
            case "MySQL":
            case "StarRocks":
                return "jdbc:mysql://" + host + ":" + port + "/" + db
                        + "?useUnicode=true&characterEncoding=utf8&useSSL=false"
                        + "&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true"
                        + "&rewriteBatchedStatements=true";   // 批量 UPDATE/INSERT 合并发送，大表性能关键
            case "Oracle":
                return "jdbc:oracle:thin:@" + host + ":" + port + ":" + db;
            case "Hive":
                return "jdbc:hive2://" + host + ":" + port + "/" + db;
            default:
                throw new BusinessException(ResultCode.ERROR, "暂不支持的数据源类型：" + type);
        }
    }
}
