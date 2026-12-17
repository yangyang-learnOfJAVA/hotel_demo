param(
  [string]$WorkbookPath = (Join-Path $PSScriptRoot '..\source-materials\2026.8.13-11酒店原材料成本表.xls'),
  [string]$OutputPath = (Join-Path $PSScriptRoot '..\..\backend\hotel-modules\hotel-purchase\src\main\resources\kitchen\requisition-history.json')
)

$ErrorActionPreference = 'Stop'
$excel = $null
$workbook = $null

try {
  $excel = New-Object -ComObject Excel.Application
  $excel.Visible = $false
  $excel.DisplayAlerts = $false
  $workbook = $excel.Workbooks.Open($WorkbookPath, 0, $true)
  $departmentsByColumn = @{ 7 = '热厨'; 8 = '员工餐'; 9 = '冷菜'; 10 = '蒸箱'; 11 = '试菜'; 12 = '外卖（度假小厨）'; 13 = '点心'; 14 = '西厨房' }
  $records = [System.Collections.Generic.List[object]]::new()

  foreach ($sheet in $workbook.Worksheets) {
    if ($sheet.Name -notmatch '^(\d{1,2})\.(\d{1,2})成本$') { continue }
    $month = [int]$Matches[1]
    $day = [int]$Matches[2]
    $businessDate = [DateTime]::new(2026, $month, $day).ToString('yyyy-MM-dd')
    $usedRows = $sheet.UsedRange.Rows.Count

    for ($row = 4; $row -le $usedRows; $row++) {
      $category = ([string]$sheet.Cells.Item($row, 1).Text).Trim()
      $supplier = ([string]$sheet.Cells.Item($row, 2).Text).Trim()
      $itemName = ([string]$sheet.Cells.Item($row, 3).Text).Trim()
      $unit = ([string]$sheet.Cells.Item($row, 6).Text).Trim()
      $note = ([string]$sheet.Cells.Item($row, 15).Text).Trim()
      if (-not $itemName -or $itemName -eq '原料名称') { continue }

      foreach ($column in 7..14) {
        $quantityText = ([string]$sheet.Cells.Item($row, $column).Value2).Trim()
        if (-not $quantityText) { continue }
        $quantity = 0.0
        if (-not [double]::TryParse($quantityText, [Globalization.NumberStyles]::Any, [Globalization.CultureInfo]::InvariantCulture, [ref]$quantity)) { continue }
        if ($quantity -le 0) { continue }
        $records.Add([pscustomobject]@{
          date = $businessDate
          department = $departmentsByColumn[$column]
          category = $category
          supplier = $supplier
          itemName = $itemName
          unit = $unit
          quantity = $quantity
          note = $note
          sourceSheet = [string]$sheet.Name
          sourceRow = $row
          source = '2026.8.13-11酒店原材料成本表.xls'
        })
      }
    }
  }

  $result = [pscustomobject]@{
    source = '2026.8.13-11酒店原材料成本表.xls'
    importedAt = [DateTime]::Now.ToString('yyyy-MM-ddTHH:mm:ssK')
    scope = 'requisition-only'
    excluded = @('结存', '规格', '需购数量汇总', '实收单位', '实收数量', '单价', '金额', '成本拆分计算区')
    records = $records
  }

  $outputDirectory = Split-Path -Parent $OutputPath
  [System.IO.Directory]::CreateDirectory($outputDirectory) | Out-Null
  $json = ConvertTo-Json -InputObject $result -Depth 6
  [System.IO.File]::WriteAllText($OutputPath, $json, [System.Text.UTF8Encoding]::new($false))
  "Imported $($records.Count) requisition rows across $((@($records | ForEach-Object { $_.date } | Sort-Object -Unique)).Count) dates."
} finally {
  if ($workbook) { $workbook.Close($false) }
  if ($excel) { $excel.Quit() }
  if ($workbook) { [void][Runtime.InteropServices.Marshal]::ReleaseComObject($workbook) }
  if ($excel) { [void][Runtime.InteropServices.Marshal]::ReleaseComObject($excel) }
  [GC]::Collect()
  [GC]::WaitForPendingFinalizers()
}
