package com.hotel.integration.llm;

/**
 * 单据识别入参。scene 取 DELIVERY（送货单）或 REQUISITION（报菜/请配）。
 */
public record RecognizeRequest(byte[] content, String mimeType, String scene) {
}
