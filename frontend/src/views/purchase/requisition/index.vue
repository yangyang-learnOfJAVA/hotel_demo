<template>
  <div v-loading="loading && !data" class="kitchen">
    <div class="toolbar">
      <label class="date-control">
        业务日期
        <el-date-picker v-model="dateFilter" type="date" value-format="YYYY-MM-DD" :clearable="false" />
      </label>
      <span class="live">{{ live ? '实时同步' : '定时刷新' }} · {{ lastUpdatedText }}</span>
    </div>
    <div v-if="data?.collection && showCutoff" class="cutoff-bar" :class="{ late: cutoffPassed }">
      <div class="cutoff-copy">
        <span class="cutoff-state">{{ cutoffPassed ? '常规收集已截止' : '常规收集进行中' }}</span>
        <b>{{ dateFilter }} · {{ cutoffTime }} 截止（北京时间）</b>
        <small v-if="cutoffPassed">
          已过该业务日截止时间，新增或重提的食材将进入紧急审批：管理员初审 → 采购复核 → 抄送仓管。
        </small>
        <small v-else>
          到达截止时间后，新增或重提的食材自动进入紧急审批，不再走普通批量审核。
        </small>
      </div>
      <el-button v-if="isAdmin" @click="openCutoff">设置截止时间</el-button>
    </div>
    <template v-if="view === 'overview'">
      <div class="heading">
        <div>
          <p class="eyebrow">{{ dateFilter }} · 采购申报日</p>
          <h1>{{ account?.name || '申报工作台' }}</h1>
          <p>{{ overviewText }}</p>
        </div>
        <el-button v-if="isEmployee" type="primary" @click="openNew">新建申报</el-button>
        <el-button v-else-if="isAdmin" type="primary" @click="go('purchase-requisition-review')">
          集中审核 {{ pendingCount }}
        </el-button>
        <el-button v-else type="primary" @click="go('purchase-requisition-sheet')">查看采购总表</el-button>
      </div>
      <div class="summary">
        <button type="button" @click="go('purchase-requisition-sheet')">
          <span>当日申报</span>
          <strong>{{ dailyEntries.length }}<small>项</small></strong>
          <i>{{ isEmployee ? '查看本部门记录' : '查看申报总表' }}</i>
        </button>
        <button type="button" @click="openPending">
          <span>{{ isAdmin ? '等待审核' : '待审核' }}</span>
          <strong>{{ myPending }}<small>项</small></strong>
          <i>常规 {{ pendingCount }} · 紧急 {{ emergencyPendingCount }}</i>
        </button>
        <button type="button" @click="go(isEmployee ? 'purchase-requisition-losses' : 'purchase-requisition-trace')">
          <span>贵重食材</span>
          <strong>{{ preciousNames.size }}<small>种</small></strong>
          <i>{{ isEmployee ? '登记使用或报损' : '查看追溯' }}</i>
        </button>
        <button v-if="!isBuyer" type="button" class="alert" @click="go('purchase-requisition-losses')">
          <span>使用与报损记录</span>
          <strong>{{ visibleLosses.length }}<small>条</small></strong>
          <i>查看登记明细</i>
        </button>
      </div>
      <div class="split">
        <section class="panel">
          <div class="panel-head">
            <div>
              <h2>{{ isEmployee ? '本部门申报' : '申报动态' }}</h2>
              <p>{{ isEmployee ? `${department} · 同部门可查看` : '可按日期与部门查看' }}</p>
            </div>
            <el-button link type="primary" @click="go('purchase-requisition-sheet')">查看全部</el-button>
          </div>
          <article v-for="(item, index) in dailyEntries.slice(0, 6)" :key="item.id" class="row">
            <span class="num">{{ index + 1 }}</span>
            <div>
              <b>{{ item.itemName }} <i v-if="item.emergency" class="urgent">紧急</i> <i v-if="isPrecious(item.itemName)" class="precious">贵重</i></b>
              <small>{{ item.department }} · {{ item.person }} · {{ formatTime(item.submittedAt) }}</small>
            </div>
            <strong>{{ item.quantity }} {{ item.unit }}</strong>
            <span class="pill" :class="item.status">{{ statusText(item.status) }}</span>
          </article>
          <el-empty v-if="!dailyEntries.length" description="所选日期暂无申报记录">
            <el-button v-if="isEmployee" link type="primary" @click="openNew">创建第一项申报</el-button>
          </el-empty>
        </section>
        <section class="panel">
          <div class="panel-head">
            <div>
              <h2>需要处理</h2>
              <p>{{ isAdmin ? '审核与食材登记' : isEmployee ? '申报与食材登记' : '采购准备' }}</p>
            </div>
          </div>
          <button v-if="isAdmin" class="task" type="button" @click="go('purchase-requisition-review')">
            <b>{{ pendingCount }} 项常规待审核</b>
            <span>按当前日期集中通过或退回</span>
          </button>
          <button v-if="isEmployee && myReturned" class="task danger" type="button" @click="go('purchase-requisition-sheet')">
            <b>{{ myReturned }} 项退回待修改</b>
            <span>查看退回原因并重新提交</span>
          </button>
          <button v-if="isEmployee" class="task" type="button" @click="go('purchase-requisition-losses')">
            <b>贵重食材登记</b>
            <span>登记正常使用或报损，记录数量与用途</span>
          </button>
          <button v-if="emergencyPendingCount" class="task urgent-task" type="button" @click="openUrgentPending">
            <b>{{ isBuyer ? '紧急待复核' : '紧急审批中' }} {{ emergencyPendingCount }} 项</b>
            <span>查看截止后食材的审批节点、意见和抄送</span>
          </button>
          <button v-if="isBuyer" class="task" type="button" @click="go('purchase-requisition-sheet')">
            <b>{{ approvedCount }} 项审核通过</b>
            <span>查看当日采购清单并导出</span>
          </button>
          <button class="task" type="button" @click="go(isEmployee ? 'purchase-requisition-sheet' : 'purchase-requisition-trace')">
            <b>{{ isEmployee ? '查看本人部门的历史申报' : '贵重食材追溯链' }}</b>
            <span>{{ isEmployee ? '可切换日期查看' : '入库与正常使用由对应模块提供' }}</span>
          </button>
        </section>
      </div>
      <p class="note">部门数据依账号权限隔离，审核、修改和报损会在其他已登录窗口同步</p>
    </template>
    <template v-else-if="view === 'edit'">
      <el-empty v-if="!isEmployee" description="当前账号不能提交申报" />
      <template v-else>
        <div class="heading">
          <div>
            <el-button link type="primary" @click="go('purchase-requisition')">返回工作台</el-button>
            <p class="eyebrow">{{ department }} · {{ editingId ? '退回修改' : '新建申报' }}</p>
            <h1>{{ editingId ? '修改并重新提交' : '申报今天需要的食材' }}</h1>
            <p>搜索已有食材或直接输入新品名，确认类别、数量和单位后提交</p>
          </div>
        </div>
        <section v-if="cutoffPassed" class="emergency-panel">
          <div>
            <b>{{ editingId ? '本次重提将进入紧急审批' : '本次申报将进入紧急审批' }}</b>
            <p>已过 {{ cutoffTime }} 常规收集截止时间。提交后依次经过管理员初审、采购复核，终审通过后抄送仓管。</p>
          </div>
          <label>
            紧急原因（必填）
            <el-input v-model="emergencyReason" type="textarea" :rows="2" maxlength="500"
              placeholder="例如：临时接待加餐，现有备料不足" />
          </label>
        </section>
        <div class="split">
          <section class="panel pad">
            <div v-if="!editingId" class="natural">
              <span>自然语言快速整理</span>
              <el-input v-model="naturalText" :readonly="recording || localBusy" type="textarea" :rows="3" placeholder="例如：明天要 5 斤大鲈鱼，再要 3 斤小青菜" />
              <div class="actions">
                <el-button :disabled="recording || localBusy" @click="parseNatural">自动识别成申报项</el-button>
                <el-button type="primary" :disabled="recording" :loading="phase === 'processing' || phase === 'asking'" @click="toggleLocal">{{ label }}</el-button>
                <el-button :disabled="localBusy" @click="recording ? stopSpeech() : beginSpeech()">{{ recording ? '正在听写 · 点击停止' : '浏览器听写（备用）' }}</el-button>
                <small>本地录音最长 30 秒，停止后转写，请核对后再整理</small>
              </div>
              <p v-if="recognitionWarning" class="warn">{{ recognitionWarning }}</p>
            </div>
            <div class="picker">
              <h2>{{ editDraft ? '修改食材' : '添加食材' }}</h2>
              <p v-if="editDraft" class="warn">退回原因 · {{ latestReturnReason(editDraft) }}</p>
              <div class="grid">
                <label>食材名称
                  <el-autocomplete v-model="materialSearch" style="width:100%" clearable maxlength="128"
                    :fetch-suggestions="suggestMaterials" placeholder="搜索或直接输入新食材" @select="chooseMaterial">
                    <template #default="{ item }">{{ materialNameLabel(item.value) }} · {{ item.category }} · {{ item.unit }}</template>
                  </el-autocomplete>
                  <small v-if="abaloneGrade(materialSearch)">「{{ abaloneGrade(materialSearch) }}」是规格，请另填申购数量。</small>
                </label>
                <label>类别
                  <el-select v-model="selectedCategory" filterable allow-create default-first-option placeholder="选择或输入类别">
                    <el-option v-for="category in categories" :key="category" :label="category" :value="category" />
                  </el-select>
                </label>
                <label>申购数量
                  <el-input v-model="quantityInput" placeholder="例如 3 或 -2（减量）" />
                  <small v-if="quantityInput.trim() && !validRequisitionQuantity(quantity(quantityInput))" class="warn">请输入非零数量，最多 15 位整数和 3 位小数。</small>
                </label>
                <label>单位
                  <el-input v-model="unitInput" maxlength="32" placeholder="例如 斤、个、份" />
                </label>
                <label class="wide">备注（选填）
                  <el-input v-model="noteInput" type="textarea" maxlength="500" :rows="2" placeholder="品种、品牌或加工要求" />
                </label>
              </div>
              <el-button type="primary" :disabled="!selectedMaterial || !validRequisitionQuantity(quantity(quantityInput)) || submitting"
                @click="editDraft ? resubmitReturned() : addDraft()">{{ editDraft ? '修改并重新提交' : '加入申报清单' }}</el-button>
            </div>
            <div v-if="drafts.length" class="drafts">
              <div class="panel-head">
                <div>
                  <h2>待提交清单</h2>
                  <p>提交前再次检查物料、数量和备注</p>
                </div>
                <span>{{ drafts.length }} 项</span>
              </div>
              <article v-for="(draft, index) in drafts" :key="draft.id" class="draft">
                <span>{{ String(index + 1).padStart(2, '0') }}</span>
                <div>
                  <div v-if="draft.editing" class="draft-fields">
                    <el-input v-model="draft.material.itemName" aria-label="食材名称" maxlength="128" placeholder="品名" />
                    <el-input-number v-model="draft.quantity" aria-label="申购数量" :controls="false"  :precision="3" />
                    <el-input v-model="draft.material.unit" aria-label="单位" maxlength="32" placeholder="单位" />
                  </div>
                  <b v-else>{{ draft.material.itemName }}</b>
                  <small>{{ draft.material.category }} · {{ draft.quantity }} {{ draft.material.unit }}</small>
                  <small>备注：{{ draft.note || '—' }}</small>
                  <div v-if="needsNameConfirmation(draft.material.itemName, catalog, draft.confirmedName)" class="name-check">
                    <p>目录中未找到“{{ draft.material.itemName }}”，请核对品名。你是否想填写：</p>
                    <div class="name-options">
                      <el-button v-for="(candidate, candidateIndex) in materialSuggestions(draft.material.itemName, catalog)"
                        :key="candidateIndex" size="small" @click="correctDraft(draft, candidate)">
                        {{ materialNameLabel(candidate.itemName) }} · {{ candidate.category }}（保留 {{ draft.material.unit }}）
                      </el-button>
                      <el-button size="small" @click="draft.editing = true">手动修改</el-button>
                      <el-button size="small" @click="draft.confirmedName = draft.material.itemName">确认使用原品名</el-button>
                    </div>
                    <small>点选候选后更新品名和类别，数量和单位保持原值；新品名可核对后保留。</small>
                  </div>
                </div>
                <el-button link type="primary" @click="draft.editing = !draft.editing">{{ draft.editing ? '完成' : '修改' }}</el-button>
                <el-button link type="danger" @click="drafts.splice(index, 1)">移除</el-button>
              </article>
              <div class="submit-row">
                <span>提交账号：{{ account?.name }} · {{ department }} · {{ dateFilter }}</span>
                <el-button type="primary" :loading="submitting" @click="submitDrafts">确认提交 {{ drafts.length }} 项</el-button>
              </div>
            </div>
          </section>
          <aside class="panel pad aside">
            <h3>录入提示</h3>
            <p>点击食材名称可查看建议，选中后自动带出类别和单位</p>
            <p>没有匹配项时，直接填写名称、类别和单位即可</p>
            <p>快速整理支持「白菜两斤，三斤小青菜」</p>
            <b>{{ department }}</b>
            <p>账号 {{ account?.username }} 的申报会记录提交时间，退回后仅原申报人可修改</p>
          </aside>
        </div>
      </template>
    </template>
    <template v-else-if="view === 'review'">
      <el-empty v-if="!isAdmin" description="只有管理端可以审核" />
      <template v-else>
        <div class="heading">
          <div>
            <p class="eyebrow">{{ dateFilter }} · 集中审核</p>
            <h1>申报审核</h1>
            <p>每条待审核项目均可单独通过或退回，也可批量通过当前日期及部门筛选下全部待审核项目；退回原因会留在原申报记录里</p>
          </div>
          <el-button type="primary" :disabled="!reviewPending.length || actionBusy" @click="approveFiltered">
            批量通过 {{ reviewPending.length }} 项
          </el-button>
        </div>
        <div class="filters">
          <el-select v-model="departmentFilter" style="width: 180px">
            <el-option label="全部部门" value="全部部门" />
            <el-option v-for="dept in departments" :key="dept" :label="dept" :value="dept" />
          </el-select>
          <span>当前筛选：{{ reviewEntries.length }} 项；待通过 {{ reviewPending.length }} 项</span>
        </div>
        <ExportTable :data="reviewEntries" :export-name="`申报审核-${dateFilter}`" empty-text="当前日期和部门筛选下没有待处理申报">
        <el-table-column type="index" label="序号" width="70" />
          <el-table-column prop="category" label="类别" width="90" />
          <el-table-column label="原料名称" min-width="160">
            <template #default="{ row }">{{ row.itemName }} <i v-if="row.emergency" class="urgent">紧急</i> <i v-if="isPrecious(row.itemName)" class="precious">贵重</i></template>
          </el-table-column>
          <el-table-column prop="unit" label="单位" width="70" />
          <el-table-column prop="quantity" label="申购数量" width="100" />
          <el-table-column label="备注" min-width="140" show-overflow-tooltip>
            <template #default="{ row }">{{ row.note || '—' }}</template>
          </el-table-column>
          <el-table-column prop="department" label="部门" width="140" />
          <el-table-column prop="person" label="申报人" min-width="140" />
          <el-table-column label="提交时间" width="120">
            <template #default="{ row }">{{ formatTime(row.submittedAt) }}</template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }"><span class="pill" :class="row.status">{{ statusText(row.status) }}</span></template>
          </el-table-column>
          <el-table-column label="操作" width="140" fixed="right">
            <template #default="{ row }">
              <template v-if="row.status === 'pending'">
                <el-button link type="primary" :disabled="actionBusy" @click="approveOne(row)">通过</el-button>
                <el-button link type="danger" :disabled="actionBusy" @click="openReturn(row)">退回</el-button>
              </template>
              <span v-else class="muted">已通知</span>
            </template>
          </el-table-column>
        </ExportTable>
      </template>
    </template>
    <template v-else-if="view === 'sheet'">
      <div class="heading">
        <div>
          <p class="eyebrow">{{ dateFilter }} · {{ isEmployee ? department : '全店采购日报' }}</p>
          <h1>{{ isEmployee ? '我的部门申报' : '每日申报总表' }}</h1>
          <p>{{ isEmployee ? '查看本部门同事申报和审核状态，退回项目可修改后重新提交' : '按原料、申报人或类别筛选，导出仅包含筛选内已通过的申报' }}</p>
        </div>
        <el-button v-if="!isEmployee" type="primary" @click="exportWorkbook">导出已通过项（部门工作簿）</el-button>
        <el-button v-else type="primary" @click="openNew">新建申报</el-button>
      </div>
      <div class="filters sheet-filters">
        <el-input v-model="sheetQuery" clearable placeholder="搜索原料名称或申报人" style="width:230px" />
        <el-select v-model="sheetCategory" clearable filterable placeholder="全部类别" style="width:150px">
          <el-option v-for="c in sheetCategories" :key="c" :value="c" :label="c" />
        </el-select>
        <el-select v-model="statusFilter" style="width: 140px">
          <el-option label="全部状态" value="all" />
          <el-option label="待审核" value="pending" />
          <el-option label="已通过" value="approved" />
          <el-option label="需修改" value="returned" />
          <el-option label="紧急审批中" value="emergency_pending" />
        </el-select>
        <el-select v-if="!isEmployee" v-model="departmentFilter" style="width: 180px">
          <el-option label="全部部门" value="全部部门" />
          <el-option v-for="dept in departments" :key="dept" :label="dept" :value="dept" />
        </el-select>
        <el-button @click="resetFilters">重置筛选</el-button>
        <span>{{ dailyViewEntries.length }} 项</span>
      </div>
      <div class="banner">酒店餐饮原材料请配单 · {{ dateFilter }}</div>
      <section v-if="adjustedItems.length" class="panel pad">
        <b>已审核减量与采购净量</b>
        <p v-for="item in adjustedItems" :key="item.key">{{ item.department }} · {{ item.name }} · 减少 {{ item.reduction }} {{ item.unit }} · 净申购 {{ item.net }} {{ item.unit }}</p>
      </section>
      <div v-if="isEmployee" class="mobile-records">
        <article v-for="entry in dailyViewEntries" :key="entry.id" class="panel pad">
          <div class="panel-head">
            <b>{{ entry.itemName }} · {{ entry.quantity }} {{ entry.unit }}
              <i v-if="entry.emergency" class="urgent">紧急</i>
            </b>
            <span class="pill" :class="entry.status">{{ statusText(entry.status) }}</span>
          </div>
          <p>{{ entry.person }} · {{ formatTime(entry.submittedAt) }} · 结存 {{ balance(entry) }} {{ entry.unit }}</p>
          <p v-if="entry.note">{{ entry.note }}</p>
          <p v-if="entry.recvQty != null" class="receipt-line">{{ receiptText(entry) }}</p>
          <p v-if="canEdit(entry)" class="warn">退回原因 · {{ latestReturnReason(entry) }}</p>
          <el-button v-if="canEdit(entry)" type="primary" @click="startEdit(entry)">修改并重提</el-button>
        </article>
        <el-empty v-if="!dailyViewEntries.length" description="暂无符合条件的申报" />
      </div>
      <ExportTable :class="{ 'employee-table': isEmployee }" :data="dailyViewEntries"
        :export-name="`${isEmployee ? department + '-' : ''}申报总表-${dateFilter}`"
        empty-text="所选日期、部门或状态下没有申报记录">
        <el-table-column type="index" label="序号" width="70" />
        <el-table-column prop="category" label="类别" width="90" />
        <el-table-column label="原料名称" min-width="220">
          <template #default="{ row }">
            <div class="name-cell">
              <b>{{ row.itemName }}</b>
              <i v-if="row.emergency" class="urgent">紧急</i>
              <i v-if="isPrecious(row.itemName)" class="precious">贵重</i>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="结存" width="70"><template #default="{ row }">{{ balance(row) }}</template></el-table-column>
        <el-table-column prop="unit" label="单位" width="70" />
        <el-table-column prop="quantity" label="申购数量" width="100" />
        <el-table-column label="备注" min-width="120" show-overflow-tooltip>
          <template #default="{ row }">{{ row.note || '—' }}</template>
        </el-table-column>
        <el-table-column prop="person" label="申报人" min-width="140" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }"><span class="pill" :class="row.status">{{ statusText(row.status) }}</span></template>
        </el-table-column>
        <el-table-column label="实收单位" width="90">
          <template #default="{ row }">{{ row.recvUnit || '—' }}</template>
        </el-table-column>
        <el-table-column label="实收数量" width="90">
          <template #default="{ row }">{{ row.recvQty ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="单价" width="78">
          <template #default="{ row }">{{ row.unitPrice ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="金额" width="90">
          <template #default="{ row }">{{ row.amount ?? '—' }}</template>
        </el-table-column>
        <el-table-column v-if="isEmployee" label="退回原因" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ canEdit(row) ? (latestReturnReason(row) || '—') : '—' }}</template>
        </el-table-column>
        <el-table-column v-if="isEmployee" label="操作" width="120">
          <template #default="{ row }">
            <el-button v-if="canEdit(row)" link type="danger" @click="startEdit(row)">修改并重提</el-button>
          </template>
        </el-table-column>
      </ExportTable>
      <p class="note">申报记录 {{ dailyViewEntries.length }} 项；实收数据来自已确认送货单，未回填时显示“—”；盘点信息未导入</p>
    </template>
    <template v-else-if="view === 'losses'">
      <div class="heading">
        <div>
          <p class="eyebrow">{{ lossDateFilter }} · 按食材汇总登记记录</p>
          <h1>贵重食材登记</h1>
          <p>{{ isEmployee ? '登记本部门的正常使用和报损，管理端可查看记录' : '查看各部门正常使用与报损登记' }}</p>
        </div>
        <el-button v-if="isEmployee" type="primary" @click="lossDialog = true">登记使用或报损</el-button>
      </div>
      <div class="loss-filters">
        <el-date-picker v-model="lossDateFilter" type="date" value-format="YYYY-MM-DD" :clearable="false" />
        <el-select v-if="!isEmployee" v-model="lossDepartmentFilter" clearable placeholder="全部部门">
          <el-option v-for="item in departments" :key="item" :label="item" :value="item" />
        </el-select>
        <el-select v-model="lossTypeFilter" clearable placeholder="全部类型">
          <el-option label="正常使用" value="USAGE" />
          <el-option label="报损" value="LOSS" />
        </el-select>
        <el-input v-model="lossSearch" clearable placeholder="搜索食材、经办人或原因" />
      </div>
      <section class="panel">
        <ExportTable :data="groupedLosses" border stripe :export-name="`贵重食材登记-${lossDateFilter}`"
          empty-text="当前筛选下暂无贵重食材登记记录">
          <el-table-column prop="itemName" label="食材品名" min-width="150" />
          <el-table-column prop="departments" label="部门" min-width="130" />
          <el-table-column label="正常使用" min-width="130"><template #default="{ row }">{{ row.usage || '—' }}</template></el-table-column>
          <el-table-column label="报损" min-width="130"><template #default="{ row }">{{ row.loss || '—' }}</template></el-table-column>
          <el-table-column prop="recordCount" label="记录数" width="90" />
          <el-table-column label="最近登记" min-width="150"><template #default="{ row }">{{ formatTime(row.latest.createdAt) }}</template></el-table-column>
          <el-table-column label="经办人 / 用途或原因" min-width="220"><template #default="{ row }">{{ row.latest.person }} · {{ row.latest.reason }}</template></el-table-column>
        </ExportTable>
      </section>
    </template>
    <template v-else-if="view === 'trace'">
      <el-empty v-if="isEmployee" description="贵重食材追溯供管理和采购查看" />
      <PreciousTrace v-else-if="isAdmin || isBuyer" :date="dateFilter" :revision="data?.updatedAt" />
    </template>
    <el-dialog v-model="returnOpen" title="退回这项申报" width="min(480px, 94vw)">
      <p v-if="returnTarget" class="dialog-context">{{ returnTarget.department }} · {{ returnTarget.person }} · {{ returnTarget.itemName }} · {{ returnTarget.quantity }} {{ returnTarget.unit }}</p>
      <el-input v-model="returnReason" type="textarea" :rows="4" placeholder="写清楚要修改的内容；员工会在记录中看到此原因" />
      <template #footer>
        <el-button @click="returnOpen = false">取消</el-button>
        <el-button type="danger" :disabled="!returnReason.trim() || actionBusy" @click="confirmReturn">退回并通知申报人</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="lossDialog" title="贵重食材登记" width="min(480px, 94vw)">
      <p class="dialog-context">记录员工身份、部门、时间、数量和原因</p>
      <el-form label-position="top">
        <el-form-item label="登记类型">
          <el-radio-group v-model="lossForm.recordType">
            <el-radio-button value="USAGE">正常使用</el-radio-button>
            <el-radio-button value="LOSS">报损</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="品名">
          <el-select v-model="lossForm.itemName" filterable placeholder="请选择食材品名" @change="chooseRegistrationName">
            <el-option v-for="item in preciousOptions" :key="item.value" :label="item.name" :value="item.value" />
          </el-select>
        </el-form-item>
        <div class="grid">
          <el-form-item label="数量">
            <el-input v-model="lossForm.quantity" type="number" placeholder="数量" />
          </el-form-item>
          <el-form-item label="单位">
            <el-input v-model="lossForm.unit" placeholder="kg、斤、只" />
          </el-form-item>
        </div>
        <el-form-item :label="lossForm.recordType === 'USAGE' ? '使用用途' : '报损原因'">
          <el-input v-model="lossForm.reason" type="textarea" :rows="3" :placeholder="lossForm.recordType === 'USAGE' ? '例如 晚餐冷盘备餐' : '例如 切配修整损耗'" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="lossDialog = false">取消</el-button>
        <el-button type="primary" :disabled="!canSubmitLoss || actionBusy" @click="submitLoss">提交登记</el-button>
      </template>
    </el-dialog>
    <el-dialog v-model="cutoffDialog" title="设置每日常规收集截止时间" width="min(440px, 94vw)">
      <p class="dialog-context">按北京时间（Asia/Shanghai）判断。到达所设时间后，对应业务日新增或重提的食材将进入紧急审批，不再走普通批量审核。</p>
      <div class="cutoff-editor">
        <el-time-picker v-model="cutoffDraft" value-format="HH:mm" format="HH:mm" :clearable="false" placeholder="选择截止时间" />
        <span>当前：{{ cutoffTime }} · 最近修改：{{ cutoffUpdatedText }}</span>
      </div>
      <template #footer>
        <el-button @click="cutoffDialog = false">取消</el-button>
        <el-button type="primary" :loading="cutoffSaving" :disabled="!cutoffDraft" @click="saveCutoff">保存截止时间</el-button>
      </template>
    </el-dialog>
  </div>
