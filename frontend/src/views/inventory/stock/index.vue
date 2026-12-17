<template>
  <el-card class="panel" shadow="never">
    <div class="view-tabs">
      <el-radio-group v-model="viewMode" @change="onViewChange">
        <el-radio-button value="stock">库存台账</el-radio-button>
        <el-radio-button value="ledger">进销存月报</el-radio-button>
        <el-radio-button value="inbound">供应商入库明细</el-radio-button>
      </el-radio-group>
      <span class="view-explain">
        <template v-if="viewMode === 'stock'">普通用品编辑立即生效并记录修改日志；贵重用品的编辑提交模拟飞书审批。</template>
        <template v-else-if="viewMode === 'ledger'">原始《用品进销存》数据已融入本页，可按月份与物料名称查询数量和金额。</template>
        <template v-else>供应商入库原始行可按日、按月查看含税金额、抵扣税金额和税额；部分字段可编辑，金额自动重算。</template>
      </span>
    </div>

    <template v-if="viewMode === 'stock'">
      <el-form class="filter" :inline="true" @submit.prevent="search">
        <el-form-item>
          <el-radio-group v-model="query.kind" @change="search">
            <el-radio-button value="">全部</el-radio-button>
            <el-radio-button value="KITCHEN">食材厨房</el-radio-button>
            <el-radio-button value="OFFICE">办公用品</el-radio-button>
            <el-radio-button value="CUSTOM">自定义分类</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="名称">
          <el-input v-model="query.itemName" clearable placeholder="用品名称" style="width: 180px" />
        </el-form-item>
        <el-form-item v-if="query.kind === 'CUSTOM'" label="分类名称">
          <el-input v-model="query.kindName" clearable placeholder="输入自定义分类名" style="width: 180px" />
        </el-form-item>
        <el-form-item label="贵重">
          <el-select v-model="query.precious" clearable placeholder="全部" style="width: 110px">
            <el-option label="贵重品" value="1" />
            <el-option label="普通" value="0" />
          </el-select>
        </el-form-item>
        <el-form-item label="低库存">
          <el-switch v-model="query.lowStock" @change="search" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">查询</el-button>
          <el-button @click="reset">重置</el-button>
        </el-form-item>
      </el-form>

      <div class="toolbar">
        <el-button @click="onTemplate" :loading="downloading">下载模板</el-button>
        <el-upload :show-file-list="false" accept=".xlsx,.xls" :http-request="onImport">
          <el-button :loading="importing">导入</el-button>
        </el-upload>
        <el-button type="primary" @click="openCreate">新增用品</el-button>
        <span class="view-explain">可导入台账模板、原版《用品进销存》月报或供应商入库明细表，系统按工作表内容自动识别。</span>
      </div>

      <ExportTable v-loading="loading" :data="rows" stripe :row-class-name="rowClass" export-name="库存台账">
        <el-table-column label="用品" min-width="190" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="item-cell">
              <span>{{ row.itemName }}</span>
              <el-tag v-if="row.pendingApproval" type="warning" effect="plain" size="small">修改审批中</el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="分类" width="130">
          <template #default="{ row }">{{ kindLabel(row.kind, row.kindName) }}</template>
        </el-table-column>
        <el-table-column prop="spec" label="规格" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.spec || '—' }}</template>
        </el-table-column>
        <el-table-column label="库存" min-width="110" align="right">
          <template #default="{ row }">
            <span class="num">{{ formatQty(row.quantity) }} {{ row.unit || '' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="安全库存" width="110" align="right">
          <template #default="{ row }">
            <span class="num">{{ formatQty(row.safetyQty) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="标记" width="120">
          <template #default="{ row }">
            <el-tag v-if="row.preciousFlag === 1" class="gold" effect="plain" size="small">贵重</el-tag>
            <el-tag v-if="isLow(row)" type="warning" effect="plain" size="small">偏低</el-tag>
            <span v-if="row.preciousFlag !== 1 && !isLow(row)">—</span>
          </template>
        </el-table-column>
        <el-table-column label="告警手机" min-width="130">
          <template #default="{ row }">{{ row.alertMobile || '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === 0 ? 'info' : 'success'" effect="plain" size="small">
              {{ row.status === 0 ? '停用' : '启用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="260" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="row.pendingApproval" @click="openEdit(row)">编辑</el-button>
            <el-button link type="primary" @click="openInbound(row)">入库</el-button>
            <el-button link type="primary" @click="openTxns(row)">流水</el-button>
            <el-button link type="primary" @click="openChangeLogs(row)">修改日志</el-button>
          </template>
        </el-table-column>
      </ExportTable>
      <div class="pager">
        <el-pagination
          background
          layout="total, sizes, prev, pager, next"
          :total="total"
          :current-page="query.pageNum"
          :page-size="query.pageSize"
          :page-sizes="[10, 20, 50]"
          @current-change="onPage"
          @size-change="onSize"
        />
      </div>
    </template>

    <template v-else-if="viewMode === 'ledger'">
      <el-form class="filter" :inline="true" @submit.prevent="ledgerSearch">
        <el-form-item label="月份">
          <el-input v-model="ledgerQuery.period" clearable placeholder="例如 2026-08" style="width: 140px" />
        </el-form-item>
        <el-form-item label="物料名称">
          <el-input v-model="ledgerQuery.itemName" clearable placeholder="名称关键词" style="width: 190px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">查询</el-button>
          <el-button @click="ledgerReset">重置</el-button>
        </el-form-item>
      </el-form>
      <div class="toolbar">
        <el-upload :show-file-list="false" accept=".xlsx,.xls" :http-request="onImport">
          <el-button :loading="importing">导入进销存 / 台账</el-button>
        </el-upload>
        <span class="view-explain">
          上传原版“用品进销存”工作表后，以“本月结存”建立当前库存并保留月报；同一来源行重复上传不会重复创建。
        </span>
      </div>
      <ExportTable v-loading="ledgerLoading" :data="ledgerRows" stripe export-name="进销存月报">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="ledger-expand">
              <div class="ledger-expand-meta">
                <span>序号 {{ row.serialNo || '—' }}</span>
                <span>入库日期 {{ row.inboundDate || '—' }}</span>
                <span>存放位置 {{ row.location || '—' }}</span>
                <span>供应商 {{ row.supplier || '—' }}</span>
                <span>来源：{{ row.sourceSheet }} 第 {{ row.sourceRow }} 行</span>
              </div>
              <ExportTable :data="ledgerBreakdown(row)" size="small" border>
                <el-table-column prop="name" label="项目" width="120" />
                <el-table-column label="数量" align="right" min-width="110">
                  <template #default="{ row: line }">{{ formatQty(line.qty) }}</template>
                </el-table-column>
                <el-table-column label="单价" align="right" min-width="120">
                  <template #default="{ row: line }">{{ formatPrice(line.price) }}</template>
                </el-table-column>
                <el-table-column label="金额" align="right" min-width="120">
                  <template #default="{ row: line }">{{ formatMoney(line.amount) }}</template>
                </el-table-column>
              </ExportTable>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="period" label="月份" width="88" />
        <el-table-column prop="itemName" label="物料名称" min-width="220" show-overflow-tooltip />
        <el-table-column prop="categoryName" label="类别" width="100" />
        <el-table-column prop="unit" label="单位" width="70" />
        <el-table-column label="上月结存" width="105" align="right">
          <template #default="{ row }">{{ formatQty(row.openingQty) }}</template>
        </el-table-column>
        <el-table-column label="本月购进" width="105" align="right">
          <template #default="{ row }">{{ formatQty(row.purchaseQty) }}</template>
        </el-table-column>
        <el-table-column label="本月领出" width="105" align="right">
          <template #default="{ row }">{{ formatQty(row.issueQty) }}</template>
        </el-table-column>
        <el-table-column label="本月结存" width="105" align="right">
          <template #default="{ row }">{{ formatQty(row.closingQty) }}</template>
        </el-table-column>
        <el-table-column label="上月结存金额" width="125" align="right">
          <template #default="{ row }">{{ formatMoney(row.openingAmount) }}</template>
        </el-table-column>
        <el-table-column label="本月购进金额" width="125" align="right">
          <template #default="{ row }">{{ formatMoney(row.purchaseAmount) }}</template>
        </el-table-column>
        <el-table-column label="本月领出金额" width="125" align="right">
          <template #default="{ row }">{{ formatMoney(row.issueAmount) }}</template>
        </el-table-column>
        <el-table-column label="本月结存金额" width="125" align="right">
          <template #default="{ row }">{{ formatMoney(row.closingAmount) }}</template>
        </el-table-column>
        <el-table-column prop="location" label="存放位置" min-width="110" show-overflow-tooltip>
          <template #default="{ row }">{{ row.location || '—' }}</template>
        </el-table-column>
        <el-table-column prop="supplier" label="供应商" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.supplier || '—' }}</template>
        </el-table-column>
      </ExportTable>
      <div class="pager">
        <el-pagination
          background
          layout="total, sizes, prev, pager, next"
          :total="ledgerTotal"
          :current-page="ledgerQuery.pageNum"
          :page-size="ledgerQuery.pageSize"
          :page-sizes="[10, 20, 50]"
          @current-change="onLedgerPage"
          @size-change="onLedgerSize"
        />
      </div>
    </template>

    <template v-else>
      <el-form class="filter" :inline="true" @submit.prevent="inboundSearch">
        <el-form-item label="入库日期">
          <el-date-picker v-model="inboundQuery.beginDate" type="date" value-format="YYYY-MM-DD"
            placeholder="开始日期" style="width: 140px" />
        </el-form-item>
        <el-form-item label="至">
          <el-date-picker v-model="inboundQuery.endDate" type="date" value-format="YYYY-MM-DD"
            placeholder="结束日期" style="width: 140px" />
        </el-form-item>
        <el-form-item label="供应商">
          <el-select v-model="inboundQuery.supplierName" clearable filterable placeholder="全部供应商" style="width: 210px">
            <el-option v-for="supplier in inboundOptions.suppliers" :key="supplier" :label="supplier" :value="supplier" />
          </el-select>
        </el-form-item>
        <el-form-item label="原料类别">
          <el-select v-model="inboundQuery.categoryName" clearable placeholder="全部类别" style="width: 140px">
            <el-option v-for="category in inboundOptions.categories" :key="category" :label="category" :value="category" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="inboundQuery.keyword" clearable placeholder="原料、单号、检查人、备注"
            style="width: 210px" @keyup.enter="inboundSearch" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">查询</el-button>
          <el-button @click="inboundReset">重置</el-button>
        </el-form-item>
      </el-form>

      <div class="toolbar">
        <el-upload :show-file-list="false" accept=".xlsx,.xls" :http-request="onInboundImport">
          <el-button :loading="importing">导入入库明细</el-button>
        </el-upload>
        <span class="view-explain">
          上传《所有供应商入库明细表》.xls；可按日、按月查看含税金额、抵扣税金额和税额。同一来源行不会重复导入。
        </span>
      </div>

      <div v-if="inboundSummary" class="summary-cards">
        <div class="summary-card">
          <span>筛选范围明细</span>
          <strong>{{ inboundSummary.total.lineCount }}<small>行</small></strong>
        </div>
        <div class="summary-card">
          <span>送货单金额（含税）</span>
          <strong>{{ formatMoney(inboundSummary.total.receiptAmount) }}<small>元</small></strong>
        </div>
        <div class="summary-card">
          <span>抵扣税金额（不含税）</span>
          <strong>{{ formatMoney(inboundSummary.total.taxExcludedAmount) }}<small>元</small></strong>
        </div>
        <div class="summary-card">
          <span>税额</span>
          <strong>{{ formatMoney(inboundSummary.total.taxAmount) }}<small>元</small></strong>
        </div>
      </div>
      <el-alert
        v-if="inboundAmountGapAlert"
        class="inbound-gap"
        type="warning"
        :closable="false"
        show-icon
        :title="`当前筛选范围金额存在差异：送货单金额 − 抵扣税金额 − 税额 = ${formatMoney(inboundAmountGap)} 元`"
        description="源表个别记录金额不一致，日/月汇总按原值聚合；可打开入库明细编辑修正（修改数量、送货单单价或税率后按公式重算）。"
      />

      <div class="inbound-modes">
        <el-radio-group v-model="inboundMode" @change="onInboundModeChange">
          <el-radio-button value="detail">入库明细</el-radio-button>
          <el-radio-button value="day">按日汇总</el-radio-button>
          <el-radio-button value="month">按月汇总</el-radio-button>
        </el-radio-group>
        <span class="view-explain">
          {{ inboundMode === 'detail'
            ? '表内所有业务字段均已展示；金额与税额为只读，修改数量、送货单单价或税率后按公式重算。'
            : '日/月汇总只聚合，不分摊单位；可查看每个期间的送货单金额、抵扣税金额和税额。' }}
        </span>
      </div>

      <template v-if="inboundMode === 'detail'">
        <ExportTable v-loading="inboundLoading" :data="inboundRows" stripe export-name="供应商入库明细">
          <el-table-column type="expand" width="44">
            <template #default="{ row }">
              <div class="inbound-source">
                <span>来源：{{ row.sourceSheet }} 第 {{ row.sourceRow }} 行</span>
                <span>入库月份：{{ row.period || '—' }}</span>
                <span>最近修改：{{ formatTime(row.updateTime) }} · {{ row.updateBy || '—' }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column prop="categoryName" label="原料类别" width="100" show-overflow-tooltip />
          <el-table-column prop="estimateLabel" label="暂估" width="115" show-overflow-tooltip />
          <el-table-column prop="supplierName" label="供应商" min-width="210" show-overflow-tooltip />
          <el-table-column prop="inboundDate" label="日期" width="110" />
          <el-table-column prop="departmentName" label="部门" width="90" show-overflow-tooltip>
            <template #default="{ row }">{{ row.departmentName || '—' }}</template>
          </el-table-column>
          <el-table-column prop="materialName" label="原料名称" min-width="160" show-overflow-tooltip />
          <el-table-column prop="spec" label="规格" width="100" show-overflow-tooltip>
            <template #default="{ row }">{{ row.spec || '—' }}</template>
          </el-table-column>
          <el-table-column prop="unit" label="单位" width="70" />
          <el-table-column label="数量" width="90" align="right">
            <template #default="{ row }">{{ formatQty(row.quantity) }}</template>
          </el-table-column>
          <el-table-column label="送货单价/抵扣税单价" width="155" align="right">
            <template #default="{ row }">{{ formatPrice(row.taxExcludedUnitPrice) }}</template>
          </el-table-column>
          <el-table-column label="抵扣税金额" width="115" align="right">
            <template #default="{ row }">{{ formatMoney(row.taxExcludedAmount) }}</template>
          </el-table-column>
          <el-table-column prop="checker" label="检查人" width="85" show-overflow-tooltip>
            <template #default="{ row }">{{ row.checker || '—' }}</template>
          </el-table-column>
          <el-table-column prop="receiver" label="签收人" width="85" show-overflow-tooltip>
            <template #default="{ row }">{{ row.receiver || '—' }}</template>
          </el-table-column>
          <el-table-column prop="taxRate" label="税率" width="100" />
          <el-table-column label="送货单单价" width="115" align="right">
            <template #default="{ row }">{{ formatPrice(row.receiptUnitPrice) }}</template>
          </el-table-column>
          <el-table-column label="税额" width="95" align="right">
            <template #default="{ row }">{{ formatMoney(row.taxAmount) }}</template>
          </el-table-column>
          <el-table-column label="送货单金额" width="120" align="right">
            <template #default="{ row }">{{ formatMoney(row.receiptAmount) }}</template>
          </el-table-column>
          <el-table-column prop="inboundNo" label="入库单编号" width="125" show-overflow-tooltip>
            <template #default="{ row }">{{ row.inboundNo || '—' }}</template>
          </el-table-column>
          <el-table-column prop="invoiceType" label="发票联" width="100" show-overflow-tooltip>
            <template #default="{ row }">{{ row.invoiceType || '—' }}</template>
          </el-table-column>
          <el-table-column prop="planNo" label="计划单号" width="110" show-overflow-tooltip>
            <template #default="{ row }">{{ row.planNo || '—' }}</template>
          </el-table-column>
          <el-table-column prop="remark" label="备注" min-width="130" show-overflow-tooltip>
            <template #default="{ row }">{{ row.remark || '—' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="155" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openInboundEdit(row)">编辑</el-button>
              <el-button link type="primary" @click="openInboundLogs(row)">修改日志</el-button>
            </template>
          </el-table-column>
        </ExportTable>
        <div class="pager">
          <el-pagination
            background
            layout="total, sizes, prev, pager, next, jumper"
            :total="inboundTotal"
            :current-page="inboundQuery.pageNum"
            :page-size="inboundQuery.pageSize"
            :page-sizes="[10, 20, 50]"
            @current-change="onInboundPage"
            @size-change="onInboundSize"
          />
        </div>
      </template>

      <template v-else>
        <ExportTable v-loading="summaryLoading" :data="inboundSummary?.rows || []" stripe export-name="供应商入库汇总">
          <el-table-column :label="summaryPeriodLabel" prop="period" width="130" />
          <el-table-column prop="lineCount" label="明细行数" width="105" align="right" />
          <el-table-column prop="supplierCount" label="供应商数" width="105" align="right" />
          <el-table-column label="送货单金额（含税）" min-width="160" align="right">
            <template #default="{ row }">{{ formatMoney(row.receiptAmount) }}</template>
          </el-table-column>
          <el-table-column label="抵扣税金额（不含税）" min-width="170" align="right">
            <template #default="{ row }">{{ formatMoney(row.taxExcludedAmount) }}</template>
          </el-table-column>
          <el-table-column label="税额" min-width="110" align="right">
            <template #default="{ row }">{{ formatMoney(row.taxAmount) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="110" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="viewInboundPeriod(row.period)">查看明细</el-button>
            </template>
          </el-table-column>
        </ExportTable>
      </template>
    </template>
  </el-card>

  <el-dialog v-model="editVisible" :title="editingId ? '编辑用品' : '新增用品'" width="560px" destroy-on-close>
    <el-alert
      v-if="needsApproval"
      class="edit-alert"
      type="warning"
      :closable="false"
      show-icon
      title="贵重用品修改需要审批"
      description="保存后将提交本地模拟飞书审批（管理员初审 → 采购复核）。终审通过后才应用修改；通过前库存资料保持不变，并抄送仓管。"
    />
    <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
      <el-form-item label="名称" prop="itemName">
        <el-input v-model="form.itemName" maxlength="128" />
      </el-form-item>
      <el-form-item label="种类" prop="kind">
        <el-select v-model="form.kind" placeholder="请选择" style="width: 100%">
          <el-option label="食材厨房" value="KITCHEN" />
          <el-option label="办公用品" value="OFFICE" />
          <el-option label="自定义分类" value="CUSTOM" />
        </el-select>
      </el-form-item>
      <el-form-item v-if="form.kind === 'CUSTOM'" label="分类名称" prop="kindName">
        <el-input v-model="form.kindName" maxlength="32" placeholder="例如 清洁用品、客房用品" />
      </el-form-item>
      <el-form-item label="规格">
        <el-input v-model="form.spec" maxlength="128" />
      </el-form-item>
      <el-form-item label="单位">
        <el-input v-model="form.unit" maxlength="16" placeholder="默认 个" />
      </el-form-item>
      <el-form-item v-if="!editingId" label="初始数量">
        <el-input-number v-model="form.quantity" :min="0" :precision="3" :step="1" controls-position="right" />
      </el-form-item>
      <el-form-item v-else label="当前库存">
        <span class="num">{{ formatQty(form.quantity) }} {{ form.unit }}</span>
        <span class="quiet">数量请走入库或申领</span>
      </el-form-item>
      <el-form-item label="安全库存">
        <el-input-number v-model="form.safetyQty" :min="0" :precision="3" :step="1" controls-position="right" />
      </el-form-item>
      <el-form-item label="贵重品">
        <el-switch v-model="form.precious" />
      </el-form-item>
      <el-form-item label="告警手机">
        <el-input v-model="form.alertMobile" maxlength="20" placeholder="低于安全库存时通知" />
      </el-form-item>
      <el-form-item label="状态">
        <el-switch v-model="form.enabled" active-text="启用" inactive-text="停用" />
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" />
      </el-form-item>
      <el-form-item v-if="editingId" label="修改原因">
        <el-input v-model="changeReason" maxlength="255" placeholder="选填，将记录在修改日志中" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="editVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">{{ needsApproval ? '提交审批' : '保存' }}</el-button>
    </template>
  </el-dialog>

  <el-dialog v-model="inVisible" title="入库" width="420px" destroy-on-close>
    <p class="in-name">{{ inbound.itemName }}</p>
    <el-form label-width="72px">
      <el-form-item label="数量">
        <el-input-number v-model="inbound.qty" :min="0.001" :precision="3" :step="1" controls-position="right" />
      </el-form-item>
      <el-form-item label="备注">
        <el-input v-model="inbound.remark" maxlength="255" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="inVisible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submitInbound">确认入库</el-button>
    </template>
  </el-dialog>

  <el-drawer v-model="txnVisible" :title="`${txnItem?.itemName || ''} 流水`" size="640px">
    <ExportTable v-loading="txnLoading" :data="txns" stripe :export-name="`${txnItem?.itemName || '用品'}出入库流水`">
      <el-table-column label="时间" min-width="160">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="类型" width="100">
        <template #default="{ row }">{{ txnLabel(row.txnType) }}</template>
      </el-table-column>
      <el-table-column label="数量" width="90" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.qty) }}</span></template>
      </el-table-column>
      <el-table-column label="变动前" width="90" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.qtyBefore) }}</span></template>
      </el-table-column>
      <el-table-column label="变动后" width="90" align="right">
        <template #default="{ row }"><span class="num">{{ formatQty(row.qtyAfter) }}</span></template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip>
        <template #default="{ row }">{{ row.remark || '—' }}</template>
      </el-table-column>
    </ExportTable>
    <div class="pager">
      <el-pagination
        background
        layout="total, prev, pager, next"
        :total="txnTotal"
        :current-page="txnPage.pageNum"
        :page-size="txnPage.pageSize"
        @current-change="onTxnPage"
      />
    </div>
  </el-drawer>

  <el-drawer v-model="changeVisible" :title="`${changeItem?.itemName || ''} 修改日志`" size="760px">
    <ExportTable v-loading="changeLoading" :data="changeLogs" stripe :export-name="`${changeItem?.itemName || '用品'}修改日志`">
      <el-table-column type="expand">
        <template #default="{ row }">
          <div class="change-detail">
            <ExportTable v-if="row.changes?.length" :data="row.changes" size="small" border>
              <el-table-column prop="label" label="修改字段" width="120" />
              <el-table-column prop="before" label="修改前" />
              <el-table-column prop="after" label="修改后" />
            </ExportTable>
            <div v-if="row.flow" class="change-flow">
              <ApprovalSteps
                :flow="row.flow"
                :my-account-id="currentUserId"
                @read-cc="markChangeCcRead"
              />
            </div>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="时间" width="160">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column prop="applicantName" label="操作人" width="100" />
      <el-table-column prop="reason" label="原因" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">{{ row.reason || '—' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag :type="changeTag(row.status)" effect="plain" size="small">{{ changeStatusText(row.status) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="生效时间" width="160">
        <template #default="{ row }">{{ row.appliedAt ? formatTime(row.appliedAt) : '—' }}</template>
      </el-table-column>
    </ExportTable>
    <div class="pager">
      <el-pagination
        background
        layout="total, prev, pager, next"
        :total="changeTotal"
        :current-page="changePage.pageNum"
        :page-size="changePage.pageSize"
        @current-change="onChangePage"
      />
    </div>
  </el-drawer>

  <el-dialog v-model="inboundEditVisible" title="编辑供应商入库明细" width="860px" top="4vh" destroy-on-close>
    <div class="inbound-edit-body">
      <el-alert
      class="edit-alert"
      type="info"
      :closable="false"
      show-icon
      title="可编辑字段与自动计算"
      description="可修改供应商、日期、原料、数量、送货单单价、税率和联系人等资料。抵扣税单价、抵扣税金额、税额、送货单金额为只读；修改数量、送货单单价或税率后，保存时按公式重算并写入修改日志。"
    />
    <el-form class="inbound-form" label-width="96px" label-position="top">
      <div class="inbound-form-grid">
        <el-form-item label="原料类别">
          <el-input v-model="inboundForm.categoryName" maxlength="64" />
        </el-form-item>
        <el-form-item label="暂估">
          <el-input v-model="inboundForm.estimateLabel" maxlength="64" />
        </el-form-item>
        <el-form-item label="供应商">
          <el-input v-model="inboundForm.supplierName" maxlength="255" />
        </el-form-item>
        <el-form-item label="日期">
          <el-date-picker v-model="inboundForm.inboundDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="部门">
          <el-input v-model="inboundForm.departmentName" maxlength="64" />
        </el-form-item>
        <el-form-item label="原料名称">
          <el-input v-model="inboundForm.materialName" maxlength="128" />
        </el-form-item>
        <el-form-item label="规格">
          <el-input v-model="inboundForm.spec" maxlength="128" />
        </el-form-item>
        <el-form-item label="单位">
          <el-input v-model="inboundForm.unit" maxlength="32" />
        </el-form-item>
        <el-form-item label="数量">
          <el-input-number v-model="inboundForm.quantity" :min="0.001" :precision="3" :controls="false" />
        </el-form-item>
        <el-form-item label="检查人">
          <el-input v-model="inboundForm.checker" maxlength="64" />
        </el-form-item>
        <el-form-item label="签收人">
          <el-input v-model="inboundForm.receiver" maxlength="64" />
        </el-form-item>
        <el-form-item label="税率">
          <el-select v-model="inboundForm.taxRate" filterable allow-create default-first-option style="width: 100%">
            <el-option v-for="rate in inboundOptions.taxRates" :key="rate" :label="rate" :value="rate" />
          </el-select>
        </el-form-item>
        <el-form-item label="送货单单价">
          <el-input-number v-model="inboundForm.receiptUnitPrice" :min="0" :precision="4" :controls="false" />
        </el-form-item>
        <el-form-item label="入库单编号">
          <el-input v-model="inboundForm.inboundNo" maxlength="64" />
        </el-form-item>
        <el-form-item label="发票联">
          <el-input v-model="inboundForm.invoiceType" maxlength="64" />
        </el-form-item>
        <el-form-item label="计划单号">
          <el-input v-model="inboundForm.planNo" maxlength="64" />
        </el-form-item>
        <el-form-item label="备注" class="wide">
          <el-input v-model="inboundForm.remark" maxlength="255" />
        </el-form-item>
      </div>
    </el-form>
      <el-descriptions v-if="inboundEditSource" title="当前金额（只读，保存时按上方输入重新计算）" :column="4" border size="small">
        <el-descriptions-item label="抵扣税单价">{{ formatPrice(inboundEditSource.taxExcludedUnitPrice) }}</el-descriptions-item>
        <el-descriptions-item label="抵扣税金额">{{ formatMoney(inboundEditSource.taxExcludedAmount) }}</el-descriptions-item>
        <el-descriptions-item label="税额">{{ formatMoney(inboundEditSource.taxAmount) }}</el-descriptions-item>
        <el-descriptions-item label="送货单金额">{{ formatMoney(inboundEditSource.receiptAmount) }}</el-descriptions-item>
      </el-descriptions>
    </div>
    <template #footer>
      <el-button @click="inboundEditVisible = false">取消</el-button>
      <el-button type="primary" :loading="inboundSaving" @click="submitInboundEdit">保存修改</el-button>
    </template>
  </el-dialog>

  <el-drawer v-model="inboundLogVisible" :title="`${inboundLogItem?.materialName || ''} 修改日志`" size="700px">
    <ExportTable v-loading="inboundLogLoading" :data="inboundLogs" stripe :export-name="`${inboundLogItem?.materialName || '入库明细'}修改日志`">
      <el-table-column type="expand">
        <template #default="{ row }">
          <div class="change-detail">
            <ExportTable v-if="row.changes?.length" :data="row.changes" size="small" border>
              <el-table-column prop="label" label="修改字段" width="130" />
              <el-table-column prop="before" label="修改前" />
              <el-table-column prop="after" label="修改后" />
            </ExportTable>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="时间" width="170">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column prop="operator" label="操作人" />
      <el-table-column label="修改字段数" width="110">
        <template #default="{ row }">{{ row.changes?.length || 0 }}</template>
      </el-table-column>
    </ExportTable>
    <el-empty v-if="!inboundLogLoading && !inboundLogs.length" description="暂无修改日志" />
  </el-drawer>
