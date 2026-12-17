package com.hotel.inventory.support;

import com.hotel.inventory.inbound.domain.InvStockInbound;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupplierInboundExcelReaderTest {

    @Test
    void readsSupplierInboundColumnsAndDuplicateDeductibleColumn() throws Exception {
        byte[] bytes = workbook();

        assertTrue(SupplierInboundExcelReader.isInboundWorkbook(bytes));
        List<InvStockInbound> rows = SupplierInboundExcelReader.read(bytes);

        assertEquals(2, rows.size());
        InvStockInbound first = rows.get(0);
        assertEquals("日用品类", first.getCategoryName());
        assertEquals("2026年8暂估", first.getEstimateLabel());
        assertEquals("供应商A", first.getSupplierName());
        assertEquals(LocalDate.of(2026, 8, 8), first.getInboundDate());
        assertEquals("纱布", first.getMaterialName());
        assertEquals("包", first.getUnit());
        assertEquals(0, new BigDecimal("2.000").compareTo(first.getQuantity()));
        assertEquals(0, new BigDecimal("70.00").compareTo(first.getTaxExcludedAmount()));
        assertEquals(0, new BigDecimal("17.5000").compareTo(first.getReceiptUnitPrice()));
        assertEquals(0, new BigDecimal("35.00").compareTo(first.getReceiptAmount()));
        assertEquals("普票", first.getTaxRate());
        assertEquals("2026-08", first.getPeriod());
        assertEquals("2026-08:8月份所有供应商:3", first.getSourceKey());
        assertEquals(3, first.getSourceRow());
    }

    @Test
    void ordinaryTemplateIsNotTreatedAsInboundDetail() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.createSheet("用品台账");
            workbook.write(out);
            assertFalse(SupplierInboundExcelReader.isInboundWorkbook(out.toByteArray()));
        }
    }

    private byte[] workbook() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("8月份所有供应商");
            sheet.createRow(0).createCell(0).setCellValue("2026年8月份度假酒店的所有供应商入库明细表");
            String[] headers = {
                    "原料类别", "暂估", "供应商", "日期", "部门", "原料名称", "规格", "", "单位", "数量",
                    "送货单价/抵扣税单价", "抵扣税金额", "检查人", "签收人", "税率", "送货单单价",
                    "抵扣税金额", "税额", "送货单金额", "入库单编号", "发票联", "计划单号", "备注"
            };
            Row header = sheet.createRow(1);
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            fill(sheet, 2, "纱布", "2026.8.8", "2", "35", "70", "普票", "17.5", "70", "0", "35");
            fill(sheet, 3, "一次性湿巾", "2026.8.3", "2000", "0.71", "1415.93", "13%专票", "0.8", "1415.93", "184.07", "1600");
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private void fill(Sheet sheet, int rowNo, String name, String date, String qty, String excludedPrice,
                      String excludedAmount, String taxRate, String receiptPrice, String taxExcludedAmount,
                      String taxAmount, String receiptAmount) {
        Row row = sheet.createRow(rowNo);
        row.createCell(0).setCellValue("日用品类");
        row.createCell(1).setCellValue("2026年8暂估");
        row.createCell(2).setCellValue("供应商A");
        row.createCell(3).setCellValue(date);
        row.createCell(5).setCellValue(name);
        row.createCell(8).setCellValue("包");
        row.createCell(9).setCellValue(Double.parseDouble(qty));
        row.createCell(10).setCellValue(Double.parseDouble(excludedPrice));
        row.createCell(11).setCellValue(Double.parseDouble(excludedAmount));
        row.createCell(14).setCellValue(taxRate);
        row.createCell(15).setCellValue(Double.parseDouble(receiptPrice));
        row.createCell(16).setCellValue(Double.parseDouble(taxExcludedAmount));
        row.createCell(17).setCellValue(Double.parseDouble(taxAmount));
        row.createCell(18).setCellValue(Double.parseDouble(receiptAmount));
    }
}
