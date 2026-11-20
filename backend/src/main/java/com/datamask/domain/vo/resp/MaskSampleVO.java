package com.datamask.domain.vo.resp;

import lombok.Data;

/**
 * 脱敏示例（before → after），用于规则列表页展示脱敏效果。
 */
@Data
public class MaskSampleVO {

    /** 脱敏前样例值 */
    private String before;

    /** 脱敏后样例值 */
    private String after;
}
