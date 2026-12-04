package cn.wildfirechat.app.pojo;

/**
 * 公司（来自组织架构服务）在开放平台管理后台的展示对象。
 */
public class CompanyPojo {
    /** 公司 id，即组织架构服务 t_organization.id（公司根节点） */
    public int companyId;
    public String name;
    /** 0 正常 / 1 停用 */
    public int status;
}
