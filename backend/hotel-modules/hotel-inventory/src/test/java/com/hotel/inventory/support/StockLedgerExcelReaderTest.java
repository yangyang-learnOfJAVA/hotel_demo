package com.hotel.inventory.support;

import com.hotel.inventory.stock.domain.InvStockLedger;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StockLedgerExcelReaderTest {

    @Test
    void readsMonthlyLayoutAmountsAndSkipsBlankAndTotalRows() throws Exception {
        byte[] bytes = workbook();

        assertTrue(StockLedgerExcelReader.isLedgerWorkbook(bytes));
        List<InvStockLedger> rows = StockLedgerExcelReader.read(bytes);

        assertEquals(2, rows.size());
        InvStockLedger first = rows.get(0);
        assertEquals("2026-08", first.getPeriod());
        assertEquals("2026-08:用品进销存:6", first.getSourceKey());
        assertEquals("白猫5kg洗洁精", first.getItemName());
        assertEquals("日用品类", first.getCategoryName());
        assertEquals("楼梯间", first.getLocation());
        assertEquals("桶", first.getUnit());
        assertEquals(0, new BigDecimal("12.000").compareTo(first.getOpeningQty()));
        assertEquals(0, new BigDecimal("286.736402").compareTo(first.getOpeningAmount()));
        assertEquals(0, new BigDecimal("4.000").compareTo(first.getClosingQty()));

        InvStockLedger second = rows.get(1);
        assertEquals(0, BigDecimal.ZERO.compareTo(second.getClosingPrice()),
                "cached #DIV/0! formula results in the source workbook are treated as zero");
        assertEquals(0, new BigDecimal("5000.000").compareTo(second.getClosingQty()));
    }

    @Test
    void ordinaryWorkbookIsNotMistakenForALedgerWorkbook() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.createSheet("用品台账");
            workbook.write(out);
            assertFalse(StockLedgerExcelReader.isLedgerWorkbook(out.toByteArray()));
        }
    }

    private byte[] workbook() throws Exception {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("用品进销存");
            Row title = sheet.createRow(0);
            title.createCell(0).setCellValue("度假酒店 2026年8月份用品月报表");
            String[] fixed = {"序号", "物料名称", "类别", "入库日期", "存放位置", "单位"};
            Row header = sheet.createRow(3);
            for (int i = 0; i < fixed.length; i++) {
                header.createCell(i).setCellValue(fixed[i]);
            }
            String[] groups = {"上月结存", "本月购进", "本月领出", "内部转入", "盘盈/盘亏", "本月结存"};
            Row sub = sheet.createRow(4);
            for (int i = 0; i < groups.length; i++) {
                int c = 6 + i * 3;
                header.createCell(c).setCellValue(groups[i]);
                sub.createCell(c).setCellValue("数量");
                sub.createCell(c + 1).setCellValue("单价");
                sub.createCell(c + 2).setCellValue("金额");
            }
            header.createCell(24).setCellValue("供应商");
            fill(sheet, 5, 1, "白猫5kg洗洁精", "日用品类", "楼梯间", "桶",
                    "12", "23.8947", "286.736402", "4", "23.8941", "95.576402", "供应商A");
            fill(sheet, 6, 2, "一次性筷子", "日用品类", "保鲜库", "双",
                    "2500", "0.05", "130.97", "5000", "0.02", "100", "");
            Row zero = sheet.getRow(6);
            zero.createCell(6 + 5 * 3 + 1).setCellErrorValue(FormulaError.DIV0.getCode());
            fill(sheet, 7, 0, "", "", "", "", "0", "0", "0", "0", "0", "0", "");
            fill(sheet, 8, 0, "总合计", "", "", "", "164598", "", "201639", "147530", "", "181172", "");
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private Row fill(Sheet sheet, int rowNo, int serial, String name, String category, String location,
                     String unit, String openingQty, String openingPrice, String openingAmount,
                     String closingQty, String closingPrice, String closingAmount, String supplier) {
        Row row = sheet.createRow(rowNo);
        if (serial > 0) row.createCell(0).setCellValue(serial);
        row.createCell(1).setCellValue(name);
        row.createCell(2).setCellValue(category);
        row.createCell(4).setCellValue(location);
        row.createCell(5).setCellValue(unit);
        number(row, 6, openingQty);
        number(row, 7, openingPrice);
        number(row, 8, openingAmount);
        number(row, 21, closingQty);
        number(row, 22, closingPrice);
        number(row, 23, closingAmount);
        row.createCell(24).setCellValue(supplier);
        return row;
    }

    private void number(Row row, int column, String value) {
        if (!value.isEmpty()) {
            row.createCell(column).setCellValue(Double.parseDouble(value));
        }
    }
}
