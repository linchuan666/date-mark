package com.datamask.service;

import com.datamask.domain.vo.resp.MaskRuleVO;
import com.datamask.dto.MaskRuleDTO;

import java.util.List;

/**
 * 脱敏规则服务：内置规则只读，自定义规则支持增删改查。
 */
public interface MaskRuleService {

    List<MaskRuleVO> list();

    MaskRuleVO create(MaskRuleDTO dto);

    MaskRuleVO update(String id, MaskRuleDTO dto);

    void delete(String id);
}
