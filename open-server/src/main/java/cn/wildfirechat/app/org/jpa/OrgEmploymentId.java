package cn.wildfirechat.app.org.jpa;

import java.io.Serializable;
import java.util.Objects;

/**
 * {@link OrgEmploymentEntity} 的复合主键（员工 ID + 公司 ID）。
 */
public class OrgEmploymentId implements Serializable {

    public String employeeId;
    public int companyId;

    public OrgEmploymentId() {
    }

    public OrgEmploymentId(String employeeId, int companyId) {
        this.employeeId = employeeId;
        this.companyId = companyId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof OrgEmploymentId)) {
            return false;
        }
        OrgEmploymentId that = (OrgEmploymentId) o;
        return companyId == that.companyId && Objects.equals(employeeId, that.employeeId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(employeeId, companyId);
    }
}