</template>

<script setup lang="ts">
import { exportablePage } from '@/utils/listExport'
import ExportTable from '@/components/ExportTable.vue'
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules, type UploadRequestOptions } from 'element-plus'
import ApprovalSteps from '../components/ApprovalSteps.vue'
import {
  createStock,
  downloadStockTemplate,
  fetchStockInboundLogs,
  fetchStockInboundOptions,
  importStockInbounds,
  importStocks,
  inboundStock,
  pageStockChanges,
  pageStockInbounds,
  pageStockLedger,
  pageStockTxns,
  pageStocks,
  readInventoryApprovalCc,
  summarizeStockInbounds,
  updateStockInbound,
  updateStock,
} from '@/api/inventory'
import type {
  ApprovalCc,
  InvItem,
  StockChangeLog,
  StockInbound,
  StockInboundChangeLog,
  StockInboundOptions,
  StockInboundSummary,
  StockInboundUpdate,
  StockLedger,
  StockSave,
  StockTxn,
} from '@/types/api'
import { formatMoney, formatPrice, formatQty, formatTime, kindLabel, txnLabel } from '@/utils/format'
import { useUserStore } from '@/stores/user'

const currentUser = useUserStore()
const currentUserId = computed(() => currentUser.userInfo?.id || 0)
const viewMode = ref<'stock' | 'ledger' | 'inbound'>('stock')
const loading = ref(false)
const saving = ref(false)
const importing = ref(false)
const downloading = ref(false)
const ledgerLoading = ref(false)
const rows = ref<InvItem[]>([])
const total = ref(0)
const ledgerRows = ref<StockLedger[]>([])
const ledgerTotal = ref(0)
const inboundLoading = ref(false)
const summaryLoading = ref(false)
const inboundRows = ref<StockInbound[]>([])
const inboundTotal = ref(0)
const inboundSummary = ref<StockInboundSummary | null>(null)
const inboundMode = ref<'detail' | 'day' | 'month'>('detail')
const inboundOptions = reactive<StockInboundOptions>({ suppliers: [], categories: [], taxRates: [] })
const inboundQuery = reactive({
  pageNum: 1,
  pageSize: 10,
  beginDate: '',
  endDate: '',
  supplierName: '',
  categoryName: '',
  keyword: '',
})
const inboundEditVisible = ref(false)
const inboundSaving = ref(false)
const inboundEditSource = ref<StockInbound | null>(null)
const inboundForm = reactive<StockInboundUpdate>({
  categoryName: '',
  estimateLabel: '',
  supplierName: '',
  inboundDate: '',
  departmentName: '',
  materialName: '',
  spec: '',
  unit: '',
  quantity: 0,
  checker: '',
  receiver: '',
  taxRate: '普票',
  receiptUnitPrice: 0,
  inboundNo: '',
  invoiceType: '',
  planNo: '',
  remark: '',
})
const inboundLogVisible = ref(false)
const inboundLogLoading = ref(false)
const inboundLogItem = ref<StockInbound | null>(null)
const inboundLogs = ref<StockInboundChangeLog[]>([])
const editVisible = ref(false)
const inVisible = ref(false)
const editingId = ref<number | null>(null)
const editingOriginalPrecious = ref(false)
const formRef = ref<FormInstance>()
const changeReason = ref('')

