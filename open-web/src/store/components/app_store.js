import Api from '@/api/api'

export default {
    state: {
        apps: [],
        channels: [],
        robots: [],
        // 列表是否已经拉取过一次。没有这个标记的话，首次加载期间页面会先闪一下
        // "还没有应用"的空状态，然后数据才进来。
        loaded: false,
        // 多公司支持：公司列表来自组织架构服务的只读数据源
        companies: [],
        // 是否配置了组织架构服务数据源；false 时无法按公司分配，所有应用对所有公司可见
        companyEnabled: false,
    },
    mutations: {
        saveAppList(state, payload) {
            state.apps = payload;
        }
    },
    actions: {
        getAppList(context) {
            return Api.getAppList(0).then((data) => {
                context.state.apps = data.filter(app => app.type === 0 || app.type === 3);
                context.state.channels = data.filter(app => app.type === 1);
                context.state.robots = data.filter(app => app.type === 2);
            }).finally(() => {
                context.state.loaded = true;
            })
        },

        getCompanyList(context) {
            return Api.getCompanyList().then((data) => {
                context.state.companies = (data && data.companies) || [];
                context.state.companyEnabled = !!(data && data.enabled);
            })
        },

        // 打开分配弹窗时拉取该应用最新的分配关系，避免列表数据过期（例如别人刚改过分配）
        getApplicationCompanies(context, targetId) {
            return Api.getApplicationCompanies(targetId);
        },

        async createApp({dispatch}, payload) {
            await Api.createApp(payload);
            return dispatch('getAppList');
        },
        async updateApp({dispatch}, payload) {
            await Api.updateApp(payload);
            return dispatch('getAppList')
        },
        async deleteApp({dispatch}, payload) {
            await Api.deleteApp(payload);
            return dispatch('getAppList')
        },
        // 应用分配：设置可见公司，成功后刷新列表以更新卡片上的分配徽标
        async assignApp({dispatch}, payload) {
            await Api.assignApplication(payload);
            return dispatch('getAppList')
        },
        // 公司维度：批量关联应用后刷新列表（apps 上的 companyIds 会变化）
        async addCompanyApps({dispatch}, payload) {
            await Api.addCompanyApplications(payload);
            return dispatch('getAppList')
        },
        // 公司维度：移除某家公司与某个应用的关联
        async removeCompanyApp({dispatch}, payload) {
            await Api.removeCompanyApplication(payload.companyId, payload.targetId);
            return dispatch('getAppList')
        }
    }
}
