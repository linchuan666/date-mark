package com.datamask.service;

import com.datamask.domain.vo.resp.ColumnVO;
import com.datamask.domain.vo.resp.SampleResultVO;
import com.datamask.domain.vo.resp.TableMetadataVO;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 外部数据库元数据读取器（读元数据算法的核心）。
 * <p>
 * MySQL / StarRocks 走 information_schema（能拿到表注释与估算行数），
 * 其他类型退回 JDBC DatabaseMetaData 标准接口。
 */
@Component
public class MetadataReader {

    /**
     * 读取某 schema 下的全部表 + 列元数据。
     *
     * @param conn   外部库连接
     * @param schema 数据库名
     * @param type   数据源类型
     */
    public List<TableMetadataVO> read(Connection conn, String schema, String type) throws SQLException {
        if ("MySQL".equalsIgnoreCase(type) || "StarRocks".equalsIgnoreCase(type)) {
            return readViaInformationSchema(conn, schema);
        }
        return readViaDatabaseMetaData(conn, schema);
    }

    /**
     * MySQL 路径：information_schema 一次查表、一次查列，避免逐表查询（N+1）。
     */
    private List<TableMetadataVO> readViaInformationSchema(Connection conn, String schema) throws SQLException {
        List<TableMetadataVO> tables = new ArrayList<>();
        Map<String, TableMetadataVO> byName = new LinkedHashMap<>();

        String tableSql = "SELECT TABLE_NAME, TABLE_COMMENT, TABLE_ROWS " +
                "FROM information_schema.TABLES " +
                "WHERE TABLE_SCHEMA = ? AND TABLE_TYPE = 'BASE TABLE' ORDER BY TABLE_NAME";
        try (PreparedStatement ps = conn.prepareStatement(tableSql)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    TableMetadataVO t = new TableMetadataVO();
                    t.setTableName(rs.getString("TABLE_NAME"));
                    t.setTableComment(rs.getString("TABLE_COMMENT"));
                    t.setEstimatedRows(rs.getLong("TABLE_ROWS"));
                    tables.add(t);
                    byName.put(t.getTableName(), t);
                }
            }
        }

        String colSql = "SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, COLUMN_TYPE, COLUMN_COMMENT, IS_NULLABLE, COLUMN_KEY " +
                "FROM information_schema.COLUMNS " +
                "WHERE TABLE_SCHEMA = ? ORDER BY TABLE_NAME, ORDINAL_POSITION";
        try (PreparedStatement ps = conn.prepareStatement(colSql)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    TableMetadataVO t = byName.get(rs.getString("TABLE_NAME"));
                    if (t == null) {
                        continue;
                    }
                    ColumnVO c = new ColumnVO();
                    c.setColumnName(rs.getString("COLUMN_NAME"));
                    c.setDataType(rs.getString("DATA_TYPE"));
                    c.setColumnType(rs.getString("COLUMN_TYPE"));
                    c.setColumnComment(rs.getString("COLUMN_COMMENT"));
                    c.setNullable("YES".equalsIgnoreCase(rs.getString("IS_NULLABLE")));
                    c.setPrimaryKey("PRI".equalsIgnoreCase(rs.getString("COLUMN_KEY")));
                    t.getColumns().add(c);
                }
            }
        }
        return tables;
    }

    /**
     * 通用路径：JDBC DatabaseMetaData 标准接口（Oracle / Hive 等）。
     */
    private List<TableMetadataVO> readViaDatabaseMetaData(Connection conn, String schema) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        List<TableMetadataVO> tables = new ArrayList<>();
        Map<String, TableMetadataVO> byName = new LinkedHashMap<>();

        try (ResultSet rs = meta.getTables(schema, null, "%", new String[]{"TABLE"})) {
            while (rs.next()) {
                TableMetadataVO t = new TableMetadataVO();
                t.setTableName(rs.getString("TABLE_NAME"));
                t.setTableComment(rs.getString("REMARKS"));
                tables.add(t);
                byName.put(t.getTableName(), t);
            }
        }

        try (ResultSet rs = meta.getColumns(schema, null, "%", "%")) {
            while (rs.next()) {
                TableMetadataVO t = byName.get(rs.getString("TABLE_NAME"));
                if (t == null) {
                    continue;
                }
                ColumnVO c = new ColumnVO();
                c.setColumnName(rs.getString("COLUMN_NAME"));
                c.setDataType(rs.getString("TYPE_NAME"));
                c.setColumnType(rs.getString("TYPE_NAME"));
                c.setColumnComment(rs.getString("REMARKS"));
                c.setNullable(rs.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls);
                t.getColumns().add(c);
            }
        }

        // 主键信息
        for (TableMetadataVO t : tables) {
            try (ResultSet rs = meta.getPrimaryKeys(schema, null, t.getTableName())) {
                while (rs.next()) {
                    String pkCol = rs.getString("COLUMN_NAME");
                    for (ColumnVO c : t.getColumns()) {
                        if (pkCol.equals(c.getColumnName())) {
                            c.setPrimaryKey(true);
                        }
                    }
                }
            }
        }
        return tables;
    }

    /**
     * 抽样：读取表的前 N 行（列名来自 ResultSetMetaData）。
     * <p>
     * 用 Statement#setMaxRows 限行，避免一次拉全表；表名由调用方做白名单校验后再传入。
     */
    public SampleResultVO sample(Connection conn, String tableName, int limit) throws SQLException {
        SampleResultVO result = new SampleResultVO();
        result.setTableName(tableName);
        List<String> columns = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();

        try (Statement st = conn.createStatement()) {
            st.setMaxRows(limit);
            try (ResultSet rs = st.executeQuery("SELECT * FROM " + quote(tableName))) {
                ResultSetMetaData md = rs.getMetaData();
                int colCount = md.getColumnCount();
                for (int i = 1; i <= colCount; i++) {
                    columns.add(md.getColumnLabel(i));
                }
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= colCount; i++) {
                        row.put(md.getColumnLabel(i), normalize(rs.getObject(i)));
                    }
                    rows.add(row);
                }
            }
        }
        result.setColumns(columns);
        result.setRows(rows);
        return result;
    }

    /** 列名加反引号（MySQL 风格），配合调用方对表名的白名单校验防止注入 */
    private String quote(String identifier) {
        return "`" + identifier.replace("`", "") + "`";
    }

    /** 把二进制 / 时间类型转成可读字符串，避免 JSON 序列化出怪结果 */
    private Object normalize(Object v) {
        if (v instanceof byte[]) {
            return "[BLOB " + ((byte[]) v).length + " bytes]";
        }
        if (v instanceof java.sql.Timestamp
                || v instanceof java.sql.Date
                || v instanceof java.sql.Time) {
            return v.toString();
        }
        return v;
    }
}