const query = reactive({
  pageNum: 1,
  pageSize: 10,
  itemName: '',
  kind: '',
  kindName: '',
  precious: '' as '' | '0' | '1',
  lowStock: false,
})
const ledgerQuery = reactive({ pageNum: 1, pageSize: 20, period: '', itemName: '' })
const summaryPeriodLabel = computed(() => inboundMode.value === 'month' ? '月份' : '日期')
const inboundAmountGap = computed(() => {
  const total = inboundSummary.value?.total
  return total ? Math.round((total.receiptAmount - total.taxExcludedAmount - total.taxAmount) * 100) / 100 : 0
})
const inboundAmountGapAlert = computed(() => Math.abs(inboundAmountGap.value) >= 0.01)

const form = reactive({
  itemName: '',
  kind: 'KITCHEN',
  kindName: '',
  spec: '',
  unit: '',
  quantity: 0,
  safetyQty: 0,
  precious: false,
  alertMobile: '',
  enabled: true,
  remark: '',
})

const rules: FormRules = {
  itemName: [{ required: true, message: '请输入名称', trigger: 'blur' }],
  kind: [{ required: true, message: '请选择种类', trigger: 'change' }],
  kindName: [{ validator: (_rule, value, done) => form.kind !== 'CUSTOM' || !!value?.trim() ? done() : done(new Error('请输入分类名称')), trigger: 'blur' }],
}

