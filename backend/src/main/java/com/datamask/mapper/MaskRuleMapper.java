package com.datamask.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.datamask.domain.po.MaskRule;
import org.apache.ibatis.annotations.Mapper;

/**
 * 脱敏规则 Mapper。
 */
@Mapper
public interface MaskRuleMapper extends BaseMapper<MaskRule> {
}
