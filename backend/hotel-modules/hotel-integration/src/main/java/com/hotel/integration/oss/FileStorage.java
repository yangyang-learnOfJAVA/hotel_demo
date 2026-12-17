package com.hotel.integration.oss;

/**
 * 送货单原图、报菜图片归档。本地磁盘或 OSS 的实现放 support 包。
 */
public interface FileStorage {

    String save(byte[] content, String originalFilename);
}