const needsApproval = computed(() => !!editingId.value && (editingOriginalPrecious.value || form.precious))

const inbound = reactive({ id: 0, itemName: '', qty: 1, remark: '' })
const txnVisible = ref(false)
const txnLoading = ref(false)
const txnItem = ref<InvItem | null>(null)
const txns = ref<StockTxn[]>([])
const txnTotal = ref(0)
const txnPage = reactive({ pageNum: 1, pageSize: 10 })

const changeVisible = ref(false)
const changeLoading = ref(false)
const changeItem = ref<InvItem | null>(null)
const changeLogs = ref<StockChangeLog[]>([])
const changeTotal = ref(0)
const changePage = reactive({ pageNum: 1, pageSize: 10 })

function isLow(row: InvItem) {
  return Number(row.quantity) < Number(row.safetyQty)
}

function rowClass({ row }: { row: InvItem }) {
  return isLow(row) ? 'is-low' : ''
}

async function load() {
  loading.value = true
  try {
    const page = await exportablePage(pageStocks, {
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      itemName: query.itemName.trim() || undefined,
      kind: query.kind || undefined,
      kindName: query.kind === 'CUSTOM' ? query.kindName.trim() || undefined : undefined,
      preciousFlag: query.precious === '' ? undefined : Number(query.precious),
      lowStock: query.lowStock || undefined,
    })
    rows.value = page.rows || []
    total.value = Number(page.total || 0)
  } finally {
    loading.value = false
  }
}