</template>
<script setup lang="ts">
import ExportTable from '@/components/ExportTable.vue'
import { subscribeKitchen } from '@/api/kitchenEvents' 
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  approveKitchen,
  fetchKitchenBoard,
  fetchKitchenCatalog,
  resubmitKitchen,
  returnKitchen,
  submitKitchen,
  submitKitchenLoss,
  updateKitchenCutoff,
  type CatalogItem,
  type KitchenBoard,
  type KitchenRequisition,
  type KitchenStatus,
} from '@/api/purchase'
import { formatQty } from '@/utils/format'
import { quantity, parseOrder, validRequisitionQuantity } from '@/utils/quantity'
import { materialSuggestions, needsNameConfirmation } from '@/utils/materialMatch'
import PreciousTrace from './PreciousTrace.vue'
import { useLocalSpeech } from '@/utils/localSpeech'
import { useSpeech } from '@/utils/speech'
type Material = Pick<CatalogItem, 'itemName' | 'category' | 'unit'>
type Draft = { editing?: boolean; confirmedName?: string; id: string; material: Material; quantity: number; note: string }
const route = useRoute()
const router = useRouter()
const data = ref<KitchenBoard | null>(null)
const loading = ref(false)
const initialDate = route.query.date
const dateFilter = ref(typeof initialDate === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(initialDate) ? initialDate : localDate())
const departmentFilter = ref('全部部门')
const statusFilter = ref<'all' | KitchenStatus>(route.query.status === 'emergency_pending' ? 'emergency_pending' : 'all')
const catalog = ref<CatalogItem[]>([])
const unitInput = ref('斤')
const sheetQuery = ref('')
const sheetCategory = ref('')
const selectedCategory = ref('其他')
const materialSearch = ref('')
const quantityInput = ref('')
const noteInput = ref('')
const naturalText = ref('')
const recognitionWarning = ref('')
const drafts = ref<Draft[]>([])
const editingId = ref('')
const editDraft = ref<KitchenRequisition | null>(null)
const submitting = ref(false)
const actionBusy = ref(false)
const returnOpen = ref(false)
const returnTarget = ref<KitchenRequisition | null>(null)
const returnReason = ref('')
const lossDialog = ref(false)
const lossForm = reactive({ recordType: 'USAGE' as 'USAGE' | 'LOSS', itemName: '', quantity: '', unit: 'kg', reason: '' })
const preciousOptions = computed(() => (data.value?.preciousItems ?? []).map(value => ({
  value,
  name: value.replace(/^\d+(?:\.\d+)?\s*头\s*(鲍鱼)$/, '$1'),
})))
const preciousNames = computed(() => new Set(preciousOptions.value.map(item => item.name)))
const lossDateFilter = ref(localDate())
const lossDepartmentFilter = ref('')
const lossTypeFilter = ref('')
const lossSearch = ref('')
function chooseRegistrationName() { lossForm.unit = lossForm.itemName.includes('鲍鱼') ? '个' : '公斤' }
const emergencyReason = ref('')
const cutoffDialog = ref(false)
const cutoffDraft = ref('')
const cutoffSaving = ref(false)
const clockTick = ref(Date.now())
const boardReceivedAt = ref(Date.now())
const live = ref(false)
let unsubscribe: (() => void) | undefined
let clockTimer: number | undefined
let queued = false
let polling = false
const view = computed(() => (route.meta.view as string) || 'overview')
const showCutoff = computed(() => ['overview', 'edit', 'review', 'sheet'].includes(view.value))
const account = computed(() => data.value?.currentAccount ?? null)
const isEmployee = computed(() => account.value?.role === 'employee')
const isAdmin = computed(() => account.value?.role === 'admin')
const isBuyer = computed(() => account.value?.role === 'buyer')
const department = computed(() => account.value?.department ?? '')
const departments = computed(() => data.value?.departments ?? [])
const cutoffTime = computed(() => data.value?.collection?.cutoffTime || '16:00')
const cutoffPassed = computed(() => {
  const serverNow = data.value?.collection?.serverNow
  if (!serverNow) return false
  const serverAtFetch = Date.parse(`${serverNow}+08:00`)
  const cutoffAt = Date.parse(`${dateFilter.value}T${cutoffTime.value}:00+08:00`)
  return serverAtFetch + Math.max(0, clockTick.value - boardReceivedAt.value) >= cutoffAt
})
const cutoffUpdatedText = computed(() => {
  const collection = data.value?.collection
  if (!collection?.updatedAt) return '未记录'
  return `${collection.updatedBy || '管理员'} · ${formatTime(collection.updatedAt)}`
})
const categories = computed(() => [...new Set([...(data.value?.categories ?? []), '其他'])])
const selectedMaterial = computed(() => {
  const itemName = materialSearch.value.trim()
  const category = selectedCategory.value.trim()
  const unit = unitInput.value.trim()
  return itemName && category && unit ? { itemName, category, unit } : null
})
function abaloneGrade(name: string) {
  return name.normalize('NFKC').trim().match(/^(\d+头)鲍鱼$/)?.[1]
}
function materialNameLabel(name: string) {
  const grade = abaloneGrade(name)
  return grade ? `鲍鱼（${grade}规格）` : name
}
function suggestMaterials(query: string, done: (items: object[]) => void) {
  const matches = query.trim() ? materialSuggestions(query, catalog.value, 60) : catalog.value.slice(0, 60)
  done(matches.map(m => ({ ...m, value: m.itemName })))
}
function chooseMaterial(item: Record<string, any>) {
  selectedCategory.value = item.category
  unitInput.value = item.unit
}
function balance(item: KitchenRequisition) {
  return Array.from(item.department + item.itemName + item.unit).reduce((n, c) => (n * 31 + c.charCodeAt(0)) % 16, 0)
}
function receiptText(item: KitchenRequisition) {
  if (item.recvQty == null) return ''
  const state = Number(item.recvQty) > Number(item.quantity) ? '超收'
    : Number(item.recvQty) < Number(item.quantity) ? '部分到货' : '已到齐'
  const money = [item.unitPrice != null ? `单价 ${item.unitPrice}` : '', item.amount != null ? `金额 ${item.amount}` : '']
    .filter(Boolean).join(' · ')
  return `实收 ${item.recvQty} ${item.recvUnit || item.unit}${money ? ' · ' + money : ''} · ${state}`
}
function resetFilters() {
  sheetQuery.value = ''
  sheetCategory.value = ''
  departmentFilter.value = '全部部门'
  statusFilter.value = 'all'
}
const visibleEntries = computed(() => data.value?.requisitions ?? [])
const dailyEntries = computed(() => visibleEntries.value.filter((item) => item.date === dateFilter.value))
const sheetCategories = computed(() => [...new Set(dailyEntries.value.map(item => item.category))])
const dailyViewEntries = computed(() => dailyEntries.value.filter(item =>
  (isEmployee.value || departmentFilter.value === '全部部门' || item.department === departmentFilter.value) &&
  (statusFilter.value === 'all' || item.status === statusFilter.value) &&
  (!sheetCategory.value || item.category === sheetCategory.value) &&
  [item.itemName, item.person].some(value => value.toLowerCase().includes(sheetQuery.value.trim().toLowerCase()))
).sort(byTime))
const adjustedItems = computed(() => {
  const grouped = new Map<string, { key: string; department: string; name: string; unit: string; net: number; reduction: number }>()
  for (const row of dailyViewEntries.value) {
    if (row.status !== 'approved') continue
    const key = JSON.stringify([row.department, row.itemName, row.unit])
    const group = grouped.get(key) ?? { key, department: row.department, name: row.itemName, unit: row.unit, net: 0, reduction: 0 }
    const quantityInThousandths = Math.round(row.quantity * 1000)
    group.net += quantityInThousandths
    if (quantityInThousandths < 0) group.reduction -= quantityInThousandths
    grouped.set(key, group)
  }
  return [...grouped.values()].filter(group => group.reduction > 0)
    .map(group => ({ ...group, net: group.net / 1000, reduction: group.reduction / 1000 }))
})
const reviewEntries = computed(() => dailyEntries.value.filter((item) => item.status !== 'approved'
  && item.status !== 'emergency_pending'
  && (departmentFilter.value === '全部部门' || item.department === departmentFilter.value)).sort(byTime))
