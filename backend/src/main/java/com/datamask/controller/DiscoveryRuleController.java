package com.datamask.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.Result;
import com.datamask.entity.DiscoveryRule;
import com.datamask.mapper.DiscoveryRuleMapper;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/discovery-rules")
public class DiscoveryRuleController {

    private final DiscoveryRuleMapper discoveryRuleMapper;

    public DiscoveryRuleController(DiscoveryRuleMapper discoveryRuleMapper) {
        this.discoveryRuleMapper = discoveryRuleMapper;
    }

    /** 前端逻辑：返回所有内置规则（tenant_id 为空）+ 当前租户的自定义规则。 */
    @GetMapping
    public Result<List<DiscoveryRule>> list(@RequestParam(required = false) String tenantId) {
        List<DiscoveryRule> list;
        if (tenantId == null) {
            list = discoveryRuleMapper.selectList(null);
        } else {
            list = discoveryRuleMapper.selectList(new LambdaQueryWrapper<DiscoveryRule>()
                    .and(w -> w.isNull(DiscoveryRule::getTenantId)
                            .or().eq(DiscoveryRule::getTenantId, tenantId)));
        }
        return Result.ok(list);
    }

    @PostMapping
    public Result<DiscoveryRule> create(@RequestBody DiscoveryRule rule) {
        discoveryRuleMapper.insert(rule);
        return Result.ok(rule);
    }

    @PutMapping("/{id}")
    public Result<DiscoveryRule> update(@PathVariable String id, @RequestBody DiscoveryRule rule) {
        rule.setId(id);
        discoveryRuleMapper.updateById(rule);
        return Result.ok(discoveryRuleMapper.selectById(id));
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable String id) {
        discoveryRuleMapper.deleteById(id);
        return Result.ok();
    }
}