async function loadLedger() {
  ledgerLoading.value = true
  try {
    const page = await exportablePage(pageStockLedger, {
      pageNum: ledgerQuery.pageNum,
      pageSize: ledgerQuery.pageSize,
      period: ledgerQuery.period.trim() || undefined,
      itemName: ledgerQuery.itemName.trim() || undefined,
    })
    ledgerRows.value = page.rows || []
    ledgerTotal.value = Number(page.total || 0)
  } finally {
    ledgerLoading.value = false
  }
}

async function onViewChange(value: string | number | boolean | undefined) {
  if (value === 'ledger') await loadLedger()
  else if (value === 'inbound') {
    if (!inboundOptions.suppliers.length) await loadInboundOptions()
    await loadInboundView()
  }
  else await load()
}

function search() {
  query.pageNum = 1
  load()
}

function reset() {
  query.itemName = ''
  query.kind = ''
  query.kindName = ''
  query.precious = ''
  query.lowStock = false
  search()
}

function onPage(page: number) {
  query.pageNum = page
  load()
}

function onSize(size: number) {
  query.pageSize = size
  query.pageNum = 1
  load()
}

function ledgerSearch() {
  ledgerQuery.pageNum = 1
  loadLedger()
}

function ledgerReset() {
  ledgerQuery.period = ''
  ledgerQuery.itemName = ''
  ledgerSearch()
}

