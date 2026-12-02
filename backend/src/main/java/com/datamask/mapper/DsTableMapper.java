package com.datamask.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.datamask.domain.po.DsTable;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 数据源表元数据 Mapper。
 */
@Mapper
public interface DsTableMapper extends BaseMapper<DsTable> {

    /** 删除某数据源下的全部表元数据 */
    @Delete("DELETE FROM ds_table WHERE ds_id = #{dsId}")
    int deleteByDsId(@Param("dsId") String dsId);

    /** 按数据源分组统计表数量，用于列表页「表数量」列 */
    @Select("SELECT ds_id AS dsId, COUNT(*) AS cnt FROM ds_table GROUP BY ds_id")
    List<Map<String, Object>> countByDsId();
}
