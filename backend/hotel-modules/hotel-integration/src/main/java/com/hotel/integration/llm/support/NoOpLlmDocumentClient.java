package com.hotel.integration.llm.support;

import com.hotel.common.exception.BizException;
import com.hotel.integration.llm.LlmDocumentClient;
import com.hotel.integration.llm.RecognizeRequest;
import com.hotel.integration.llm.RecognizeResult;

/**
 * 不注册为 Bean。识别由 ConfigurableLlmDocumentClient 负责，避免两个实现同时生效。
 */
public class NoOpLlmDocumentClient implements LlmDocumentClient {

    @Override
    public RecognizeResult recognize(RecognizeRequest request) {
        throw new BizException("LLM 识别尚未接入，禁止在业务模块内直接调用厂商 SDK");
    }
}