function onLedgerPage(page: number) {
  ledgerQuery.pageNum = page
  loadLedger()
}

function onLedgerSize(size: number) {
  ledgerQuery.pageSize = size
  ledgerQuery.pageNum = 1
  loadLedger()
}

function ledgerBreakdown(row: StockLedger) {
  return [
    { name: '上月结存', qty: row.openingQty, price: row.openingPrice, amount: row.openingAmount },
    { name: '本月购进', qty: row.purchaseQty, price: row.purchasePrice, amount: row.purchaseAmount },
    { name: '本月领出', qty: row.issueQty, price: row.issuePrice, amount: row.issueAmount },
    { name: '内部转入', qty: row.transferQty, price: row.transferPrice, amount: row.transferAmount },
    { name: '盘盈/盘亏', qty: row.profitLossQty, price: row.profitLossPrice, amount: row.profitLossAmount },
    { name: '本月结存', qty: row.closingQty, price: row.closingPrice, amount: row.closingAmount },
  ]
}

function inboundFilter() {
  return {
    beginDate: inboundQuery.beginDate || undefined,
    endDate: inboundQuery.endDate || undefined,
    supplierName: inboundQuery.supplierName || undefined,
    categoryName: inboundQuery.categoryName || undefined,
    keyword: inboundQuery.keyword.trim() || undefined,
  }
}

async function loadInboundOptions() {
  const options = await fetchStockInboundOptions()
  inboundOptions.suppliers = options.suppliers || []
  inboundOptions.categories = options.categories || []
  inboundOptions.taxRates = options.taxRates?.length ? options.taxRates : ['普票', '1%专票', '3%专票', '13%专票']
}

