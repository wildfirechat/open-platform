package cn.wildfirechat.app.org.jpa;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.Table;
import java.io.Serializable;

/**
 * 组织架构服务（organization-platform）的公司/组织节点，只读映射其 {@code t_organization} 表。
 *
 * <p>多公司模型（与 organization-platform 保持一致）：
 * <ul>
 *   <li>公司 = {@code parent_id = 0}、{@code org_type = 0} 的根组织节点；</li>
 *   <li>部门 = {@code parent_id > 0}、{@code org_type = 1} 的节点；</li>
 *   <li>部门的 {@code company_id} 指向其所属公司根节点的 id，公司自身的 {@code company_id} 等于自己的 id。</li>
 * </ul>
 *
 * <p>本服务只读取公司节点，用于「应用分配」时勾选可见公司。该表属于组织架构服务，
 * 本服务绝不写它（{@link cn.wildfirechat.app.jpa.config.OrgDataSourceConfig} 已固定 ddl-auto=none）。</p>
 */
@Entity
@Table(name = "t_organization")
public class OrgCompanyEntity implements Serializable {

    /** 组织类型：公司 */
    public static final int TYPE_COMPANY = 0;
    /** 组织类型：部门 */
    public static final int TYPE_DEPARTMENT = 1;

    /** 组织状态：正常 */
    public static final int STATUS_NORMAL = 0;
    /** 组织状态：停用 */
    public static final int STATUS_DISABLED = 1;

    @Id
    @Column(name = "id")
    public int id;

    @Column(name = "parent_id")
    public int parentId;

    /** 所属公司 id：公司节点为自己，部门节点为所属公司根节点 id */
    @Column(name = "company_id")
    public int companyId;

    /** 0 公司 / 1 部门 */
    @Column(name = "org_type")
    public int orgType;

    /** 0 正常 / 1 停用 */
    @Column(name = "status")
    public int status;

    @Column(name = "sort")
    public int sort;

    @Column(length = 64)
    public String name;
}
