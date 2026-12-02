package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.ResultCode;
import com.datamask.common.util.SecurityUtil;
import com.datamask.domain.po.DiscRule;
import com.datamask.dto.DiscoveryRuleDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.DiscRuleMapper;
import com.datamask.service.DiscoveryRuleService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

@Service
public class DiscoveryRuleServiceImpl implements DiscoveryRuleService {

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Resource
    private DiscRuleMapper discRuleMapper;

    @Override
    public List<DiscRule> list() {
        return discRuleMapper.selectList(new LambdaQueryWrapper<DiscRule>()
                .orderByDesc(DiscRule::getBuiltin)
                .orderByAsc(DiscRule::getCreateDate));
    }

    @Override
    public DiscRule create(DiscoveryRuleDTO dto) {
        validateRegex(dto.getRegex());
        DiscRule r = new DiscRule();
        r.setTenantId(blankToDefault(dto.getTenantId(), "t1"));
        r.setName(dto.getName().trim());
        r.setType(blankToDefault(dto.getType(), "custom"));
        r.setRegex(dto.getRegex().trim());
        r.setDescription(dto.getDescription());
        r.setBuiltin(dto.getBuiltin() != null && dto.getBuiltin());
        r.setEnabled(dto.getEnabled() == null || dto.getEnabled());
        r.setCreateBy(SecurityUtil.getUsername());
        r.setUpdateBy(SecurityUtil.getUsername());
        r.setCreateDate(now());
        r.setUpdateDate(now());
        discRuleMapper.insert(r);
        return r;
    }

    @Override
    public DiscRule update(String id, DiscoveryRuleDTO dto) {
        DiscRule r = getOrThrow(id);
        if (dto.getName() != null && !dto.getName().isEmpty()) {
            r.setName(dto.getName().trim());
        }
        if (dto.getRegex() != null && !dto.getRegex().isEmpty()) {
            validateRegex(dto.getRegex());
            r.setRegex(dto.getRegex().trim());
        }
        if (dto.getDescription() != null) {
            r.setDescription(dto.getDescription());
        }
        if (dto.getEnabled() != null) {
            r.setEnabled(dto.getEnabled());
        }
        r.setUpdateBy(SecurityUtil.getUsername());
        r.setUpdateDate(now());
        discRuleMapper.updateById(r);
        return r;
    }

    @Override
    public void delete(String id) {
        DiscRule r = getOrThrow(id);
        if (r.getBuiltin() != null && r.getBuiltin()) {
            throw new BusinessException(ResultCode.ERROR, "内置规则不可删除");
        }
        discRuleMapper.deleteById(id);
    }

    private DiscRule getOrThrow(String id) {
        DiscRule r = discRuleMapper.selectById(id);
        if (r == null) {
            throw new BusinessException(ResultCode.ERROR, "规则不存在");
        }
        return r;
    }

    private void validateRegex(String regex) {
        try {
            Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            throw new BusinessException(ResultCode.VALIDATE_FAILED, "正则表达式不合法：" + e.getMessage());
        }
    }

    private String blankToDefault(String v, String def) {
        return (v == null || v.isEmpty()) ? def : v;
    }

    private String now() {
        return LocalDateTime.now().format(DT);
    }
}