async function loadInboundRows() {
  inboundLoading.value = true
  try {
    const page = await exportablePage(pageStockInbounds, {
      ...inboundFilter(),
      pageNum: inboundQuery.pageNum,
      pageSize: inboundQuery.pageSize,
    })
    inboundRows.value = page.rows || []
    inboundTotal.value = Number(page.total || 0)
  } finally {
    inboundLoading.value = false
  }
}

async function loadInboundSummary(groupBy: 'day' | 'month') {
  summaryLoading.value = true
  try {
    inboundSummary.value = await summarizeStockInbounds(inboundFilter(), groupBy)
  } finally {
    summaryLoading.value = false
  }
}

async function loadInboundView() {
  if (inboundMode.value === 'detail') {
    await Promise.all([loadInboundRows(), loadInboundSummary('day')])
  } else {
    await loadInboundSummary(inboundMode.value)
  }
}

function inboundSearch() {
  inboundQuery.pageNum = 1
  void loadInboundView()
}

function inboundReset() {
  inboundQuery.beginDate = ''
  inboundQuery.endDate = ''
  inboundQuery.supplierName = ''
  inboundQuery.categoryName = ''
  inboundQuery.keyword = ''
  inboundQuery.pageNum = 1
  void loadInboundView()
}

function onInboundPage(page: number) {
  inboundQuery.pageNum = page
  void loadInboundRows()
}

function onInboundSize(size: number) {
  inboundQuery.pageSize = size
  inboundQuery.pageNum = 1
  void loadInboundRows()
}

function onInboundModeChange() {
  void loadInboundView()
}

function viewInboundPeriod(period: string) {
  if (inboundMode.value === 'month') {
    const [year, month] = period.split('-').map(Number)
    const lastDay = new Date(year, month, 0).getDate()
    inboundQuery.beginDate = `${period}-01`
    inboundQuery.endDate = `${period}-${String(lastDay).padStart(2, '0')}`
  } else {
    inboundQuery.beginDate = period
    inboundQuery.endDate = period
  }
  inboundQuery.pageNum = 1
  inboundMode.value = 'detail'
  void loadInboundView()
}

function openInboundEdit(row: StockInbound) {
  inboundEditSource.value = row
  Object.assign(inboundForm, {
    categoryName: row.categoryName || '',
    estimateLabel: row.estimateLabel || '',
    supplierName: row.supplierName || '',
    inboundDate: row.inboundDate || '',
    departmentName: row.departmentName || '',
    materialName: row.materialName || '',
    spec: row.spec || '',
    unit: row.unit || '',
    quantity: Number(row.quantity || 0),
    checker: row.checker || '',
    receiver: row.receiver || '',
    taxRate: row.taxRate || '',
    receiptUnitPrice: Number(row.receiptUnitPrice || 0),
    inboundNo: row.inboundNo || '',
    invoiceType: row.invoiceType || '',
    planNo: row.planNo || '',
    remark: row.remark || '',
  })
  inboundEditVisible.value = true
}

async function submitInboundEdit() {
  const row = inboundEditSource.value
  if (!row) return
  if (!inboundForm.supplierName?.trim() || !inboundForm.inboundDate || !inboundForm.materialName?.trim()
    || !inboundForm.unit?.trim() || !inboundForm.taxRate?.trim()) {
    ElMessage.warning('请填写供应商、日期、原料名称、单位和税率')
    return
  }
  if (!inboundForm.quantity || inboundForm.quantity <= 0) {
    ElMessage.warning('数量必须大于 0')
    return
  }
  if (inboundForm.receiptUnitPrice == null || inboundForm.receiptUnitPrice < 0) {
    ElMessage.warning('送货单单价不能为负')
    return
  }
  inboundSaving.value = true
  try {
    await updateStockInbound(row.id, {
      ...inboundForm,
      categoryName: inboundForm.categoryName?.trim() || '',
      estimateLabel: inboundForm.estimateLabel?.trim() || '',
      supplierName: inboundForm.supplierName.trim(),
      departmentName: inboundForm.departmentName?.trim() || '',
      materialName: inboundForm.materialName.trim(),
      spec: inboundForm.spec?.trim() || '',
      unit: inboundForm.unit.trim(),
      checker: inboundForm.checker?.trim() || '',
      receiver: inboundForm.receiver?.trim() || '',
      taxRate: inboundForm.taxRate.trim(),
      inboundDate: inboundForm.inboundDate,
      inboundNo: inboundForm.inboundNo?.trim() || '',
      invoiceType: inboundForm.invoiceType?.trim() || '',
      planNo: inboundForm.planNo?.trim() || '',
      remark: inboundForm.remark?.trim() || '',
    })
    ElMessage.success('已保存，修改已记入日志')
    inboundEditVisible.value = false
    await loadInboundView()
  } finally {
    inboundSaving.value = false
  }
}

async function openInboundLogs(row: StockInbound) {
  inboundLogItem.value = row
  inboundLogVisible.value = true
  inboundLogLoading.value = true
  try {
    inboundLogs.value = await fetchStockInboundLogs(row.id)
  } finally {
    inboundLogLoading.value = false
  }
}

async function onInboundImport(options: UploadRequestOptions) {
  importing.value = true
  try {
    const count = await importStockInbounds(options.file)
    ElMessage.success(`已导入 ${count} 条入库明细`)
    await loadInboundOptions()
    await loadInboundView()
  } finally {
    importing.value = false
  }
}

function fillForm(row?: InvItem) {
  form.itemName = row?.itemName || ''
  form.kind = row?.kind || 'KITCHEN'
  form.kindName = row?.kindName || ''
  form.spec = row?.spec || ''
  form.unit = row?.unit || ''
  form.quantity = Number(row?.quantity ?? 0)
  form.safetyQty = Number(row?.safetyQty ?? 0)
  form.precious = row?.preciousFlag === 1
  form.alertMobile = row?.alertMobile || ''
  form.enabled = row ? row.status !== 0 : true
  form.remark = row?.remark || ''
  changeReason.value = ''
  editingOriginalPrecious.value = row?.preciousFlag === 1
}

function openCreate() {
  editingId.value = null
  fillForm()
  editVisible.value = true
}

function openEdit(row: InvItem) {
  if (row.pendingApproval) return
  editingId.value = row.id
  fillForm(row)
  editVisible.value = true
}

