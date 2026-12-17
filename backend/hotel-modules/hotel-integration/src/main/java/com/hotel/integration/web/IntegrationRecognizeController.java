package com.hotel.integration.web;

import com.hotel.common.core.domain.R;
import com.hotel.common.exception.BizException;
import com.hotel.integration.llm.LlmDocumentClient;
import com.hotel.integration.llm.RecognizeRequest;
import com.hotel.integration.llm.RecognizeResult;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * 识别 API，供 purchase 上传送货单或请配图片。本接口不落业务单、不改库存。
 */
@RestController
@RequestMapping("/api/integration/llm")
@RequiredArgsConstructor
public class IntegrationRecognizeController {

    private final LlmDocumentClient llmDocumentClient;

    @PostMapping(value = "/recognize", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<RecognizeResult> recognize(@RequestPart("file") MultipartFile file,
                                        @RequestParam("scene") String scene) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请上传文件");
        }
        try {
            RecognizeRequest request = new RecognizeRequest(file.getBytes(), file.getContentType(), scene);
            return R.ok(llmDocumentClient.recognize(request));
        } catch (IOException e) {
            throw new BizException("读取上传文件失败");
        }
    }
}
