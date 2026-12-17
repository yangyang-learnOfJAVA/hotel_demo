param(
  [string]$WorkbookPath = (Join-Path $PSScriptRoot '..\source-materials\出品部申购单2026.12.15.xlsx'),
  [string]$OutputPath = (Join-Path $PSScriptRoot '..\..\backend\hotel-modules\hotel-purchase\src\main\resources\kitchen\requisition-catalog.json')
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression

$fileStream = [System.IO.File]::Open($WorkbookPath, [System.IO.FileMode]::Open, [System.IO.FileAccess]::Read, [System.IO.FileShare]::ReadWrite)
$archive = [System.IO.Compression.ZipArchive]::new($fileStream, [System.IO.Compression.ZipArchiveMode]::Read, $false)

function Read-ZipXml([System.IO.Compression.ZipArchive]$Zip, [string]$EntryName) {
  $entry = $Zip.GetEntry($EntryName)
  if (-not $entry) { throw "Missing workbook entry: $EntryName" }
  $reader = [System.IO.StreamReader]::new($entry.Open())
  try { return [xml]$reader.ReadToEnd() } finally { $reader.Dispose() }
}

try {
  $workbook = Read-ZipXml $archive 'xl/workbook.xml'
  $relationships = Read-ZipXml $archive 'xl/_rels/workbook.xml.rels'
  $relationshipById = @{}
  foreach ($relationship in $relationships.Relationships.Relationship) {
    $relationshipById[$relationship.Id] = $relationship.Target
  }

  $sharedStrings = [System.Collections.Generic.List[string]]::new()
  $sharedEntry = $archive.GetEntry('xl/sharedStrings.xml')
  if ($sharedEntry) {
    $sharedXml = Read-ZipXml $archive 'xl/sharedStrings.xml'
    foreach ($stringItem in $sharedXml.sst.si) {
      $sharedStrings.Add((($stringItem.SelectNodes('.//*[local-name()="t"]') | ForEach-Object { $_.InnerText }) -join ''))
    }
  }

  $departments = [System.Collections.Generic.List[object]]::new()
  foreach ($sheet in $workbook.workbook.sheets.sheet) {
    $departmentName = [regex]::Replace([string]$sheet.name, '[①②③④⑤⑥⑦⑧]$', '')
    if ($departmentName -eq '26.8新定模板') { continue }

    $relationshipId = $sheet.GetAttribute('id', 'http://schemas.openxmlformats.org/officeDocument/2006/relationships')
    $worksheetPath = 'xl/' + $relationshipById[$relationshipId]
    $worksheet = Read-ZipXml $archive $worksheetPath
    $items = [System.Collections.Generic.List[object]]::new()

    foreach ($row in $worksheet.worksheet.sheetData.row) {
      $cells = @{}
      foreach ($cell in $row.c) {
        $column = ([regex]::Match([string]$cell.r, '^[A-Z]+')).Value
        $value = ''
        if ($cell.v) {
          $value = [string]$cell.v
          if ($cell.t -eq 's') { $value = $sharedStrings[[int]$value] }
        }
        if ($cell.is) { $value = (($cell.is.SelectNodes('.//*[local-name()="t"]') | ForEach-Object { $_.InnerText }) -join '') }
        $cells[$column] = $value.Trim()
      }

      $itemName = [string]$cells['D']
      if (-not $itemName -or $itemName -eq '原料名称') { continue }
      $itemNumber = $null
      if ($cells['A'] -match '^\d+(?:\.0+)?$') { $itemNumber = [int][double]$cells['A'] }
      $items.Add([pscustomobject]@{
        itemNumber = $itemNumber
        category = [string]$cells['B']
        itemName = $itemName
        unit = [string]$cells['G']
        sourceRow = [int]$row.r
      })
    }

    $departments.Add([pscustomobject]@{
      name = $departmentName
      sheetName = [string]$sheet.name
      items = $items
    })
  }

  $result = [pscustomobject]@{
    source = '出品部申购单2026.12.15.xlsx'
    importedAt = [DateTime]::Now.ToString('yyyy-MM-ddTHH:mm:ssK')
    departments = $departments
    categories = @($departments | ForEach-Object { $_.items } | ForEach-Object { $_.category } | Where-Object { $_ } | Sort-Object -Unique)
  }

  $outputDirectory = Split-Path -Parent $OutputPath
  [System.IO.Directory]::CreateDirectory($outputDirectory) | Out-Null
  $json = ConvertTo-Json -InputObject $result -Depth 8
  [System.IO.File]::WriteAllText($OutputPath, $json, [System.Text.UTF8Encoding]::new($false))
  "Imported $($departments.Count) departments, $((@($departments | ForEach-Object { $_.items }).Count)) item rows, $(@($result.categories).Count) categories."
} finally {
  $archive.Dispose()
}
