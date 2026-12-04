package cn.wildfirechat.app.jpa;

import java.io.Serializable;
import java.util.Objects;

/**
 * {@link ApplicationCompany} 的复合主键（应用 ID + 公司 ID）。
 */
public class ApplicationCompanyID implements Serializable {

    public String applicationId;
    public int companyId;

    public ApplicationCompanyID() {
    }

    public ApplicationCompanyID(String applicationId, int companyId) {
        this.applicationId = applicationId;
        this.companyId = companyId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ApplicationCompanyID)) {
            return false;
        }
        ApplicationCompanyID that = (ApplicationCompanyID) o;
        return companyId == that.companyId && Objects.equals(applicationId, that.applicationId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(applicationId, companyId);
    }
}
