package com.hotel.purchase.trace;

import com.alibaba.excel.annotation.ExcelProperty;
import com.alibaba.excel.annotation.write.style.ColumnWidth;
import lombok.Data;

/** Text cells keep dates and source identifiers stable across Excel versions. */
@Data
@ColumnWidth(24)
public class TraceImportRow {
    @ExcelProperty("记录类型") private String type;
    @ExcelProperty("业务时间") private String occurredAt;
    @ExcelProperty("食材名称") private String itemName;
    @ExcelProperty("部门") private String department;
    @ExcelProperty("数量") private String quantity;
    @ExcelProperty("单位") private String unit;
    @ExcelProperty("经办人") private String actor;
    @ExcelProperty("来源单号") private String sourceNo;
    @ExcelProperty("来源行号") private String sourceLine;
    @ExcelProperty("备注") private String remark;
}