const reviewPending = computed(() => reviewEntries.value.filter((item) => item.status === 'pending'))
const pendingCount = computed(() => dailyEntries.value.filter((item) => item.status === 'pending').length)
const approvedCount = computed(() => dailyEntries.value.filter((item) => item.status === 'approved').length)
const myPending = computed(() => pendingCount.value + emergencyPendingCount.value)
const myReturned = computed(() => dailyEntries.value.filter((item) => item.status === 'returned').length)
const emergencyPendingCount = computed(() => data.value?.urgentPendingByDate?.[dateFilter.value] ?? 0)
function openUrgentPending() {
  if (isEmployee.value) {
    void router.push({ name: 'purchase-requisition-sheet', query: { date: dateFilter.value, status: 'emergency_pending' } })
  } else {
    void router.push({ name: 'purchase-requisition-emergency', query: { date: dateFilter.value } })
  }
}
function openPending() {
  if (isBuyer.value || (!pendingCount.value && emergencyPendingCount.value)) {
    openUrgentPending()
  } else if (isAdmin.value) {
    go('purchase-requisition-review')
  } else {
    go('purchase-requisition-sheet')
  }
}
watch(() => [view.value, route.query.date, route.query.status], () => {
  if (view.value !== 'sheet') return
  const date = route.query.date
  if (typeof date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(date)) dateFilter.value = date
  if (route.query.status === 'emergency_pending') void nextTick(() => { statusFilter.value = 'emergency_pending' })
}, { immediate: false })
const visibleLosses = computed(() => (data.value?.losses ?? []).filter((loss) =>
  loss.createdAt.slice(0, 10) === lossDateFilter.value &&
  (!isEmployee.value || loss.department === department.value) &&
  (!lossDepartmentFilter.value || loss.department === lossDepartmentFilter.value) &&
  (!lossTypeFilter.value || loss.recordType === lossTypeFilter.value) &&
  [loss.itemName, loss.person, loss.reason, loss.department].some(value => value.toLowerCase().includes(lossSearch.value.trim().toLowerCase()))
))
const groupedLosses = computed(() => {
  const groups = new Map<string, { itemName: string; departments: string; usage: string; loss: string; recordCount: number; latest: (typeof visibleLosses.value)[number] }>()
  const sums = new Map<string, Map<string, number>>()
  for (const row of [...visibleLosses.value].sort((a, b) => b.createdAt.localeCompare(a.createdAt))) {
    const group = groups.get(row.itemName) ?? { itemName: row.itemName, departments: '', usage: '', loss: '', recordCount: 0, latest: row }
    group.recordCount++
    const departments = new Set(group.departments ? group.departments.split('、') : [])
    departments.add(row.department)
    group.departments = [...departments].join('、')
    const totals = sums.get(row.itemName) ?? new Map<string, number>()
    const key = `${row.recordType}\u0000${row.unit}`
    totals.set(key, (totals.get(key) ?? 0) + Number(row.quantity))
    sums.set(row.itemName, totals)
    groups.set(row.itemName, group)
  }
  for (const [name, group] of groups) {
    const totals = [...(sums.get(name) ?? new Map()).entries()]
    group.usage = totals.filter(([key]) => key.startsWith('USAGE\u0000')).map(([key, value]) => `${formatQty(value)} ${key.split('\u0000')[1]}`).join(' / ')
    group.loss = totals.filter(([key]) => key.startsWith('LOSS\u0000')).map(([key, value]) => `${formatQty(value)} ${key.split('\u0000')[1]}`).join(' / ')
  }
  return [...groups.values()]
})
const overviewText = computed(() => isAdmin.value ? '全店申报集中展示，批量通过当前筛选内的正常项目，异常项目单独退回' : isBuyer.value ? '查看已审核项目，按日期导出各部门采购申报' : '填写本部门申报，跟进审核结果，也可以登记贵重食材使用和报损')
const lastUpdatedText = computed(() => data.value ? `数据更新于 ${formatTime(data.value.updatedAt)}` : '正在连接')
const canSubmitLoss = computed(() => !!lossForm.itemName && Number(lossForm.quantity) > 0 && !!lossForm.unit.trim() && !!lossForm.reason.trim())
function localDate() {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Hong_Kong', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date())
}
function byTime(a: KitchenRequisition, b: KitchenRequisition) {
  return a.submittedAt.localeCompare(b.submittedAt)
}
function formatTime(value?: string) {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value.replace('T', ' ').slice(0, 16)
  return new Intl.DateTimeFormat('zh-HK', { timeZone: 'Asia/Hong_Kong', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false }).format(date)
}
function statusText(status: KitchenStatus) {
  if (status === 'approved') return '已通过'
  if (status === 'returned') return '需修改'
  if (status === 'emergency_pending') return '紧急审批中'
  return '待审核'
}
function isPrecious(name: string) {
  return data.value?.preciousItems.includes(name) ?? false
}
function latestReturnReason(item: KitchenRequisition) {
  return [...item.history].reverse().find((action) => action.action.includes('退回'))?.reason || ''
}
function canEdit(item: KitchenRequisition) {
  return isEmployee.value && item.status === 'returned' && item.accountId === account.value?.id
}
function go(name: string) {
  router.push({ name })
}
function shiftDate(value: string, days: number) {
  const businessDate = new Date(`${value}T00:00:00Z`)
  businessDate.setUTCDate(businessDate.getUTCDate() + days)
  return businessDate.toISOString().slice(0, 10)
}
async function refresh(silent = false) {
  if (polling) { queued = true; return }
  polling = true
  if (!silent) loading.value = true
  try {
    const board = await fetchKitchenBoard(silent ? data.value?.updatedAt : undefined)
    if (!board) return
    if (silent && data.value?.updatedAt === board.updatedAt) return
    if (silent && data.value && board.role === 'employee') {
      const prior = new Map(data.value.requisitions.map(item => [item.id, item.status]))
      const updates = board.requisitions.filter(item => item.accountId === board.currentAccount.id &&
        ['pending', 'emergency_pending'].includes(prior.get(item.id) ?? '') && ['approved', 'returned'].includes(item.status))
      if (updates.length) ElMessage.info(`有 ${updates.length} 项申报已处理，请查看申报记录`)
    }
    if (silent && data.value && board.role === 'admin' && board.losses.filter(item => item.recordType === 'LOSS').length > data.value.losses.filter(item => item.recordType === 'LOSS').length) {
      ElMessage.warning('收到新的贵重食材报损，请查看使用与报损记录')
    }
    data.value = board
    boardReceivedAt.value = Date.now()
    clockTick.value = boardReceivedAt.value
  } catch {
    /* 拦截器已提示 */
  } finally {
    polling = false
    if (queued) { queued = false; void refresh(true) }
    loading.value = false
  }
}
async function loadCatalog() {
  if (!isEmployee.value || !department.value) return
  const loaded: CatalogItem[] = []
  let offset = 0
  let total = Number.POSITIVE_INFINITY
  while (offset < total) {
    const result = await fetchKitchenCatalog({ department: department.value, offset, limit: 1000 })
    loaded.push(...result.items)
    total = result.total
    offset += result.items.length
    if (!result.items.length) break
  }
  catalog.value = loaded
}
function resetEditor() {
  drafts.value = []
  editingId.value = ''
  editDraft.value = null
  selectedCategory.value = '其他'
  unitInput.value = '斤'
  materialSearch.value = ''
  quantityInput.value = ''
  noteInput.value = ''
  naturalText.value = ''
  recognitionWarning.value = ''
  emergencyReason.value = ''
}
function openNew() {
  resetEditor()
  router.push({ name: 'purchase-requisition-edit' })
}
let draftSequence = 0
function correctDraft(draft: Draft, material: Material) {
  draft.material = { ...draft.material, itemName: material.itemName, category: material.category }
  draft.confirmedName = material.itemName
  draft.editing = false
}
function addDraft() {
  if (!selectedMaterial.value || !validRequisitionQuantity(quantity(quantityInput.value))) return
  drafts.value.push({ id: String(++draftSequence), material: selectedMaterial.value, quantity: quantity(quantityInput.value), note: noteInput.value.trim() })
  unitInput.value = '斤'
  selectedCategory.value = '其他'
  quantityInput.value = ''
  noteInput.value = ''
  materialSearch.value = ''
}
function parseNatural() {
  const { items, failures, corrections } = parseOrder(naturalText.value)
  const results: Draft[] = []
  for (const parsed of items) {
    const match = catalog.value.find(m => m.itemName === parsed.itemName && m.unit === parsed.unit)
    const material = { itemName: parsed.itemName, unit: parsed.unit, category: match?.category ?? (selectedCategory.value || '其他') }
    results.push({ id: String(++draftSequence), material, quantity: parsed.quantity, note: '' })
  }
  recognitionWarning.value = [
    corrections.length ? '已按重量纠正 ' + corrections.join('、') + '，请核对清单' : '',
    failures.length ? '未加入清单，请分行核对品名、数量和单位：' + failures.join('、') : '',
    failures.some(text => /[0-9零〇一二两三四五六七八九十百千]+头鲍鱼/.test(text))
      ? '鲍鱼规格和申购数量请分别填写，例如“10头鲍鱼 6 个”或“鲍鱼 10 个”' : '',
  ].filter(Boolean).join(' · ')
  if (!results.length) return ElMessage.warning(failures.length ? '请核对输入框内的内容' : '请先输入申报内容')
  const dateHint = naturalText.value.match(/后天|明天/)
  if (dateHint) dateFilter.value = shiftDate(localDate(), dateHint[0] === '后天' ? 2 : 1)
  drafts.value.push(...results)
  naturalText.value = failures.join('，')
  ElMessage.success('已整理 ' + results.length + ' 项，请核对后提交')
}

