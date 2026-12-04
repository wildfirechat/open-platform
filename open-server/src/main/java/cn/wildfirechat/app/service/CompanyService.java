package cn.wildfirechat.app.service;

import cn.wildfirechat.app.org.jpa.OrgCompanyEntity;
import cn.wildfirechat.app.org.jpa.OrgCompanyRepository;
import cn.wildfirechat.app.org.jpa.OrgEmploymentEntity;
import cn.wildfirechat.app.org.jpa.OrgEmploymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 组织架构服务数据读取入口（多公司支持）。
 *
 * <p>本服务通过「第二个数据源」只读连接 organization-platform 的库，读取：
 * <ul>
 *   <li>公司列表：{@code t_organization} 中 {@code org_type = 0} 的公司根节点；</li>
 *   <li>用户所属公司：{@code t_employment} 中 {@code status = 0}（在职）的公司 id。</li>
 * </ul>
 *
 * <p>第二个数据源是可选依赖：未配置 {@code spring.org-datasource.hikari.jdbc-url} 时
 * 两个仓储都不会被创建，这里通过 {@code @Autowired(required = false)} 拿 null，
 * {@link #isEnabled()} 返回 false，调用方据此退回「所有应用对所有公司可见」的旧行为。</p>
 */
@Service
public class CompanyService {

    private static final Logger LOG = LoggerFactory.getLogger(CompanyService.class);

    @Autowired(required = false)
    private OrgCompanyRepository orgCompanyRepository;

    @Autowired(required = false)
    private OrgEmploymentRepository orgEmploymentRepository;

    /** 是否已接组织架构服务数据源 */
    public boolean isEnabled() {
        return orgCompanyRepository != null && orgEmploymentRepository != null;
    }

    /** 公司列表（只读）；未启用或读取失败时返回空列表 */
    public List<OrgCompanyEntity> listCompanies() {
        if (!isEnabled()) {
            return Collections.emptyList();
        }
        try {
            List<OrgCompanyEntity> companies = orgCompanyRepository
                    .findByOrgTypeOrderBySortAscIdAsc(OrgCompanyEntity.TYPE_COMPANY);
            return companies == null ? Collections.emptyList() : companies;
        } catch (Exception e) {
            // 组织架构服务库不可用不应该把开放平台的接口打挂，降级为“没有公司可分配”
            LOG.error("读取组织架构服务公司列表失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /** 用户在职的公司 id 列表；未启用、用户为空或读取失败时返回空列表 */
    public List<Integer> getActiveCompanyIds(String userId) {
        if (!isEnabled() || userId == null || userId.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            List<OrgEmploymentEntity> employments = orgEmploymentRepository
                    .findByEmployeeIdAndStatus(userId, OrgEmploymentEntity.STATUS_ACTIVE);
            if (employments == null || employments.isEmpty()) {
                return Collections.emptyList();
            }
            List<Integer> companyIds = new ArrayList<>(employments.size());
            for (OrgEmploymentEntity employment : employments) {
                if (employment.companyId > 0 && !companyIds.contains(employment.companyId)) {
                    companyIds.add(employment.companyId);
                }
            }
            return companyIds;
        } catch (Exception e) {
            LOG.error("读取用户 {} 所属公司失败: {}", userId, e.getMessage());
            return Collections.emptyList();
        }
    }
}
