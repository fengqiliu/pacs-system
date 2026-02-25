package com.pacs.system.config;

import com.pacs.system.dto.SysErrorCode;
import lombok.Getter;

/**
 * 业务异常
 */
@Getter
public class BusinessException extends RuntimeException {

    private final String code;

    public BusinessException(String code, String message) {
        super(message);
        this.code = code;
    }

    public BusinessException(SysErrorCode errorCode) {
        super(errorCode.getMessage());
        this.code = errorCode.getCode();
    }

    public BusinessException(SysErrorCode errorCode, String customMessage) {
        super(customMessage);
        this.code = errorCode.getCode();
    }

    public static BusinessException of(SysErrorCode errorCode) {
        return new BusinessException(errorCode);
    }

    public static BusinessException of(SysErrorCode errorCode, String message) {
        return new BusinessException(errorCode, message);
    }
}