const { phase, busy: localBusy, label, toggleLocal, disposeLocal } = useLocalSpeech(text => {
  naturalText.value = [naturalText.value, text.replace(/。/g, '，').replace(/，$/, '')].filter(Boolean).join('，')
}, message => { recognitionWarning.value = message })
let prefix = ''
const { recording, startSpeech, stopSpeech, dispose } = useSpeech(value => {
  if (!value) prefix = naturalText.value
  else naturalText.value = [prefix, value.replace(/。/g, '，')].filter(Boolean).join('，')
}, message => { recognitionWarning.value = message })
function beginSpeech() {
  prefix = naturalText.value
  recognitionWarning.value = ''
  startSpeech()
}

async function submitDrafts() {
  if (!drafts.value.length) return
  if (localBusy.value || recording.value) return ElMessage.warning('请先停止听写')
  if (naturalText.value.trim()) {
    const proceed = await ElMessageBox.confirm('输入框中还有未加入清单的内容，继续将只提交清单中的项目', '核对申报', {
      confirmButtonText: '只提交清单', cancelButtonText: '返回核对',
    }).catch(() => false)
    if (!proceed) return
  }
  if (drafts.value.some(d => !d.material.itemName.trim() || !d.material.unit.trim() || !validRequisitionQuantity(d.quantity))) {
    return ElMessage.warning('请补全清单中的品名、数量和单位')
  }
  const unchecked = drafts.value.find(d => needsNameConfirmation(d.material.itemName, catalog.value, d.confirmedName))
  if (unchecked) return ElMessage.warning(`请先核对“${unchecked.material.itemName}”：选择候选、手动修改或确认使用原品名`)
  const urgent = cutoffPassed.value
  const urgentReason = emergencyReason.value.trim()
  if (urgent && !urgentReason) return ElMessage.warning('已过常规收集截止时间，请填写紧急原因')
  submitting.value = true
  try {
    await submitKitchen(dateFilter.value, drafts.value.map((draft) => ({
      category: draft.material.category,
      itemName: draft.material.itemName,
      unit: draft.material.unit,
      quantity: draft.quantity,
      note: draft.note,
    })), urgent ? urgentReason : undefined)
    const amount = drafts.value.length
    resetEditor()
    if (urgent) {
      ElMessage.success(`已提交 ${amount} 项，进入紧急审批：管理员初审 → 采购复核`)
      router.push({ name: 'purchase-requisition-emergency' })
    } else {
      ElMessage.success(`已提交 ${amount} 项，管理端会看到待审核记录`)
      router.push({ name: 'purchase-requisition-sheet' })
      void refresh()
    }
  } catch {
    /* 拦截器已提示 */
  } finally {
    submitting.value = false
  }
}
function startEdit(item: KitchenRequisition) {
  router.push({ name: 'purchase-requisition-edit', query: { id: item.id } })
}
const missingEdit = ref('')
function applyEdit(id: string) {
  if (!data.value) return
  const item = data.value.requisitions.find((row) => row.id === id)
  if (!item) {
    if (missingEdit.value !== id) {
      missingEdit.value = id
      ElMessage.error('没有找到这条退回申报')
    }
    return
  }
  editingId.value = item.id
  editDraft.value = item
  dateFilter.value = item.date
  selectedCategory.value = item.category
  materialSearch.value = item.itemName
  unitInput.value = item.unit
  quantityInput.value = String(item.quantity)
  noteInput.value = item.note
}
async function resubmitReturned() {
  if (!editDraft.value || !selectedMaterial.value || !validRequisitionQuantity(quantity(quantityInput.value))) return
  const urgent = cutoffPassed.value
  const urgentReason = emergencyReason.value.trim()
  if (urgent && !urgentReason) return ElMessage.warning('已过常规收集截止时间，请填写紧急原因')
  submitting.value = true
  try {
    data.value = await resubmitKitchen({
      id: editDraft.value.id,
      category: selectedMaterial.value.category,
      itemName: selectedMaterial.value.itemName,
      unit: selectedMaterial.value.unit,
      quantity: quantity(quantityInput.value),
      note: noteInput.value,
      emergencyReason: urgent ? urgentReason : undefined,
    })
    resetEditor()
    if (urgent) {
      ElMessage.success('修改已重新提交，进入紧急审批')
      router.push({ name: 'purchase-requisition-emergency' })
    } else {
      ElMessage.success('修改已重新提交，退回原因和修改记录已保留')
      router.push({ name: 'purchase-requisition-sheet' })
    }
  } catch {
    /* 拦截器已提示 */
  } finally {
    submitting.value = false
  }
}
async function approveFiltered() {
  if (actionBusy.value || !reviewPending.value.length) return
  const targets = reviewPending.value.map((item) => item.id)
  await approveTargets(targets)
}
async function approveOne(item: KitchenRequisition) {
  if (actionBusy.value || item.status !== 'pending') return
  await approveTargets([item.id], item)
}
async function approveTargets(targets: string[], item?: KitchenRequisition) {
  const title = item ? '通过申报' : '批量通过'
  const message = item
    ? `确认通过“${item.itemName}”的申报？\n${item.department} · ${item.person} · ${item.quantity} ${item.unit}`
    : `确认批量通过 ${targets.length} 项？\n范围：${dateFilter.value} · ${departmentFilter.value}`
  try {
    await ElMessageBox.confirm(message, title, {
      type: 'warning',
      confirmButtonText: '通过',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  actionBusy.value = true
  try {
    data.value = await approveKitchen(targets)
    ElMessage.success(item ? `已通过“${item.itemName}”的申报` : `已批量通过 ${targets.length} 项`)
  } catch {
    /* 拦截器已提示 */
  } finally {
    actionBusy.value = false
  }
}
function openReturn(item: KitchenRequisition) {
  returnTarget.value = item
  returnReason.value = ''
  returnOpen.value = true
}
async function confirmReturn() {
  if (!returnTarget.value || !returnReason.value.trim()) return
  actionBusy.value = true
  try {
    const person = returnTarget.value.person
    data.value = await returnKitchen(returnTarget.value.id, returnReason.value.trim())
    ElMessage.success(`已退回并通知 ${person}`)
    returnOpen.value = false
    returnTarget.value = null
  } catch {
    /* 拦截器已提示 */
  } finally {
    actionBusy.value = false
  }
}
async function submitLoss() {
  actionBusy.value = true
  try {
    data.value = await submitKitchenLoss({
      recordType: lossForm.recordType,
      itemName: lossForm.itemName,
      quantity: Number(lossForm.quantity),
      unit: lossForm.unit.trim(),
      reason: lossForm.reason.trim(),
    })
    lossDialog.value = false
    Object.assign(lossForm, { recordType: 'USAGE', itemName: '', quantity: '', unit: 'kg', reason: '' })
    ElMessage.success('贵重食材已登记')
    router.push({ name: 'purchase-requisition-losses' })
  } catch {
    /* 拦截器已提示 */
  } finally {
    actionBusy.value = false
  }
}
function openCutoff() {
  cutoffDraft.value = cutoffTime.value
  cutoffDialog.value = true
}
async function saveCutoff() {
  if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(cutoffDraft.value)) return ElMessage.warning('请选择有效的截止时间')
  cutoffSaving.value = true
  try {
    data.value = await updateKitchenCutoff(cutoffDraft.value)
    boardReceivedAt.value = Date.now()
    clockTick.value = boardReceivedAt.value
    cutoffDialog.value = false
    ElMessage.success(`常规收集截止时间已设为 ${cutoffDraft.value}`)
  } catch {
    /* 拦截器已提示 */
  } finally {
    cutoffSaving.value = false
  }
}
function exportWorkbook() {
  const sheetNames: Record<string, string> = {
    热厨: '热厨①',
    员工餐: '员工餐②',
    冷菜: '冷菜③',
    蒸箱: '蒸箱④',
    试菜: '试菜⑤',
    点心: '点心⑦',
    '外卖（度假小厨）': '外卖（度假小厨）⑥',
    西厨房: '西厨房⑧',
  }
  const headers = ['序号', '类别', '原料名称', '结存（模拟）', '单位', '申购数量', '备注', '申报人', '实收单位', '实收数量', '单价', '金额']
  const eligible = dailyViewEntries.value.filter((item) => item.status === 'approved' && (departmentFilter.value === '全部部门' || item.department === departmentFilter.value))
  if (!eligible.length) {
    ElMessage.error('当前筛选下没有已审核项目可导出')
    return
  }
  const escapeXml = (value: unknown) => String(value ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&apos;')
  const sheets = Object.entries(sheetNames).filter(([dept]) => departmentFilter.value === '全部部门' || dept === departmentFilter.value).map(([dept, name]) => {
    const rows = [headers, ...eligible.filter((item) => item.department === dept).sort(byTime).map((item, index) => [index + 1, item.category, item.itemName, balance(item), item.unit, item.quantity, [item.emergency ? '【紧急审批】' : '', item.quantity < 0 ? '【减量】' : '', item.note].filter(Boolean).join(' '), item.person, item.recvUnit ?? '', item.recvQty ?? '', item.unitPrice ?? '', item.amount ?? ''])]
    const tableRows = rows.map((row) => `<Row>${row.map((value) => `<Cell><Data ss:Type="${typeof value === 'number' ? 'Number' : 'String'}">${escapeXml(value)}</Data></Cell>`).join('')}</Row>`).join('')
    return `<Worksheet ss:Name="${escapeXml(name)}"><Table>${tableRows}</Table></Worksheet>`
  }).join('')
  const workbook = `<?xml version="1.0" encoding="UTF-8"?><Workbook xmlns="urn:schemas-microsoft-com:office:spreadsheet" xmlns:ss="urn:schemas-microsoft-com:office:spreadsheet">${sheets}</Workbook>`
  const blob = new Blob(['\ufeff', workbook], { type: 'application/vnd.ms-excel;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = `酒店餐饮申购单-${dateFilter.value}.xls`
  anchor.click()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
  ElMessage.success(`已导出 ${dateFilter.value} 已审核申报，按部门分工作表`)
}
watch(dateFilter, resetFilters)
watch(() => account.value?.department, async (value) => {
  if (value) {
    try { await loadCatalog() } catch { /* 拦截器已提示 */ }
  }
})
watch(view, value => {
  disposeLocal()
  dispose()
  if (value === 'edit' && typeof route.query.id !== 'string') resetEditor()
})
watch(() => [view.value, route.query.id, data.value?.updatedAt] as const, () => {
  if (view.value !== 'edit' || typeof route.query.id !== 'string') return
  if (editingId.value === route.query.id) return
  applyEdit(route.query.id)
})
onMounted(async () => {
  clockTimer = window.setInterval(() => { clockTick.value = Date.now() }, 15000)
  unsubscribe = subscribeKitchen(() => void refresh(true), value => { live.value = value })
  await refresh()
})
onBeforeUnmount(() => {
  unsubscribe?.()
  if (clockTimer) window.clearInterval(clockTimer)
})
</script>
<style scoped>
.draft-fields { display: grid; gap: 6px; grid-template-columns: minmax(90px, 1fr) 86px 70px; }
.draft-fields .el-input-number { width: 100%; }
.name-check { margin-top: 10px; padding: 10px; border-radius: 8px; background: #fff8e8; overflow-wrap: anywhere; }
.name-check p { margin: 0 0 8px; font-size: 13px; color: #805a22; }
.name-options { display: flex; flex-wrap: wrap; gap: 8px; }
.name-options :deep(.el-button) { margin-left: 0; height: auto; min-height: 36px; white-space: normal; }
@media (max-width: 760px) { .draft-fields { grid-template-columns: 1fr; } }
.filters.sheet-filters { flex-wrap: wrap; justify-content: flex-start; background: white; padding: 14px; border-radius: 10px; border: 1px solid #dde4eb; }
.sheet-filters span { margin-left: auto; }
.kitchen { display: flex; flex-direction: column; gap: 16px; min-height: 240px; }
.toolbar, .heading, .filters, .panel-head, .submit-row, .actions { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.toolbar { color: #516579; font-size: 13px; }
.live { color: #243e58; }
.cutoff-bar { display: flex; align-items: center; justify-content: space-between; gap: 16px; padding: 14px 16px; border: 1px solid #d7e3ee; border-radius: 10px; background: #f7fafc; }
.cutoff-bar.late { border-color: #efd4af; background: #fff8ee; }
.cutoff-copy { display: flex; flex-direction: column; align-items: flex-start; gap: 4px; min-width: 0; }
.cutoff-state { color: #2f6c51; font-size: 12px; font-weight: 700; letter-spacing: 0.04em; }
.cutoff-bar.late .cutoff-state { color: #aa6221; }
.cutoff-copy b { color: #1d2b3a; }
.cutoff-copy small { color: #546b80; line-height: 1.6; }
.emergency-panel { display: flex; flex-direction: column; gap: 12px; padding: 16px 18px; border: 1px solid #efd4af; border-radius: 10px; background: #fff8ee; }
.emergency-panel b { color: #8d4e15; }
.emergency-panel p { margin: 4px 0 0; color: #6e5a43; line-height: 1.7; }
.emergency-panel label { color: #6e5a43; font-size: 13px; font-weight: 600; }
.emergency-panel .el-textarea { margin-top: 6px; }
.cutoff-editor { display: flex; flex-direction: column; align-items: flex-start; gap: 10px; margin-top: 14px; color: #516579; font-size: 13px; }
.heading { align-items: flex-end; }
.heading h1 { margin: 4px 0 0; font-size: 26px; color: #1d2b3a; }
.heading p, .aside p, .note, .dialog-context { margin: 8px 0 0; color: #516579; line-height: 1.7; }
.eyebrow { margin: 0; color: #667b90; font-size: 13px; }
.summary, .trace { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; }
.trace { grid-template-columns: repeat(3, minmax(0, 1fr)); }
.summary button, .panel, .banner, .trace-note {
  background: #fff; border: 1px solid #dde4eb; border-radius: 12px;
}
.summary button { min-height: 124px; padding: 16px; text-align: left; cursor: pointer; }
.loss-filters { display: flex; flex-wrap: wrap; gap: 12px; }
.loss-filters > * { width: 220px; }
.summary button span, .summary button strong, .summary button i { display: block; }
.summary button span { color: #516579; }
.summary strong { margin-top: 8px; color: #243e58; font-size: 28px; }
.summary small { margin-left: 4px; color: #667b90; font-size: 13px; font-weight: 400; }
.summary i { margin-top: 8px; color: #667b90; font-size: 12px; font-style: normal; }
.summary .alert strong, .loss strong { color: #b75f4b; }
.split { display: grid; grid-template-columns: minmax(0, 1.6fr) minmax(260px, 1fr); gap: 12px; align-items: start; }
.panel-head, .pad { padding: 16px 18px; }
.panel h2, .panel h3 { margin: 0; color: #1d2b3a; font-size: 16px; }
.row, .loss, .draft { display: flex; align-items: center; gap: 12px; padding: 12px 18px; border-top: 1px solid #e6edf4; }
.row > div, .loss > div, .draft > div, .name-cell { flex: 1; min-width: 0; }
.row small, .draft small, .loss p, .loss small, .name-cell small { display: block; margin-top: 4px; color: #667b90; font-size: 12px; }
.receipt-line { color: #2f7d4a !important; font-weight: 600; }
.num { width: 42px; height: 36px; display: grid; place-items: center; border-radius: 8px; background: #eaf0f6; color: #516579; }
.pill { padding: 3px 8px; border-radius: 99px; font-size: 12px; white-space: nowrap; }
.pill.approved { background: #edf5ed; color: #2f7d4a; }
.pill.pending { background: #fbf3e4; color: #9f742c; }
.pill.returned { background: #fbefec; color: #b75f4b; }
.pill.emergency_pending { background: #edf0ff; color: #4d5ca8; }
.precious { margin-left: 6px; padding: 1px 6px; border-radius: 4px; background: #fbf1df; color: #a87934; font-size: 11px; font-style: normal; }
.urgent { margin-left: 6px; padding: 1px 6px; border-radius: 4px; background: #fff0dd; color: #a65718; font-size: 11px; font-style: normal; }
.task { display: block; width: calc(100% - 32px); margin: 0 16px 10px; padding: 12px; border: 1px solid #dde4eb; border-radius: 8px; background: #fff; text-align: left; cursor: pointer; }
.task b, .task span { display: block; }
.task span { margin-top: 4px; color: #667b90; font-size: 13px; }
.task.danger { background: #fffaf8; border-color: #f0dfd9; }
.task.urgent-task { background: #fff8ee; border-color: #efd4af; }
.task.urgent-task b { color: #8d4e15; }
.pad { padding: 18px; }
.natural { padding-bottom: 16px; border-bottom: 1px solid #e6edf4; }
.actions { justify-content: flex-start; flex-wrap: wrap; margin-top: 10px; }
.actions small, .warn { color: #667b90; font-size: 12px; }
.warn { color: #b75f4b; }
.picker { padding-top: 16px; }
.grid { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; margin: 12px 0; }
.grid label, .natural > span { color: #34495e; font-size: 13px; font-weight: 600; }
.wide { grid-column: 1 / -1; }
.readonly { display: flex; align-items: center; min-height: 32px; margin-top: 6px; padding: 6px 10px; border: 1px solid #dde4eb; border-radius: 4px; background: #f7f9fc; color: #516579; font-weight: 400; }
.reason { padding: 12px; border: 1px solid #f0dfd9; border-radius: 8px; background: #fffaf8; }
.reason b { color: #b75f4b; }
.banner, .trace-note { padding: 12px 16px; }
.banner { color: #243e58; }
.trace-note { background: #fbf6ea; border-color: #efe5ca; color: #816b43; }
.chip { padding: 8px 12px; border: 1px solid #dde4eb; border-radius: 99px; background: #fff; color: #516579; font-size: 13px; }
.muted { color: #667b90; font-size: 12px; }
.name-cell { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; }
@media (max-width: 980px) {
  .summary, .trace, .split, .grid { grid-template-columns: 1fr; }
  .heading, .toolbar { align-items: flex-start; flex-direction: column; }
  .cutoff-bar { align-items: flex-start; flex-direction: column; }
}
.mobile-records { display: none; }
@media (max-width: 760px) {
  .mobile-records { display: grid; gap: 10px; overflow-wrap: anywhere; }
  .employee-table { display: none; }
  .kitchen > *, .split > *, .panel { min-width: 0; }
  .summary { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .filters, .submit-row, .panel-head, .loss, .draft, .row { flex-wrap: wrap; }
  .filters > *, .date-control { max-width: 100%; }
  .actions :deep(.el-button) { margin-left: 0; }
  .heading h1 { font-size: 22px; }
}
</style>
