package com.hotel.inventory.check.domain;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
public class CheckCreateRequest {

    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate checkDate;
    private String remark;

    @NotEmpty(message = "盘点明细不能为空")
    @Valid
    private List<Line> lines;

    @Data
    public static class Line {
        @NotNull(message = "用品不能为空")
        private Long itemId;
        @NotNull(message = "实盘数量不能为空")
        @DecimalMin(value = "0", message = "实盘数量不能为负")
        private BigDecimal actualQty;
        private String remark;
    }
}
