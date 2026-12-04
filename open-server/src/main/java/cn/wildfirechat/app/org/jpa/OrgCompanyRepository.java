package cn.wildfirechat.app.org.jpa;

import org.springframework.data.repository.CrudRepository;

import java.util.List;

/**
 * 组织架构服务库：公司节点只读仓储。
 */
public interface OrgCompanyRepository extends CrudRepository<OrgCompanyEntity, Integer> {

    /** 全部公司（按组织架构服务里的排序字段升序） */
    List<OrgCompanyEntity> findByOrgTypeOrderBySortAscIdAsc(int orgType);
}
