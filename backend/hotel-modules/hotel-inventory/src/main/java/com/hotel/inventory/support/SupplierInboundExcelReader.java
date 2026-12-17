package com.hotel.inventory.support;

import com.hotel.common.constant.HttpStatus;
import com.hotel.common.exception.BizException;
import com.hotel.inventory.inbound.domain.InvStockInbound;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.util.StringUtils;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 读取《2026年8月份用品.入库明细.xls》这类“所有供应商入库明细表”。
 * 表头含原料类别、供应商、日期、原料名称、数量、税率、送货单金额等字段。
 */
public final class SupplierInboundExcelReader {

    private SupplierInboundExcelReader() {
    }

    public static boolean isInboundWorkbook(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return false;
        }
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            return findSheet(workbook) != null;
        } catch (Exception exception) {
            return false;
        }
    }

    public static List<InvStockInbound> read(byte[] bytes) {
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = findSheet(workbook);
            if (sheet == null) {
                throw bad("未找到“供应商入库明细表”工作表");
            }
            DataFormatter formatter = new DataFormatter(Locale.CHINA);
            int headerNo = findHeaderRow(sheet, formatter);
            Row header = sheet.getRow(headerNo);
            int category = requiredColumn(header, "原料类别");
            int estimate = requiredColumn(header, "暂估");
            int supplier = requiredColumn(header, "供应商");
            int date = requiredColumn(header, "日期");
            int department = requiredColumn(header, "部门");
            int material = requiredColumn(header, "原料名称");
            int spec = requiredColumn(header, "规格");
            int unit = requiredColumn(header, "单位");
            int quantity = requiredColumn(header, "数量");
            int taxExcludedPrice = requiredColumn(header, "送货单价/抵扣税单价");
            List<Integer> deductibleColumns = allColumns(header, "抵扣税金额");
            if (deductibleColumns.isEmpty()) {
                throw bad("供应商入库明细表缺少“抵扣税金额”列");
            }
            int taxExcludedAmount = deductibleColumns.get(0);
            Integer duplicateDeductible = deductibleColumns.size() > 1 ? deductibleColumns.get(1) : null;
            int checker = requiredColumn(header, "检查人");
            int receiver = requiredColumn(header, "签收人");
            int taxRate = requiredColumn(header, "税率");
            int receiptPrice = requiredColumn(header, "送货单单价");
            int taxAmount = requiredColumn(header, "税额");
            int receiptAmount = requiredColumn(header, "送货单金额");
            int inboundNo = requiredColumn(header, "入库单编号");
            int invoiceType = requiredColumn(header, "发票联");
            int planNo = requiredColumn(header, "计划单号");
            int remark = requiredColumn(header, "备注");

            List<InvStockInbound> rows = new ArrayList<>();
            for (int r = headerNo + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String materialName = text(row, material, formatter);
                if (!StringUtils.hasText(materialName) || materialName.contains("合计")) {
                    continue;
                }
                String supplierName = text(row, supplier, formatter);
                String unitName = text(row, unit, formatter);
                if (!StringUtils.hasText(supplierName) || !StringUtils.hasText(unitName)) {
                    throw bad("第" + (r + 1) + "行缺少供应商或单位");
                }
                LocalDate inboundDate = date(row, date, formatter, r);
                BigDecimal qty = number(row, quantity, r, "数量", 3);
                if (qty.signum() <= 0) {
                    throw bad("第" + (r + 1) + "行数量必须大于 0");
                }
                BigDecimal firstDeductible = number(row, taxExcludedAmount, r, "抵扣税金额", 2);
                if (duplicateDeductible != null) {
                    BigDecimal secondDeductible = number(row, duplicateDeductible, r, "抵扣税金额", 2);
                    if (firstDeductible.compareTo(secondDeductible) != 0) {
                        throw bad("第" + (r + 1) + "行两列“抵扣税金额”不一致，请核对源文件");
                    }
                }
                InvStockInbound inbound = new InvStockInbound();
                inbound.setCategoryName(text(row, category, formatter));
                inbound.setEstimateLabel(text(row, estimate, formatter));
                inbound.setSupplierName(supplierName);
                inbound.setInboundDate(inboundDate);
                inbound.setDepartmentName(text(row, department, formatter));
                inbound.setMaterialName(materialName);
                inbound.setSpec(text(row, spec, formatter));
                inbound.setUnit(unitName);
                inbound.setQuantity(qty);
                inbound.setTaxExcludedUnitPrice(number(row, taxExcludedPrice, r, "送货单价/抵扣税单价", 4));
                inbound.setTaxExcludedAmount(firstDeductible);
                inbound.setChecker(text(row, checker, formatter));
                inbound.setReceiver(text(row, receiver, formatter));
                inbound.setTaxRate(text(row, taxRate, formatter));
                inbound.setReceiptUnitPrice(number(row, receiptPrice, r, "送货单单价", 4));
                inbound.setTaxAmount(number(row, taxAmount, r, "税额", 2));
                inbound.setReceiptAmount(number(row, receiptAmount, r, "送货单金额", 2));
                inbound.setInboundNo(text(row, inboundNo, formatter));
                inbound.setInvoiceType(text(row, invoiceType, formatter));
                inbound.setPlanNo(text(row, planNo, formatter));
                inbound.setRemark(text(row, remark, formatter));
                inbound.setPeriod(inboundDate.toString().substring(0, 7));
                inbound.setSourceSheet(sheet.getSheetName());
                inbound.setSourceRow(r + 1);
                inbound.setSourceKey(inbound.getPeriod() + ":" + sheet.getSheetName() + ":" + (r + 1));
                rows.add(inbound);
            }
            if (rows.isEmpty()) {
                throw bad("供应商入库明细表没有可导入的原料行");
            }
            return rows;
        } catch (BizException exception) {
            throw exception;
        } catch (Exception exception) {
            throw bad("供应商入库明细文件无法读取：" + exception.getMessage());
        }
    }

    private static Sheet findSheet(Workbook workbook) {
        DataFormatter formatter = new DataFormatter(Locale.CHINA);
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            int last = Math.min(sheet.getLastRowNum(), 8);
            for (int r = 0; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String text = rowText(row, formatter);
                if (text.contains("供应商入库明细表")) {
                    return sheet;
                }
            }
        }
        return null;
    }

    private static int findHeaderRow(Sheet sheet, DataFormatter formatter) {
        int last = Math.min(sheet.getLastRowNum(), 20);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            if (rowText(row, formatter).contains("原料类别") && rowText(row, formatter).contains("送货单金额")) {
                return r;
            }
        }
        throw bad("供应商入库明细表未找到表头");
    }

    private static String rowText(Row row, DataFormatter formatter) {
        StringBuilder text = new StringBuilder();
        for (Cell cell : row) {
            text.append(formatter.formatCellValue(cell)).append('|');
        }
        return text.toString();
    }

    private static int requiredColumn(Row header, String label) {
        List<Integer> columns = allColumns(header, label);
        if (columns.isEmpty()) {
            throw bad("供应商入库明细表缺少“" + label + "”列");
        }
        return columns.get(0);
    }

    private static List<Integer> allColumns(Row header, String label) {
        List<Integer> result = new ArrayList<>();
        if (header == null) {
            return result;
        }
        for (Cell cell : header) {
            if (label.equals(cell.toString().trim())) {
                result.add(cell.getColumnIndex());
            }
        }
        return result;
    }

    private static String text(Row row, int column, DataFormatter formatter) {
        Cell cell = row.getCell(column);
        return cell == null ? "" : formatter.formatCellValue(cell).trim();
    }

    private static LocalDate date(Row row, int column, DataFormatter formatter, int rowNo) {
        Cell cell = row.getCell(column);
        if (cell == null) {
            throw bad("第" + (rowNo + 1) + "行缺少日期");
        }
        try {
            if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                return cell.getLocalDateTimeCellValue().toLocalDate();
            }
            String value = formatter.formatCellValue(cell).trim().replace('/', '.').replace('-', '.');
            String[] parts = value.split("\\.");
            if (parts.length != 3) {
                throw new NumberFormatException();
            }
            int year = Integer.parseInt(parts[0]);
            int month = Integer.parseInt(parts[1]);
            int day = Integer.parseInt(parts[2]);
            return LocalDate.of(year, month, day);
        } catch (RuntimeException exception) {
            throw bad("第" + (rowNo + 1) + "行日期格式无效");
        }
    }

    private static BigDecimal number(Row row, int column, int rowNo, String label, int scale) {
        Cell cell = row.getCell(column);
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
        }
        try {
            CellType type = cell.getCellType() == CellType.FORMULA
                    ? cell.getCachedFormulaResultType() : cell.getCellType();
            BigDecimal value;
            if (type == CellType.ERROR || type == CellType.BLANK) {
                value = BigDecimal.ZERO;
            } else if (type == CellType.NUMERIC) {
                value = BigDecimal.valueOf(cell.getNumericCellValue());
            } else if (type == CellType.STRING) {
                String raw = cell.getStringCellValue().replace(",", "").trim();
                value = raw.isEmpty() ? BigDecimal.ZERO : new BigDecimal(raw);
            } else {
                throw new NumberFormatException();
            }
            return value.setScale(scale, RoundingMode.HALF_UP);
        } catch (RuntimeException exception) {
            throw bad("第" + (rowNo + 1) + "行" + label + "不是数字");
        }
    }

    private static BizException bad(String message) {
        return new BizException(HttpStatus.BAD_REQUEST, message);
    }
}
