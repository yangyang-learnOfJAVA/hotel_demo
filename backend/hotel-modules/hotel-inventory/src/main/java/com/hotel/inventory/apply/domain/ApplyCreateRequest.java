package com.hotel.inventory.apply.domain;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class ApplyCreateRequest {

    private String purpose;
    @NotEmpty(message = "申领明细不能为空")
    @Valid
    private List<Line> lines;

    @Data
    public static class Line {
        @NotNull(message = "用品不能为空")
        private Long itemId;
        @NotNull(message = "申领数量不能为空")
        @DecimalMin(value = "0", inclusive = false, message = "申领数量必须大于 0")
        private BigDecimal applyQty;
    }
}
