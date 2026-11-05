package com.datamask.common;

import lombok.Getter;

@Getter
public enum ResultCode {

    /**
     * 操作成功
     * <p>
     * 前端 api.js 以 code === 0 判断成功，因此成功码必须为 0（与 v1 约定一致）。
     * 所有正常完成的业务操作（增删改查）都应返回此状态码。
     * 默认提示消息："操作成功"
     * </p>
     */
    SUCCESS(0, "操作成功"),

    /**
     * 操作失败（通用错误）
     * <p>
     * 对应HTTP 500状态码语义，表示服务端发生了未明确分类的错误。
     * 当无法归类为下方更具体的错误类型时使用此通用码。
     * 建议开发中尽量使用更精确的错误枚举或自定义消息。
     * 默认提示消息："操作失败"
     * </p>
     */
    ERROR(500, "操作失败"),

    /**
     * 参数检验失败
     * <p>
     * 对应HTTP 400（Bad Request）语义，表示前端传入的请求参数不合法。
     * 触发场景示例：
     * - @Valid/@Validated注解校验失败（如@NotNull字段为null、手机号格式不对）
     * - 手动业务校验不通过（如日期范围不合理、密码两次输入不一致）
     * 前端收到400时通常将错误消息高亮提示在对应的输入框旁。
     * 默认提示消息："参数检验失败"
     * </p>
     */
    VALIDATE_FAILED(400, "参数检验失败"),

    /**
     * 未登录或Token已过期
     * <p>
     * 对应HTTP 401（Unauthorized）语义，表示请求缺少有效的身份凭证。
     * 触发场景示例：
     * 1. 未携带Token请求需要认证的接口
     * 2. Token字符串格式错误或签名被篡改
     * 3. Token超过expire配置的有效时间
     * 前端收到401时通常的处理逻辑是：清除本地用户状态 + 跳转到登录页。
     * 默认提示消息："未登录或token已过期"
     * </p>
     */
    UNAUTHORIZED(401, "未登录或token已过期"),

    /**
     * 没有相关权限
     * <p>
     * 对应HTTP 403（Forbidden）语义，表示当前用户已登录通过认证，
     * 但不具备执行该操作所需的角色或权限。
     * 触发场景示例：
     * - 访问@PreAuthorize保护的接口，但用户缺少指定的hasRole/hasAuthority
     * - 业务层手动判断数据归属权限失败（如修改他人创建的数据）
     * 前端收到403时通常展示"您暂无权限执行此操作"的提示页或弹窗。
     * 默认提示消息："没有相关权限"
     * </p>
     */
    FORBIDDEN(403, "没有相关权限");

    /**
     * 业务状态码数值
     * <p>
     * 存入Result对象的code字段，通过网络返回给前端。
     * 前端通过该数值进行条件判断，决定后续的UI行为。
     * </p>
     */
    private final Integer code;

    /**
     * 状态码对应的标准提示消息
     * <p>
     * 存入Result对象的message字段。
     * 若需要更具体的错误描述，可调用Result.error(resultCode, customMessage)
     * 或Result.error(code, customMessage)覆盖此默认消息。
     * </p>
     */
    private final String message;

    /**
     * 枚举私有构造方法
     * <p>
     * 为每个枚举常量初始化状态码和提示消息。
     * 枚举的构造方法默认且必须是private，外部无法调用。
     * </p>
     *
     * @param code    状态码数值
     * @param message 对应提示消息
     */
    ResultCode(Integer code, String message) {
        this.code = code;
        this.message = message;
    }

}