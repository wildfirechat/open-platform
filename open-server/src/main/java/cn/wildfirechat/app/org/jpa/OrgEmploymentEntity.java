package cn.wildfirechat.app.org.jpa;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.Id;
import javax.persistence.IdClass;
import javax.persistence.Table;
import java.io.Serializable;

/**
 * 组织架构服务的任职关系，只读映射其 {@code t_employment} 表。
 *
 * <p>一个员工可以在多家公司任职（一行代表一条公司级任职），{@code status = 0} 表示在职。
 * 本服务用它回答「当前登录用户属于哪些公司」，从而在客户端查询应用时按公司过滤。</p>
 */
@Entity
@IdClass(OrgEmploymentId.class)
@Table(name = "t_employment")
public class OrgEmploymentEntity implements Serializable {

    /** 任职状态：在职 */
    public static final int STATUS_ACTIVE = 0;
    /** 任职状态：离职（软删，保留历史） */
    public static final int STATUS_LEFT = 1;

    @Id
    @Column(length = 64, name = "employee_id")
    public String employeeId;

    @Id
    @Column(name = "company_id")
    public int companyId;

    /** 任职状态，见 {@link #STATUS_ACTIVE} / {@link #STATUS_LEFT} */
    @Column(name = "status")
    public int status;
}
