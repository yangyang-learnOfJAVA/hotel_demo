package com.hotel.integration.llm;

/**
 * 大模型识别（送货单、报菜/请配图文）。厂商调用只放在本模块，业务方依赖本接口。
 */
public interface LlmDocumentClient {

    /**
     * 识别图片或文本。scene 为 DELIVERY 或 REQUISITION。
     */
    RecognizeResult recognize(RecognizeRequest request);

    /**
     * 兼容只关心原文的调用。默认按送货单识别，返回 rawJson，没有则返回 rawText。
     */
    default String recognizeRaw(byte[] payload, String mimeType) {
        RecognizeResult result = recognize(new RecognizeRequest(payload, mimeType, "DELIVERY"));
        if (result == null) {
            return null;
        }
        return result.rawJson() != null ? result.rawJson() : result.rawText();
    }
}
