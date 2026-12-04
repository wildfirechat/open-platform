<template>
    <div class="company-page">
        <header class="page-header">
            <div class="page-heading">
                <h1>公司</h1>
                <span v-if="companyEnabled" class="count">{{ companies.length }}</span>
            </div>
            <p class="page-summary">
                按公司管理应用：每个公司下面列出已关联的应用，可以添加、查看、移除关联。
                只有关联到某家公司的应用，该公司的员工才能在客户端工作台看到它。
            </p>
        </header>

        <el-alert
            v-if="!companyEnabled"
            type="warning"
            :closable="false"
            show-icon
            title="未配置组织架构服务数据源"
            description="配置 spring.org-datasource.hikari.* 后才能按公司管理应用；未配置时不区分公司，所有应用对所有公司可见。"
        />

        <template v-else>
            <div v-if="companies.length" class="company-list">
                <section v-for="company in companies" :key="company.companyId" class="company-card">
                    <div class="company-head">
                        <div class="company-identity">
                            <h2 class="company-name">
                                {{ company.name }}
                                <span v-if="company.status === 1" class="company-disabled">（已停用）</span>
                            </h2>
                            <p class="company-id">公司 ID：{{ company.companyId }}</p>
                        </div>
                        <div class="company-actions">
                            <span class="app-count">{{ companyApps(company).length }} 个应用</span>
                            <el-button type="primary" size="small" @click="openAdd(company)">添加应用</el-button>
                        </div>
                    </div>

                    <ul v-if="companyApps(company).length" class="app-list">
                        <li v-for="app in companyApps(company)" :key="app.targetId" class="app-row">
                            <img
                                v-if="app.portraitUrl"
                                class="portrait"
                                :src="app.portraitUrl"
                                :alt="app.name"
                            />
                            <span v-else class="portrait portrait-fallback" aria-hidden="true">{{ initial(app) }}</span>

                            <div class="app-info">
                                <p class="app-name" :title="app.name">
                                    {{ app.name }}
                                    <span v-if="app.global" class="tag">全局</span>
                                    <span v-if="app.type === 3" class="tag">网页</span>
                                </p>
                                <p class="app-desc" :title="app.description">
                                    {{ app.description || '未填写描述' }}
                                </p>
                            </div>

                            <div class="row-actions">
                                <el-button link type="primary" @click="viewApp(app)">查看</el-button>
                                <el-button link type="danger" @click="removeApp(company, app)">移除</el-button>
                            </div>
                        </li>
                    </ul>

                    <p v-else class="company-empty">
                        还没有关联应用，点「添加应用」把应用分配给这家公司。
                    </p>
                </section>
            </div>

            <div v-else class="empty">
                <p class="empty-title">组织架构服务里还没有公司</p>
                <p class="empty-hint">请先在组织通讯录服务中创建公司，再回到这里给公司关联应用。</p>
            </div>
        </template>

        <!-- 添加应用：只列出尚未关联到该公司的应用 -->
        <el-dialog
            v-model="addVisible"
            :title="addTitle"
            width="min(560px, calc(100vw - 32px))"
            :close-on-click-modal="false"
            append-to-body
        >
            <p class="dialog-hint">只列出尚未关联到该公司的应用；选择后会追加到该公司的关联应用里。</p>
            <div v-if="availableApps.length" class="available-list">
                <el-checkbox-group v-model="addSelected">
                    <el-checkbox v-for="app in availableApps" :key="app.targetId" :value="app.targetId" class="available-item">
                        <span class="available-name">{{ app.name }}</span>
                        <span class="available-id">{{ app.targetId }}</span>
                    </el-checkbox>
                </el-checkbox-group>
            </div>
            <p v-else class="dialog-empty">没有可添加的应用了。</p>
            <template #footer>
                <div class="dialog-footer">
                    <el-button @click="addVisible = false">取消</el-button>
                    <el-button
                        type="primary"
                        :loading="adding"
                        :disabled="!addSelected.length"
                        @click="submitAdd"
                    >
                        添加
                    </el-button>
                </div>
            </template>
        </el-dialog>

        <!-- 应用详情（只读） -->
        <el-dialog
            v-model="viewVisible"
            :title="viewingApp ? viewingApp.name : '应用详情'"
            width="min(560px, calc(100vw - 32px))"
            append-to-body
        >
            <div v-if="viewingApp" class="detail">
                <div class="detail-row">
                    <span class="detail-label">targetId</span>
                    <code class="wf-mono detail-value">{{ viewingApp.targetId }}</code>
                </div>
                <div class="detail-row">
                    <span class="detail-label">描述</span>
                    <span class="detail-value">{{ viewingApp.description || '—' }}</span>
                </div>
                <div class="detail-row">
                    <span class="detail-label">移动端地址</span>
                    <span class="detail-value break">{{ viewingApp.mobileUrl || '—' }}</span>
                </div>
                <div class="detail-row">
                    <span class="detail-label">桌面端地址</span>
                    <span class="detail-value break">{{ viewingApp.desktopUrl || '—' }}</span>
                </div>
                <div class="detail-row">
                    <span class="detail-label">回调地址</span>
                    <span class="detail-value break">{{ viewingApp.serverUrl || '—' }}</span>
                </div>
                <div class="detail-row">
                    <span class="detail-label">全局应用</span>
                    <span class="detail-value">{{ viewingApp.global ? '是（展示在分配公司的全员区）' : '否' }}</span>
                </div>
                <div class="detail-row">
                    <span class="detail-label">关联公司</span>
                    <span class="detail-value">{{ companyNames(viewingApp) }}</span>
                </div>
            </div>
            <template #footer>
                <el-button @click="viewVisible = false">关闭</el-button>
            </template>
        </el-dialog>
    </div>
