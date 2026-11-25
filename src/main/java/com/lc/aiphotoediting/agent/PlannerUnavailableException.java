package com.lc.aiphotoediting.agent;

/**
 * 规划模型未配置、超时或返回不可解析的内容。
 */
public class PlannerUnavailableException extends RuntimeException {

    public PlannerUnavailableException(String message) {
        super(message);
    }

    public PlannerUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
