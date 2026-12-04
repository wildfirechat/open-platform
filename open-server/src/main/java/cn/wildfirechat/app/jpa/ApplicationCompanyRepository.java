package cn.wildfirechat.app.jpa;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 应用-公司可见关系仓储。
 */
public interface ApplicationCompanyRepository extends CrudRepository<ApplicationCompany, ApplicationCompanyID> {

    List<ApplicationCompany> findByApplicationId(String applicationId);

    List<ApplicationCompany> findByApplicationIdIn(Collection<String> applicationIds);

    /** 某公司关联的全部应用（公司维度管理页面使用） */
    List<ApplicationCompany> findByCompanyId(int companyId);

    Optional<ApplicationCompany> findByApplicationIdAndCompanyId(String applicationId, int companyId);

    /** 删除某个应用的全部可见公司关系（应用被删除时调用） */
    @Transactional
    @Modifying
    @Query("delete from ApplicationCompany ac where ac.applicationId = ?1")
    void deleteByApplicationId(String applicationId);

    /** 删除单个 应用-公司 关联（公司维度管理页面「移除」使用） */
    @Transactional
    @Modifying
    @Query("delete from ApplicationCompany ac where ac.applicationId = ?1 and ac.companyId = ?2")
    void deleteByApplicationIdAndCompanyId(String applicationId, int companyId);

    /** 全量加载关系，供列表场景一次性构建 applicationId -> companyIds 映射 */
    @Query("select ac from ApplicationCompany ac")
    List<ApplicationCompany> findAllAssignments();
}
