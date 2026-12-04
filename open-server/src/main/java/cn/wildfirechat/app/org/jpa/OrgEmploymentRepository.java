package cn.wildfirechat.app.org.jpa;

import org.springframework.data.repository.CrudRepository;

import java.util.List;

/**
 * 组织架构服务库：任职关系只读仓储。
 */
public interface OrgEmploymentRepository extends CrudRepository<OrgEmploymentEntity, OrgEmploymentId> {

    /** 员工在指定状态下的全部任职（status=0 即在职） */
    List<OrgEmploymentEntity> findByEmployeeIdAndStatus(String employeeId, int status);
}
