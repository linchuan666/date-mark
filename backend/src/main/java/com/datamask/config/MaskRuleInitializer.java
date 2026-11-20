package com.datamask.config;

import com.datamask.domain.po.MaskRule;
import com.datamask.domain.vo.resp.MaskSampleVO;
import com.datamask.mapper.MaskRuleMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * 启动时幂等写入 10 条内置脱敏规则（固定 ID，重复启动不重复插入）。
 * <p>
 * 规则 ID 与前端 utils.js 里 maskValue / recommendRule 硬编码的 ID 一一对应，
 * 改动需保持同步，否则前端「自动推荐」与「脱敏示例」会失效。
 */
@Slf4j
@Component
public class MaskRuleInitializer implements CommandLineRunner {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Resource
    private MaskRuleMapper maskRuleMapper;

    @Override
    public void run(String... args) {
        try {
            // 静态脱敏
            seed("mr_phone_hide", "手机号脱敏", "static", "char", "char", false,
                    "手机号中间四位打码，保留前 3 后 4", Arrays.asList("phone"), "13812345678", "138****5678");
            seed("mr_id_card_hide", "身份证号脱敏", "static", "char", "char", false,
                    "身份证号保留前 6 后 4，中间打码", Arrays.asList("id_card"), "110101199003071234", "110101********1234");
            seed("mr_name_mask", "姓名掩码", "static", "char", "char", false,
                    "姓名仅保留首字，其余打码", Arrays.asList("name", "contact_name"), "张三丰", "张**");
            seed("mr_email_mask", "邮箱脱敏", "static", "char", "char", false,
                    "邮箱保留首字符与 @ 后域名", Arrays.asList("email"), "zhangsan@example.com", "z*****@example.com");
            seed("mr_bank_card_tail", "银行卡号脱敏", "static", "char", "char", false,
                    "银行卡号仅保留后四位", Arrays.asList("bank_card"), "6222021234567890123", "***************0123");
            seed("mr_char_replace", "字符替换", "static", "char", "char", false,
                    "整串替换为星号，用于地址/车牌/生日等", Arrays.asList("address", "plate_no", "birthday"),
                    "北京市朝阳区建国路88号", "********");
            seed("mr_fpe", "保型加密", "static", "fpe", "number", true,
                    "密文与原值格式、长度一致，可还原，适合保持业务可读性", Arrays.asList("amount"), "3580.00", "6415.41");
            seed("mr_ope", "保序加密", "static", "ope", "number", true,
                    "密文保持原值大小顺序，可还原，支持范围查询与排序", Arrays.asList("salary"), "23500.00", "32430.12");

            // 动态脱敏
            seed("mr_dyn_phone", "动态手机号脱敏", "dynamic", "char", "char", true,
                    "动态脱敏：按访问权限决定是否显示明文", Arrays.asList("phone"), "13812345678", "138****5678");
            seed("mr_dyn_id_card", "动态身份证脱敏", "dynamic", "char", "char", true,
                    "动态脱敏：按访问权限决定是否显示明文", Arrays.asList("id_card"), "110101199003071234", "110101********1234");
        } catch (Exception e) {
            log.warn("初始化内置脱敏规则失败（数据库未就绪？请先执行 sql/init.sql）：{}", e.getMessage());
        }
    }

    private void seed(String id, String name, String category, String algorithm, String targetType,
                      boolean reversible, String description, List<String> applicableTypes,
                      String before, String after) {
        if (maskRuleMapper.selectById(id) != null) {
            return;
        }
        MaskRule r = new MaskRule();
        r.setId(id);
        r.setTenantId(null);
        r.setName(name);
        r.setDescription(description);
        r.setCategory(category);
        r.setReversible(reversible);
        r.setAlgorithm(algorithm);
        r.setTargetType(targetType);
        r.setApplicableTypes(writeJson(applicableTypes));
        MaskSampleVO sample = new MaskSampleVO();
        sample.setBefore(before);
        sample.setAfter(after);
        r.setSample(writeJson(sample));
        r.setBuiltin(true);
        maskRuleMapper.insert(r);
        log.info("已初始化内置脱敏规则：{}", name);
    }

    private String writeJson(Object o) {
        try {
            return MAPPER.writeValueAsString(o);
        } catch (Exception e) {
            throw new RuntimeException("序列化脱敏规则 JSON 失败", e);
        }
    }
}
