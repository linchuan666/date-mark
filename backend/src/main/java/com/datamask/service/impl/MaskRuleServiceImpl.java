package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.ResultCode;
import com.datamask.common.util.SecurityUtil;
import com.datamask.domain.po.MaskRule;
import com.datamask.domain.vo.resp.MaskRuleVO;
import com.datamask.domain.vo.resp.MaskSampleVO;
import com.datamask.dto.MaskRuleDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.MaskRuleMapper;
import com.datamask.service.MaskRuleService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class MaskRuleServiceImpl implements MaskRuleService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Set<String> ALGOS = new HashSet<>(Arrays.asList("char", "fpe", "ope", "token", "rand"));
    private static final Set<String> TARGET_TYPES = new HashSet<>(Arrays.asList("char", "number"));
    private static final Set<String> CATEGORIES = new HashSet<>(Arrays.asList("static", "dynamic"));

    @Resource
    private MaskRuleMapper maskRuleMapper;

    @Override
    public List<MaskRuleVO> list() {
        List<MaskRule> rules = maskRuleMapper.selectList(
                new LambdaQueryWrapper<MaskRule>().orderByAsc(MaskRule::getId));
        List<MaskRuleVO> result = new ArrayList<>();
        for (MaskRule r : rules) {
            result.add(toVO(r));
        }
        return result;
    }

    @Override
    public MaskRuleVO create(MaskRuleDTO dto) {
        MaskRule r = new MaskRule();
        r.setTenantId(blankToDefault(dto.getTenantId(), "t1"));
        r.setName(dto.getName().trim());
        r.setDescription(dto.getDescription());
        r.setCategory(validateCategory(dto.getCategory()));
        r.setReversible(dto.getReversible() != null && dto.getReversible());
        r.setAlgorithm(validateAlgorithm(dto.getAlgorithm()));
        r.setTargetType(validateTargetType(dto.getTargetType()));
        r.setApplicableTypes(writeJson(dto.getApplicableTypes() == null ? new ArrayList<>() : dto.getApplicableTypes()));
        MaskSampleVO sample = dto.getSample() == null ? new MaskSampleVO() : dto.getSample();
        r.setSample(writeJson(sample));
        r.setBuiltin(false); // 自定义规则恒为非内置
        r.setCreateBy(SecurityUtil.getUsername());
        r.setUpdateBy(SecurityUtil.getUsername());
        r.setCreateDate(now());
        r.setUpdateDate(now());
        maskRuleMapper.insert(r);
        return toVO(r);
    }

    @Override
    public MaskRuleVO update(String id, MaskRuleDTO dto) {
        MaskRule r = getOrThrow(id);
        if (isBuiltin(r)) {
            throw new BusinessException(ResultCode.ERROR, "内置规则不可编辑");
        }
        if (dto.getName() != null && !dto.getName().trim().isEmpty()) {
            r.setName(dto.getName().trim());
        }
        if (dto.getDescription() != null) {
            r.setDescription(dto.getDescription());
        }
        if (dto.getCategory() != null && !dto.getCategory().isEmpty()) {
            r.setCategory(validateCategory(dto.getCategory()));
        }
        if (dto.getReversible() != null) {
            r.setReversible(dto.getReversible());
        }
        if (dto.getAlgorithm() != null && !dto.getAlgorithm().isEmpty()) {
            r.setAlgorithm(validateAlgorithm(dto.getAlgorithm()));
        }
        if (dto.getTargetType() != null && !dto.getTargetType().isEmpty()) {
            r.setTargetType(validateTargetType(dto.getTargetType()));
        }
        if (dto.getApplicableTypes() != null) {
            r.setApplicableTypes(writeJson(dto.getApplicableTypes()));
        }
        if (dto.getSample() != null) {
            r.setSample(writeJson(dto.getSample()));
        }
        r.setUpdateBy(SecurityUtil.getUsername());
        r.setUpdateDate(now());
        maskRuleMapper.updateById(r);
        return toVO(r);
    }

    @Override
    public void delete(String id) {
        MaskRule r = getOrThrow(id);
        if (isBuiltin(r)) {
            throw new BusinessException(ResultCode.ERROR, "内置规则不可删除");
        }
        maskRuleMapper.deleteById(id);
    }

    private MaskRuleVO toVO(MaskRule r) {
        MaskRuleVO vo = new MaskRuleVO();
        vo.setId(r.getId());
        vo.setTenantId(r.getTenantId());
        vo.setName(r.getName());
        vo.setDescription(r.getDescription());
        vo.setCategory(r.getCategory());
        vo.setReversible(r.getReversible());
        vo.setAlgorithm(r.getAlgorithm());
        vo.setTargetType(r.getTargetType());
        vo.setApplicableTypes(readJson(r.getApplicableTypes(), new TypeReference<List<String>>() {
        }));
        vo.setSample(readJson(r.getSample(), MaskSampleVO.class));
        vo.setBuiltin(r.getBuiltin());
        return vo;
    }

    private MaskRule getOrThrow(String id) {
        MaskRule r = maskRuleMapper.selectById(id);
        if (r == null) {
            throw new BusinessException(ResultCode.ERROR, "规则不存在");
        }
        return r;
    }

    private boolean isBuiltin(MaskRule r) {
        return r.getBuiltin() != null && r.getBuiltin();
    }

    private String validateAlgorithm(String algo) {
        String a = blankToDefault(algo, "char");
        if (!ALGOS.contains(a)) {
            throw new BusinessException(ResultCode.VALIDATE_FAILED, "未知算法：" + algo);
        }
        return a;
    }

    private String validateTargetType(String t) {
        String a = blankToDefault(t, "char");
        if (!TARGET_TYPES.contains(a)) {
            throw new BusinessException(ResultCode.VALIDATE_FAILED, "未知字段类型：" + t);
        }
        return a;
    }

    private String validateCategory(String c) {
        String a = blankToDefault(c, "static");
        if (!CATEGORIES.contains(a)) {
            throw new BusinessException(ResultCode.VALIDATE_FAILED, "未知分类：" + c);
        }
        return a;
    }

    private String blankToDefault(String v, String def) {
        return (v == null || v.isEmpty()) ? def : v;
    }

    private String now() {
        return LocalDateTime.now().format(DT);
    }

    private String writeJson(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "序列化失败：" + e.getMessage());
        }
    }

    private <T> T readJson(String json, Class<T> clazz) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, clazz);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "反序列化失败：" + e.getMessage());
        }
    }

    private <T> T readJson(String json, TypeReference<T> tr) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, tr);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "反序列化失败：" + e.getMessage());
        }
    }
}