</template>

<script>
import { ElMessageBox } from 'element-plus';

export default {
    name: 'CompanyPage',
    data() {
        return {
            // 添加应用
            addVisible: false,
            addTargetCompany: null,
            addSelected: [],
            adding: false,
            // 查看应用
            viewVisible: false,
            viewingApp: null
        };
    },
    computed: {
        companyEnabled() {
            return this.$store.state.app.companyEnabled;
        },
        companies() {
            return this.$store.state.app.companies || [];
        },
        apps() {
            return this.$store.state.app.apps || [];
        },
        // 尚未关联到当前公司的应用（全局应用和普通应用都可以关联）
        availableApps() {
            if (!this.addTargetCompany) {
                return [];
            }
            const companyId = this.addTargetCompany.companyId;
            return this.apps.filter(app => !(app.companyIds || []).includes(companyId));
        },
        addTitle() {
            return this.addTargetCompany ? `为「${this.addTargetCompany.name}」添加应用` : '添加应用';
        }
    },
    methods: {
        companyApps(company) {
            return this.apps.filter(app => (app.companyIds || []).includes(company.companyId));
        },
        initial(app) {
            return app.name ? app.name.trim().charAt(0) : '?';
        },
        companyNames(app) {
            const ids = app.companyIds || [];
            if (!ids.length) {
                return '未分配（客户端不可见）';
            }
            return ids
                .map(id => {
                    const company = this.companies.find(item => item.companyId === id);
                    return company ? company.name : id;
                })
                .join('、');
        },
        openAdd(company) {
            this.addTargetCompany = company;
            this.addSelected = [];
            this.addVisible = true;
        },
        submitAdd() {
            if (!this.addTargetCompany || !this.addSelected.length) {
                return;
            }
            this.adding = true;
            this.$store.dispatch('addCompanyApps', {
                companyId: this.addTargetCompany.companyId,
                targetIds: this.addSelected.slice()
            }).then(() => {
                this.addVisible = false;
                this.$message.success('已添加关联应用');
            }).catch(() => { /* 错误提示由 axios 拦截器统一处理 */ })
                .finally(() => {
                    this.adding = false;
                });
        },
        removeApp(company, app) {
            ElMessageBox.confirm(
                `确定把「${app.name}」从「${company.name}」移除吗？移除后该公司的员工将看不到这个应用。`,
                '移除关联应用',
                {
                    type: 'warning',
                    confirmButtonText: '移除',
                    cancelButtonText: '取消',
                    confirmButtonClass: 'el-button--danger'
                }
            ).then(() => this.$store.dispatch('removeCompanyApp', {
                companyId: company.companyId,
                targetId: app.targetId
            })).then(() => {
                this.$message.success('已移除');
            }).catch(() => { /* 用户取消或请求失败 */ });
        },
        viewApp(app) {
            this.viewingApp = app;
            this.viewVisible = true;
        }
    }
};
</script>

<style scoped>
.company-page {
    padding: 20px;
    max-width: 1440px;
}

.page-header {
    display: grid;
    grid-template-columns: 1fr auto;
    align-items: start;
    column-gap: var(--wf-space-4);
    margin-bottom: var(--wf-space-4);
}

.page-heading {
    display: flex;
    align-items: baseline;
    gap: var(--wf-space-2);
}

.page-heading h1 {
    margin: 0;
    font-size: var(--wf-text-xl);
    font-weight: 600;
    line-height: 28px;
    color: var(--wf-text-1);
}

.count {
    font-size: var(--wf-text-sm);
    color: var(--wf-text-3);
    font-variant-numeric: tabular-nums;
}

.page-summary {
    grid-column: 1;
    margin: 4px 0 0;
    font-size: var(--wf-text-sm);
    line-height: 20px;
    color: var(--wf-text-3);
    max-width: 72ch;
}

