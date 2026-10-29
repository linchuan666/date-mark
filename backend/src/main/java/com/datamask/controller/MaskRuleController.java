package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.entity.MaskRule;
import com.datamask.mapper.MaskRuleMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/mask-rules")
public class MaskRuleController {

    private final MaskRuleMapper maskRuleMapper;

    public MaskRuleController(MaskRuleMapper maskRuleMapper) {
        this.maskRuleMapper = maskRuleMapper;
    }

    /** 脱敏规则在原型里是全局共享的，不做租户隔离。 */
    @GetMapping
    public Result<List<MaskRule>> list() {
        return Result.ok(maskRuleMapper.selectList(null));
    }
}
