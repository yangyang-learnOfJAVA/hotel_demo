package com.hotel.inventory.support;

import com.hotel.common.constant.HttpStatus;
import com.hotel.common.exception.BizException;
import com.hotel.inventory.stock.domain.InvStockLedger;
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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 读取《2026年8用品.进销存.xls》这一类月报的“用品进销存”工作表。
 * 表头由“物料名称”定位，“上月结存 / 本月购进 / 本月领出 / 内部转入 / 盘盈盘亏 / 本月结存”
 * 各组都按“数量、单价、金额”三列读取；空白物料名称行和总合计行不导入。
 */
public final class StockLedgerExcelReader {

    public static final String SHEET_NAME = "用品进销存";
    private static final Pattern PERIOD = Pattern.compile("(\\d{4})\\s*年\\s*(\\d{1,2})\\s*月");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final List<String> GROUP_NAMES = List.of(
            "上月结存", "本月购进", "本月领出", "内部转入", "盘盈/盘亏", "本月结存");

    private StockLedgerExcelReader() {
    }

    public static boolean isLedgerWorkbook(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return false;
        }
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            return workbook.getSheet(SHEET_NAME) != null;
        } catch (Exception exception) {
            return false;
        }
    }

    public static List<InvStockLedger> read(byte[] bytes) {
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = workbook.getSheet(SHEET_NAME);
            if (sheet == null) {
                throw bad("未找到“" + SHEET_NAME + "”工作表");
            }
            DataFormatter formatter = new DataFormatter(Locale.CHINA);
            int headerRowNo = findHeaderRow(sheet, formatter);
            Row header = sheet.getRow(headerRowNo);
            Row subHeader = sheet.getRow(headerRowNo + 1);
            int nameCol = column(header, "物料名称");
            int categoryCol = column(header, "类别");
            int dateCol = column(header, "入库日期");
            int locationCol = column(header, "存放位置");
            int unitCol = column(header, "单位");
            int supplierCol = column(header, "供应商");
            int serialCol = column(header, "序号");
            int[] groups = new int[GROUP_NAMES.size()];
            for (int i = 0; i < GROUP_NAMES.size(); i++) {
                groups[i] = column(header, GROUP_NAMES.get(i));
                if (!"数量".equals(clean(cellText(subHeader, groups[i], formatter)))
                        || !"单价".equals(clean(cellText(subHeader, groups[i] + 1, formatter)))
                        || !"金额".equals(clean(cellText(subHeader, groups[i] + 2, formatter)))) {
                    throw bad("“" + GROUP_NAMES.get(i) + "”表头不是数量、单价、金额三列");
                }
            }
            String period = findPeriod(sheet, headerRowNo, formatter);
            List<InvStockLedger> rows = new ArrayList<>();
            for (int r = headerRowNo + 2; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String name = cellText(row, nameCol, formatter).trim();
                if (!StringUtils.hasText(name) || name.contains("合计")) {
                    continue;
                }
                InvStockLedger ledger = new InvStockLedger();
                ledger.setPeriod(period);
                ledger.setSourceKey(period + ":" + SHEET_NAME + ":" + (r + 1));
                ledger.setSourceSheet(SHEET_NAME);
                ledger.setSourceRow(r + 1);
                ledger.setSerialNo(cellText(row, serialCol, formatter).trim());
                ledger.setItemName(name);
                ledger.setCategoryName(text(row, categoryCol, formatter));
                ledger.setInboundDate(dateText(row, dateCol, formatter));
                ledger.setLocation(text(row, locationCol, formatter));
                ledger.setUnit(text(row, unitCol, formatter));
                ledger.setSupplier(text(row, supplierCol, formatter));
                int block = groups[0];
                ledger.setOpeningQty(qty(row, block, r, "上月结存数量"));
                ledger.setOpeningPrice(price(row, block + 1, r, "上月结存单价"));
                ledger.setOpeningAmount(amount(row, block + 2, r, "上月结存金额"));
                block = groups[1];
                ledger.setPurchaseQty(qty(row, block, r, "本月购进数量"));
                ledger.setPurchasePrice(price(row, block + 1, r, "本月购进单价"));
                ledger.setPurchaseAmount(amount(row, block + 2, r, "本月购进金额"));
                block = groups[2];
                ledger.setIssueQty(qty(row, block, r, "本月领出数量"));
                ledger.setIssuePrice(price(row, block + 1, r, "本月领出单价"));
                ledger.setIssueAmount(amount(row, block + 2, r, "本月领出金额"));
                block = groups[3];
                ledger.setTransferQty(qty(row, block, r, "内部转入数量"));
                ledger.setTransferPrice(price(row, block + 1, r, "内部转入单价"));
                ledger.setTransferAmount(amount(row, block + 2, r, "内部转入金额"));
                block = groups[4];
                ledger.setProfitLossQty(qty(row, block, r, "盘盈盘亏数量"));
                ledger.setProfitLossPrice(price(row, block + 1, r, "盘盈盘亏单价"));
                ledger.setProfitLossAmount(amount(row, block + 2, r, "盘盈盘亏金额"));
                block = groups[5];
                ledger.setClosingQty(qty(row, block, r, "本月结存数量"));
                ledger.setClosingPrice(price(row, block + 1, r, "本月结存单价"));
                ledger.setClosingAmount(amount(row, block + 2, r, "本月结存金额"));
                rows.add(ledger);
            }
            if (rows.isEmpty()) {
                throw bad("用品进销存工作表没有可导入的物料行");
            }
            return rows;
        } catch (BizException exception) {
            throw exception;
        } catch (Exception exception) {
            throw bad("进销存文件无法读取：" + exception.getMessage());
        }
    }

    private static int findHeaderRow(Sheet sheet, DataFormatter formatter) {
        int last = Math.min(sheet.getLastRowNum(), 30);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if ("物料名称".equals(clean(formatter.formatCellValue(cell)))) {
                    return r;
                }
            }
        }
        throw bad("未找到“物料名称”表头");
    }

    private static String findPeriod(Sheet sheet, int headerRowNo, DataFormatter formatter) {
        for (int r = 0; r <= Math.min(headerRowNo, 10); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                Matcher matcher = PERIOD.matcher(formatter.formatCellValue(cell));
                if (matcher.find()) {
                    int year = Integer.parseInt(matcher.group(1));
                    int month = Integer.parseInt(matcher.group(2));
                    if (month >= 1 && month <= 12) {
                        return String.format("%04d-%02d", year, month);
                    }
                }
            }
        }
        throw bad("无法从进销存工作表标题识别月份");
    }

    private static int column(Row header, String label) {
        if (header == null) {
            throw bad("进销存表头不存在");
        }
        String wanted = clean(label);
        for (Cell cell : header) {
            if (wanted.equals(clean(cell.toString()))) {
                return cell.getColumnIndex();
            }
        }
        throw bad("进销存表缺少“" + label + "”列");
    }

    private static String cellText(Row row, int column, DataFormatter formatter) {
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(column);
        return cell == null ? "" : formatter.formatCellValue(cell);
    }

    private static String cellText(Cell cell, DataFormatter formatter) {
        return cell == null ? "" : formatter.formatCellValue(cell);
    }

    private static String text(Row row, int column, DataFormatter formatter) {
        return cellText(row, column, formatter).trim();
    }

    private static String dateText(Row row, int column, DataFormatter formatter) {
        Cell cell = row.getCell(column);
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().format(DATE);
        }
        return formatter.formatCellValue(cell).trim();
    }

    private static BigDecimal qty(Row row, int column, int rowNo, String label) {
        return parseNumber(row, column, rowNo, label, 3);
    }

    private static BigDecimal price(Row row, int column, int rowNo, String label) {
        return parseNumber(row, column, rowNo, label, 6);
    }

    private static BigDecimal amount(Row row, int column, int rowNo, String label) {
        return parseNumber(row, column, rowNo, label, 6);
    }

    private static BigDecimal parseNumber(Row row, int column, int rowNo, String label, int scale) {
        Cell cell = row.getCell(column);
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return BigDecimal.ZERO.setScale(scale, RoundingMode.HALF_UP);
        }
        try {
            BigDecimal value;
            CellType type = cell.getCellType() == CellType.FORMULA
                    ? cell.getCachedFormulaResultType() : cell.getCellType();
            if (type == CellType.ERROR || type == CellType.BLANK) {
                // The source workbook contains cached #DIV/0! formula results for zero-priced rows.
                value = BigDecimal.ZERO;
            } else if (type == CellType.NUMERIC) {
                value = BigDecimal.valueOf(cell.getNumericCellValue());
            } else if (type == CellType.STRING) {
                String text = cell.getStringCellValue().replace(",", "").trim();
                value = text.isEmpty() ? BigDecimal.ZERO : new BigDecimal(text);
            } else {
                throw new NumberFormatException();
            }
            return value.setScale(scale, RoundingMode.HALF_UP);
        } catch (RuntimeException exception) {
            throw bad("第" + (rowNo + 1) + "行" + label + "不是数字");
        }
    }

    private static String clean(String value) {
        return value == null ? "" : value.replaceAll("\\s+", "");
    }

    private static BizException bad(String message) {
        return new BizException(HttpStatus.BAD_REQUEST, message);
    }
}
