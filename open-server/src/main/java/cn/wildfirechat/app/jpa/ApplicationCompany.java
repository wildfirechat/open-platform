package cn.wildfirechat.app.jpa;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.IdClass;
import javax.persistence.Table;
import java.io.Serializable;

/**
 * 应用与公司的可见关系（多公司支持的关系对应表）。
 *
 * <p>语义：
 * <ul>
 *   <li>某应用在表中<b>没有任何一行</b> → 未分配 → 所有公司（所有人）可见；</li>
 *   <li>某应用在表中有若干行 → 已分配 → 只有这些公司的员工可见；</li>
 *   <li>新建应用默认不写任何行 → 所有公司可见。</li>
 * </ul>
 *
 * <p>{@code applicationId} 对应 {@code t_application.target_id}；{@code companyId} 对应组织架构服务
 * {@code t_organization.id}（公司根节点）。本表只存在开放平台自己的库里，不写组织架构服务库。</p>
 */
@Entity
@IdClass(ApplicationCompanyID.class)
@Table(name = "t_application_company", indexes = {
        @javax.persistence.Index(name = "idx_app_company_application", columnList = "application_id"),
        @javax.persistence.Index(name = "idx_app_company_company", columnList = "company_id")
})
public class ApplicationCompany implements Serializable {

    @Id
    @Column(length = 64, name = "application_id")
    public String applicationId;

    @Id
    @Column(name = "company_id")
    public int companyId;

    public ApplicationCompany() {
    }

    public ApplicationCompany(String applicationId, int companyId) {
        this.applicationId = applicationId;
        this.companyId = companyId;
    }
}