.company-list {
    display: flex;
    flex-direction: column;
    gap: var(--wf-space-4);
}

.company-card {
    padding: var(--wf-space-4);
    background: var(--wf-surface);
    border-radius: var(--wf-radius-lg);
    box-shadow: var(--wf-shadow-sm);
}

.company-head {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--wf-space-3);
    padding-bottom: var(--wf-space-3);
    border-bottom: 1px solid var(--wf-border-light);
}

.company-name {
    margin: 0;
    font-size: var(--wf-text-md);
    font-weight: 600;
    color: var(--wf-text-1);
}

.company-disabled {
    font-size: var(--wf-text-xs);
    font-weight: 400;
    color: var(--wf-text-4);
}

.company-id {
    margin-top: 2px;
    font-size: var(--wf-text-xs);
    color: var(--wf-text-4);
}

.company-actions {
    display: flex;
    align-items: center;
    gap: var(--wf-space-3);
    flex: none;
}

.app-count {
    font-size: var(--wf-text-sm);
    color: var(--wf-text-3);
    white-space: nowrap;
}

.app-list {
    list-style: none;
    margin: 0;
    padding: var(--wf-space-2) 0 0;
}

.app-row {
    display: flex;
    align-items: center;
    gap: var(--wf-space-3);
    padding: var(--wf-space-2) 0;
}

.app-row + .app-row {
    border-top: 1px solid var(--wf-border-light);
}

.portrait {
    flex: none;
    width: 36px;
    height: 36px;
    border-radius: var(--wf-radius);
    object-fit: cover;
    background: var(--wf-fill);
    box-shadow: inset 0 0 0 1px rgba(29, 33, 41, 0.08);
}

.portrait-fallback {
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: var(--wf-text-base);
    font-weight: 600;
    color: var(--wf-brand);
}

.app-info {
    flex: 1;
    min-width: 0;
}

.app-name {
    display: flex;
    align-items: center;
    gap: var(--wf-space-1);
    font-size: var(--wf-text-base);
    font-weight: 500;
    color: var(--wf-text-1);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
}

.tag {
    flex: none;
    padding: 0 6px;
    font-size: var(--wf-text-xs);
    line-height: 18px;
    font-weight: 400;
    color: var(--wf-brand);
    background: var(--wf-brand-bg);
    border-radius: var(--wf-radius-pill);
}

.app-desc {
    margin-top: 2px;
    font-size: var(--wf-text-sm);
    color: var(--wf-text-3);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
}

.row-actions {
    flex: none;
    display: flex;
    align-items: center;
    gap: var(--wf-space-1);
}

.company-empty {
    padding: var(--wf-space-3) 0;
    font-size: var(--wf-text-sm);
    color: var(--wf-text-3);
}

.empty {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: var(--wf-space-2);
    padding: 48px 20px;
    background: var(--wf-surface);
    border-radius: var(--wf-radius-lg);
    box-shadow: var(--wf-shadow-sm);
}

.empty-title {
    font-size: var(--wf-text-md);
    font-weight: 600;
    color: var(--wf-text-1);
}

.empty-hint {
    font-size: var(--wf-text-sm);
    color: var(--wf-text-3);
    max-width: 46ch;
}

.dialog-hint {
    margin-bottom: var(--wf-space-3);
    font-size: var(--wf-text-sm);
    color: var(--wf-text-3);
}

.available-list {
    max-height: 320px;
    overflow-y: auto;
}

.available-item {
    display: flex;
    align-items: center;
    width: 100%;
    height: auto;
    margin: 0;
    padding: 6px 0;
}

.available-name {
    color: var(--wf-text-1);
}

.available-id {
    margin-left: var(--wf-space-2);
    font-size: var(--wf-text-xs);
    color: var(--wf-text-4);
}

.dialog-empty {
    padding: var(--wf-space-3) 0;
    font-size: var(--wf-text-sm);
    color: var(--wf-text-3);
}

.dialog-footer {
    display: flex;
    justify-content: flex-end;
    gap: var(--wf-space-2);
}

.detail {
    display: flex;
    flex-direction: column;
    gap: var(--wf-space-2);
}

.detail-row {
    display: flex;
    gap: var(--wf-space-3);
    font-size: var(--wf-text-sm);
    line-height: 22px;
}

.detail-label {
    flex: none;
    width: 88px;
    color: var(--wf-text-4);
}

.detail-value {
    flex: 1;
    min-width: 0;
    color: var(--wf-text-1);
}

.detail-value.break {
    word-break: break-all;
}

:deep(.el-checkbox-group) {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
}

@media (max-width: 720px) {
    .company-page {
        padding: 16px 12px;
    }

    .page-header {
        grid-template-columns: 1fr;
    }

    .company-head {
        flex-direction: column;
    }

    .company-actions {
        align-self: flex-start;
    }
}
</style>
