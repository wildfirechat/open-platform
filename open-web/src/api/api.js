import axios from './axios.config'

export default {
    async login(params) {
        return axios.post('/login', params)
    },
    async getAccount() {
        return axios.get('/account')
    },
    async getAppList() {
        return axios.get('/application/list_all')
    },
    async createApp(params) {
        return axios.post('/application/create', params)
    },
    async updateApp(params) {
        return axios.post('/application/update', params)
    },
    async deleteApp(targetId) {
        return axios.delete('/application/del/' + targetId)
    },
    // 公司列表（来自组织架构服务的只读数据源）
    async getCompanyList() {
        return axios.get('/company/list')
    },
    // 查询某个应用已分配的公司
    async getApplicationCompanies(targetId) {
        return axios.get('/application/companies/' + targetId)
    },
    // 应用分配：设置某个应用的可见公司
    async assignApplication(params) {
        return axios.post('/application/assign', params)
    },
    // 公司维度：给某家公司批量关联应用
    async addCompanyApplications(params) {
        return axios.post('/company/application/add', params)
    },
    // 公司维度：移除某家公司与某个应用的关联
    async removeCompanyApplication(companyId, targetId) {
        return axios.delete('/company/application/' + companyId + '/' + targetId)
    },
    async udpatePwd(params) {
        return axios.post('/update_pwd', params)
    },
    // TODO more
}
