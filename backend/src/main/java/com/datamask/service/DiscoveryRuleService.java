package com.datamask.service;

import com.datamask.domain.po.DiscRule;
import com.datamask.dto.DiscoveryRuleDTO;

import java.util.List;

/**
 * 发现规则服务：CRUD。
 */
public interface DiscoveryRuleService {

    List<DiscRule> list();

    DiscRule create(DiscoveryRuleDTO dto);

    DiscRule update(String id, DiscoveryRuleDTO dto);

    void delete(String id);
}
