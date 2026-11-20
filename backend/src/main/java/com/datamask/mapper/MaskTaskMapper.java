package com.datamask.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.datamask.domain.po.MaskTask;
import org.apache.ibatis.annotations.Mapper;

/**
 * 脱敏任务 Mapper。
 */
@Mapper
public interface MaskTaskMapper extends BaseMapper<MaskTask> {
}
