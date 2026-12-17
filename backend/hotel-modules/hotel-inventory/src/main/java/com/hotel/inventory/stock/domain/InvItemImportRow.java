package com.hotel.inventory.stock.domain;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * Excel 导入行，不是表实体。数量用字符串接收，便于指出哪一行不是数字。
 */
@Data
public class InvItemImportRow {

    @ExcelProperty("用品名称")
    private String itemName;
    @ExcelProperty("种类")
    private String kind;
    @ExcelProperty("分类名称")
    private String kindName;
    @ExcelProperty("规格")
    private String spec;
    @ExcelProperty("单位")
    private String unit;
    @ExcelProperty("库存数量")
    private String quantity;
    @ExcelProperty("安全库存")
    private String safetyQty;
    @ExcelProperty("是否贵重")
    private String preciousFlag;
    @ExcelProperty("告警手机")
    private String alertMobile;
    @ExcelProperty("备注")
    private String remark;
}
