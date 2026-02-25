package com.pacs.system.dto;

import lombok.Getter;

/**
 * 系统错误码枚举
 */
@Getter
public enum SysErrorCode {

    OK("0", "操作成功"),

    // 系统级错误 (SYS_000_XXXX)
    SYSTEM_ERROR("SYS_000_0001", "系统异常"),
    BAD_REQUEST("SYS_000_0002", "参数错误"),
    UNAUTHORIZED("SYS_000_0003", "未认证"),
    FORBIDDEN("SYS_000_0004", "无权限"),
    NOT_FOUND("SYS_000_0005", "资源不存在"),
    CONFLICT("SYS_000_0006", "冲突"),
    RATE_LIMITED("SYS_000_0007", "请求过于频繁"),
    UNAVAILABLE("SYS_000_0008", "服务不可用"),
    TIMEOUT("SYS_000_0009", "请求超时"),

    // 用户相关错误 (USR_001_XXXX)
    USR_NOT_FOUND("USR_001_0001", "用户不存在"),
    USR_PASSWORD_ERROR("USR_001_0002", "密码错误"),
    USR_ACCOUNT_LOCKED("USR_001_0003", "账户已锁定"),
    USR_TOKEN_EXPIRED("USR_001_0004", "Token 已过期"),
    USR_TOKEN_INVALID("USR_001_0005", "Token 无效"),

    // 患者相关错误 (PAT_002_XXXX)
    PAT_NOT_FOUND("PAT_002_0001", "患者不存在"),
    PAT_DUPLICATE("PAT_002_0002", "患者信息重复"),

    // 检查相关错误 (STD_003_XXXX)
    STD_NOT_FOUND("STD_003_0001", "检查不存在"),
    STD_STATUS_INVALID("STD_003_0002", "检查状态不允许该操作"),

    // 序列相关错误 (SER_004_XXXX)
    SER_NOT_FOUND("SER_004_0001", "序列不存在"),
    SER_INSTANCE_NOT_FOUND("SER_004_0002", "实例不存在"),

    // DICOM 相关错误 (DCM_005_XXXX)
    DCM_PARSE_ERROR("DCM_005_0001", "DICOM 文件解析失败"),
    DCM_NOT_FOUND("DCM_005_0002", "DICOM 文件不存在"),
    DCM_UPLOAD_FAILED("DCM_005_0003", "DICOM 文件上传失败"),
    DCM_INVALID("DCM_005_0004", "无效的 DICOM 文件"),

    // 存储相关错误 (STO_006_XXXX)
    STO_NO_SPACE("STO_006_0001", "存储空间不足"),
    STO_IO_ERROR("STO_006_0002", "存储 IO 错误");

    private final String code;
    private final String message;

    SysErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }
}
