package com.datamask.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "统一返回结果")
public class Result<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 业务状态码
     * <p>
     * 与ResultCode枚举中的code值对应：
     * - 0 = 操作成功（SUCCESS）
     * - 400 = 参数校验失败（VALIDATE_FAILED）
     * - 401 = 未登录/Token过期（UNAUTHORIZED）
     * - 403 = 无操作权限（FORBIDDEN）
     * - 500 = 操作失败/系统错误（ERROR）
     * 前端根据该字段判断请求结果并执行相应的逻辑分支。
     * </p>
     */
    @Schema(description = "状态码")
    private Integer code;

    /**
     * 提示信息
     * <p>
     * 对应ResultCode枚举中的message，也可通过工厂方法传入自定义消息。
     * 成功场景默认为"操作成功"，失败场景会给出具体的错误原因描述。
     * 前端可直接将该字段内容展示给终端用户作为Toast或Alert提示。
     * </p>
     */
    @Schema(description = "消息")
    private String message;

    /**
     * 响应业务数据
     * <p>
     * 泛型字段，存储接口需要返回给前端的实际业务数据。
     * 常见类型示例：
     * - 查询单条记录：T = 实体类（如 Student、Teacher、Course）
     * - 查询列表：T = List<实体类>
     * - 分页查询：T = IPage<实体类>
     * - 登录接口：T = LoginResponseDTO（Token + 用户信息）
     * - 无数据返回（如删除/修改操作）：该字段为null，不参与JSON序列化
     * </p>
     */
    @Schema(description = "数据")
    private T data;

    /**
     * 私有化无参构造方法
     * <p>
     * 将构造方法设为private，禁止外部通过new Result()直接创建对象，
     * 强制所有调用者使用统一的静态工厂方法（success系列 / error系列）创建实例，
     * 从编码层面保证响应结果的规范性和一致性。
     * </p>
     */
    private Result() {
    }

    /**
     * 创建成功响应（默认消息，无数据）
     * <p>
     * 使用场景：删除、修改状态等不需要返回业务数据的写操作接口。
     * 返回内容：code=0，message="操作成功"，data=null
     * </p>
     *
     * @param <T> 响应数据泛型类型
     * @return Result<T> 标准化的成功响应对象
     */
    public static <T> Result<T> success() {
        return success("操作成功");
    }

    /**
     * 创建成功响应（自定义消息，无数据）
     * <p>
     * 使用场景：操作成功后需要给用户展示特定提示语的场景，
     * 例如"登录成功"、"密码修改成功，即将跳转登录页"等。
     * </p>
     *
     * @param message 自定义的成功提示消息
     * @param <T>     响应数据泛型类型
     * @return Result<T> 带自定义消息的成功响应对象
     */
    public static <T> Result<T> success(String message) {
        return success(message, null);
    }

    /**
     * 创建成功响应（默认消息，携带业务数据）
     * <p>
     * 使用场景：查询、新增等需要返回业务数据的接口，是最常用的成功工厂方法。
     * 例如：查询学生详情成功后返回Student对象，新增成功后返回带ID的实体。
     * 返回内容：code=0，message="操作成功"，data=传入的数据对象
     * </p>
     *
     * @param data 接口返回的业务数据（实体对象、List、分页结果等）
     * @param <T>  响应数据泛型类型
     * @return Result<T> 包含数据的成功响应对象
     */
    public static <T> Result<T> success(T data) {
        return success("操作成功", data);
    }

    /**
     * 创建成功响应（自定义消息，携带业务数据）
     * <p>
     * 使用场景：同时需要自定义提示语和返回数据的成功场景。
     * 该方法是所有success重载方法的最终实现，其他重载最终都会调用本方法。
     * </p>
     *
     * @param message 自定义的成功提示消息
     * @param data    接口返回的业务数据
     * @param <T>     响应数据泛型类型
     * @return Result<T> 同时包含自定义消息和数据的成功响应对象
     */
    public static <T> Result<T> success(String message, T data) {
        Result<T> result = new Result<>();
        // 成功统一使用ResultCode.SUCCESS的状态码0
        result.setCode(ResultCode.SUCCESS.getCode());
        result.setMessage(message);
        result.setData(data);
        return result;
    }

    /**
     * 创建失败响应（默认错误消息）
     * <p>
     * 使用场景：发生未知或通用错误时的快速返回。
     * 返回内容：code=500，message="操作失败"，data=null
     * 建议：若能明确错误原因，优先使用带自定义message或ResultCode参数的版本。
     * </p>
     *
     * @param <T> 响应数据泛型类型
     * @return Result<T> 默认的失败响应对象
     */
    public static <T> Result<T> error() {
        return error("操作失败");
    }

    /**
     * 创建失败响应（自定义错误消息，使用默认错误码500）
     * <p>
     * 使用场景：业务校验失败需要明确告知用户原因，但无需区分错误码的场景。
     * 例如："学生学号已存在"、"所选课程名额已满"、"原密码输入错误"等。
     * 错误码固定使用ResultCode.ERROR的500。
     * </p>
     *
     * @param message 自定义错误描述，前端可直接展示给用户
     * @param <T>     响应数据泛型类型
     * @return Result<T> 带自定义错误消息的失败响应对象
     */
    public static <T> Result<T> error(String message) {
        return error(ResultCode.ERROR.getCode(), message);
    }

    /**
     * 创建失败响应（自定义错误码和错误消息）
     * <p>
     * 使用场景：需要前端根据不同错误码进行差异化处理的场景。
     * 例如：返回401前端跳登录页，返回403提示无权限，返回特定业务码弹指定弹窗等。
     * 该方法是所有error重载方法的最终实现。
     * </p>
     *
     * @param code    自定义业务状态码，建议使用ResultCode中预定义的值
     * @param message 错误描述消息
     * @param <T>     响应数据泛型类型
     * @return Result<T> 带自定义状态码和消息的失败响应对象
     */
    public static <T> Result<T> error(Integer code, String message) {
        Result<T> result = new Result<>();
        result.setCode(code);
        result.setMessage(message);
        return result;
    }

    /**
     * 创建失败响应（使用ResultCode枚举）
     * <p>
     * 使用场景：使用项目中预定义的标准错误码和对应消息。
     * 这是最规范的失败返回方式，推荐优先使用，避免硬编码数字状态码。
     * 例如：Result.error(ResultCode.UNAUTHORIZED) 表示未登录或Token过期
     * </p>
     *
     * @param resultCode ResultCode枚举常量（包含预定义的code和message）
     * @param <T>        响应数据泛型类型
     * @return Result<T> 基于枚举标准的失败响应对象
     */
    public static <T> Result<T> error(ResultCode resultCode) {
        return error(resultCode.getCode(), resultCode.getMessage());
    }

    /**
     * 创建失败响应（使用ResultCode枚举 + 自定义错误消息覆盖）
     * <p>
     * 使用场景：需要使用某预定义错误码，但枚举默认的消息不够精确或过于通用，
     * 需要给出更具体的错误描述。例如：使用400参数错误码，但消息明确为"密码长度必须为6-20位"。
     * </p>
     *
     * @param resultCode ResultCode枚举常量，提供状态码
     * @param message    自定义的详细错误描述，会覆盖枚举中的默认message
     * @param <T>        响应数据泛型类型
     * @return Result<T> 带自定义消息的标准错误码失败响应对象
     */
    public static <T> Result<T> error(ResultCode resultCode, String message) {
        return error(resultCode.getCode(), message);
    }
} 