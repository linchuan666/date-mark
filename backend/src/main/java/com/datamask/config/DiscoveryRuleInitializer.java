package com.datamask.config;

import com.datamask.domain.po.DiscRule;
import com.datamask.mapper.DiscRuleMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时幂等写入 8 条内置敏感数据发现规则（固定 ID，重复启动不重复插入）。
 * <p>
 * 内置规则 tenant_id 为 NULL，表示对所有租户可见；正则同时兼顾「列名」与「内容」匹配。
 */
@Slf4j
@Component
public class DiscoveryRuleInitializer implements CommandLineRunner {

    @Resource
    private DiscRuleMapper discRuleMapper;

    @Override
    public void run(String... args) {
        try {
            seed("builtin-phone", "手机号", "phone",
                    "phone|mobile|tel|cell|1[3-9][0-9]{9}",
                    "识别手机号字段：列名含 phone/mobile/tel，或内容为 11 位手机号");
            seed("builtin-idcard", "身份证号", "id_card",
                    "id_?card|idcard|identity|sfz|[0-9]{17}[0-9Xx]",
                    "识别身份证字段：列名含 id_card/idcard，或内容为 18 位身份证号");
            seed("builtin-name", "姓名", "name",
                    "real_?name|user_?name|full_?name|chn_?name|contact_?name",
                    "识别姓名类字段（仅按列名匹配，避免内容误报）");
            seed("builtin-email", "邮箱", "email",
                    "e_?mail|mailbox|[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}",
                    "识别邮箱字段：列名含 email/mail，或内容为邮箱地址");
            seed("builtin-bankcard", "银行卡号", "bank_card",
                    "bank_?card|bankcard|card_?no|[0-9]{16,19}",
                    "识别银行卡字段：列名含 bank_card/card_no，或内容为 16-19 位卡号");
            seed("builtin-address", "地址", "address",
                    "address|addr|[\\u4e00-\\u9fa5]{2,}(省|市|区|县|路|街|号)",
                    "识别地址字段：列名含 address/addr，或内容含省市路号");
            seed("builtin-plate", "车牌号", "plate_no",
                    "plate|car_?no|license|[\\u4e00-\\u9fa5][A-Z][A-Z0-9]{5}",
                    "识别车牌字段：列名含 plate/license，或内容为车牌号");
            seed("builtin-ip", "IP 地址", "ip",
                    "\\bip\\b|ip_?addr|([0-9]{1,3}\\.){3}[0-9]{1,3}",
                    "识别 IP 字段：列名为 ip/ip_addr，或内容为 IPv4 地址");
        } catch (Exception e) {
            log.warn("初始化内置发现规则失败（数据库未就绪？请先执行 sql/init.sql）：{}", e.getMessage());
        }
    }

    private void seed(String id, String name, String type, String regex, String description) {
        if (discRuleMapper.selectById(id) != null) {
            return;
        }
        DiscRule r = new DiscRule();
        r.setId(id);
        r.setTenantId(null);
        r.setName(name);
        r.setType(type);
        r.setRegex(regex);
        r.setDescription(description);
        r.setBuiltin(true);
        r.setEnabled(true);
        discRuleMapper.insert(r);
        log.info("已初始化内置发现规则：{}", name);
    }
}
