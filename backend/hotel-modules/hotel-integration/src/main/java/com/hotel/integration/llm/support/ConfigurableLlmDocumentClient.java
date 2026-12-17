package com.hotel.integration.llm.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.common.exception.BizException;
import com.hotel.integration.llm.LlmDocumentClient;
import com.hotel.integration.llm.LlmProperties;
import com.hotel.integration.llm.RecognizeLine;
import com.hotel.integration.llm.RecognizeRequest;
import com.hotel.integration.llm.RecognizeResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 配置了 api-key 与 api-url 时请求远端；否则返回本地样例并打「LLM mock」日志。
 */
@Slf4j
@Primary
@Service
public class ConfigurableLlmDocumentClient implements LlmDocumentClient {

    private static final String SCENE_DELIVERY = "DELIVERY";
    private static final String SCENE_REQUISITION = "REQUISITION";

    private final LlmProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient = RestClient.create();

    public ConfigurableLlmDocumentClient(LlmProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public RecognizeResult recognize(RecognizeRequest request) {
        if (request == null) {
            throw new BizException("识别请求不能为空");
        }
        String scene = normalizeScene(request.scene());
        if (remoteReady()) {
            return callRemote(request, scene);
        }
        return mock(scene);
    }

    private boolean remoteReady() {
        return StringUtils.hasText(properties.getApiKey()) && StringUtils.hasText(properties.getApiUrl());
    }

    private RecognizeResult mock(String scene) {
        log.info("LLM mock scene={}", scene);
        boolean delivery = !SCENE_REQUISITION.equals(scene);
        List<RecognizeLine> lines = delivery ? deliverySample() : requisitionSample();
        String rawText = delivery
                ? "送货单示例：白菜 10斤 2.50 25.00；小青菜 4公斤 3.00 12.00；鸡蛋 3框 28.00 84.00；白芦笋 3斤 18.00 54.00"
                : "请配示例：青菜 5斤；五花肉 3斤；鸡蛋 2斤";
        String documentNo = delivery
                ? "MOCK-" + Long.toString(System.currentTimeMillis(), 36).toUpperCase(Locale.ROOT) : null;
        String documentDate = delivery ? java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).toString() : null;
        String supplierName = delivery ? "苏州永联天天鲜配送有限公司" : null;
        String customerName = delivery ? "度假酒店" : null;
        BigDecimal totalAmount = delivery ? sumAmounts(lines) : null;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("rawText", rawText);
        body.put("confidence", 0.86);
        body.put("lines", lines);
        if (delivery) {
            body.put("documentNo", documentNo);
            body.put("documentDate", documentDate);
            body.put("supplierName", supplierName);
            body.put("customerName", customerName);
            body.put("totalAmount", totalAmount);
        }
        String json;
        try {
            json = objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            json = rawText;
        }
        return new RecognizeResult(rawText, json, lines, 0.86, documentNo, documentDate, supplierName,
                customerName, totalAmount);
    }

    private List<RecognizeLine> deliverySample() {
        return List.of(
                line("白菜", "斤", "10", "2.50", "25.00", null, 1),
                line("小青菜", "公斤", "4", "3.00", "12.00", null, 2),
                line("鸡蛋", "框", "3", "28.00", "84.00", null, 3),
                line("白芦笋", "斤", "3", "18.00", "54.00", "鲜嫩", 4)
        );
    }

    private BigDecimal sumAmounts(List<RecognizeLine> lines) {
        BigDecimal total = BigDecimal.ZERO;
        for (RecognizeLine line : lines) {
            if (line.amount() != null) {
                total = total.add(line.amount());
            }
        }
        return total;
    }

    private List<RecognizeLine> requisitionSample() {
        return List.of(
                line("青菜", "斤", "5", null, null, "热厨", 1),
                line("五花肉", "斤", "3", null, null, null, 2),
                line("鸡蛋", "斤", "2", null, null, "员工餐", 3)
        );
    }

    private RecognizeLine line(String name, String unit, String qty, String price, String amount, String remark, int lineNo) {
        return new RecognizeLine(name, unit, new BigDecimal(qty),
                price == null ? null : new BigDecimal(price),
                amount == null ? null : new BigDecimal(amount),
                remark, lineNo);
    }

    private RecognizeResult callRemote(RecognizeRequest request, String scene) {
        byte[] content = request.content() == null ? new byte[0] : request.content();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", properties.getModel());
        body.put("scene", scene);
        body.put("mimeType", request.mimeType());
        body.put("prompt", prompt(scene));
        body.put("imageBase64", Base64.getEncoder().encodeToString(content));
        String raw;
        try {
            raw = restClient.post()
                    .uri(properties.getApiUrl())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + properties.getApiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException e) {
            log.warn("LLM remote call failed: {}", e.getMessage());
            throw new BizException("大模型识别调用失败");
        }
        if (!StringUtils.hasText(raw)) {
            throw new BizException("大模型识别返回为空");
        }
        return parse(raw);
    }

    private String prompt(String scene) {
        return "你是酒店餐饮物资单据识别助手。当前场景 scene=" + scene
                + "（DELIVERY=送货单，REQUISITION=报菜/请配）。"
                + "只输出一个 JSON 对象，不要 Markdown。格式："
                + "{\"documentNo\":\"\",\"documentDate\":\"YYYY-MM-DD\",\"supplierName\":\"\",\"customerName\":\"\","
                + "\"totalAmount\":0,\"rawText\":\"\",\"confidence\":0.9,"
                + "\"lines\":[{\"lineNo\":1,\"productName\":\"\",\"unit\":\"\",\"qty\":0,\"unitPrice\":0,\"amount\":0,\"remark\":\"\"}]}";
    }

