<template>
    <el-dialog
        :model-value="modelValue"
        title="应用分配"
        width="min(560px, calc(100vw - 32px))"
        :close-on-click-modal="false"
        append-to-body
        @update:model-value="$emit('update:modelValue', $event)"
    >
        <div v-if="app" class="assign">
            <section class="assign-head">
                <p class="assign-app">{{ app.name }}</p>
                <p class="assign-desc">
                    配置了组织架构服务数据源时，未分配的应用所有公司都看不到；分配给指定公司后，
                    只有这些公司的员工能在客户端工作台看到它。
                </p>
            </section>

            <!-- 未配置组织架构服务数据源时，无法列出公司，也不能分配 -->
            <el-alert
                v-if="!companyEnabled"
                type="warning"
                :closable="false"
                show-icon
                title="未配置组织架构服务数据源"
                description="当前无法按公司分配，所有应用对所有公司可见。请先在 application.properties 中配置 spring.org-datasource.hikari.*。"
            />

            <!-- 全局应用也要分配公司：global 只表示“在公司范围内全员可见” -->
            <el-alert
                v-if="companyEnabled && app.global"
                type="info"
                :closable="false"
                show-icon
                title="该应用是全局应用"
                description="全局应用会在分配到的公司的「全员」区展示，该公司的所有员工都能直接看到；仍需为它分配公司。"
            />

            <template v-if="companyEnabled">
                <el-radio-group v-model="mode" class="mode">
                    <el-radio value="none">不分配（所有公司客户端都不可见）</el-radio>
                    <el-radio value="specific">分配给指定公司</el-radio>
                </el-radio-group>

                <div v-if="mode === 'specific'" class="company-box">
                    <div v-if="companies.length" class="company-toolbar">
                        <span class="company-total">共 {{ companies.length }} 家公司</span>
                        <span class="company-toolbar-actions">
                            <button class="link" type="button" @click="selectAllCompanies">全选</button>
                            <button class="link" type="button" @click="clearCompanies">清空</button>
                        </span>
                    </div>
                    <div v-if="companies.length" class="company-list">
                        <el-checkbox-group v-model="checkedCompanyIds">
                            <el-checkbox
                                v-for="company in companies"
                                :key="company.companyId"
                                :value="company.companyId"
                                class="company"
                            >
                                <span class="company-name">{{ company.name }}</span>
                                <span v-if="company.status === 1" class="company-disabled">（已停用）</span>
                            </el-checkbox>
                        </el-checkbox-group>
                    </div>
                    <p v-else class="company-empty">
                        组织架构服务里还没有公司，请先在组织通讯录服务中创建公司。
                    </p>
                </div>
            </template>
        </div>

        <template #footer>
            <div class="footer">
                <el-button @click="$emit('update:modelValue', false)">取消</el-button>
                <el-button
                    type="primary"
                    :loading="submitting"
                    :disabled="!canSubmit"
                    @click="submit"
                >
                    保存
                </el-button>
            </div>
        </template>
    </el-dialog>
</template>

<script>
export default {
    name: 'ApplicationAssignDialog',
    props: {
        modelValue: {
            type: Boolean,
            default: false
        },
        // 被分配的应用（来自应用列表，带 companyIds）
        app: {
            type: Object,
            default: null
        },
        // 全部公司（来自组织架构服务）
        companies: {
            type: Array,
            default: () => []
        },
        // 是否配置了组织架构服务数据源
        companyEnabled: {
            type: Boolean,
            default: false
        },
        submitting: {
            type: Boolean,
            default: false
        }
    },
    emits: ['update:modelValue', 'submit'],
    data() {
        return {
            // none = 不分配给任何公司（客户端不可见）；specific = 只对勾选的公司可见
            mode: 'none',
            checkedCompanyIds: []
        };
    },
    computed: {
        canSubmit() {
            return !!(this.app && this.companyEnabled);
        }
    },
    watch: {
        modelValue(open) {
            if (open) {
                this.reset();
            }
        },
        // 分配关系可能异步刷新（打开弹窗后重新拉取），数据回来时重置一次勾选状态
        app() {
            if (this.modelValue) {
                this.reset();
            }
        }
    },
    methods: {
        reset() {
            const assigned = (this.app && this.app.companyIds) || [];
            // 已分配过公司 → 默认进入「指定公司」；否则默认「不分配」
            this.mode = assigned.length ? 'specific' : 'none';
            this.checkedCompanyIds = assigned.slice();
        },
        selectAllCompanies() {
            this.checkedCompanyIds = this.companies.map(company => company.companyId);
        },
        clearCompanies() {
            this.checkedCompanyIds = [];
        },
        submit() {
            if (!this.app) {
                return;
            }
            if (this.mode === 'specific' && this.checkedCompanyIds.length === 0) {
                this.$message.error('请至少勾选一家公司；若不想让任何公司看到，请选择「不分配」');
                return;
            }
            const companyIds = this.mode === 'none' ? [] : this.checkedCompanyIds.slice();
            this.$emit('submit', {
                targetId: this.app.targetId,
                companyIds
            });
        }
    }
};
</script>

<style scoped>
.assign {
    display: flex;
    flex-direction: column;
    gap: var(--wf-space-4);
}

.assign-head {
    display: flex;
    flex-direction: column;
    gap: 4px;
}

.assign-app {
    font-size: var(--wf-text-md);
    font-weight: 600;
    color: var(--wf-text-1);
}

.assign-desc {
    font-size: var(--wf-text-sm);
    line-height: 1.6;
    color: var(--wf-text-3);
}

.mode {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
    gap: var(--wf-space-2);
}

.company-box {
    margin-top: calc(-1 * var(--wf-space-1));
    padding: var(--wf-space-3);
    background: var(--wf-fill);
    border: 1px solid var(--wf-border-light);
    border-radius: var(--wf-radius-lg);
}

.company-toolbar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    margin-bottom: var(--wf-space-1);
}

.company-total {
    font-size: var(--wf-text-xs);
    color: var(--wf-text-4);
}

.company-toolbar-actions {
    display: flex;
    gap: var(--wf-space-2);
}

.link {
    padding: 0;
    font: inherit;
    font-size: var(--wf-text-xs);
    color: var(--wf-brand);
    background: transparent;
    border: none;
    cursor: pointer;
}

.company-list {
    max-height: 260px;
    overflow-y: auto;
}

.company {
    display: flex;
    align-items: center;
    height: 32px;
    margin-right: 0;
}

.company-name {
    color: var(--wf-text-1);
}

.company-disabled {
    color: var(--wf-text-4);
}

.company-empty {
    font-size: var(--wf-text-sm);
    color: var(--wf-text-3);
}

.footer {
    display: flex;
    justify-content: flex-end;
    gap: var(--wf-space-2);
}

/* el-checkbox-group 默认是行内元素，改成纵向列表更符合公司数量较多的场景 */
:deep(.el-checkbox-group) {
    display: flex;
    flex-direction: column;
    align-items: flex-start;
}

:deep(.el-checkbox) {
    height: auto;
    margin: 0;
    padding: 5px 0;
}
</style>
