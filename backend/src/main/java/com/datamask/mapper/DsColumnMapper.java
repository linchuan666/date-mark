package com.datamask.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.datamask.domain.po.DsColumn;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 数据源列元数据 Mapper。
 */
@Mapper
public interface DsColumnMapper extends BaseMapper<DsColumn> {

    /** 删除某数据源下的全部列元数据（先删列，再删表） */
    @Delete("DELETE FROM ds_column WHERE table_id IN (SELECT id FROM ds_table WHERE ds_id = #{dsId})")
    int deleteByDsId(@Param("dsId") String dsId);
}
