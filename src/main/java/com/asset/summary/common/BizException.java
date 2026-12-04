package com.asset.summary.common;

/**
 * 业务异常，由全局异常处理器转成 code=400 的响应。
 */
public class BizException extends RuntimeException {

    public BizException(String message) {
        super(message);
    }
}
