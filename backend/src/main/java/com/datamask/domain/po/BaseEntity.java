package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.Data;

/**
 * 所有实体的公共属性（主键 + 审计字段）
 */
@Data
public class BaseEntity {

    /**
     * 主键：全局统一使用 UUID（与前端约定的 String 类型一致）
     */
    @TableId(type = IdType.ASSIGN_UUID)
    private String id;

    /** 创建人 */
    private String createBy;

    /** 更新人 */
    private String updateBy;

    /** 创建时间 */
    private String createDate;

    /** 更新时间 */
    private String updateDate;
}