function payload(): StockSave {
  const body: StockSave = {
    itemName: form.itemName.trim(),
    kind: form.kind,
    kindName: form.kind === 'CUSTOM' ? form.kindName.trim() : undefined,
    spec: form.spec.trim(),
    unit: form.unit.trim(),
    safetyQty: form.safetyQty ?? 0,
    preciousFlag: form.precious ? 1 : 0,
    alertMobile: form.alertMobile.trim(),
    status: form.enabled ? 1 : 0,
    remark: form.remark.trim(),
  }
  if (!editingId.value) body.quantity = form.quantity ?? 0
  else body.changeReason = changeReason.value.trim() || undefined
  return body
}

async function submit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    if (editingId.value) {
      const saved = await updateStock(editingId.value, payload())
      if (saved.pendingApproval) {
        ElMessage.success('修改已提交审批，管理员初审通过并终审后才生效')
      } else {
        ElMessage.success('已保存，修改已记入修改日志')
      }
    } else {
      await createStock(payload())
      ElMessage.success('已创建')
    }
    editVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

function openInbound(row: InvItem) {
  inbound.id = row.id
  inbound.itemName = row.itemName
  inbound.qty = 1
  inbound.remark = ''
  inVisible.value = true
}

async function submitInbound() {
  if (!inbound.qty || inbound.qty <= 0) {
    ElMessage.warning('入库数量必须大于 0')
    return
  }
  saving.value = true
  try {
    await inboundStock(inbound.id, { qty: inbound.qty, remark: inbound.remark.trim() || undefined })
    ElMessage.success('已入库')
    inVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function loadTxns() {
  if (!txnItem.value) return
  txnLoading.value = true
  try {
    const itemId = txnItem.value.id
    const page = await exportablePage(q => pageStockTxns(itemId, q), txnPage)
    txns.value = page.rows || []
    txnTotal.value = Number(page.total || 0)
  } finally {
    txnLoading.value = false
  }
}

function openTxns(row: InvItem) {
  txnItem.value = row
  txnPage.pageNum = 1
  txnVisible.value = true
  loadTxns()
}

function onTxnPage(page: number) {
  txnPage.pageNum = page
  loadTxns()
}

function changeStatusText(status: string) {
  if (status === 'APPLIED') return '已生效'
  if (status === 'PENDING') return '审批中'
  if (status === 'APPROVED') return '审批通过'
  if (status === 'REJECTED') return '已退回'
  return status || '—'
}

function changeTag(status: string): 'success' | 'danger' | 'warning' | 'info' {
  if (status === 'APPLIED' || status === 'APPROVED') return 'success'
  if (status === 'REJECTED') return 'danger'
  return 'warning'
}

async function loadChanges() {
  if (!changeItem.value) return
  changeLoading.value = true
  try {
    const page = await exportablePage(pageStockChanges, {
      itemId: changeItem.value.id,
      pageNum: changePage.pageNum,
      pageSize: changePage.pageSize,
    })
    changeLogs.value = page.rows || []
    changeTotal.value = Number(page.total || 0)
  } finally {
    changeLoading.value = false
  }
}

function openChangeLogs(row: InvItem) {
  changeItem.value = row
  changePage.pageNum = 1
  changeVisible.value = true
  loadChanges()
}

function onChangePage(page: number) {
  changePage.pageNum = page
  loadChanges()
}

async function markChangeCcRead(cc: ApprovalCc) {
  await readInventoryApprovalCc(cc.id)
  await loadChanges()
  ElMessage.success('已标记为已读')
}

async function onTemplate() {
  downloading.value = true
  try {
    await downloadStockTemplate()
  } finally {
    downloading.value = false
  }
}

async function onImport(options: UploadRequestOptions) {
  importing.value = true
  try {
    const count = await importStocks(options.file)
    ElMessage.success(`已导入 ${count} 条`)
    await load()
    await loadLedger()
  } finally {
    importing.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.view-tabs {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 16px;
  margin-bottom: 14px;
}
.view-explain {
  color: #667b90;
  font-size: 12px;
  line-height: 1.6;
}
.item-cell {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.gold {
  margin-right: 6px;
  color: #8a6230;
  border-color: #e4d3b0;
  background: #fbf6ee;
}
.quiet {
  margin-left: 8px;
  color: #667b90;
  font-size: 12px;
}
.in-name {
  margin: 0 0 12px;
  font-weight: 600;
}
.edit-alert {
  margin-bottom: 16px;
}
.ledger-expand {
  padding: 8px 16px 14px;
}
.ledger-expand-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 24px;
  margin-bottom: 10px;
  color: #516579;
  font-size: 13px;
}
.change-detail {
  padding: 8px 16px 12px;
}
.change-flow {
  margin-top: 8px;
}
.change-flow :deep(.steps) {
  margin-top: 4px;
}
.summary-cards {
  display: grid;
  grid-template-columns: repeat(4, minmax(150px, 1fr));
  gap: 12px;
  margin: 12px 0;
}
.summary-card {
  padding: 14px 16px;
  background: #fff;
  border: 1px solid #dce4ec;
  border-radius: 12px;
}
.summary-card span {
  display: block;
  color: #667b90;
  font-size: 12px;
}
.summary-card strong {
  display: block;
  margin-top: 6px;
  color: #243e58;
  font-size: 23px;
}
.summary-card small {
  margin-left: 4px;
  color: #667b90;
  font-size: 12px;
  font-weight: 400;
}
.inbound-gap {
  margin: 0 0 12px;
}
.inbound-modes {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  margin: 12px 0;
}
.inbound-source {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 24px;
  padding: 8px 16px 10px;
  color: #516579;
  font-size: 13px;
}
.inbound-form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  column-gap: 18px;
}
.inbound-edit-body {
  max-height: 72vh;
  padding-right: 4px;
  overflow-y: auto;
}
.inbound-form-grid .wide {
  grid-column: 1 / -1;
}
.inbound-form-grid :deep(.el-input-number) {
  width: 100%;
}
:deep(.is-low td) {
  background: #fbf6ee !important;
}
@media (max-width: 900px) {
  .view-tabs {
    align-items: flex-start;
    flex-direction: column;
  }
  .summary-cards {
    grid-template-columns: 1fr 1fr;
  }
  .inbound-form-grid {
    grid-template-columns: 1fr;
  }
}
@media (max-width: 550px) {
  .summary-cards {
    grid-template-columns: 1fr;
  }
}
</style>