    /**
     * 解析失败时仍把原文放进 raw，不把调用方挡在识别网关外面。
     */
    private RecognizeResult parse(String raw) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            String choice = extractChoiceContent(root);
            JsonNode data = root;
            String rawText = text(root, "rawText", "text");
            if (StringUtils.hasText(choice)) {
                rawText = choice;
                JsonNode nested = tryParse(stripFence(choice));
                if (nested != null) {
                    data = nested;
                    String nestedText = text(nested, "rawText", "text");
                    if (StringUtils.hasText(nestedText)) {
                        rawText = nestedText;
                    }
                }
            } else if (root.has("data") && root.get("data").isObject()) {
                data = root.get("data");
                String nestedText = text(data, "rawText", "text");
                if (StringUtils.hasText(nestedText)) {
                    rawText = nestedText;
                }
            }
            List<RecognizeLine> lines = readLines(data.get("lines"));
            Double confidence = number(data, "confidence");
            String documentNo = text(data, "documentNo", "document_no", "deliveryNo", "delivery_no", "saleNo", "销售单号", "单号");
            String documentDate = text(data, "documentDate", "document_date", "deliveryDate", "delivery_date", "date", "日期");
            String supplierName = text(data, "supplierName", "supplier_name", "supplier", "供应商");
            String customerName = text(data, "customerName", "customer_name", "customer", "客户");
            BigDecimal totalAmount = decimal(data, "totalAmount", "total_amount", "合计金额", "合计");
            if (!StringUtils.hasText(rawText)) {
                rawText = raw;
            }
            return new RecognizeResult(rawText, raw, lines, confidence, documentNo, documentDate,
                    supplierName, customerName, totalAmount);
        } catch (Exception e) {
            log.warn("LLM response parse failed, return raw: {}", e.getMessage());
            return new RecognizeResult(raw, raw, List.of(), null, null, null, null, null, null);
        }
    }

    private JsonNode tryParse(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String trimmed = text.trim();
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
            return null;
        }
        try {
            return objectMapper.readTree(trimmed);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private String extractChoiceContent(JsonNode root) {
        JsonNode choices = root.get("choices");
        if (choices == null || !choices.isArray() || choices.isEmpty()) {
            return null;
        }
        JsonNode message = choices.get(0).path("message");
        if (message.isMissingNode() || message.get("content") == null || message.get("content").isNull()) {
            return null;
        }
        return message.get("content").asText();
    }

    private String stripFence(String content) {
        String s = content.trim();
        if (!s.startsWith("```")) {
            return s;
        }
        int firstNl = s.indexOf('\n');
        if (firstNl >= 0) {
            s = s.substring(firstNl + 1);
        }
        if (s.endsWith("```")) {
            s = s.substring(0, s.length() - 3);
        }
        return s.trim();
    }

    private List<RecognizeLine> readLines(JsonNode linesNode) {
        if (linesNode == null || !linesNode.isArray()) {
            return List.of();
        }
        List<RecognizeLine> lines = new ArrayList<>();
        int index = 1;
        for (JsonNode node : linesNode) {
            if (node == null || !node.isObject()) {
                index++;
                continue;
            }
            Integer lineNo = intValue(node, "lineNo", "line_no", "行号");
            lines.add(new RecognizeLine(
                    text(node, "productName", "product_name", "name", "商品名称", "品名"),
                    text(node, "unit", "单位"),
                    decimal(node, "qty", "quantity", "数量", "实发数量"),
                    decimal(node, "unitPrice", "unit_price", "price", "单价"),
                    decimal(node, "amount", "金额"),
                    text(node, "remark", "备注"),
                    lineNo == null ? index : lineNo
            ));
            index++;
        }
        return lines;
    }

    private String text(JsonNode node, String... keys) {
        if (node == null) {
            return null;
        }
        for (String key : keys) {
            JsonNode value = node.get(key);
            if (value != null && !value.isNull()) {
                String text = value.asText();
                if (StringUtils.hasText(text)) {
                    return text.trim();
                }
            }
        }
        return null;
    }

    private BigDecimal decimal(JsonNode node, String... keys) {
        if (node == null) {
            return null;
        }
        for (String key : keys) {
            JsonNode value = node.get(key);
            if (value == null || value.isNull()) {
                continue;
            }
            try {
                if (value.isNumber()) {
                    return value.decimalValue();
                }
                if (value.isTextual() && StringUtils.hasText(value.asText())) {
                    return new BigDecimal(value.asText().trim());
                }
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private Double number(JsonNode node, String key) {
        if (node == null || !node.has(key) || node.get(key).isNull()) {
            return null;
        }
        JsonNode value = node.get(key);
        if (value.isNumber()) {
            return value.asDouble();
        }
        if (value.isTextual() && StringUtils.hasText(value.asText())) {
            try {
                return Double.valueOf(value.asText().trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private Integer intValue(JsonNode node, String... keys) {
        BigDecimal value = decimal(node, keys);
        return value == null ? null : value.intValue();
    }

    private String normalizeScene(String scene) {
        if (!StringUtils.hasText(scene)) {
            throw new BizException("scene 不能为空");
        }
        String value = scene.trim().toUpperCase(Locale.ROOT);
        if (!SCENE_DELIVERY.equals(value) && !SCENE_REQUISITION.equals(value)) {
            throw new BizException("scene 仅支持 DELIVERY 或 REQUISITION");
        }
        return value;
    }
}
