package com.hotel.purchase.delivery;

import org.springframework.util.StringUtils;

/**
 * 识别提示只保留真正需要人工处理的说明（例如识别失败、人工补录）。
 * 旧版本在未配置模型时把“本地样例识别”写进了 recognition_note；
 * 现在没有模型密钥会直接使用本地默认数据，这段旧提示不应再显示。
 */
final class DeliveryRecognitionNote {

    static final String LEGACY_MOCK_NOTE =
            "当前未配置远程大模型，已生成本地样例识别结果，请逐行核对";

    private DeliveryRecognitionNote() {
    }

    static String normalize(String note) {
        if (!StringUtils.hasText(note)) {
            return null;
        }
        String value = note.trim();
        return LEGACY_MOCK_NOTE.equals(value) ? null : value;
    }
}
